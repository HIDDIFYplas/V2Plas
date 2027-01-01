from pathlib import Path
import json
import re

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "overlay" / "V2PlasApp.kt"
SMART_FEATURES = ROOT / "overlay" / "SmartFeatures.kt"
TOP_BAR = ROOT / "overlay" / "MainTopBar.kt"
REPO = ROOT / "overlay" / "FreeConfigRepository.kt"
ANNOUNCEMENT = ROOT / "overlay" / "RemoteAnnouncement.kt"
ENDPOINT = ROOT / "overlay" / "FeedEndpoint.kt"
SERVICE_MONITOR = ROOT / "overlay" / "FreeQuotaServiceMonitor.kt"
PATCH = ROOT / "overlay" / "patch.py"
FLAG_ICON = ROOT / "overlay" / "FlagIcon.kt"
ABOUT = ROOT / "overlay" / "AboutActivity.kt"
SEASON_THEME = ROOT / "overlay" / "SeasonTheme.kt"
APPLY_THEME = ROOT / "themes" / "apply_theme.py"
WORKFLOW = ROOT / ".github" / "workflows" / "build-v2plas.yml"
WORKER = ROOT / "worker" / "V2Plas-worker-pages.js"
HEADERS = ROOT / "public" / "_headers"
ANNOUNCEMENT_JSON = ROOT / "announcement.json"
SMART_CONNECT = ROOT / "overlay" / "V2PlasSmartConnectActivity.kt"
SMART_ENGINE = ROOT / "overlay" / "V2PlasSmartConnectEngine.kt"
SMART_STORE = ROOT / "overlay" / "V2PlasSmartConnectStore.kt"
SMART_DNS_PROBE = ROOT / "overlay" / "V2PlasSmartConnectDnsProbe.kt"
BRAND_ICON = ROOT / "overlay" / "V2PlasBrandMonochrome.xml"
AETHER_CORE = ROOT / "overlay" / "V2PlasAetherCore.kt"
AETHER = ROOT / "overlay" / "V2PlasAether.kt"
AETHER_NATIVE = ROOT / "overlay" / "V2PlasAetherNative.kt"
AETHER_JNI = ROOT / "overlay" / "V2PlasAetherJni.cpp"
AETHER_ACTIVITY = ROOT / "overlay" / "V2PlasAetherActivity.kt"
AETHER_PATCHER = ROOT / "overlay" / "patch_aether_fragment.py"

source = APP.read_text(encoding="utf-8")
repo = REPO.read_text(encoding="utf-8")
announcement = ANNOUNCEMENT.read_text(encoding="utf-8")
endpoint = ENDPOINT.read_text(encoding="utf-8")
service_monitor = SERVICE_MONITOR.read_text(encoding="utf-8")
patch = PATCH.read_text(encoding="utf-8")
flag_icon = FLAG_ICON.read_text(encoding="utf-8")
about = ABOUT.read_text(encoding="utf-8")
season_theme = SEASON_THEME.read_text(encoding="utf-8")
apply_theme = APPLY_THEME.read_text(encoding="utf-8")
workflow = WORKFLOW.read_text(encoding="utf-8")
worker = WORKER.read_text(encoding="utf-8")
headers = HEADERS.read_text(encoding="utf-8")
announcement_config = ANNOUNCEMENT_JSON.read_text(encoding="utf-8")
smart_connect = SMART_CONNECT.read_text(encoding="utf-8")
brand_icon = BRAND_ICON.read_text(encoding="utf-8")
smart_engine = SMART_ENGINE.read_text(encoding="utf-8")
smart_store = SMART_STORE.read_text(encoding="utf-8")
smart_dns_probe = SMART_DNS_PROBE.read_text(encoding="utf-8")
aether_core = AETHER_CORE.read_text(encoding="utf-8")
aether = AETHER.read_text(encoding="utf-8")
aether_native = AETHER_NATIVE.read_text(encoding="utf-8")
aether_jni = AETHER_JNI.read_text(encoding="utf-8")
aether_activity = AETHER_ACTIVITY.read_text(encoding="utf-8")
aether_patcher = AETHER_PATCHER.read_text(encoding="utf-8")
tunnel_glue = (ROOT / "overlay" / "V2PlasTunnel.kt").read_text(encoding="utf-8")
transfer_activity = (ROOT / "overlay" / "TransferActivity.kt").read_text(encoding="utf-8")
transfer_protocol = (ROOT / "overlay" / "TransferProtocol.kt").read_text(encoding="utf-8")
main_import_menu = (ROOT / "overlay" / "MainImportMenu.kt").read_text(encoding="utf-8")


def valid_update_manifest():
    try:
        config = json.loads((ROOT / "public" / "update.json").read_text(encoding="utf-8"))
        update_parts = tuple(int(part) for part in config["versionName"].split("."))
        build_match = re.search(r'versionName = "(\\d+\\.\\d+\\.\\d+)"', workflow)
        if not build_match:
            return False
        build_version = build_match.group(1)
        build_parts = tuple(int(part) for part in build_version.split("."))
        if len(update_parts) != 3:
            return False
        expected_code = update_parts[0] * 1000 + update_parts[1] * 100 + update_parts[2]
        download_url = config.get("downloadUrl")
        return (
            int(config.get("versionCode", 0)) == expected_code
            and update_parts >= build_parts
            and isinstance(download_url, str)
            and download_url.startswith("https://github.com/")
            and ".apk" in download_url
        )
    except (KeyError, TypeError, ValueError, IndexError, json.JSONDecodeError):
        return False

