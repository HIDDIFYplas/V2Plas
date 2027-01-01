// DEST: core/V2PlasTor.kt
// Copyright (C) 2026 V2 Plas — GPL-3.0
package com.v2ray.ang.core

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.tencent.mmkv.MMKV
import com.v2ray.ang.AppConfig
import com.v2ray.ang.util.LogUtil
import org.torproject.jni.GeoipUtils
import org.torproject.jni.TorService
import java.io.File
import java.net.ServerSocket

/**
 * Settings and process control of Tor (Guardian Project tor-android).
 * Tor runs in its own ":tor" process and offers a local SOCKS5 proxy. The app excludes itself
 * from the VPN, so Tor's own connections do not loop back into it.
 */
object V2PlasTor {
    private const val LOG = "v2plas_tor.log"
    /** lyrebird (obfs4, snowflake), built by the workflow into the native library folder. */
    private const val TRANSPORT = "libv2plaspt.so"
    private val store by lazy { MMKV.mmkvWithID("v2plas_tor", MMKV.MULTI_PROCESS_MODE) }

    var enabled: Boolean
        get() = store.decodeBool("enabled", false)
        set(value) { store.encode("enabled", value) }
    var mode: String
        get() = store.decodeString("mode") ?: V2PlasTorCore.CONFIG_FIRST
        set(value) { store.encode("mode", value) }
    var country: String
        get() = store.decodeString("country").orEmpty()
        set(value) { store.encode("country", value) }
    var bridge: String
        get() = store.decodeString("bridge") ?: V2PlasTorCore.BRIDGE_AUTO
        set(value) { store.encode("bridge", value) }
    var customBridges: String
        get() = store.decodeString("custom_bridges").orEmpty()
        set(value) { store.encode("custom_bridges", value) }
    /** True only while the running connection really passes through Tor. */
    var active: Boolean
        get() = store.decodeBool("active", false)
        set(value) { store.encode("active", value) }

    private var connection: ServiceConnection? = null
    private var bound: Context? = null

    class Ports(val tor: Int, val relay: Int)

    private fun logFile(context: Context) = File(context.filesDir, LOG)

    fun lastLog(context: Context): String = try {
        logFile(context).takeIf { it.isFile }?.readLines()?.takeLast(25)?.joinToString("\n").orEmpty()
    } catch (e: Exception) {
        ""
    }

    fun progress(context: Context): Int = V2PlasTorCore.progress(lastLog(context))

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }

    @Synchronized
    fun start(context: Context): Ports {
        stop(context)
        return try {
            val app = context.applicationContext
            val ports = Ports(freePort(), freePort())
            // Country data is what makes the country choice work; refresh it once per app update.
            val stamp = app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime
            if (!GeoipUtils.getGeoIPFile(app).isFile || store.decodeLong("geoip_stamp") != stamp) {
                GeoipUtils.overwriteGeoIPFiles(app)
                store.encode("geoip_stamp", stamp)
            }
            // Bridges belong to Tor → config only; config → Tor reaches Tor through the config.
            val torFirst = mode == V2PlasTorCore.TOR_FIRST
            val bridges = if (torFirst) V2PlasTorCore.bridges(bridge, customBridges) else emptyList()
            val transport = File(app.applicationInfo.nativeLibraryDir, TRANSPORT)
            if (torFirst && bridge == V2PlasTorCore.BRIDGE_CUSTOM && bridges.isEmpty()) {
                throw V2PlasTunnelCore.TunnelException("پل معتبری وارد نشده است.")
            }
            if (bridges.isNotEmpty() && !transport.isFile) {
                throw V2PlasTunnelCore.TunnelException("ابزار پل برای این گوشی در برنامه نیست.")
            }
            logFile(app).delete()
            TorService.getTorrc(app).writeText(
                V2PlasTorCore.torrc(
                    port = ports.tor,
                    relayPort = if (mode == V2PlasTorCore.CONFIG_FIRST) ports.relay else null,
                    country = country,
                    geoip = GeoipUtils.getGeoIPFile(app).absolutePath,
                    geoip6 = GeoipUtils.getGeoIP6File(app).absolutePath,
                    log = logFile(app).absolutePath,
                    bridges = bridges,
                    transport = transport.absolutePath,
                )
            )
            val link = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {}
                override fun onServiceDisconnected(name: ComponentName?) {}
            }
            if (!app.bindService(Intent(app, TorService::class.java), link, Context.BIND_AUTO_CREATE)) {
                throw V2PlasTunnelCore.TunnelException("سرویس Tor اجرا نشد.")
            }
            connection = link
            bound = app
            ports
        } catch (e: V2PlasTunnelCore.TunnelException) {
            throw e
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "V2PlasTor: start failed", e)
            stop(context)
            throw V2PlasTunnelCore.TunnelException("Tor اجرا نشد.")
        }
    }

    @Synchronized
    fun stop(context: Context? = bound) {
        active = false
        val link = connection
        val owner = bound
        connection = null
        bound = null
        if (link != null && owner != null) {
            try {
                owner.unbindService(link)
            } catch (e: Exception) {
                LogUtil.w(AppConfig.TAG, "V2PlasTor: unbind failed: ${e.message}")
            }
        }
        // A fresh process for every start: no state of the previous run stays behind.
        val app = context?.applicationContext ?: return
        val manager = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        manager.runningAppProcesses.orEmpty()
            .filter { it.processName == "${app.packageName}:tor" }
            .forEach { android.os.Process.killProcess(it.pid) }
    }
}
