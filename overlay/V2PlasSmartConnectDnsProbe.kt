// DEST: core/V2PlasSmartConnectDnsProbe.kt
package com.v2ray.ang.core

import android.content.Context
import com.v2ray.ang.handler.SettingsManager
import android.net.ConnectivityManager
import android.net.DnsResolver
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.annotation.RequiresApi
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Measures the system resolver on a validated physical network and benchmarks
 * configured Xray DNS endpoints using the path their traffic actually takes:
 * Remote DoH through the local SOCKS/Xray inbound and Domestic DNS directly on
 * the validated physical interface. This class returns rankings only; runtime
 * preference storage and config application are handled by Smart Connect Engine.
 */
internal object V2PlasSmartConnectDnsProbe {
    private data class Candidate(
        val network: Network,
        val kind: String,
        val dnsServers: List<String>,
        val priority: Int,
    )

    private data class Sample(
        val host: String,
        val type: String,
        val elapsedMs: Long,
        val count: Int,
        val success: Boolean,
    )

    fun run(context: Context): String {
        val manager = context.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "سرویس شبکهٔ Android در دسترس نیست."

        val candidates = try {
            manager.allNetworks.mapNotNull { network ->
                val caps = manager.getNetworkCapabilities(network) ?: return@mapNotNull null
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return@mapNotNull null
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                    !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                ) return@mapNotNull null
                val links = manager.getLinkProperties(network)
                val kind = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "شبکهٔ همراه"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                    else -> "شبکهٔ فیزیکی"
                }
                val priority = when (kind) {
                    "Wi-Fi" -> 0
                    "شبکهٔ همراه" -> 1
                    "Ethernet" -> 2
                    else -> 3
                }
                Candidate(
                    network = network,
                    kind = kind,
                    dnsServers = links?.dnsServers.orEmpty().mapNotNull { it.hostAddress },
                    priority = priority,
                )
            }
        } catch (_: SecurityException) {
            return "Android اجازهٔ خواندن وضعیت شبکهٔ فیزیکی را نداد."
        } catch (_: RuntimeException) {
            return "خواندن وضعیت شبکهٔ فیزیکی ناموفق بود."
        }

        val upstream = V2PlasSmartConnectEngine.currentPhysicalNetwork(context)
        val selected = upstream?.let { physical ->
            candidates.firstOrNull { it.network == physical }
        } ?: return "شبکهٔ بالادستی دقیق مشخص نیست؛ برای جلوگیری از آزمایش روی مسیر اشتباه، نتیجه‌ای ثبت نشد."

        val executor = Executors.newSingleThreadExecutor()
        return try {
            val samples = runSamples(selected.network, executor)
            if (samples.none { it.success }) {
                "پاسخ DNS از شبکهٔ ${selected.kind} دریافت نشد. سرورهای DNS گزارش‌شده: ${selected.dnsServers.joinToString().ifBlank { "نامشخص" }}."
            } else {
                val aMedian = median(samples.filter { it.type == "A" && it.success }.map { it.elapsedMs })
                val aaaaMedian = median(samples.filter { it.type == "AAAA" && it.success }.map { it.elapsedMs })
                val failed = samples.count { !it.success }
                val cacheNote = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    "درخواست‌ها بدون cache lookup/store اجرا شدند."
                } else {
                    "در Android 8/9 این API امکان bypass کامل cache را نمی‌دهد؛ ممکن است cache روی نتیجه اثر بگذارد."
                }
                val detail = samples.joinToString(" · ") {
                    if (it.success) "${it.host} ${it.type}: ${it.elapsedMs}ms (${it.count} IP)"
                    else "${it.host} ${it.type}: ناموفق"
                }
                "شبکهٔ آزمایش: ${selected.kind} (رابط VPN استفاده نشده) · DNS serverها: ${selected.dnsServers.joinToString().ifBlank { "نامشخص" }}\n" +
                    "میانهٔ پاسخ A: ${aMedian?.let { "${it}ms" } ?: "نامشخص"} · میانهٔ پاسخ AAAA: ${aaaaMedian?.let { "${it}ms" } ?: "نامشخص"} · خطاها: $failed\n" +
                    "$cacheNote\n$detail"
            }
        } catch (_: Exception) {
            "آزمایش DNS کامل نشد؛ وضعیت شبکه یا پاسخ resolver را بررسی کنید."
        } finally {
            executor.shutdownNow()
        }
    }


    internal data class OptimizationResult(
        val success: Boolean,
        val summary: String,
        val remoteServers: List<String>,
        val domesticServers: List<String>,
        val networkFingerprint: String,
    )

    private data class ServerScore(
        val server: String,
        val medianMs: Long,
        val successfulSamples: Int,
    )

    /**
     * Tests the actual configured Remote and Domestic Xray DNS endpoints on the
     * validated physical network. HTTPS endpoints are tested as DNS-over-HTTPS;
     * literal IPs are tested with DNS-over-UDP. The order changes only after
     * successful responses, and every original endpoint remains as fallback.
     */
    fun optimize(
        context: Context,
        remoteServers: List<String>,
        domesticServers: List<String>,
    ): OptimizationResult {
        val manager = context.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return failedOptimization("سرویس شبکهٔ Android در دسترس نیست.", remoteServers, domesticServers)
        val candidates = try {
            manager.allNetworks.mapNotNull { network ->
                val caps = manager.getNetworkCapabilities(network) ?: return@mapNotNull null
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                    !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                    !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                ) return@mapNotNull null
                val links = manager.getLinkProperties(network) ?: return@mapNotNull null
                val priority = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> 0
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> 1
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> 2
                    else -> 3
                }
                val kind = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "شبکهٔ همراه"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                    else -> "شبکهٔ فیزیکی"
                }
                Candidate(network, kind, links.dnsServers.mapNotNull { it.hostAddress }, priority)
            }
        } catch (_: SecurityException) {
            return failedOptimization("Android اجازهٔ دسترسی به شبکهٔ فیزیکی را نداد.", remoteServers, domesticServers)
        } catch (_: RuntimeException) {
            return failedOptimization("خواندن وضعیت شبکهٔ فیزیکی ناموفق بود.", remoteServers, domesticServers)
        }
        val trackedUpstream = CoreServiceManager.currentSmartConnectUnderlyingNetwork()
        val preferredUpstream = V2PlasSmartConnectEngine.currentPhysicalNetwork(context)
        val selected = when {
            trackedUpstream != null -> candidates.firstOrNull { it.network == trackedUpstream }
            preferredUpstream != null -> candidates.firstOrNull { it.network == preferredUpstream }
            else -> candidates.singleOrNull()
        } ?: return failedOptimization(
            "شبکهٔ بالادستی دقیق توسط Android مشخص نشد؛ برای جلوگیری از انتخاب DNS اشتباه، ترتیب اصلی حفظ شد.",
            remoteServers, domesticServers
        )
        val fingerprint = V2PlasSmartConnectEngine.currentPhysicalNetworkFingerprint(context)
            ?: return failedOptimization("شناسهٔ شبکهٔ فیزیکی قابل تأیید نیست؛ DNSها تغییر نکردند.", remoteServers, domesticServers)

        val executor = Executors.newFixedThreadPool(4)
        return try {
            val remote = rankRemoteServersViaLocalSocks(remoteServers, executor)
            val domestic = rankServers(selected.network, domesticServers, executor)
            val stillSameNetwork = V2PlasSmartConnectEngine.currentPhysicalNetworkFingerprint(context) == fingerprint
            if (!stillSameNetwork) {
                failedOptimization("شبکه هنگام آزمایش تغییر کرد؛ هیچ نتیجه‌ای برای شبکهٔ جدید ذخیره نشد.", remoteServers, domesticServers)
            } else {
                val success = remote.second.isNotEmpty() || domestic.second.isNotEmpty()
                val summary = buildString {
                    append("شبکهٔ آزمایش: ")
                    append(selected.kind)
                    append(". Remote DNS: ")
                    append(remote.third)
                    append("؛ Domestic DNS: ")
                    append(domestic.third)
                    append(". فقط ترتیب DNSهای موجود تغییر می‌کند؛ هیچ سروری حذف و هیچ مقدار ذخیره‌شده‌ای بازنویسی نمی‌شود.")
                }
                OptimizationResult(
                    success = success,
                    summary = if (success) summary else "هیچ resolver پیکربندی‌شده پاسخ معتبر کافی نداد؛ ترتیب اصلی DNSها حفظ شد.",
                    remoteServers = remote.first,
                    domesticServers = domestic.first,
                    networkFingerprint = fingerprint,
                )
            }
        } catch (_: Exception) {
            failedOptimization("آزمایش resolverهای پیکربندی‌شده کامل نشد؛ ترتیب DNSها حفظ شد.", remoteServers, domesticServers)
        } finally {
            executor.shutdownNow()
        }
    }

    private fun failedOptimization(
        message: String,
        remote: List<String>,
        domestic: List<String>,
    ) = OptimizationResult(false, message, remote, domestic, "")


    /**
     * Remote Xray DNS is routed through the proxy outbound. Benchmarking it on
     * the physical interface would measure the wrong path and could choose a
     * resolver that is fast directly but slow or unreachable through the tunnel.
     *
     * HTTPS Remote DNS endpoints are measured through the app's local SOCKS
     * inbound, which forwards through the active Xray configuration. If the
     * VPN/SOCKS inbound is unavailable, custom SOCKS auth is configured, or the
     * endpoint is not DoH, its original position is retained.
     */
    private fun rankRemoteServersViaLocalSocks(
        servers: List<String>,
        executor: ExecutorService,
    ): Triple<List<String>, List<ServerScore>, String> {
        if (servers.isEmpty()) return Triple(servers, emptyList(), "فهرست خالی")
        if (SettingsManager.getSocksUsername() != null || SettingsManager.getSocksPassword() != null) {
            return Triple(servers, emptyList(), "برای جلوگیری از آزمون با احراز هویت ناقص، ترتیب Remote DNS حفظ شد.")
        }
        val port = try { SettingsManager.getSocksPort() } catch (_: Exception) { 0 }
        if (port !in 1..65535) {
            return Triple(servers, emptyList(), "درگاه SOCKS محلی معتبر نیست؛ ترتیب Remote DNS حفظ شد.")
        }

        val endpoints = servers.distinct()
            .filter { it.startsWith("https://", ignoreCase = true) }
            .take(6)
        if (endpoints.isEmpty()) {
            return Triple(servers, emptyList(), "Remote DNS قابل‌آزمایش از نوع DoH ندارد؛ فهرست اصلی حفظ شد.")
        }

        val futures = endpoints.map { server ->
            executor.submit(Callable {
                val times = listOf("example.com", "iana.org", "cloudflare.com").mapNotNull { host ->
                    queryDnsOverLocalSocks(server, host, port)
                }
                val measuredMedian = median(times)
                if (times.size < 2 || measuredMedian == null) null
                else ServerScore(server, measuredMedian, times.size)
            })
        }
        val scores = futures.mapNotNull { future ->
            try { future.get(6_500L, TimeUnit.MILLISECONDS) } catch (_: Exception) { null }
        }.sortedWith(compareBy<ServerScore> { it.medianMs }.thenByDescending { it.successfulSamples })
        val ranked = scores.map { it.server }
        val ordered = ranked + servers.filterNot { it in ranked }
        val detail = if (scores.isEmpty()) {
            "Remote DNS از مسیر SOCKS/Xray پاسخ معتبر نداد یا تونل فعال نبود؛ ترتیب فعلی حفظ شد"
        } else {
            scores.joinToString("، ") { it.server + " (" + it.medianMs + "ms از مسیر تونل)" }
        }
        return Triple(ordered, scores, detail)
    }

    private fun queryDnsOverLocalSocks(endpoint: String, host: String, socksPort: Int): Long? {
        val query = buildDnsQuery(host)
        var connection: HttpURLConnection? = null
        val started = SystemClock.elapsedRealtime()
        return try {
            val loopbackProxy = Proxy(
                Proxy.Type.SOCKS,
                InetSocketAddress(InetAddress.getByName("127.0.0.1"), socksPort)
            )
            connection = URL(endpoint).openConnection(loopbackProxy) as? HttpURLConnection ?: return null
            connection.connectTimeout = 2_000
            connection.readTimeout = 2_000
            connection.instanceFollowRedirects = false
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/dns-message")
            connection.setRequestProperty("Accept", "application/dns-message")
            connection.setRequestProperty("User-Agent", "V2Plas-SmartConnect")
            connection.outputStream.use { it.write(query.packet) }
            if (connection.responseCode !in 200..299) return null
            val response = connection.inputStream.use { input -> input.readBytes() }
            if (!isValidDnsResponse(response, query.id)) return null
            (SystemClock.elapsedRealtime() - started).coerceAtLeast(0L)
        } catch (_: Exception) {
            null
        } finally {
            try { connection?.disconnect() } catch (_: Exception) { }
        }
    }

    private fun rankServers(
        network: Network,
        servers: List<String>,
        executor: ExecutorService,
    ): Triple<List<String>, List<ServerScore>, String> {
        if (servers.isEmpty()) return Triple(servers, emptyList(), "فهرست خالی")
        val probeable = servers.distinct().filter { isProbeableServer(it) }.take(6)
        val futures = probeable.map { server ->
            executor.submit(Callable {
                val times = listOf("example.com", "iana.org", "cloudflare.com").mapNotNull { host ->
                    queryDnsServer(network, server, host)
                }
                val measuredMedian = median(times)
                if (times.size < 2 || measuredMedian == null) null
                else ServerScore(server, measuredMedian, times.size)
            })
        }
        val scores = futures.mapNotNull { future ->
            try { future.get(6_500L, TimeUnit.MILLISECONDS) } catch (_: Exception) { null }
        }.sortedWith(compareBy<ServerScore> { it.medianMs }.thenByDescending { it.successfulSamples })
        val ranked = scores.map { it.server }
        val ordered = ranked + servers.filterNot { it in ranked }
        val detail = if (scores.isEmpty()) {
            "پاسخ قابل‌اعتماد دریافت نشد؛ ترتیب فعلی حفظ شد"
        } else {
            scores.joinToString("، ") { it.server + " (" + it.medianMs + "ms)" }
        }
        return Triple(ordered, scores, detail)
    }

    private fun isProbeableServer(server: String): Boolean {
        val value = server.trim()
        if (value.startsWith("https://", ignoreCase = true)) return true
        if (Regex("^(?:[0-9]{1,3}\\.){3}[0-9]{1,3}$").matches(value)) return true
        return value.contains(":") && Regex("^[0-9a-fA-F:]+$").matches(value)
    }

    private data class DnsQuery(val id: Int, val packet: ByteArray)

    private fun buildDnsQuery(host: String): DnsQuery {
        val id = java.util.Random().nextInt(65_536)
        val bytes = ByteArrayOutputStream()
        val output = DataOutputStream(bytes)
        output.writeShort(id)
        output.writeShort(0x0100)
        output.writeShort(1)
        output.writeShort(0)
        output.writeShort(0)
        output.writeShort(0)
        host.split('.').forEach { label ->
            val encoded = label.toByteArray(Charsets.US_ASCII)
            output.writeByte(encoded.size)
            output.write(encoded)
        }
        output.writeByte(0)
        output.writeShort(1) // A record
        output.writeShort(1) // IN class
        output.flush()
        return DnsQuery(id, bytes.toByteArray())
    }

    private fun queryDnsServer(network: Network, server: String, host: String): Long? {
        val query = buildDnsQuery(host)
        val started = SystemClock.elapsedRealtime()
        val response = if (server.startsWith("https://", ignoreCase = true)) {
            queryDnsOverHttps(network, server, query.packet)
        } else {
            queryDnsOverUdp(network, server, query.packet)
        } ?: return null
        if (!isValidDnsResponse(response, query.id)) return null
        return (SystemClock.elapsedRealtime() - started).coerceAtLeast(0L)
    }

    private fun queryDnsOverUdp(network: Network, server: String, query: ByteArray): ByteArray? {
        var socket: DatagramSocket? = null
        return try {
            val address = InetAddress.getByName(server.trim())
            socket = DatagramSocket()
            network.bindSocket(socket)
            socket.soTimeout = 1_600
            socket.send(DatagramPacket(query, query.size, address, 53))
            val buffer = ByteArray(4_096)
            val packet = DatagramPacket(buffer, buffer.size)
            socket.receive(packet)
            buffer.copyOf(packet.length)
        } catch (_: Exception) {
            null
        } finally {
            try { socket?.close() } catch (_: Exception) { }
        }
    }

    private fun queryDnsOverHttps(network: Network, endpoint: String, query: ByteArray): ByteArray? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (network.openConnection(URL(endpoint)) as? HttpURLConnection) ?: return null
            connection.connectTimeout = 1_800
            connection.readTimeout = 1_800
            connection.instanceFollowRedirects = false
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/dns-message")
            connection.setRequestProperty("Accept", "application/dns-message")
            connection.setRequestProperty("User-Agent", "V2Plas-SmartConnect")
            connection.outputStream.use { it.write(query) }
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.use { input ->
                val bytes = input.readBytes()
                if (bytes.size in 12..4_096) bytes else null
            }
        } catch (_: Exception) {
            null
        } finally {
            try { connection?.disconnect() } catch (_: Exception) { }
        }
    }

    private fun isValidDnsResponse(response: ByteArray, expectedId: Int): Boolean {
        if (response.size < 12) return false
        val id = ((response[0].toInt() and 0xFF) shl 8) or (response[1].toInt() and 0xFF)
        val flags = ((response[2].toInt() and 0xFF) shl 8) or (response[3].toInt() and 0xFF)
        val answers = ((response[6].toInt() and 0xFF) shl 8) or (response[7].toInt() and 0xFF)
        return id == expectedId &&
            (flags and 0x8000) != 0 &&
            (flags and 0x000F) == 0 &&
            answers > 0
    }

    private fun runSamples(network: Network, executor: ExecutorService): List<Sample> {
        val hosts = listOf("example.com", "iana.org", "cloudflare.com")
        val results = mutableListOf<Sample>()
        for (host in hosts) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                results += timedQuery(network, host, "A", DnsResolver.TYPE_A, executor)
                results += timedQuery(network, host, "AAAA", DnsResolver.TYPE_AAAA, executor)
            } else {
                val started = SystemClock.elapsedRealtime()
                try {
                    val addresses = network.getAllByName(host).toList()
                    val elapsed = (SystemClock.elapsedRealtime() - started).coerceAtLeast(0L)
                    results += Sample(host, "A", elapsed, addresses.count { it is Inet4Address }, true)
                    results += Sample(host, "AAAA", elapsed, addresses.count { it is Inet6Address }, true)
                } catch (_: Exception) {
                    results += Sample(host, "A", -1L, 0, false)
                    results += Sample(host, "AAAA", -1L, 0, false)
                }
            }
        }
        return results
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun timedQuery(
        network: Network,
        host: String,
        label: String,
        type: Int,
        executor: ExecutorService,
    ): Sample {
        val started = SystemClock.elapsedRealtime()
        val future = CompletableFuture<List<InetAddress>>()
        val cancellation = CancellationSignal()
        return try {
            DnsResolver.getInstance().query(
                network,
                host,
                type,
                DnsResolver.FLAG_NO_CACHE_LOOKUP or DnsResolver.FLAG_NO_CACHE_STORE,
                executor,
                cancellation,
                object : DnsResolver.Callback<List<InetAddress>> {
                    override fun onAnswer(answer: List<InetAddress>, rcode: Int) {
                        if (rcode == 0) future.complete(answer)
                        else future.completeExceptionally(IllegalStateException("DNS response code: $rcode"))
                    }

                    override fun onError(error: DnsResolver.DnsException) {
                        future.completeExceptionally(error)
                    }
                },
            )
            val answer = future.get(3_000L, TimeUnit.MILLISECONDS)
            val elapsed = (SystemClock.elapsedRealtime() - started).coerceAtLeast(0L)
            Sample(host, label, elapsed, answer.size, true)
        } catch (_: Exception) {
            cancellation.cancel()
            Sample(host, label, -1L, 0, false)
        }
    }

    private fun median(values: List<Long>): Long? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle]
        else (sorted[middle - 1] + sorted[middle]) / 2L
    }
}