checks = {
    "home hotspot button uses compact white path-based Wi-Fi arcs and white VPN label": "val outerArc = Path()" in source and "val middleArc = Path()" in source and "val innerArc = Path()" in source and "text = \"VPN\"" in source and "color = Color.White" in source and "homeHotspotShareButtonScale" in source,
    "app startup shares the persisted feed rate-limit gate": "FreeConfigRepository.refreshIfDue()" in source,
    "free-list entry and manual refresh go through the rate-limited check": "manual = refreshKey > 0" in source and "FreeConfigRepository.refreshIfDue(manual = refreshKey > 0)" in source,
    "manual refresh follows original 30-second interval": "MANUAL_MIN_INTERVAL_MS = 30L * 1000L" in repo and "manual -> MANUAL_MIN_INTERVAL_MS" in repo,
    "failed attempts back off for minutes, not hours": "FAILURE_BACKOFF_MS = 5L * 60L * 1000L" in repo and "lastAttemptFailed -> FAILURE_BACKOFF_MS" in repo,
    "free connection attempts are cache-only": "val payload = FreeConfigRepository.cachedResult()" in source and "FreeConfigRepository.fetch()" not in source,
    "Worker API URL was removed from Android": "/api/public/configs" not in repo and "workers.dev" not in repo,
    "static feed endpoint is injected by the workflow": "__V2PLAS_FEED_BASE_URL__" in endpoint and "vars.V2PLAS_FEED_BASE_URL" in workflow,
    "seasonal theme reads from the same static feed base as announcements": "V2PlasFeedEndpoint.BASE_URL" in season_theme and '"/seasonal-theme.json"' in season_theme and "THEME_URL" not in apply_theme,
    "seasonal theme refreshes from the shared feed every five minutes": "SeasonTheme.refresh(uiState.isRunning)" in apply_theme and "delay(5L * 60L * 1000L)" in apply_theme,
    "snow caps are visibly thicker on small and full-size buttons": "if (small) 10.dp.toPx() else 15.dp.toPx()" in season_theme and ".graphicsLayer { clip = false }" in season_theme and "val overhang = depth" in season_theme,
    "snow is painted once per size from a stable seed and only copied per frame": "val snowSeed = remember(theme, small, accent) { Random.nextInt() }" in season_theme and ".drawWithCache {" in season_theme and "renderSnow(this," in season_theme and "drawImage(snow.image" in season_theme,
    "feed endpoint is HTTPS-validated by build workflow": "V2PLAS_FEED_BASE_URL must be a valid HTTPS" in workflow,
    "feed attempts are persisted before direct network I/O": repo.index("PREF_LAST_ATTEMPT, nowMillis.toString()") < repo.index("manifestUrl.openConnection()"),
    "feed checks are rate-limited after success": "SUCCESS_INTERVAL_MS = 15L * 60L * 1000L" in repo and "PREF_LAST_ATTEMPT" in repo and "6L * 60L * 60L * 1000L" not in repo,
    "manifest conditional request uses ETag": "If-None-Match" in repo and "HTTP_NOT_MODIFIED" in repo,
    "unchanged manifest version skips full payload download": repo.index("version.equals(cachedVersion") < repo.index("URL(\"$baseUrl/$payloadName\")"),
    "payload size and SHA-256 are validated before cache replacement": "payload_size_mismatch" in repo and "payload_hash_mismatch" in repo and repo.index("payload_hash_mismatch") < repo.index("MmkvManager.encodeSettings(CACHE_KEY"),
    "payload version must match manifest version": "payload_version_mismatch" in repo,
    "feed format contract is checked": 'manifest.optInt("format", 0) != 2' in repo and 'root.optInt("feed_format", 0) != 2' in repo,
    "old cache survives failed/invalid downloads": "catch (e: Exception) {" in repo and "cachedResult(reason)" in repo,
    "v2 local cache migrates to the new validated cache": "PREVIOUS_CACHE_KEY = \"v2plas_free_payload_cache_v2\"" in repo and "MmkvManager.encodeSettings(CACHE_KEY, Gson().toJson(migrated))" in repo,
    "ETag is not trusted when there is no valid local snapshot": "if (hasValidCachedSnapshot)" in repo and "not_modified_without_cache" in repo,
    "network cache-busting query is not used": "?t=" not in repo,
    "announcement fetch is throttled for twelve hours": "12L * 60L * 60L * 1000L" in announcement and "PREF_LAST_FETCH_ATTEMPT" in announcement,
    "announcement response is cached locally": "PREF_CACHED_JSON" in announcement and "gson.toJson(parsed)" in announcement,
    "announcement supports conditional ETag": "If-None-Match" in announcement and "HTTP_NOT_MODIFIED" in announcement,
    "announcement sends ETag only when a local copy exists": "if (cached != null)" in announcement,
    "announcement does not add timestamp query strings": "?t=" not in announcement,
    "announcement uses the same static Pages base URL as the feed": "V2PlasFeedEndpoint.BASE_URL" in announcement and "raw.githubusercontent.com" not in announcement and "jsdelivr" not in announcement,
    "announcement checks only once every twelve hours": "FETCH_INTERVAL_MS" in announcement and "PREF_LAST_FETCH_ATTEMPT" in announcement,
    "unified announcement config targets app version 1.1.06 with numeric code 1106": '"versionName": "1.1.06"' in announcement_config and '"versionCode": 1106' in announcement_config and '"intervalHours": 0' in announcement_config,
    "free profiles are selected one at a time": "FreeConfigRepository.selectConfig(item)" in source,
    "free profile parsing runs off the main UI thread": "suspend fun selectConfig(item: FreeConfigItem)" in repo and "Dispatchers.IO" in repo,
    "free selection is launched asynchronously by the screen": "selectionScope.launch" in source,
    "quota timestamps and byte baselines use MMKV string storage": "decodeSettingsString(START_ELAPSED)?.toLongOrNull()" in source and "now.toString()" in source,
    "quota session storage serializes concurrent UI and daemon access": source.count("@Synchronized") >= 3,
    "bulk add-to-personal-servers action is absent": "افزودن کانفیگ‌ها به برنامه" not in source and "importIntoApp(configs)" not in source,
    "free profile storage uses its isolated subscription id": "v2plas_free_remote_group" in repo,
    "personal server screen hides the free-only group": 'filterNot { it.id ==' in patch and 'v2plas_free_remote_group' in patch,
    "free profile is excluded even from an all-servers list": 'row.profile.subscriptionId == "v2plas_free_remote_group"' in patch and 'val personalRows = remember(groupState.rows)' in patch,
    "free profile is selected on the main screen": "mainViewModel.updateSelectedGuid(guid)" in source,
    "free display name hides connection details": "FreeConfigRepository.selectedDisplayName(guid)" in source,
    "free-only connect gate requires an enabled service": "!payload.enabled || !settings.freeEnabled" in source,
    "free-only connect gate requires a configured ad when ads are enabled": "تبلیغ فعالی برای اتصال رایگان" in source,
    "ad dialog disables back and outside dismissal": "dismissOnBackPress = false" in source and "dismissOnClickOutside = false" in source,
    "ad display has a fixed 10-second countdown": "for (second in 10 downTo 1)" in source,
    "a separate 10-second connection delay follows the ad": source.count("for (second in 10 downTo 1)") >= 2 and "FreeConnectDelayDialog" in source,
    "new quota begins only after the ad and delay": source.index("FreeQuotaSessionStore.prepareNewConnection()") > source.index("showingConnectDelay = false"),
    "every free reconnection re-enters the ad gate": "bypassNextFreeStart" not in source,
    "free volume is combined upload plus download": "stats.rxSession + stats.txSession" in source,
    "free time is shown as an animated remaining-time countdown": "ConnectionTimer(stats.freeRemainingMs)" in source and "زمان باقی‌مانده" in source,
    "free session is stopped at time/volume limit": source.count("latestLimitCallback(message)") >= 2 and source.count("stats.quotaMessage = message") >= 2 and "FreeQuotaSessionStore.finish()" in source,
    "VPN core starts the independent quota monitor": "FreeQuotaServiceMonitor.start(config.subscriptionId)" in patch,
    "VPN core stops the monitor with service shutdown": "FreeQuotaServiceMonitor.stop()" in patch,
    "service monitor runs independently of Compose": "CoroutineScope(SupervisorJob() + Dispatchers.IO)" in service_monitor,
    "service monitor skips personal profiles": "if (subscriptionId != FREE_SUBSCRIPTION_ID)" in service_monitor,
    "service monitor reads cached admin limits": "FreeConfigRepository.readCurrentSettings()" in service_monitor,
    "service monitor resumes the same free session during core reload": "FreeQuotaSessionStore.startOrResume(Process.myUid())" in service_monitor,
    "service monitor enforces both free limits": "timeReached" in service_monitor and "volumeReached" in service_monitor,
    "service monitor requests actual VPN service stop": "val control = CoreServiceManager.serviceControl?.get()" in service_monitor and "control.stopService()" in service_monitor,
    "personal sessions retain elapsed-time display with separately animated units": "ConnectionTimer(stats.tick - stats.connectedSince)" in source and "AnimatedTimerUnit(seconds.toString().padStart(2, '0')," in source,
    "personal limit-setting refresh cannot reset personal session timer": "if (isFreeSession) limits.timeLimitMillis else 0L" in source and "if (isFreeSession) limits.volumeLimitBytes else 0L" in source,
    "personal server navigation is blocked while a free tunnel is active": "برای جلوگیری از تغییر ناخواستهٔ اتصال رایگان" in source,
    "exit IP details are hidden for free sessions": "if (isRunning && !isFreeSelected)" in source,
    "free sessions do not trigger external exit-IP lookup": "LaunchedEffect(isRunning, guid, isFreeSelected)" in source and "if (!isRunning || isFreeSelected)" in source,
    "service stop retries during a transient control-reference gap": "repeat(10)" in service_monitor and "delay(300L)" in service_monitor,
    "Worker snapshot format is versioned": "feed_format: 2" in worker and "format: 2" in worker,
    "Worker payload cap matches Android bounded reader": "payloadBytes > 2 * 1024 * 1024" in worker and "MAX_RESPONSE_BYTES = 2 * 1024 * 1024" in repo,
    "Worker snapshot version is content-derived": "const version = await sha256Hex(JSON.stringify(core))" in worker,
    "Worker manifest includes payload integrity metadata": "payload_sha256: payloadSha256" in worker and "payload_bytes: payloadBytes" in worker,
    "Worker avoids GitHub commits when feed content is unchanged": "settingsNow.public_feed_version === feed.version" in worker,
    "Worker creates only the static manifest and payload snapshot": 'path: "public/manifest.json"' in worker and 'path: "public/configs.json"' in worker,
    "Worker serializes concurrent publishes with a D1 lease": "public_feed_publish_lock" in worker and "publish_in_progress" in worker,
    "Pages static headers use ETag revalidation for manifest": "max-age=0, must-revalidate" in headers,
    "Pages payload and announcement revalidate to prevent stale content after a publish": headers.count("max-age=0, must-revalidate") >= 3,
    "public announcement and version-update snapshots exist": (ROOT / "public" / "announcement.json").is_file() and (ROOT / "public" / "update.json").is_file() and "/update.json" in headers,
    "build workflow remains pinned to reviewed v2rayNG revision": "aa4b05503a504a3f2e43818e6ee8ebf1caaa3df0" in workflow,
    "x86_64 APK naming is handled before x86": workflow.index('*_x86_64)') < workflow.index('*_x86)'),
    "no broken legacy architecture suffix parsing remains": 'arch="${base##*_}"' not in workflow,
    "About page keeps source repository button": 'V2PLAS_SOURCE_URL = "https://github.com/HIDDIFYplas/V2Plas"' in about,
    "About page keeps official V2 Plas channel and adds configs channel": 'V2PLAS_TELEGRAM_URL = "https://t.me/V2_plas"' in about and 'V2PLAS_CONFIGS_URL = "https://t.me/HIDDIFY_plas"' in about and '"کانال کانفیگ‌ها"' in about,
    "version label is 1.1.06 in Android builds": 'versionName = "1.1.06"' in workflow and '1.1.05' not in workflow,
    "release APK filename carries 1.1.06": 'out/V2-Plas-1.1.06-${arch}.apk' in workflow,
    "update manifest is valid, version-aligned and points to a GitHub APK release": valid_update_manifest(),
    "full builds are manual-only after source changes": 'on:\n  workflow_dispatch:' in workflow and '  push:\n' not in workflow,
    "test workflow publishes only on manual dispatch and supports this public test repository": 'default: false' in workflow and "github.event_name == 'workflow_dispatch' && inputs.publish == true" in workflow and "github.ref == 'refs/heads/main' || (github.repository == 'HIDDIFYplas/V2-Plas-test' && github.ref == 'refs/heads/integrate/aether-native-engine')" in workflow and "github.repository == 'HIDDIFYplas/V2-Plas-public'" in workflow and "github.event_name == 'push' && github.repository == 'HIDDIFYplas/V2-Plas-test' && github.ref == 'refs/heads/integrate/aether-native-engine'" not in workflow,
    "test APKs are retained as a CI artifact": 'actions/upload-artifact@v4' in workflow and 'path: out/*.apk' in workflow,
    "Smart Connect engine defaults off": 'SmartConnectPrefs.MASTER, false' in smart_connect,
    "Smart Connect subfeature settings persist independently through the process-safe store": all(x in smart_connect for x in ('NETWORK', 'DNS', 'IPV6', 'FRAGMENT', 'HTTP_PROXY', 'V2PlasSmartConnectStore.preferences', '.putBoolean')),
    "Smart Connect subfeatures are disabled while master is off": 'enabled = master' in smart_connect,
    "Smart Connect registers and unregisters a bounded network callback": 'registerDefaultNetworkCallback' in smart_connect and 'unregisterNetworkCallback' in smart_connect,
    "Smart Connect reads network/DNS metadata without changing upstream settings": 'getNetworkCapabilities' in smart_connect and 'getLinkProperties' in smart_connect and 'MmkvManager.encodeSettings' not in smart_connect,
    "Smart Connect audits existing Fragment/DNS/IPv6/HTTP Proxy preferences": all(x in smart_connect for x in ('PREF_FRAGMENT_ENABLED', 'PREF_VPN_DNS', 'PREF_IPV6_ENABLED', 'PREF_APPEND_HTTP_PROXY')),
    "Smart Connect gives DNS, IPv6, Fragment and HTTP Proxy separate toggles": all(x in smart_connect for x in ('title = "تحلیل و بهینه‌سازی خودکار DNS"', 'title = "ارزیابی سازگاری IPv6"', 'title = "سازگاری و تنظیم تطبیقی Fragment"', 'title = "اعتبارسنجی HTTP Proxy"')),
    "Smart Connect DNS setting writes to its defined persisted preference key": "SmartConnectPrefs.set(context, SmartConnectPrefs.DNS, it)" in smart_connect and "DNS_IP_AUDIT" not in smart_connect,
    "Smart Connect does not read or monitor network state while master is off": "remember(master)" in smart_connect and "remember(revision, master)" in smart_connect and "DisposableEffect(context, master, network, dns, ipv6)" in smart_connect and "if (!master)" in smart_connect,
    "Smart Connect states runtime-only recovery and the actual DNS/Fragment/HTTP Proxy behavior": 'Smart Connect تنظیمات دائمی کاربر را تغییر نمی‌دهد' in smart_connect and 'DNSهای Remote و Domestic با مسیرهای جداگانه اندازه‌گیری می‌شوند' in smart_connect and 'محافظ Fragment فقط ماسک‌های خودکار' in smart_connect and 'HTTP Proxy فقط با درگاه معتبر' in smart_connect,
    "HTTP proxy is not advertised when the local inbound is disabled": "PREF_ENABLE_LOCAL_PROXY" in smart_engine and "PREF_ROOT_LAN_SHARING" in smart_engine and "localProxyEnabled" in smart_engine,
    "Smart Connect status text animates height changes": "animateContentSize()" in smart_connect,
    "app-level traffic prioritization limitation is explicit": 'اولویت واقعی پهنای‌باند' in smart_connect and 'ترافیک برنامه‌ها را محدود یا دست‌کاری نمی‌کند' in smart_connect,
    "Quick Settings and notification icon is a 24dp monochrome vector": 'android:width="24dp"' in brand_icon and 'android:height="24dp"' in brand_icon and 'android:strokeColor="#FFFFFFFF"' in brand_icon,
    "home Smart Connect shortcut uses approved frame and spring press feedback": 'homeSmartConnectButtonScale' in source and 'V2PlasSmartConnectActivity::class.java' in source and 'smartConnectInteraction' in source,
    "main tabs use short fade and horizontal slide transitions": "label = \"mainTabTransition\"" in source and "slideInHorizontally" in source and "slideOutHorizontally" in source and "tween(220" in source and "tween(180" in source,
    "home header action buttons use consistent spring press feedback": all(x in source for x in ('homeTransferButtonScale', 'homeHotspotShareButtonScale', 'homeMenuButtonScale')),
    "server title and import icons use redesigned top bar": (ROOT / "overlay" / "MainTopBar.kt").is_file() and 'title = "کانفیگ‌ها"' in (ROOT / "overlay" / "MainTopBar.kt").read_text(encoding="utf-8"),
    "search is next to title and protocol actions use the pinned enum contract": 'ToolbarActionButton(V2PlasToolbarGlyph.Search' in (ROOT / "overlay" / "MainTopBar.kt").read_text(encoding="utf-8") and 'com.v2ray.ang.enums.EConfigType' in (ROOT / "overlay" / "MainTopBar.kt").read_text(encoding="utf-8") and 'MainAction.ImportManually(type.value)' in (ROOT / "overlay" / "MainTopBar.kt").read_text(encoding="utf-8"),
    "server and home use the same bundled circular country flag component": 'V2PlasFlag(countryCodeFromText("${row.remarks} ${row.profile.server}")' in patch and 'V2PlasFlag(countryCodeFromText(country)' in source and 'modifier.clip(CircleShape)' in flag_icon and 'painterResource(id = flagResource)' in flag_icon and 'scaleX = 1.30f' not in patch,
    "QR and clipboard imports are direct working actions outside plus menu": 'onAction(MainAction.ImportQRcode)' in (ROOT / "overlay" / "MainTopBar.kt").read_text(encoding="utf-8") and 'onAction(MainAction.ImportClipboard)' in (ROOT / "overlay" / "MainTopBar.kt").read_text(encoding="utf-8"),
    "subscription card retains its upstream refresh and link actions": (ROOT / "overlay" / "MainSubscriptionInfo.kt").is_file() and 'onClick = onRefresh' in (ROOT / "overlay" / "MainSubscriptionInfo.kt").read_text(encoding="utf-8"),
    "only the selected profile endpoint IP can be revealed and it is fully blurred by default": 'originalIpVisible = originalIpVisible' in source and 'profile?.server?.takeIf { isIpLiteral(it) }' in source and 'onRevealOriginalIp = { originalIpVisible = true }' in source and '.blur((12f * (1f - reveal)).dp)' in source and 'alpha = 0.025f + 0.975f * reveal' in source,
    "output IP card remains a separate exit lookup display and labels IPv4/IPv6": 'IP خروجی · IPv6' in source and 'IP خروجی · IPv4' in source and 'fetchExitLocation()' in source and "exitIp?.contains(':')" in source,
    "main ping test is single-flight and waits for real connection-test event": 'pingTesting = true' in source and 'pingTesting = false' in source and 'MainStatus.ConnectionTest' in source,
    "ping labels and value share the five requested thresholds": all(token in source for token in ['delayMs < 80L', 'delayMs < 200L', 'delayMs < 300L', 'delayMs < 500L']) and source.count('style = pingGlowStyle') >= 2,
    "connection spinner is one-line without trailing ellipsis": 'isConnecting -> "درحال اتصال"' in source and 'softWrap = false' in source,
    "power glyph morphs only from actual running state": 'connected = isRunning' in source and 'targetValue = if (connected) 1f else 0f' in source,
    "download and upload arrows stay static while disconnected or idle": 'val transferActive = isConnected && bytesPerSecond > 0L' in source and 'if (active) {' in source and 'MovingTransferArrow(up = up, color = color)' in source and 'StaticTransferArrow(up = up, color = color)' in source and 'rememberInfiniteTransition(label = if (up) "uploadArrowActive" else "downloadArrowActive")' in source,
    "stars do not change their coordinates during animation": 'center = Offset(x * size.width, y * size.height)' in source and 'val drift =' not in source and 'val starY =' not in source,
    "bottom navigation uses spring touch feedback": 'collectIsPressedAsState' in source and 'navItemScale' in source and 'Spring.DampingRatioMediumBouncy' in source,
    "group tabs use glass wrapper": 'glass subscription group selector' in patch and 'Brush.linearGradient(listOf(Color(0xDD253D70)' in patch and 'import androidx.compose.foundation.layout.fillMaxWidth' in patch,
    "home server strip grows, has real spring feedback, and keeps IP in its own lower line": 'Modifier.fillMaxWidth().graphicsLayer { scaleX = cardScale; scaleY = cardScale }' in source and 'interactionSource = interactionSource' in source and 'Modifier.fillMaxWidth().padding(vertical = 3.dp)' in source and 'originalIp' in source,
    "all server card actions are in a single vertical rail with unchanged callbacks": 'ServerFavoriteButton(' in patch and 'actions.share(row.guid, row.profile)' in patch and 'actions.edit(row.guid, row.profile)' in patch and 'actions.remove(row.guid, row.remarks)' in patch and 'Arrangement.spacedBy(3.dp)' in patch,
    "favorite and server action icons have glass frames and spring feedback": 'serverFavoriteSpring' in patch and 'serverActionSpring' in patch and '.background(Brush.verticalGradient' in patch and '.border(1.dp' in patch,
    "share, edit and delete use new vector-drawn accessible glyphs": 'ServerActionGlyph.Share' in patch and 'ServerActionGlyph.Edit' in patch and 'ServerActionGlyph.Delete' in patch and 'drawCircle(c' in patch and 'drawPath(path, c)' in patch and 'contentDescription = description' in patch and 'painterResource(icon)' not in patch,
    "server card ping is inside a latency-colored frame with requested thresholds": 'server ping badge color-matched frame' in patch and 'row.testDelayMillis < 80L' in patch and 'row.testDelayMillis < 200L' in patch and 'row.testDelayMillis < 300L' in patch and 'row.testDelayMillis < 500L' in patch,
    "all country aliases remain available with a neutral unknown fallback": all(f' to "{code}"' in flag_icon for code in ["SE","DE","NL","FR","US","GB","TR","IR","AU","NZ","SA","HK","TW","TH","VN","MY","MX","ZA","AR","RS","GE","CY","EE","LV","LT","HR","SK","SI","BY","CZ"]) and 'else ->' not in flag_icon,
    "full ISO flag generator includes 249 countries plus Kosovo": '249 ISO countries + XK' in (ROOT / "scripts" / "generate_country_flags.py").read_text(encoding="utf-8") and len(re.findall(r'"[a-z]{2}"', (ROOT / "scripts" / "generate_country_flags.py").read_text(encoding="utf-8"))) == 250,
    "flag generation is part of the GitHub build before Gradle": 'Generate all circular country flag resources' in workflow and 'python3 plas/scripts/generate_country_flags.py' in workflow and workflow.index('Generate all circular country flag resources') < workflow.index('Build release APK'),
    "flag resources are bundled offline and no emoji flags are used": 'getIdentifier(' in flag_icon and 'Character.toChars' not in flag_icon and 'drawable-nodpi' in workflow,
    "power button touch response is spring animated": 'label = "powerButtonScale"' in source and 'Spring.DampingRatioLowBouncy' in source and 'pressed -> 0.90f' in source,
    "TV focus indication uses the modern node API and genuine focus interactions": "IndicationNodeFactory" in (ROOT / "overlay" / "V2PlasTvFocus.kt").read_text(encoding="utf-8") and "Modifier.Node" in (ROOT / "overlay" / "V2PlasTvFocus.kt").read_text(encoding="utf-8") and "FocusInteraction.Focus" in (ROOT / "overlay" / "V2PlasTvFocus.kt").read_text(encoding="utf-8") and "FocusInteraction.Unfocus" in (ROOT / "overlay" / "V2PlasTvFocus.kt").read_text(encoding="utf-8") and "rememberUpdatedInstance" not in (ROOT / "overlay" / "V2PlasTvFocus.kt").read_text(encoding="utf-8"),
    "TV selection halo is translucent and drawn inside existing bounds": "Color.White.copy(alpha = 0.045f * alpha)" in (ROOT / "overlay" / "V2PlasTvFocus.kt").read_text(encoding="utf-8") and "drawRoundRect" in (ROOT / "overlay" / "V2PlasTvFocus.kt").read_text(encoding="utf-8") and "Modifier.size" not in (ROOT / "overlay" / "V2PlasTvFocus.kt").read_text(encoding="utf-8"),
    "TV detection uses leanback/television features, not screen dimensions": "FEATURE_LEANBACK" in (ROOT / "overlay" / "V2PlasTvFocus.kt").read_text(encoding="utf-8") and "FEATURE_TELEVISION" in (ROOT / "overlay" / "V2PlasTvFocus.kt").read_text(encoding="utf-8") and "screenWidthDp" not in (ROOT / "overlay" / "V2PlasTvFocus.kt").read_text(encoding="utf-8"),
    "focus indication is supplied only on TV and normal Android keeps its original indication": "if (isTelevision) V2PlasTvFocusIndication else LocalIndication.current" in workflow and "if (isTelevision) V2PlasTvFocusIndication else null" in workflow,
    "TV focus halo uses project-compatible custom indication without unsupported Material3 ripple configuration APIs": "LocalIndication provides activeIndication" in workflow and "LocalV2PlasTvFocusIndication provides tvFocusIndication" in workflow and "RippleConfiguration" not in workflow and "LocalRippleThemeConfiguration" not in workflow,
    "custom ripple-free glass controls opt into TV focus feedback": "indication = LocalV2PlasTvFocusIndication.current" in source and "indication = LocalV2PlasTvFocusIndication.current" in (ROOT / "overlay" / "MainTopBar.kt").read_text(encoding="utf-8") and "LocalV2PlasTvFocusIndication.current" in patch,
    "Android TV is added as an optional Leanback launch target": "android.software.leanback" in (ROOT / "overlay" / "tv_support.py").read_text(encoding="utf-8") and "android.intent.category.LEANBACK_LAUNCHER" in (ROOT / "overlay" / "tv_support.py").read_text(encoding="utf-8"),
    "touchscreen remains optional so Android TV devices can install the app": '"android.hardware.touchscreen"' in (ROOT / "overlay" / "tv_support.py").read_text(encoding="utf-8") and '"required", "false"' in (ROOT / "overlay" / "tv_support.py").read_text(encoding="utf-8"),
    "TV launcher and old-launcher resources are branded V2 Plas": "@mipmap/ic_launcher" in (ROOT / "overlay" / "tv_support.py").read_text(encoding="utf-8") and "ic_launcher_round.xml" in (ROOT / "overlay" / "tv_support.py").read_text(encoding="utf-8") and "v2plas_tv_banner.xml" in (ROOT / "overlay" / "tv_support.py").read_text(encoding="utf-8"),
    "TV support runs after the V2 Plas app icon is generated": "python3 plas/overlay/tv_support.py" in workflow and workflow.index("python3 plas/overlay/tv_support.py") > workflow.index("ic_v2plas_foreground.xml"),
    "phone and TV share one transfer activity with feature-based TV detection": "FEATURE_LEANBACK" in transfer_activity and "FEATURE_TELEVISION" in transfer_activity and "TransferActivity" in patch,
    "TV displays a temporary QR while phone launches the existing QR scanner": "QRCodeDecoder.createQRCode(newReceiver.qrText" in transfer_activity and "QRCodeScannerHelper(this)" in transfer_activity,
    "QR session is short-lived and one-time with a 256-bit random token": "QR_TTL_MS = 120_000L" in transfer_protocol and "ByteArray(32)" in transfer_protocol and "UUID.randomUUID()" in transfer_protocol,
    "transfer payload uses authenticated AES-GCM encryption with session AAD": "AES/GCM/NoPadding" in transfer_protocol and "cipher.updateAAD(session.sessionId" in transfer_protocol,
    "transfer frame and profile sizes are bounded": "MAX_FRAME_BYTES = 2 * 1024 * 1024" in transfer_protocol and "MAX_PROFILE_JSON = 128 * 1024" in transfer_protocol,
    "received profiles are validated before storage and rolled back on failure": "importAtomically(incoming, deviceName)" in transfer_protocol and "MmkvManager.removeServer(guid)" in transfer_protocol,
    "duplicate detection uses the profile connection identity": "profile.duplicateIdentity()" in transfer_protocol,
    "transfer history stores only device/count/status metadata": "HISTORY_PREFS" in transfer_protocol and "profile_json" not in transfer_protocol[transfer_protocol.find("fun recordHistory"):transfer_protocol.find("fun readHistory")],
    "home header exposes the device-aware transfer action": "onTransfer = { context.startActivity(Intent(context, TransferActivity::class.java)) }" in source and "onTransfer: () -> Unit" in source,
    "single-profile share panel includes Send to TV": "ServerMenuAction.SendToTv" in main_import_menu and "EXTRA_SINGLE_GUID, guid" in main_import_menu,
    "transfer activity is registered without exporting it": "android:name=\".ui.transfer.TransferActivity\"" in patch and "android:exported=\"false\"" in patch,

    "free-list refresh uses original direct network mode": "FreeConfigRepository.refreshIfDue(manual = refreshKey > 0)" in source and "manifestUrl.openConnection()" in repo and "openConnection(feedProxy)" not in repo and "Proxy.Type.SOCKS" not in repo,
    "feed refresh does not require active tunnel proxy": "active_tunnel_proxy_unavailable" not in repo and "active_tunnel_proxy_auth_unsupported" not in repo,
    "manual feed refresh uses original anti-spam interval": "MANUAL_MIN_INTERVAL_MS = 30L * 1000L" in repo,
    "free config ping uses the existing native outbound-delay worker": "RealPingWorkerService" in source and "onlyTcp = false" in source and "RealPingEvent.Result" in source,
    "free config ping uses a separate temporary hidden group": "V2PLAS_FREE_PING_SUBSCRIPTION_ID" in repo and "preparePingBatch" in repo and "clearPingBatch" in repo,
    "free config ping displays only numeric delay or dash": '"$it ms"' in source and '?: "—"' in source and '"سالم"' not in source and '"کند"' not in source,
    "free config ping sorts successful measurements first": "finalResults[it.id]?.takeIf { value -> value > 0L } ?: Long.MAX_VALUE" in source,
    "temporary ping group is hidden from personal server navigation": "v2plas_free_ping_temporary_group" in patch,

}

