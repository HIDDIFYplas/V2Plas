// DEST: core/V2PlasIpFinder.kt
// Copyright (C) 2026 V2 Plas — GPL-3.0
package com.v2ray.ang.core

import android.content.Context
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.Utils

/** Collects candidate edge IPs of the config that the clean IP will be applied to. */
object V2PlasIpFinder {
    class Result(val domain: String, val candidates: List<String>, val own: Set<String>, val error: String?)

    private fun failure(message: String) = Result("", emptyList(), emptySet(), message)

    /** Blocking; call from a background dispatcher. */
    fun find(context: Context, mainGuid: String): Result {
        val target = V2PlasTunnel.ipTargetGuid(mainGuid)
        val profile = MmkvManager.decodeServerConfig(target) ?: return failure("کانفیگ هدف پیدا نشد.")
        V2PlasTunnel.ipProblem(context, mainGuid)?.let { return failure(it) }

        val lookup = resolve(profile) ?: return failure("این کانفیگ دامنه ندارد؛ IP خودکار پیدا نمی‌شود.")
        val (domain, found) = lookup
        if (found.isEmpty()) return failure("IP دامنه پیدا نشد. اول به همین کانفیگ وصل شوید و دوباره امتحان کنید.")

        return Result(domain, V2PlasIpFinderCore.candidates(found.toList(), V2PlasTunnel.MAX_IPS), found, null)
    }

    /** Candidate IPs of one config's own domain, independent of the manual tunnel settings. */
    fun domainIps(guid: String): List<String> {
        val profile = MmkvManager.decodeServerConfig(guid) ?: return emptyList()
        val found = resolve(profile)?.second ?: return emptyList()
        return V2PlasIpFinderCore.candidates(found.toList(), V2PlasTunnel.MAX_IPS)
    }

    private fun resolve(profile: ProfileItem): Pair<String, Set<String>>? {
        val domain = listOf(profile.server, profile.host, profile.sni)
            .map { it.orEmpty().substringBefore(',').trim() }
            .firstOrNull { Utils.isDomainName(it) }
            ?: return null
        val ascii = HttpUtil.toIdnDomain(domain)

        val found = linkedSetOf<String>()
        // Through the running connection first (not affected by local DNS filtering), then directly.
        found += resolveOverHttps(ascii, SettingsManager.getHttpPort())
        found += resolveOverHttps(ascii, 0)
        found += HttpUtil.resolveHostToIP(ascii, false).orEmpty().filter(V2PlasIpFinderCore::isPublicIpv4)
        profile.server?.takeIf(V2PlasIpFinderCore::isPublicIpv4)?.let { found += it }
        return domain to found
    }

    private fun resolveOverHttps(domain: String, httpPort: Int): List<String> = try {
        V2PlasIpFinderCore.parseDohAnswer(
            HttpUtil.getUrlContent(
                UrlContentRequest(
                    url = "https://dns.google/resolve?name=$domain&type=A",
                    timeout = 4000,
                    httpPort = httpPort,
                    proxyUsername = SettingsManager.getSocksUsername(),
                    proxyPassword = SettingsManager.getSocksPassword(),
                )
            )
        )
    } catch (e: Exception) {
        emptyList()
    }
}