smart = SMART_FEATURES.read_text(encoding="utf-8")
top_bar = TOP_BAR.read_text(encoding="utf-8")
hotspot_proxy_path = ROOT / "overlay" / "HotspotProxyShare.kt"
hotspot_proxy = hotspot_proxy_path.read_text(encoding="utf-8") if hotspot_proxy_path.is_file() else ""
checks.update({
    "Smart Connect preferences use MMKV process-safe settings storage": "MmkvManager.decodeSettingsBool" in smart_store and "MmkvManager.encodeSettings" in smart_store and "v2plas_smart_connect_v1." in smart_store,
    "legacy Smart Connect SharedPreferences are migrated once": "getSharedPreferences(LEGACY_FILE" in smart_store and "MIGRATION_VERSION" in smart_store and "legacy.all.forEach" in smart_store,
    "Smart Connect engine and UI no longer use process-local SharedPreferences": "getSharedPreferences(" not in smart_engine and "getSharedPreferences(" not in smart_connect,
    "master and DNS toggle changes notify the daemon": "notifyDnsSettingsChanged" in smart_connect and "V2PLAS_SMART_CONNECT_DNS_SETTINGS_CHANGED" in smart_store and "registerSmartConnectSettingsReceiver" in patch,
    "daemon unregisters Smart Connect settings receiver when core stops": "unregisterSmartConnectSettingsReceiver(service)" in patch and "service.unregisterReceiver(receiver)" in patch,
    "DNS scheduler records missing upstream before needs-optimization early return": patch.index("val fingerprint = V2PlasSmartConnectEngine.currentPhysicalNetworkFingerprint(service)") < patch.index("if (!V2PlasSmartConnectEngine.needsDnsOptimization(service, remote, domestic)) return@launch"),
    "DNS scheduler reports empty resolver configuration instead of silently appearing never-run": "هیچ Remote یا Domestic DNS پیکربندی‌شده‌ای" in patch,
    "Smart Connect status panel refreshes daemon telemetry while open": "LaunchedEffect(context, master, dns, ipv6, fragment, httpProxy)" in smart_connect and "delay(1_500L)" in smart_connect,
    "Smart Connect user IPv6 preference remains runtime-only while diagnostics use process-safe storage": "effectiveIpv6Enabled" in smart_engine and "V2PlasSmartConnectStore.preferences" in smart_engine and "encodeSettings(AppConfig.PREF_IPV6_ENABLED" not in smart_engine,
    "DNS benchmark bypasses Android cache on API 29+": "DnsResolver.FLAG_NO_CACHE_LOOKUP" in smart_dns_probe and "DnsResolver.FLAG_NO_CACHE_STORE" in smart_dns_probe and "DnsResolver.getInstance().query" in smart_dns_probe,
    "DNS benchmark selects a validated physical network and excludes VPN": "NET_CAPABILITY_VALIDATED" in smart_dns_probe and "TRANSPORT_VPN" in smart_dns_probe and "network.getAllByName(host)" in smart_dns_probe,
    "DNS benchmark labels cache-sensitive fallback on older Android": "ممکن است cache روی نتیجه اثر بگذارد" in smart_dns_probe and "Build.VERSION_CODES.Q" in smart_dns_probe,
    "DNS screen references the correctly packaged physical-network resolver probe": "Remote/Domestic DNS" in smart_connect and "com.v2ray.ang.core.V2PlasSmartConnectDnsProbe.run(context)" in smart_connect,
    "Fragment chain guard is opt-in and requires user's Fragment setting": "shouldGuardFragmentInProxyChain" in smart_engine and "fragment_audit_enabled" in smart_engine and "PREF_FRAGMENT_ENABLED" in smart_engine,
    "Fragment chain patch preserves custom Final Mask and removes only auto-generated masks": "sourceProfile.finalMask.isNullOrBlank()" in patch and "removeAutomaticFragmentFromChainedOutbound" in patch and 'type == "fragment"' in patch and 'type == "noise"' in patch,
    "Fragment chain guard writes execution telemetry": "recordFragmentChainGuard" in smart_engine and "last_fragment_guard_at" in smart_engine and "lastFragmentGuardResult(context)" in smart_connect,
    "HTTP proxy is attached only with a valid configured port": "effectiveHttpProxyEnabled" in smart_engine and "port in 1..65535" in smart_engine and "recordExecution = true" in patch,
    "HTTP proxy telemetry explains advisory behavior": "last_http_proxy_decision_at" in smart_engine and "setHttpProxy فقط توصیه‌ای است" in smart_connect,
    "temporary Smart Connect changes do not persist and rebuild from user settings": "پیکربندی موقت اتصال جاری" in smart_connect and "MMKV بازنویسی نمی‌شوند" in smart_connect,
    "app traffic management does not claim unsupported bandwidth QoS": "اولویت واقعی پهنای‌باند" in smart_connect and "ترافیک برنامه‌ها را محدود یا دست‌کاری نمی‌کند" in smart_connect,
    "Smart Connect IPv6 guard fails open when Android cannot verify upstream support": "null -> true" in smart_engine and "catch (_: SecurityException)" in smart_engine and "catch (_: RuntimeException)" in smart_engine,
    "Smart Connect excludes the VPN interface when detecting upstream IPv6": "TRANSPORT_VPN" in smart_engine and "NET_CAPABILITY_VALIDATED" in smart_engine,
    "Smart Connect records decisions only when invoked by real VPN/config paths": "recordExecution: Boolean = false" in smart_engine and "recordDecision(context, stage" in smart_engine and "recordExecution = true" in patch,
    "Smart Connect IPv6 preference telemetry distinguishes preference from IPv6 availability": "IPv6 preference is enabled, but IPv6 itself is disabled" in smart_engine and "return effectiveIpv6Enabled(\n            context, true" in smart_engine,
    "Smart Connect runtime decision telemetry is best-effort and cannot block VPN startup": "catch (_: RuntimeException)" in smart_engine and "last_runtime_decision_at" in smart_engine and "lastRuntimeDecision(context)" in smart_connect,
    "Smart Connect UI distinguishes runtime execution from preview": "پیش‌نمایش این صفحه گزارش اجرایی را تغییر نمی‌دهد" in smart_connect,
    "Smart Connect measures physical-network DNS off the UI thread and describes cache bypass": "V2PlasSmartConnectDnsProbe.run(context)" in smart_connect and "Dispatchers.IO" in smart_connect and "cache bypass" in smart_connect,
    "Xray DNS optimizer probes configured endpoints using both DoH and UDP": "queryDnsOverHttps" in smart_dns_probe and "queryDnsOverUdp" in smart_dns_probe and "application/dns-message" in smart_dns_probe and "DatagramSocket" in smart_dns_probe,
    "Remote DNS is measured over the local Xray SOCKS path, not the physical resolver path": "rankRemoteServersViaLocalSocks" in smart_dns_probe and "URL(endpoint).openConnection(loopbackProxy)" in smart_dns_probe and "SettingsManager.getSocksPort()" in smart_dns_probe,
    "Remote DNS keeps original order when the proxy route is unavailable or uses credentials": "SOCKS/Xray" in smart_dns_probe and "SettingsManager.getSocksUsername()" in smart_dns_probe and "ترتیب فعلی حفظ شد" in smart_dns_probe,
    "DNS direct probes use the exact NetworkMonitor upstream rather than Wi-Fi priority guesses": "currentPhysicalNetwork(context)" in smart_dns_probe and "شبکهٔ بالادستی دقیق مشخص نیست" in smart_dns_probe and "candidates.singleOrNull()" in smart_dns_probe and "smartConnectUnderlyingNetwork = networks?.firstOrNull()" in patch,
    "DNS optimizer never falls back to another single link when a tracked upstream is invalid": "trackedUpstream != null -> candidates.firstOrNull { it.network == trackedUpstream }" in smart_dns_probe,
    "Smart Connect does not fall back to another physical network when a tracked upstream exists": "currentSmartConnectUnderlyingNetwork()" in smart_engine and "activeIsVpn" in smart_engine and "trackedUpstream != null -> selectedByTracked" in smart_engine,
    "IPv6 validation checks only the exact selected upstream network": "val upstream = currentPhysicalNetwork(context)" in smart_engine and "manager.getLinkProperties(upstream)" in smart_engine and "manager.allNetworks" not in smart_engine[smart_engine.index("private fun hasValidatedUnderlyingIpv6"):],
    "automatic DNS optimization is scheduled after core start, first upstream callback and handover reload": "scheduleSmartConnectDnsOptimization(service)" in patch and "V2PlasSmartConnectDnsProbe.optimize(service, remote, domestic)" in patch and "smartConnectDnsJob?.cancel()" in patch and "Core start schedules opt-in DNS optimization" in patch,
    "automatic DNS optimization is opt-in and uses network-scoped six-hour cache": "isDnsOptimizationEnabled(service)" in patch and "needsDnsOptimization(service, remote, domestic)" in patch and "DNS_OPTIMIZATION_TTL_MS" in smart_engine,
    "failed DNS attempts are recorded without overwriting user resolver preferences": "recordDnsOptimizationAttempt" in smart_engine and "dns_last_attempt_summary" in smart_engine and "SettingsManager.getRemoteDnsServers()" in patch,
    "Xray DNS optimizer keeps all configured servers and ranks only successful probes": "servers.filterNot { it in ranked }" in smart_dns_probe and "times.size < 2" in smart_dns_probe,
    "Xray DNS overrides are tied to the exact user list, physical network and TTL": "effectiveDnsServers" in smart_engine and "currentPhysicalNetworkFingerprint" in smart_engine and "DNS_OPTIMIZATION_TTL_MS" in smart_engine and "isPermutation" in smart_engine,
    "actual Xray DNS generation consumes runtime-only optimized resolver order": "effectiveDnsServers(" in patch and '"remote"' in patch and '"domestic"' in patch,
    "DNS optimization UI runs configured resolver tests off the main thread": "V2PlasSmartConnectDnsProbe.optimize(context, remote, domestic)" in smart_connect and "withContext(Dispatchers.IO)" in smart_connect,
    "Fragment adaptation is runtime-only and preserves custom Final Mask": "adaptAutomaticFragment" in smart_engine and "sourceHasCustomFinalMask" in smart_engine and "Stored settings were not changed" in smart_engine,
    "Fragment adaptation is constrained to generated TLS/REALITY masks and validated networks": "stream.security != AppConfig.TLS" in smart_engine and "findValidatedPhysicalNetwork" in smart_engine,
    "Fragment scalar maxSplit values are clamped for constrained links": "range.first > newMax" in smart_engine and "range.second > newMax" in smart_engine,
    "Fragment length scalar values are bounded by link MTU": "range.first >= lengthCap" in smart_engine and "links.mtu" in smart_engine,
    "normal and final proxy-chain outbounds receive the adaptive Fragment policy": "adaptAutomaticFragment(" in patch and "finalChainEntry" in patch and "!profile.finalMask.isNullOrBlank()" in patch and "!sourceProfile.finalMask.isNullOrBlank()" in patch and "!finalChainEntry.second.finalMask.isNullOrBlank()" in patch,
    "Smart Connect audits existing Fragment parameters without changing them": all(x in smart_connect for x in ("fragmentPackets", "fragmentLength", "fragmentInterval", "fragmentMaxSplit")),
    "settings cards use event-driven content-size animation": "animateContentSize()" in patch and "animateContentSize" in patch,
    "main glass cards animate only when their content size changes": "animateContentSize(animationSpec = spring" in (ROOT / "overlay" / "V2PlasApp.kt").read_text(encoding="utf-8"),
    "free-connect countdown uses a short directional transition": 'label = "freeConnectCountdown"' in (ROOT / "overlay" / "V2PlasApp.kt").read_text(encoding="utf-8"),
    "hotspot proxy dialog animates expanded status content": "Column(\n                modifier = Modifier.animateContentSize()" in hotspot_proxy and "Modifier.fillMaxWidth().animateContentSize()" in hotspot_proxy,
    "Fragment audit checks the actually selected profile and warns on composite/final-mask configs": all(x in smart_connect for x in ("SmartSelectedProfileAudit.read()", "POLICYGROUP", "PROXYCHAIN", "dialerProxy", "Final Mask")),
    "Smart Connect audits domestic DNS separately from remote and VPN DNS": "AppConfig.PREF_DOMESTIC_DNS" in smart_connect and "Domestic / Direct DNS" in smart_connect,
    "Smart Connect documents upstream handover recovery and Android 8 limitation": "Build.VERSION_CODES.P" in smart_connect and "مستقل از Smart Connect" in smart_connect and "Android 8/8.1" in smart_connect,
    "hotspot-share button is on the home screen beside the TV transfer button": "onHotspotShare = onHotspotShare" in source and "homeHotspotShareButtonScale" in source and "onClick = onHotspotShare" in source and source.index("onTransfer: () -> Unit") < source.index("onHotspotShare: () -> Unit"),
    "hotspot dialog is hosted by the V2 Plas home root and reads actual VPN state": "var showHotspotProxyShare by rememberSaveable" in source and "isVpnConnected = uiState.isRunning" in source and "HotspotProxyShareDialog(" in source,
    "hotspot share action is no longer shown on the servers folder toolbar": "V2PlasToolbarGlyph.HotspotShare" not in top_bar and "onHotspotShare" not in top_bar and "onHotspotShare" not in patch,
    "hotspot bridge is delivered as a daemon-process service": "HotspotProxyShareService" in patch and 'android:process=":daemon"' in patch,
    "proxy bridge forwards to existing loopback SOCKS rather than a second tunnel": 'InetSocketAddress("127.0.0.1", socksPort)' in hotspot_proxy and "connectThroughLocalSocks" in hotspot_proxy,
    "proxy bridge does not write core proxy-sharing preferences or restart the VPN": "MmkvManager.encodeSettings(AppConfig.PREF_PROXY_SHARING" not in hotspot_proxy and "startService(Intent(context, CoreVpnService" not in hotspot_proxy and "CoreConfigManager.configure" not in hotspot_proxy,
    "proxy binds only to detected hotspot IP, not all interfaces": "socket.bind(InetSocketAddress(hotspot.address, 0), 24)" in hotspot_proxy and 'InetSocketAddress("0.0.0.0"' not in hotspot_proxy,
    "proxy rejects clients outside the detected hotspot subnet": "sameSubnet(client.inetAddress, hotspot)" in hotspot_proxy and "fun sameSubnet" in hotspot_proxy,
    "proxy handles HTTP CONNECT and sends destination names to SOCKS without local DNS lookup": 'if (method == "CONNECT")' in hotspot_proxy and "output.writeByte(3)" in hotspot_proxy and "ATYP" not in hotspot_proxy,
    "SOCKS readiness probe validates the local protocol handshake": "DataInputStream(probe.getInputStream())" in hotspot_proxy and "SOCKS" in hotspot_proxy and "credentialsAvailable" in hotspot_proxy,
    "temporary SOCKS and hotspot discovery misses are debounced": "consecutiveSocksFailures" in hotspot_proxy and "consecutiveHotspotMisses" in hotspot_proxy and "consecutiveSocksFailures >= 4" in hotspot_proxy and "consecutiveHotspotMisses >= 3" in hotspot_proxy,
    "proxy worker pool scales immediately for concurrent long-lived CONNECT requests": "SynchronousQueue()" in hotspot_proxy and "4, 32, 30L" in hotspot_proxy and "allowCoreThreadTimeOut(true)" in hotspot_proxy,
    "uncaught client request exceptions are isolated from the daemon process": "Client proxy request ended" in hotspot_proxy and "catch (error: Exception)" in hotspot_proxy,
    "service force-broadcasts current state when the dialog reopens": "ownedOverride = hotspotOwned, force = true" in hotspot_proxy and "key == lastBroadcastKey && !force" in hotspot_proxy,
    "proxy shutdown closes both client and upstream SOCKS sockets": "upstreamSockets.toList().forEach" in hotspot_proxy and "upstreamSockets.remove(upstream)" in hotspot_proxy,
    "Android 17 local-network permission is requested only for target SDK 37+": "context.applicationInfo.targetSdkVersion >= 37" in hotspot_proxy and "ACCESS_LOCAL_NETWORK" in hotspot_proxy,
    "manual hotspot shutdown prompt is skipped if the hotspot is already off": "uiState.owned && HotspotProxyNetwork.discoverHotspotAddress() != null" in hotspot_proxy,
    "hotspot settings fallback is available across OEMs": 'Intent("android.settings.TETHER_SETTINGS")' in hotspot_proxy and "Settings.ACTION_WIRELESS_SETTINGS" in hotspot_proxy,
    "hotspot discovery avoids assuming wlan0 is always the access point": "wlan0 is often the ordinary Wi-Fi client interface" in hotspot_proxy and "wlan[0-9]*" not in hotspot_proxy,
    "hotspot switch shows a pending state and cancels pending start on off": "checked = uiState.enabled || pendingStart || continueEnableAfterPermission != null" in hotspot_proxy and "pendingStart = false" in hotspot_proxy,
    "proxy bridge supports long-lived HTTPS and HTTP response streams": "remote.soTimeout = 0" in hotspot_proxy and "finished.await()" in hotspot_proxy,
    "HTTP proxy handles Expect: 100-continue without request-body deadlock": "clientExpectContinue" in hotspot_proxy and "HTTP/1.1 100 Continue" in hotspot_proxy,
    "SOCKS settings use the pinned upstream SettingsManager APIs": "SettingsManager.getSocksPort()" in hotspot_proxy and "SettingsManager.getSocksUsername()" in hotspot_proxy and "SettingsManager.getSocksPassword()" in hotspot_proxy,
    "hotspot feature uses runtime local-network permission on Android 17+": 'Build.VERSION.SDK_INT >= 37' in hotspot_proxy and 'android.permission.ACCESS_LOCAL_NETWORK' in hotspot_proxy,
    "turning feature off stops only its proxy bridge": "ACTION_STOP" in hotspot_proxy and "closeListener()" in hotspot_proxy and "shouldAskToTurnOffHotspot" in hotspot_proxy,
    "Smart Select tests only the selected folder and requires positive ping results": "val groupId = initial.selectedGroupId" in smart and "testAllRealPingForGroup(groupId)" in smart and "it.testDelayMillis > 0L" in smart,
    "Smart Select keeps trying later valid candidates after an earlier connection failure": "while (firstConnected == null)" in smart and "SwitchOutcome.CANDIDATE_REJECTED" in smart,
    "Smart Select serializes switches and shields stop/select/start from cancellation": "private val switchMutex = Mutex()" in smart and "withContext(NonCancellable)" in smart and "switchMutex.withLock" in smart,
    "manual stop is checked before same-profile switch fast path": smart.index("if (userStopRequested.get())") < smart.index("if (previousGuid == candidateGuid && before.isRunning)"),
    "manual stop cancels the Smart Select-owned ping batch": "V2PlasSmartSelect.requestUserStop()" in source and "mainViewModel.cancelAllPing()" in source[source.index("V2PlasSmartSelect.requestUserStop()"):source.index("V2PlasSmartSelect.requestUserStop()") + 350],
    "Smart Select restores the previous group/profile and verifies rollback before retrying": "restoreSelectedGroupAndGuid" in smart and "SwitchOutcome.RECOVERY_FAILED" in smart and "it.selectedGuid == previousGuid" in smart,
    "Smart Select switches only to strictly lower positive ping results": "it.testDelayMillis > 0L && it.testDelayMillis < bestDelay" in smart,
    "Speed test uses a 10-second per-direction window and caps each direction at 30 MB": "private const val DIRECTION_WINDOW_MS = 10_000L" in smart and "private const val MAX_TRANSFER_BYTES = 30L * 1024L * 1024L" in smart and "while (bytes < MAX_TRANSFER_BYTES" in smart and "setChunkedStreamingMode(64 * 1024)" in smart,
    "download timeout starts only after HTTP response and input stream are ready": smart.index("val responseCode = connection.responseCode", smart.index("private fun measureDownload")) < smart.index("connection.inputStream.use { input ->", smart.index("private fun measureDownload")) < smart.index("abort = scheduler.schedule", smart.index("private fun measureDownload")),
    "upload timeout starts only after request output stream is ready": smart.index("connection.outputStream.use { output ->", smart.index("private fun measureUpload")) < smart.index("abort = scheduler.schedule", smart.index("private fun measureUpload")),
    "download and upload distinguish deadline aborts from genuine socket errors": smart.count("if (timedOut.get() && bytes > 0L) break else throw error") >= 2 and "val timedOut = AtomicBoolean(false)" in smart,
    "upload throughput excludes server acknowledgement wait": "sendElapsedMs = (SystemClock.elapsedRealtime() - start)" in smart and "return bytes * 8.0 / sendElapsedMs.toDouble()" in smart,
    "upload rate waits for HTTP acknowledgement with a bounded hard timeout": "val responseCode = connection.responseCode" in smart[smart.index("private fun measureUpload"):smart.index("private data class StrongestServer")] and "if (responseCode !in 200..299)" in smart[smart.index("private fun measureUpload"):smart.index("private data class StrongestServer")] and "private const val UPLOAD_HARD_TIMEOUT_MS = 15_000L" in smart and "readTimeout = 5_000" in smart,
    "Speed test stores throughput only for the actually connected profile GUID": "V2PlasSpeedTestStore.put(" in source and "testedGuid" in source and "V2PlasSpeedTestStore.results" in patch,
    "Speed Test toolbar button is a dedicated gauge with visible needle animation": ".size(36.dp)" in top_bar and "needle.animateTo(1f" in top_bar and "tween(1_350" in top_bar,
    "Speed Test button is moved to the right of the unchanged glass action frame in RTL": top_bar.index("SpeedTestToolbarButton(onClick = onSpeedTest)") < top_bar.index("Row(", top_bar.index("actions = {")) and top_bar.index("SpeedTestToolbarButton(onClick = onSpeedTest)") < top_bar.index("ToolbarActionButton(V2PlasToolbarGlyph.Qr"),
    "Speed Test button keeps its existing size and glass action frame keeps its styling": ".size(36.dp)" in top_bar and "RoundedCornerShape(19.dp)" in top_bar and "Color(0xDD263F70)" in top_bar and "ToolbarActionButton(V2PlasToolbarGlyph.Qr" in top_bar,
    "Combined speed test remains manually invoked and measures only the connected profile": source.count("V2PlasSpeedTester.measure {") == 1 and "onSpeedTest = onSpeedTestClick" in source and "testAllRealPing" not in source[source.index("val onSpeedTestClick"):source.index("val freeLimitCallback")],
    "Strongest Configs includes Default and excludes only technical free groups": 'group.id != "v2plas_free_remote_group"' in smart and 'group.id != "v2plas_free_ping_temporary_group"' in smart and "groups.map { it.id }" in smart,
    "Strongest Configs waits for an existing ping and tests folders sequentially": "existingTestFinished" in smart and "testAllRealPingForGroup(groupId)" in smart and "reloadAllGroups(groups.map { it.id }).join()" in smart,
    "Strongest Configs sorts valid pings ascending and selects from the original folder": ".sortedWith(compareBy<StrongestServer> { it.server.testDelayMillis }" in smart and "onSelectServer(item.groupId, item.server.guid)" in smart,
    "TV power D-pad special handling is scoped to the power control only": "if (!isTelevision || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false" in source and "Key.DirectionLeft" in source and "Key.DirectionRight" in source and "Key.DirectionUp" not in source and "Key.DirectionDown" not in source,
    "Server speed badges use static arrow vectors with green download and turquoise upload": "drawPath(arrow, c" in patch and "Color(0xFF35E88F)" in patch and "Color(0xFF39D9E8)" in patch,
    "Duplicate left-side actions are removed while right-rail callbacks remain": "remove duplicate left-side edit/share/delete controls" in patch and "actions.share(row.guid, row.profile)" in patch and "actions.edit(row.guid, row.profile)" in patch and "actions.remove(row.guid, row.remarks)" in patch,
    "Aether v2.5.0 is built as an in-process shared library with a JNI bridge": "ref: 88393a60b4976f334446ce59f125fa7426fa4ec7" in workflow and 'cargo ndk -t "$ABI" --platform 29 build --release --lib' in workflow and "libaether.so" in workflow and "libv2plas_aether_jni.so" in workflow,
    "Aether C ABI lifecycle is called through JNI rather than an executable process": "aether_core_start" in aether_jni and "aether_job_poll" in aether_jni and "aether_job_cancel" in aether_jni and "aether_job_free" in aether_jni and 'System.loadLibrary("v2plas_aether_jni")' in aether_native and "ProcessBuilder" not in aether,
    "Aether core settings and native transport paths are passed through the C ABI": "V2PlasAetherCore.arguments(" in aether and "gson.toJson(args)" in aether and '"--bind"' in aether_core and '"--config"' in aether_core and '"--native-lib-dir"' in aether_core and '"--psiphon"' in aether_core and '"--tor"' in aether_core,
    "Aether Fragment is explicit and limited to HTTP/2 tunnel variants": 'selectedProtocol in listOf(MASQUE_H2, GOOL_H2, MIM_H2) && fragment' in aether_core and '"--fragment"' in aether_core and '"--fragment-size"' in aether_core and '"--fragment-delay"' in aether_core,
    "Aether Fragment preference is persisted and editable from its V2 Plas settings page": 'store.decodeBool("fragment", true)' in aether and 'V2PlasAether.fragment = it' in aether_activity and 'protocol in listOf(V2PlasAetherCore.MASQUE_H2, V2PlasAetherCore.GOOL_H2, V2PlasAetherCore.MIM_H2)' in aether_activity,
    "Aether exposes all core tunnel families and HTTP/2 variants supported by v2.5.0": all(x in aether_core for x in ["MASQUE", "MASQUE_H2", "WIREGUARD", "GOOL", "GOOL_H2", "GOOL_CLASSIC", "MIM", "MIM_H2"]) and all(x in aether_activity for x in ["Gool Classic", "MASQUE-in-MASQUE", "WireGuard", "Gool · HTTP/2", "MASQUE-in-MASQUE · HTTP/2"]),
    "Aether scan, noize and IP-family controls are persisted and passed to the core": all(x in aether for x in ["var scan:", "var noize:", "var ipMode:", "var quickReconnect:"]) and all(x in aether_core for x in ["--scan", "--noize", "--ip", "--quick-reconnect", "--no-quick-reconnect"]),
    "Aether routing rules are persisted and passed to the native core": all(x in aether for x in ["routeBlock", "routeDirect"]) and all(x in aether_core for x in ["--route-block", "--route-direct"]) and all(x in aether_activity for x in ["مسدودکردن مقصدها", "خروج مستقیم مقصدها از تونل داخلی"]),
    "Aether Gool NAT64 exit selection is configurable without replacing the selected V2 Plas profile": "nat64Mode" in aether and "--nat64" in aether_core and "خروج NAT64 برای Gool" in aether_activity and "V2PlasTunnelCore.Mode.CHAIN" in aether_core,
    "Aether ECH and TLS verification are configurable from V2 Plas settings": all(x in aether for x in ["echEnabled", "tlsVerify"]) and all(x in aether_core for x in ["--ech", "--tls-verify"]) and all(x in aether_activity for x in ["Encrypted Client Hello (ECH)", "اعتبارسنجی TLS"]),
    "Aether-only can start from the main connect button without any selected profile": "V2PlasAetherCore.buildOnly(config, port)" in tunnel_glue and "V2PlasAetherCore.ONLY_AETHER" in aether_activity and "فقط Aether" in aether_activity and "Aether-only mode can start without a selected V2 Plas profile" in patch and "Utils.readTextFromAssets(service, \"v2ray_config_with_tun.json\")" in patch and "allow Aether-only start without a selected profile" in patch and "&& !aetherOnly" in patch,
    "update notices share announcement.json and show only for a strictly newer numeric version": "val versionCode: Int = 0" in announcement and "fetched.versionCode > BuildConfig.VERSION_CODE" in announcement and "isSafeUpdateLink(fetched.buttonUrl)" in announcement and "UpdateNoticeRepository" not in announcement and "/update.json" not in announcement,
    "update notices keep priority over channel invitation": "announcement?.versionCode?.let { it > BuildConfig.VERSION_CODE } == true" in announcement and announcement.index("announcement?.versionCode") < announcement.index("showInvite -> ChannelInviteDialog"),
    "channel invitation can be permanently dismissed without exposing its URL": "دیگر نمایش نده" in announcement and "pref_v2plas_never_show_channel_invite" in announcement and "https://t.me/V2_plas" in announcement,
    "Aether exposes integrated Tor and Psiphon controls": "Tor داخلی Aether" in aether_activity and "Psiphon داخلی Aether" in aether_activity and "psiphonServerEntries" in aether and "torBridgeFilePath" in aether_core and "torRelayMode" in aether_activity and "--tor-relays" in aether_core,
    "Aether source licensing and trademark notices are included in APK assets": "Package Aether license and trademark notices" in workflow and "AETHER-AGPL-3.0-only.txt" in workflow and "AETHER-TRADEMARK.md" in workflow and "THIRD_PARTY_NOTICES.md" in workflow,
    "The Android Aether application repository is not imported": "QW-AI-Code/Aether" not in workflow and "vendor/Aether" not in workflow,
    "Aether, Tor and Psiphon native transports are verified in APKs": 'for LIB in libaether.so libv2plas_aether_jni.so libpsiphon.so liblyrebird.so' in workflow and 'for abi in $EXPECTED_ABIS' in workflow and 'for lib in libaether.so libv2plas_aether_jni.so libpsiphon.so liblyrebird.so' in workflow and 'lib/$abi/$lib' in workflow and '*universal*) EXPECTED_ABIS="arm64-v8a armeabi-v7a"' in workflow,
    "Aether ring is red in every Aether mode with white pieces after connecting": "aetherMode -> if (isRunning) AetherRingConnected else AetherRing" in source and "Color.White.copy(alpha = if (index % 2 == 0)" in source,
    "Tor bridges apply to Tor-first mode only": "if (torFirst) V2PlasTorCore.bridges(bridge, customBridges) else emptyList()" in (ROOT / "overlay" / "V2PlasTor.kt").read_text(encoding="utf-8"),
    "workflow builds Aether Tor bridges and Psiphon for Android": "aether-source/pt-build.sh" in workflow and "libv2plaspt.so" in workflow and "liblyrebird.so" in workflow and "aether-source/psiphon-build.sh" in workflow and "libpsiphon.so" in workflow,
    "Aether Fragment re-arms only for a TLS ClientHello after a server response": "is_client_hello_record(buf)" in aether_patcher and "this.fragmenting = true" in aether_patcher and "buf[0] == 0x16 && buf[1] == 0x03 && buf[5] == 0x01" in aether_patcher,
    "Aether Fragment off remains fully bypassed even when a ClientHello is written": "disabled_fragment_does_not_rearm_on_a_client_hello" in aether_patcher and "FragmentConfig::disabled()" in aether_patcher,
    "Aether Fragment clears pending delay on read and avoids a final unused timer": "this.pending_delay = None" in aether_patcher and "if n < buf.len()" in aether_patcher,
    "Aether ECH-over-DoH handshake uses the same explicit Fragment setting": "send_fragmented" in aether_patcher and "FragmentConfig::from_env()" in aether_patcher,
    "V2 Plas pins, patches, tests and rebuilds Aether v2.5.0 with Tor feature": "repository: CluvexStudio/Aether" in workflow and "ref: 88393a60b4976f334446ce59f125fa7426fa4ec7" in workflow and "patch_aether_fragment.py aether-source" in workflow and "cargo test --lib --features tor" in workflow and "--features tor" in workflow,
    "Aether C ABI shared library is built for both Android ARM ABIs": '"arm64-v8a:aarch64-linux-android:aarch64-linux-android29:AArch64"' in workflow and '"armeabi-v7a:armv7-linux-androideabi:armv7a-linux-androideabi29:ARM"' in workflow and 'cargo ndk -t "$ABI" --platform 29 build --release --lib' in workflow and 'install -m 755 "$LIB" "$DEST/libaether.so"' in workflow,
    "Aether core and JNI bridge ABI and dynamic dependency are verified": "readelf -h \"$LIB\" | grep -Eq 'Type:[[:space:]]+DYN'" in workflow and "readelf -d \"$DEST/libv2plas_aether_jni.so\" | grep -Fq 'libaether.so'" in workflow and "readelf -h \"$DEST/libv2plas_aether_jni.so\"" in workflow,

})

tor = (ROOT / "overlay" / "V2PlasTor.kt").read_text(encoding="utf-8")
tor_core = (ROOT / "overlay" / "V2PlasTorCore.kt").read_text(encoding="utf-8")
tunnel_glue = (ROOT / "overlay" / "V2PlasTunnel.kt").read_text(encoding="utf-8")
checks.update({
    "Tor library is pinned and runs in its own process": "info.guardianproject:tor-android:0.4.9.18.1" in patch and 'android:process=":tor"' in patch,
    "Tor is stopped with the core and never outranks Aether": "V2PlasTor.stop()" in tunnel_glue and tunnel_glue.index("if (V2PlasAether.enabled) return applyAether") < tunnel_glue.index("if (V2PlasTor.enabled) return applyTor"),
    "Tor reports connected only after real traffic": "if (progress < 100) continue" in tunnel_glue and "V2PlasTor.active = true" in tunnel_glue,
    "Tor is always built on top of a config": "fun buildConfigFirst" in tor_core and "fun buildTorFirst" in tor_core and "TorService::class.java" in tor,
})

failed = [name for name, passed in checks.items() if not passed]
for name, passed in checks.items():
    print(("PASS" if passed else "FAIL") + ": " + name)
if failed:
    raise SystemExit(f"{len(failed)} check(s) failed")
print(f"PASS: all {len(checks)} static V2 Plas checks")
print("NOT TESTED: Kotlin/Gradle compilation against the pinned upstream source, Android UI rendering, CDN deployment/headers, Cloudflare Worker deployment, actual quota-counter accuracy, and VPN connection on a physical device.")
