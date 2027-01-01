# Applied automatically during the build (see overlay step in build-v2plas.yml).
# Existing upstream files are patched by exact anchors. New V2 Plas source files
# are copied by the workflow overlay step before this script runs.
import sys
from pathlib import Path

BASE = Path("V2rayNG/app/src/main/java/com/v2ray/ang/ui/main")


def edit(path, old, new, what):
    path = Path(path)
    if not path.is_file():
        sys.exit("ERROR: source file not found: " + str(path))
    source = path.read_text(encoding="utf-8")
    if old not in source:
        sys.exit("ERROR: patch anchor not found: " + what)
    path.write_text(source.replace(old, new, 1), encoding="utf-8")
    print("patched:", what)


def edit_optional(path, old, new, what):
    """Apply a cosmetic refinement only when its exact upstream anchor exists."""
    path = Path(path)
    if not path.is_file():
        sys.exit("ERROR: source file not found: " + str(path))
    source = path.read_text(encoding="utf-8")
    if old not in source:
        print("skipped optional refinement (upstream layout differs):", what)
        return
    path.write_text(source.replace(old, new, 1), encoding="utf-8")
    print("patched:", what)


def edit_all(path, old, new, what, minimum_matches=1):
    """Replace all expected occurrences while rejecting missing source anchors."""
    path = Path(path)
    if not path.is_file():
        sys.exit("ERROR: source file not found: " + str(path))
    source = path.read_text(encoding="utf-8")
    count = source.count(old)
    if count < minimum_matches:
        sys.exit("ERROR: expected at least %d patch anchors for %s, found %d" % (minimum_matches, what, count))
    path.write_text(source.replace(old, new), encoding="utf-8")
    print("patched (%d):" % count, what)


# 1) Replace the original landing screen with the V2 Plas home screen.
edit(
    BASE / "MainActivity.kt",
    "        MainScreen(\n            mainViewModel = mainViewModel,",
    "        V2PlasApp(\n            mainViewModel = mainViewModel,",
    "MainActivity -> V2PlasApp",
)

# Android TV: provide the white focus halo only on TV/Leanback devices.
edit(
    BASE / "MainActivity.kt",
    "        V2PlasApp(\n            mainViewModel = mainViewModel,",
    "        androidx.compose.runtime.CompositionLocalProvider(\n            com.v2ray.ang.ui.compose.LocalV2PlasTvFocusIndication provides\n                if (com.v2ray.ang.ui.compose.isV2PlasTelevisionDevice(packageManager)) com.v2ray.ang.ui.compose.V2PlasTvFocusIndication else null\n        ) {\n            V2PlasApp(\n                mainViewModel = mainViewModel,",
    "MainActivity enables TV focus halo provider",
)
edit(
    BASE / "MainActivity.kt",
    "            onNavigate = { route -> navigateTo(route) },\n        )",
    "                onNavigate = { route -> navigateTo(route) },\n            )\n        }",
    "MainActivity closes TV focus halo provider",
)

# 2) Keep the original server list, import/edit/share/delete actions and dialogs,
# but let the V2 Plas bottom navigation own the lower navigation area.
path = BASE / "MainScreen.kt"
s = path.read_text(encoding="utf-8")
start = s.find("            bottomBar = {\n                MainBottomBar(")
if start < 0:
    sys.exit("ERROR: patch anchor not found: MainScreen bottomBar")
end = s.find("            },\n", start)
if end < 0:
    sys.exit("ERROR: patch anchor not found: MainScreen bottomBar end")
end += len("            },\n")
s = s[:start] + "            bottomBar = {},\n" + s[end:]
path.write_text(s, encoding="utf-8")
print("patched: MainScreen bottomBar")

# 2b) The hidden free subscription is a technical backing store only. Keep it
# out of the personal server/group picker while preserving its selected GUID
# for the home screen and VPN core.
edit(
    path,
    "    val groups = uiState.groups\n",
    "    val groups = uiState.groups.filterNot { it.id == \"v2plas_free_remote_group\" || it.id == \"v2plas_free_ping_temporary_group\" }\n",
    "hide free-only group from personal server navigation",
)
# Wrap the original group pager tabs in a compact glass selector. The pager state,
# selection callbacks and group identity remain owned by the upstream screen.
edit(
    path,
    "import androidx.compose.foundation.layout.Column\n",
    "import androidx.compose.foundation.layout.Column\n"
    "import androidx.compose.foundation.layout.fillMaxWidth\n"
    "import androidx.compose.foundation.background\n"
    "import androidx.compose.foundation.border\n"
    "import androidx.compose.foundation.shape.RoundedCornerShape\n"
    "import androidx.compose.ui.draw.clip\n"
    "import androidx.compose.ui.graphics.graphicsLayer\n"
    "import androidx.compose.ui.graphics.Brush\n"
    "import androidx.compose.ui.graphics.Color\n",
    "group selector glass imports",
)
edit(
    path,
    """                    if (groups.size > 1) {
                        GroupTabBar(
                            groups = groups,
                            selectedTabIndex = pagerState.currentPage.coerceIn(0, groups.lastIndex),
                            mainViewModel = mainViewModel,
                            onTabClick = { targetIndex ->
                                scope.launch {
                                    pagerState.navigateToPageOptimized(
                                        targetPage = targetIndex,
                                        animateAdjacentPage = true
                                    )
                                }
                            }
                        )
                    }
""",
    """                    if (groups.isNotEmpty()) {
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(Brush.linearGradient(listOf(Color(0xDD253D70), Color(0xCC121E43), Color(0xCC29235E))))
                                .border(1.dp, Brush.linearGradient(listOf(Color(0x889CCBFF), Color(0x555B83D8), Color(0x558B5CF6))), RoundedCornerShape(22.dp))
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                        ) {
                            GroupTabBar(
                                groups = groups,
                                selectedTabIndex = if (showStrongestConfigs) -1 else pagerState.currentPage.coerceIn(0, groups.lastIndex),
                                mainViewModel = mainViewModel,
                                strongestConfigsSelected = showStrongestConfigs,
                                onStrongestConfigsClick = { showStrongestConfigs = true },
                                onTabClick = { targetIndex ->
                                    showStrongestConfigs = false
                                    scope.launch {
                                        pagerState.navigateToPageOptimized(
                                            targetPage = targetIndex,
                                            animateAdjacentPage = true
                                        )
                                    }
                                }
                            )
                        }
                    }
""",
    "glass subscription group selector",
)

# 3) Restyle the existing server rows as V2 Plas glass cards. Selection,
# reordering, GUID identity and all existing row actions remain unchanged.
server_path = BASE / "MainServerPager.kt"
edit(
    server_path,
    "import androidx.compose.foundation.background\n",
    "import androidx.compose.foundation.background\n"
    "import androidx.compose.foundation.border\n"
    "import androidx.compose.foundation.shape.RoundedCornerShape\n",
    "server card visual imports",
)
edit(
    server_path,
    "import androidx.compose.ui.draw.clip\n",
    "import androidx.compose.ui.draw.clip\n"
    "import androidx.compose.ui.graphics.graphicsLayer\n"
    "import androidx.compose.ui.graphics.Brush\n"
    "import androidx.compose.ui.graphics.Color\n",
    "server card graphics imports",
)
edit(
    server_path,
    """        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .semantics {
""",
    """        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF111D42), Color(0xFF0B1430))))
            .border(
                width = 1.dp,
                color = if (isSelected) Color(0xFF579CFF) else Color(0x333F66B7),
                shape = RoundedCornerShape(17.dp)
            )
            .height(IntrinsicSize.Min)
            .semantics {
""",
    "server rows -> neon glass cards",
)

# 3b) Add country flags, persistent favorites and a compact favorites filter
# to the existing server list. Favorites are stored in the existing MMKV store.
edit(
    server_path,
    "import androidx.compose.material3.IconButton\n",
    "import androidx.compose.material3.IconButton\n"
    "import androidx.compose.material3.FilterChip\n",
    "server favorite filter chip import",
)
edit(
    server_path,
    "import androidx.compose.runtime.remember\n",
    "import androidx.compose.runtime.remember\n"
    "import androidx.compose.runtime.saveable.rememberSaveable\n",
    "server saveable favorites filter import",
)
edit(
    server_path,
    "import androidx.compose.runtime.mutableIntStateOf\n",
    "import androidx.compose.runtime.mutableIntStateOf\n"
    "import androidx.compose.runtime.mutableStateOf\n",
    "server favorite state imports",
)
edit(
    server_path,
    "import com.v2ray.ang.dto.LocateTarget\n",
    "import com.v2ray.ang.dto.LocateTarget\n"
    "import com.v2ray.ang.handler.MmkvManager\n",
    "server favorite persistence import",
)
edit(
    server_path,
    """    val groupState by groupStateFlow.collectAsStateWithLifecycle()
    val canReorder = groupId.isNotEmpty() && searchQuery.isEmpty()
""",
    """    val groupState by groupStateFlow.collectAsStateWithLifecycle()
    // Exclude the hidden free profile even from an optional "all servers" page.
    val personalRows = remember(groupState.rows) {
        groupState.rows.filterNot { row ->
            row.profile.subscriptionId == "v2plas_free_remote_group"
        }
    }
    var favoritesOnly by rememberSaveable(groupId) { mutableStateOf(false) }
    var favoritesRevision by remember(groupId) { mutableIntStateOf(0) }
    val visibleRows = remember(personalRows, favoritesOnly, favoritesRevision) {
        if (favoritesOnly) personalRows.filter { row ->
            MmkvManager.decodeSettingsBool("v2plas_favorite_${row.guid}", false)
        } else personalRows
    }
    LaunchedEffect(locateTarget) {
        if (locateTarget != null) favoritesOnly = false
    }
    val canReorder = groupId.isNotEmpty() && searchQuery.isEmpty()
""",
    "server favorite filter state",
)
edit(
    server_path,
    """            remove = onRemoveServer,
        )
""",
    """            remove = onRemoveServer,
            favoriteChanged = { favoritesRevision++ },
        )
""",
    "server favorite refresh callback",
)
# Keep the existing subscription information panel, but put a small filter row
# above the scrolling list. The list receives extra top padding for the chips.
edit(
    server_path,
    """    val listPadding = if (usageInfo == null) {
        contentPadding
    } else {
        PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection),
            top = contentPadding.calculateTopPadding() + with(density) { infoHeightPx.toDp() },
            end = contentPadding.calculateEndPadding(layoutDirection),
            bottom = contentPadding.calculateBottomPadding()
        )
    }
""",
    """    val panelTop = if (usageInfo == null) 0.dp else with(density) { infoHeightPx.toDp() }
    val listPadding = PaddingValues(
        start = contentPadding.calculateStartPadding(layoutDirection),
        top = contentPadding.calculateTopPadding() + panelTop + 48.dp,
        end = contentPadding.calculateEndPadding(layoutDirection),
        bottom = contentPadding.calculateBottomPadding()
    )
""",
    "server filter top spacing",
)
edit(
    server_path,
    """        ServerListPage(
            rows = groupState.rows,
""",
    """        ServerListPage(
            rows = visibleRows,
""",
    "server favorites filtered rows",
)
edit(
    server_path,
    """        if (usageInfo != null) {
            SubscriptionInfoCard(
""",
    """        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(
                    top = contentPadding.calculateTopPadding() + panelTop + 5.dp,
                    end = 14.dp
                ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = !favoritesOnly,
                onClick = { favoritesOnly = false },
                label = { Text("همه سرورها") }
            )
            FilterChip(
                selected = favoritesOnly,
                onClick = { favoritesOnly = true },
                label = { Text("ستاره‌دار") }
            )
        }
        if (usageInfo != null) {
            SubscriptionInfoCard(
""",
    "server favorite filter controls",
)
# Add a callback to the existing row actions holder.
edit(
    server_path,
    """    val remove: (String, String) -> Unit,
)
""",
    """    val remove: (String, String) -> Unit,
    val favoriteChanged: () -> Unit,
)
""",
    "server favorite action holder",
)
# Country flags are rendered by the shared vector-only V2PlasFlag composable.
# The favorite state is persisted in MMKV and is presented in the side action rail.
edit(
    server_path,
    """    val selectedStateDescription = if (isSelected) {
        stringResource(R.string.acc_selected_server)
    } else {
        null
    }
    Row(
""",
    """    val selectedStateDescription = if (isSelected) {
        stringResource(R.string.acc_selected_server)
    } else {
        null
    }
    var isFavorite by remember(row.guid) {
        mutableStateOf(MmkvManager.decodeSettingsBool("v2plas_favorite_${row.guid}", false))
    }
    Row(
""",
    "server persistent favorite state",
)
edit(
    server_path,
    """            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(row.remarks, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Paragraph), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (doubleColumnDisplay) {
""",
    """            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                V2PlasFlag(countryCodeFromText("${row.remarks} ${row.profile.server}"), Modifier.padding(end = 8.dp).size(42.dp))
                Text(
                    row.remarks,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, lineBreak = LineBreak.Paragraph),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (doubleColumnDisplay) {
""",
    "server title row with vector flag",
)

# 4) Restyle the reusable preference rows. Settings and routing screens both
# use this component, so their existing controls/actions are preserved.
settings_item = Path("V2rayNG/app/src/main/java/com/v2ray/ang/ui/compose/SettingsItem.kt")
edit(
    settings_item,
    "import androidx.compose.foundation.clickable\n",
    "import androidx.compose.foundation.clickable\n"
    "import androidx.compose.foundation.background\n"
    "import androidx.compose.foundation.border\n"
    "import androidx.compose.foundation.shape.RoundedCornerShape\n",
    "settings card imports",
)
edit(
    settings_item,
    "import androidx.compose.ui.graphics.painter.Painter\n",
    "import androidx.compose.ui.graphics.painter.Painter\n"
    "import androidx.compose.ui.graphics.Brush\n",
    "settings brush import",
)
edit(
    settings_item,
    """        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
            .padding(16.dp),
""",
    """        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF111D42), Color(0xFF0B1430))))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.20f), RoundedCornerShape(16.dp))
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 13.dp),
""",
    "settings controls -> glass cards",
)
# The SettingsItem file already imports MaterialTheme; add Color only when needed.
edit(
    settings_item,
    "import androidx.compose.ui.graphics.Brush\n",
    "import androidx.compose.ui.graphics.Brush\n"
    "import androidx.compose.ui.graphics.Color\n",
    "settings color import",
)
# Style collapsible section headers as compact category cards.
edit(
    settings_item,
    """        modifier = modifier
            .fillMaxWidth()
            .clickable { onExpandedChange(!expanded) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
""",
    """        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF101A3A))
            .border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.24f), RoundedCornerShape(14.dp))
            .clickable { onExpandedChange(!expanded) }
            .padding(horizontal = 14.dp, vertical = 13.dp),
""",
    "settings category headers -> compact cards",
)
# Ensure the reusable settings item file has clip imported (it already uses clip in dialogs only on some revisions).
settings_text = settings_item.read_text(encoding="utf-8")
if "import androidx.compose.ui.draw.clip\n" not in settings_text:
    edit(
        settings_item,
        "import androidx.compose.ui.draw.rotate\n",
        "import androidx.compose.ui.draw.rotate\nimport androidx.compose.ui.draw.clip\n",
        "settings clip import",
    )

# 4b) Give routing-rule rows the same card treatment without changing their
# edit/toggle/reorder callbacks.
routing_activity = Path("V2rayNG/app/src/main/java/com/v2ray/ang/ui/routing/RoutingSettingActivity.kt")
edit(
    routing_activity,
    "import androidx.compose.foundation.layout.Box\n",
    "import androidx.compose.foundation.layout.Box\n"
    "import androidx.compose.foundation.background\n"
    "import androidx.compose.foundation.border\n"
    "import androidx.compose.foundation.shape.RoundedCornerShape\n",
    "routing card layout imports",
)
edit(
    routing_activity,
    "import androidx.compose.ui.draw.scale\n",
    "import androidx.compose.ui.draw.scale\n"
    "import androidx.compose.ui.draw.clip\n"
    "import androidx.compose.ui.graphics.Brush\n"
    "import androidx.compose.ui.graphics.Color\n",
    "routing card graphics imports",
)
edit(
    routing_activity,
    """        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
""",
    """        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF111D42), Color(0xFF0B1430))))
            .border(1.dp, Color(0x333F66B7), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
""",
    "routing rules -> glass cards",
)

# 4c) Restyle connection/application logs as compact glass cards. Log actions,
# search, copy, share and refresh handlers stay exactly as they are.
logcat_activity = Path("V2rayNG/app/src/main/java/com/v2ray/ang/ui/logcat/LogcatActivity.kt")
edit(
    logcat_activity,
    "import androidx.compose.foundation.combinedClickable\n",
    "import androidx.compose.foundation.combinedClickable\n"
    "import androidx.compose.foundation.background\n"
    "import androidx.compose.foundation.border\n"
    "import androidx.compose.foundation.shape.RoundedCornerShape\n",
    "log cards layout imports",
)
edit(
    logcat_activity,
    "import androidx.compose.ui.Modifier\n",
    "import androidx.compose.ui.Modifier\n"
    "import androidx.compose.ui.draw.clip\n"
    "import androidx.compose.ui.graphics.Brush\n"
    "import androidx.compose.ui.graphics.Color\n",
    "log cards graphics imports",
)
edit(
    logcat_activity,
    """    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = {}, onLongClick = onLongClick)
            .padding(8.dp)
    ) {
""",
    """    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF111D42), Color(0xFF0B1430))))
            .border(1.dp, Color(0x333F66B7), RoundedCornerShape(14.dp))
            .combinedClickable(onClick = {}, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
""",
    "connection logs -> glass cards",
)

# 5) Add the user-controlled, MMKV-persisted star animation switch to the
# existing UI settings group. No resource file or new screen is created.
settings_activity = Path("V2rayNG/app/src/main/java/com/v2ray/ang/ui/settings/SettingsActivity.kt")
edit(
    settings_activity,
    "    var speedEnabled by rememberMmkvBool(AppConfig.PREF_SPEED_ENABLED, false)\n",
    "    var speedEnabled by rememberMmkvBool(AppConfig.PREF_SPEED_ENABLED, false)\n"
    "    var v2plasStarsEnabled by rememberMmkvBool(\"v2plas_animated_stars\", true)\n",
    "persistent star animation preference",
)
edit(
    settings_activity,
    """                SettingsSwitchItem(
                    title = stringResource(R.string.title_pref_speed_enabled),
                    summary = stringResource(R.string.summary_pref_speed_enabled),
                    checked = speedEnabled,
                    onCheckedChange = { speedEnabled = it }
                )
""",
    """                SettingsSwitchItem(
                    title = stringResource(R.string.title_pref_speed_enabled),
                    summary = stringResource(R.string.summary_pref_speed_enabled),
                    checked = speedEnabled,
                    onCheckedChange = { speedEnabled = it }
                )
                SettingsSwitchItem(
                    title = \"پس‌زمینه زنده ستاره‌ای\",
                    summary = \"حرکت ملایم ستاره‌ها؛ برای گوشی‌های ضعیف‌تر می‌توانید خاموش کنید.\",
                    checked = v2plasStarsEnabled,
                    onCheckedChange = { v2plasStarsEnabled = it }
                )
""",
    "star animation toggle in existing settings group",
)



# 6) MainTopBar.kt is supplied as a complete V2 Plas overlay with a shared glass action frame.

# Prevent the now-hidden drawer from opening with an edge swipe. Its destinations
# remain available through the V2 Plas home menu; no destination is deleted.
main_screen = BASE / "MainScreen.kt"
edit(
    main_screen,
    """    ModalNavigationDrawer(
        drawerState = drawerState,
""",
    """    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = false,
""",
    "disable hidden server drawer gesture",
)

# 7) Put favorite/share/edit/delete into one consistent vertical glass action rail.
# Their callbacks and underlying MMKV/action flows are unchanged.
edit(
    server_path,
    """        Column(
            Modifier
                .weight(1f)
                .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
""",
    """        Column(
            modifier = Modifier.width(34.dp).padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            ServerFavoriteButton(
                selected = isFavorite,
                onClick = {
                    isFavorite = !isFavorite
                    MmkvManager.encodeSettings("v2plas_favorite_${row.guid}", isFavorite)
                    actions.favoriteChanged()
                },
            )
            ServerActionButton(
                glyph = ServerActionGlyph.Share,
                description = stringResource(R.string.title_configuration_share),
                onClick = { actions.share(row.guid, row.profile) },
            )
            ServerActionButton(
                glyph = ServerActionGlyph.Edit,
                description = stringResource(R.string.acc_edit),
                onClick = { actions.edit(row.guid, row.profile) },
            )
            ServerActionButton(
                glyph = ServerActionGlyph.Delete,
                description = stringResource(R.string.acc_delete),
                onClick = { actions.remove(row.guid, row.remarks) },
            )
        }
        Column(
            Modifier
                .weight(1f)
                .padding(start = 5.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
""",
    "server vertical favorite and actions rail",
)

# The dedicated side rail replaces the duplicate share/edit/delete controls in the title row.
edit(
    server_path,
    """                if (doubleColumnDisplay) {
                    IconButton(onClick = { actions.more(row.guid, row.profile) }, Modifier.size(36.dp)) {
                        Icon(
                            painterResource(R.drawable.ic_more_vert_24dp),
                            stringResource(R.string.acc_more),
                            Modifier.size(24.dp)
                        )
                    }
                } else {
                    IconButton(onClick = { actions.share(row.guid, row.profile) }, Modifier.size(36.dp)) {
                        Icon(
                            painterResource(R.drawable.ic_share_24dp),
                            stringResource(R.string.title_configuration_share),
                            Modifier.size(24.dp)
                        )
                    }
                    IconButton(onClick = { actions.edit(row.guid, row.profile) }, Modifier.size(36.dp)) {
                        Icon(
                            painterResource(R.drawable.ic_edit_24dp),
                            stringResource(R.string.acc_edit),
                            Modifier.size(24.dp)
                        )
                    }
                    IconButton(onClick = { actions.remove(row.guid, row.remarks) }, Modifier.size(36.dp)) {
                        Icon(
                            painterResource(R.drawable.ic_delete_24dp),
                            stringResource(R.string.acc_delete),
                            Modifier.size(24.dp)
                        )
                    }
                }
""",
    """                if (doubleColumnDisplay) {
                    IconButton(onClick = { actions.more(row.guid, row.profile) }, Modifier.size(36.dp)) {
                        Icon(
                            painterResource(R.drawable.ic_more_vert_24dp),
                            stringResource(R.string.acc_more),
                            Modifier.size(24.dp)
                        )
                    }
                }
""",
    "remove duplicate left-side edit/share/delete controls",
)

# The ping stays on the lower-right of the card in a capsule whose border and fill
# use the same current latency color.
edit(
    server_path,
    """                Text(
                    testResult,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (row.testDelayMillis < 0L) colorPingRed else colorPing,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
""",
    """                if (testResult.isNotBlank()) {
                    val pingBadgeColor = when {
                        row.testDelayMillis < 0L -> Color(0xFFFF4D5E)
                        row.testDelayMillis < 80L -> Color(0xFF35F59A)
                        row.testDelayMillis < 200L -> Color(0xFF9BE7A3)
                        row.testDelayMillis < 300L -> Color(0xFFFFD84D)
                        row.testDelayMillis < 500L -> Color(0xFFFF9B45)
                        else -> Color(0xFFFF4D5E)
                    }
                    Text(
                        testResult,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(pingBadgeColor.copy(alpha = 0.12f))
                            .border(1.dp, pingBadgeColor.copy(alpha = 0.48f), RoundedCornerShape(9.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = pingBadgeColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (measuredSpeed != null) {
                    Spacer(Modifier.height(5.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "↓ ${formatV2PlasMbps(measuredSpeed.downloadMbps)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF35E88F),
                            maxLines = 1,
                        )
                        Text(
                            text = "↑ ${formatV2PlasMbps(measuredSpeed.uploadMbps)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF39D9E8),
                            maxLines = 1,
                        )
                    }
                    if (measuredSpeed.elapsedMs > 0L) {
                        Text(
                            text = "مدت تست: ${measuredSpeed.elapsedMs / 1000.0} ثانیه",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF9FB0D8),
                            maxLines = 1,
                        )
                    }
                }
""",
    "server ping badge color-matched frame",
)

# Keep the existing protocol label on the left and stack ping/download/upload on the right.
# This avoids horizontal overflow on narrow phones and keeps the two speed boxes distinct.
server_source = server_path.read_text(encoding="utf-8")
footer_marker = "            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {\n                Text(\n                    row.typeDescription,"
footer_start = server_source.find(footer_marker)
if footer_start < 0:
    sys.exit("ERROR: server card footer anchor not found")
brace_start = server_source.find("{", footer_start)
depth = 0
footer_end = -1
for index in range(brace_start, len(server_source)):
    if server_source[index] == "{":
        depth += 1
    elif server_source[index] == "}":
        depth -= 1
        if depth == 0:
            footer_end = index + 1
            break
if footer_end < 0:
    sys.exit("ERROR: server card footer block is unbalanced")
new_footer = """            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.typeDescription,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorConfigType,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (testResult.isNotBlank()) {
                        val pingBadgeColor = when {
                            row.testDelayMillis < 0L -> Color(0xFFFF4D5E)
                            row.testDelayMillis < 80L -> Color(0xFF35F59A)
                            row.testDelayMillis < 200L -> Color(0xFF9BE7A3)
                            row.testDelayMillis < 300L -> Color(0xFFFFD84D)
                            row.testDelayMillis < 500L -> Color(0xFFFF9B45)
                            else -> Color(0xFFFF4D5E)
                        }
                        Text(
                            testResult,
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(pingBadgeColor.copy(alpha = 0.12f))
                                .border(1.dp, pingBadgeColor.copy(alpha = 0.48f), RoundedCornerShape(9.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = pingBadgeColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (measuredSpeed != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFF162A50))
                                    .border(1.dp, Color(0x663F8DFF), RoundedCornerShape(7.dp))
                                    .padding(horizontal = 7.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Canvas(Modifier.size(10.dp)) {
                                    val c = Color(0xFF35E88F)
                                    val x = size.width * 0.5f
                                    drawLine(c, Offset(x, size.height * 0.12f), Offset(x, size.height * 0.84f), 1.6.dp.toPx(), StrokeCap.Round)
                                    val arrow = Path().apply {
                                        moveTo(size.width * 0.18f, size.height * 0.58f)
                                        lineTo(x, size.height * 0.90f)
                                        lineTo(size.width * 0.82f, size.height * 0.58f)
                                    }
                                    drawPath(arrow, c, style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
                                }
                                Text(formatV2PlasMbps(measuredSpeed.downloadMbps), color = Color(0xFF35E88F), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFF241D4D))
                                    .border(1.dp, Color(0x668B5CF6), RoundedCornerShape(7.dp))
                                    .padding(horizontal = 7.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Canvas(Modifier.size(10.dp)) {
                                    val c = Color(0xFF39D9E8)
                                    val x = size.width * 0.5f
                                    drawLine(c, Offset(x, size.height * 0.16f), Offset(x, size.height * 0.88f), 1.6.dp.toPx(), StrokeCap.Round)
                                    val arrow = Path().apply {
                                        moveTo(size.width * 0.18f, size.height * 0.42f)
                                        lineTo(x, size.height * 0.10f)
                                        lineTo(size.width * 0.82f, size.height * 0.42f)
                                    }
                                    drawPath(arrow, c, style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
                                }
                                Text(formatV2PlasMbps(measuredSpeed.uploadMbps), color = Color(0xFF39D9E8), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                }
            }"""
server_source = server_source[:footer_start] + new_footer + server_source[footer_end:]
server_path.write_text(server_source, encoding="utf-8")
print("patched: restructure ping and speed results into dedicated badges")

# Smaller vertical rhythm compensates for the new fixed-size left control rail.
edit_optional(
    server_path,
    """            Spacer(modifier = Modifier.height(6.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
""",
    """            Spacer(modifier = Modifier.height(4.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
""",
    "server card compact detail spacing",
)

edit_optional(
    server_path,
    """            Spacer(modifier = Modifier.height(6.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
""",
    """            Spacer(modifier = Modifier.height(4.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
""",
    "server card compact ping row spacing",
)

# Reusable 28dp icon buttons use the same glass-frame treatment as QR/clipboard,
# with small spring feedback. Star is drawn as a vector rather than a text glyph.
edit(
    server_path,
    """@Composable
private fun ServerListItem(
""",
    """@Composable
private fun ServerFavoriteButton(selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium),
        label = "serverFavoriteSpring",
    )
    Box(
        modifier = Modifier
            .size(28.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(11.dp))
            .background(Brush.verticalGradient(listOf(Color(0x553D5D96), Color(0x33202F61))))
            .border(1.dp, if (selected) Color(0xAAFFD36B) else Color(0x665F83C7), RoundedCornerShape(11.dp))
            .semantics { contentDescription = if (selected) "حذف از علاقه‌مندی‌ها" else "افزودن به علاقه‌مندی‌ها" }
            .clickable(interactionSource = interaction, indication = com.v2ray.ang.ui.compose.LocalV2PlasTvFocusIndication.current, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(15.dp)) {
            val w = size.width
            val h = size.height
            val star = Path().apply {
                moveTo(w * 0.50f, h * 0.04f)
                lineTo(w * 0.62f, h * 0.37f)
                lineTo(w * 0.97f, h * 0.38f)
                lineTo(w * 0.69f, h * 0.60f)
                lineTo(w * 0.79f, h * 0.96f)
                lineTo(w * 0.50f, h * 0.74f)
                lineTo(w * 0.21f, h * 0.96f)
                lineTo(w * 0.31f, h * 0.60f)
                lineTo(w * 0.03f, h * 0.38f)
                lineTo(w * 0.38f, h * 0.37f)
                close()
            }
            val starColor = if (selected) Color(0xFFFFD36B) else Color(0xFFB9C9EC)
            if (selected) drawPath(star, starColor) else drawPath(star, starColor, style = androidx.compose.ui.graphics.drawscope.Stroke(1.7.dp.toPx()))
        }
    }
}

private enum class ServerActionGlyph { Share, Edit, Delete }

@Composable
private fun ServerActionButton(glyph: ServerActionGlyph, description: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium),
        label = "serverActionSpring",
    )
    Box(
        modifier = Modifier
            .size(28.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(11.dp))
            .background(Brush.verticalGradient(listOf(Color(0x553D5D96), Color(0x33202F61))))
            .border(1.dp, Color(0x665F83C7), RoundedCornerShape(11.dp))
            .semantics { contentDescription = description }
            .clickable(interactionSource = interaction, indication = com.v2ray.ang.ui.compose.LocalV2PlasTvFocusIndication.current, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(15.dp)) {
            val c = Color(0xFFE2E9FF)
            val sw = 1.8.dp.toPx()
            when (glyph) {
                ServerActionGlyph.Share -> {
                    val a = Offset(size.width * .25f, size.height * .50f)
                    val b = Offset(size.width * .73f, size.height * .25f)
                    val d = Offset(size.width * .73f, size.height * .75f)
                    drawLine(c, a, b, sw, StrokeCap.Round)
                    drawLine(c, a, d, sw, StrokeCap.Round)
                    drawCircle(c, size.width * .13f, a)
                    drawCircle(c, size.width * .13f, b)
                    drawCircle(c, size.width * .13f, d)
                }
                ServerActionGlyph.Edit -> {
                    val path = Path().apply {
                        moveTo(size.width * .25f, size.height * .75f)
                        lineTo(size.width * .68f, size.height * .30f)
                        lineTo(size.width * .82f, size.height * .44f)
                        lineTo(size.width * .38f, size.height * .88f)
                        lineTo(size.width * .20f, size.height * .91f)
                        close()
                    }
                    drawPath(path, c)
                    drawLine(c, Offset(size.width * .18f, size.height * .94f), Offset(size.width * .40f, size.height * .88f), sw, StrokeCap.Round)
                }
                ServerActionGlyph.Delete -> {
                    drawLine(c, Offset(size.width * .20f, size.height * .27f), Offset(size.width * .80f, size.height * .27f), sw, StrokeCap.Round)
                    drawLine(c, Offset(size.width * .38f, size.height * .15f), Offset(size.width * .62f, size.height * .15f), sw, StrokeCap.Round)
                    drawLine(c, Offset(size.width * .29f, size.height * .35f), Offset(size.width * .35f, size.height * .84f), sw, StrokeCap.Round)
                    drawLine(c, Offset(size.width * .71f, size.height * .35f), Offset(size.width * .65f, size.height * .84f), sw, StrokeCap.Round)
                    drawLine(c, Offset(size.width * .35f, size.height * .84f), Offset(size.width * .65f, size.height * .84f), sw, StrokeCap.Round)
                    drawLine(c, Offset(size.width * .46f, size.height * .43f), Offset(size.width * .47f, size.height * .73f), sw, StrokeCap.Round)
                    drawLine(c, Offset(size.width * .56f, size.height * .43f), Offset(size.width * .55f, size.height * .73f), sw, StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
private fun ServerListItem(
""",
    "server action buttons with framed spring feedback",
)

edit(
    server_path,
    "import com.v2ray.ang.ui.compose.colorPing\n",
    "",
    "remove legacy server ping color import",
)
edit(
    server_path,
    "import com.v2ray.ang.ui.compose.colorPingRed\n",
    "",
    "remove legacy server ping error color import",
)

edit(
    server_path,
    "import androidx.compose.ui.semantics.stateDescription\n",
    "import androidx.compose.ui.semantics.stateDescription\n"
    "import androidx.compose.ui.semantics.contentDescription\n"
    "import androidx.compose.ui.semantics.semantics\n",
    "server action accessibility imports",
)
# Imports for the local vector star and Compose spring interaction.
edit(
    server_path,
    "import androidx.compose.foundation.clickable\n",
    "import androidx.compose.foundation.clickable\n"
    "import androidx.compose.foundation.Canvas\n"
    "import androidx.compose.foundation.interaction.MutableInteractionSource\n"
    "import androidx.compose.foundation.interaction.collectIsPressedAsState\n",
    "server action animation imports",
)
edit(
    server_path,
    "import androidx.compose.material3.IconButton\n",
    "import androidx.compose.animation.core.Spring\n"
    "import androidx.compose.animation.core.animateFloatAsState\n"
    "import androidx.compose.animation.core.spring\n"
    "import androidx.compose.material3.IconButton\n",
    "server action spring imports",
)
edit(
    server_path,
    "import androidx.compose.ui.graphics.Color\n",
    "import androidx.compose.ui.geometry.Offset\n"
    "import androidx.compose.ui.graphics.Color\n"
    "import androidx.compose.ui.graphics.Path\n"
    "import androidx.compose.ui.graphics.StrokeCap\n",
    "server action vector drawing imports",
)

print("V2 Plas UI patches completed; no source/resource files were created by patch.py.")

# 4) Enforce free-session quotas from the VPN core/service lifecycle, not only
# from the Compose activity. The daemon service remains responsible while the
# UI is backgrounded or its activity is recreated.
core_manager = Path("V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreServiceManager.kt")
edit(
    core_manager,
    """        if (!isRunning()) {
            error("Core failed to start")
        }
""",
    """        if (!isRunning()) {
            error("Core failed to start")
        }
        config?.let { FreeQuotaServiceMonitor.start(it.subscriptionId) }
""",
    "start service-side free quota monitor after core startup",
)
edit(
    core_manager,
    """    fun stopCoreLoop(): Boolean {
        connectionTestScope.coroutineContext.cancelChildren()
""",
    """    fun stopCoreLoop(): Boolean {
        FreeQuotaServiceMonitor.stop()
        connectionTestScope.coroutineContext.cancelChildren()
""",
    "stop service-side free quota monitor with core shutdown",
)


# 8) Register the isolated phone/Android TV LAN transfer activity. The existing
# VPN service, ping pipeline, and connection state machine are not modified.

# 9) Add the strongest-configs view as a virtual tab, without changing any
# subscription IDs, selected groups, or the original pager state.
main_screen = BASE / "MainScreen.kt"
edit(
    main_screen,
    "    onNavigate: (MainDestination) -> Unit,\n)",
    "    onNavigate: (MainDestination) -> Unit,\n    onSpeedTest: () -> Unit = {},\n)",
    "MainScreen exposes optional speed-test action",
)
edit(
    main_screen,
    "    var showSearch by remember { mutableStateOf(false) }\n",
    "    var showSearch by remember { mutableStateOf(false) }\n    var showStrongestConfigs by rememberSaveable { mutableStateOf(false) }\n",
    "MainScreen strongest-configs virtual tab state",
)
edit(
    main_screen,
    "                MainTopBar(\n                    isLoading = isLoading,",
    "                MainTopBar(\n                    onSpeedTest = onSpeedTest,\n                    isLoading = isLoading,",
    "MainTopBar receives speed-test action",
)
# Insert the virtual tab selection around the normal group pager.
edit(
    main_screen,
    "                    HorizontalPager(\n                        state = pagerState,",
    "                    if (showStrongestConfigs) {\n                        StrongestConfigsFolder(\n                            mainViewModel = mainViewModel,\n                            onSelectServer = { groupId, guid ->\n                                showStrongestConfigs = false\n                                onAction(MainAction.SelectGroup(groupId))\n                                onAction(MainAction.SelectServer(guid))\n                            },\n                            modifier = Modifier.fillMaxSize(),\n                            contentPadding = PaddingValues(bottom = 80.dp),\n                        )\n                    } else {\n                    HorizontalPager(\n                        state = pagerState,",
    "MainScreen switches between group pager and strongest-configs view",
)
# Close the else branch after the original pager lambda.
edit(
    main_screen,
    "                    }\n                }\n            }\n        }\n    }\n}",
    "                    }\n                    }\n                }\n            }\n        }\n    }\n}",
    "MainScreen closes strongest-configs branch",
)

# 9b) Hotspot Proxy UI is owned by V2PlasApp on the home screen. Register its
# bridge as an internal service in the existing daemon process. It does not start
# a second VPN service and does not change the original tunnel configuration.
manifest = Path("V2rayNG/app/src/main/AndroidManifest.xml")
edit(
    manifest,
    '        <service\n            android:name=".service.CoreVpnService"',
    '        <service\n            android:name=".ui.main.HotspotProxyShareService"\n            android:enabled="true"\n            android:exported="false"\n            android:process=":daemon" />\n        <service\n            android:name=".service.CoreVpnService"',
    "register Hotspot Proxy bridge service in VPN daemon process",
)

# 10) Add a selectable pill alongside subscription groups.
group_tabs = BASE / "MainGroupTab.kt"
edit(
    group_tabs,
    "    onTabClick: (Int) -> Unit,\n    modifier: Modifier = Modifier\n)",
    "    onTabClick: (Int) -> Unit,\n    modifier: Modifier = Modifier,\n    strongestConfigsSelected: Boolean = false,\n    onStrongestConfigsClick: () -> Unit = {},\n)",
    "GroupTabBar exposes strongest-configs tab",
)
edit(
    group_tabs,
    "import androidx.compose.foundation.selection.selectable\n",
    "import androidx.compose.foundation.selection.selectable\n"
    "import androidx.compose.foundation.interaction.MutableInteractionSource\n"
    "import com.v2ray.ang.ui.compose.LocalV2PlasTvFocusIndication\n",
    "group tabs TV focus indication imports",
)
edit(
    group_tabs,
    "    val colors = MaterialTheme.colorScheme\n    val bringIntoView = remember { BringIntoViewRequester() }",
    "    val colors = MaterialTheme.colorScheme\n    val focusInteraction = remember { MutableInteractionSource() }\n    val bringIntoView = remember { BringIntoViewRequester() }",
    "subscription group tabs focus interaction source",
)
edit(
    group_tabs,
    ".selectable(selected = selected, role = Role.Tab, onClick = onClick)\n            .padding(horizontal = 12.dp),",
    ".selectable(\n                selected = selected,\n                role = Role.Tab,\n                interactionSource = focusInteraction,\n                indication = LocalV2PlasTvFocusIndication.current,\n                onClick = onClick,\n            )\n            .padding(horizontal = 12.dp),",
    "subscription group tabs use TV focus halo",
)
edit(
    group_tabs,
    "    val selectedIndex = selectedTabIndex.coerceIn(0, groups.lastIndex)",
    "    val selectedIndex = selectedTabIndex.takeIf { it in groups.indices } ?: -1",
    "GroupTabBar supports no subscription selected",
)
edit(
    group_tabs,
    "                    groups.forEachIndexed { index, group ->\n                        key(group.id) {\n                            val serverFlow = remember(group.id, mainViewModel) {\n                                mainViewModel.serversForGroup(group.id)\n                            }\n                            GroupTabItem(\n                                group = group,\n                                selected = index == selectedIndex,\n                                serverFlow = serverFlow,\n                                onClick = { onTabClick(index) }\n                            )\n                        }\n                    }",
    "                    groups.forEachIndexed { index, group ->\n                        key(group.id) {\n                            val serverFlow = remember(group.id, mainViewModel) {\n                                mainViewModel.serversForGroup(group.id)\n                            }\n                            GroupTabItem(\n                                group = group,\n                                selected = index == selectedIndex,\n                                serverFlow = serverFlow,\n                                onClick = { onTabClick(index) }\n                            )\n                        }\n                    }\n                    StrongestConfigsTabItem(\n                        selected = strongestConfigsSelected,\n                        onClick = onStrongestConfigsClick,\n                    )",
    "GroupTabBar adds strongest-configs tab",
)
# Append the new tab item. Its styling follows the existing rounded group pills.
group_tabs.write_text(group_tabs.read_text(encoding="utf-8") + "\n\n@Composable\nprivate fun StrongestConfigsTabItem(\n    selected: Boolean,\n    onClick: () -> Unit,\n) {\n    val colors = MaterialTheme.colorScheme\n    val interaction = remember { MutableInteractionSource() }\n    Row(\n        modifier = Modifier\n            .clip(CircleShape)\n            .background(if (selected) colors.primary.copy(alpha = 0.16f) else Color.Transparent)\n            .selectable(\n                selected = selected,\n                role = Role.Tab,\n                interactionSource = interaction,\n                indication = LocalV2PlasTvFocusIndication.current,\n                onClick = onClick,\n            )\n            .padding(horizontal = 13.dp),\n        horizontalArrangement = Arrangement.Center,\n        verticalAlignment = Alignment.CenterVertically,\n    ) {\n        Text(\n            text = \"قوی‌ترین کانفیگ‌ها\",\n            style = MaterialTheme.typography.bodySmall,\n            fontWeight = FontWeight.SemiBold,\n            color = if (selected) colors.primary else colors.onSurfaceVariant,\n            maxLines = 1,\n            softWrap = false,\n            overflow = TextOverflow.Ellipsis,\n        )\n    }\n}\n", encoding="utf-8")
print("patched: strongest-configs tab item")

# 11) Add explicit all-group ping testing. The default group is included; each
# bulk request is still serialized through the existing TestRequests pipeline.
view_model = BASE / "MainViewModel.kt"
edit(
    view_model,
    "    fun reloadAllGroups(groupIds: List<String>) {\n        reloadJob?.cancel()\n        reloadJob = viewModelScope.launch(preloadDispatcher) {",
    "    fun reloadAllGroups(groupIds: List<String>): Job {\n        reloadJob?.cancel()\n        val job = viewModelScope.launch(preloadDispatcher) {",
    "reloadAllGroups returns a joinable job",
)
edit(
    view_model,
    "            order.forEachIndexed { index, groupId ->\n                ensureActive()\n                if (index > 0) delay(32)\n                updateGroupUi(groupId, loadGroup(groupId, forceRefresh = true))\n            }\n        }\n    }",
    "            order.forEachIndexed { index, groupId ->\n                ensureActive()\n                if (index > 0) delay(32)\n                updateGroupUi(groupId, loadGroup(groupId, forceRefresh = true))\n            }\n        }\n        reloadJob = job\n        return job\n    }",
    "reloadAllGroups stores and returns preload job",
)
old_test = """    fun testAllRealPing(onlyTcp: Boolean = false) {
        cancelAllPing()
        val groupId = uiState.value.selectedGroupId
        val servers = currentServers()
"""
new_test = """    fun testAllRealPing(onlyTcp: Boolean = false) {
        testAllRealPingForGroup(uiState.value.selectedGroupId, onlyTcp)
    }

    fun testAllRealPingForGroup(groupId: String, onlyTcp: Boolean = false) {
        cancelAllPing()
        val servers = mutableServerGroupState(groupId).value.servers
"""
edit(view_model, old_test, new_test, "testAllRealPing delegates to explicit group testing")

edit(
    view_model,
    "    fun updateSelectedGuid(guid: String) {",
    "    fun restoreSelectedGroupAndGuid(groupId: String, guid: String) {\n        if (_uiState.value.groups.none { it.id == groupId }) return\n        subscriptionIdChanged(groupId)\n        updateSelectedGuid(guid)\n    }\n\n    fun updateSelectedGuid(guid: String) {",
    "Smart Select can restore previous group and profile after failed VPN switch",
)

# 12) Observe actual download/upload values on each server card. A value is
# written only for the GUID that was actually connected during the measurement.
edit(
    server_path,
    "    val testResult = if (row.testDelayMillis == 0L) {\n        \"\"\n    } else {\n        stringResource(R.string.server_test_delay_value, row.testDelayMillis)\n    }",
    "    val testResult = if (row.testDelayMillis == 0L) {\n        \"\"\n    } else {\n        stringResource(R.string.server_test_delay_value, row.testDelayMillis)\n    }\n    val measuredSpeeds by V2PlasSpeedTestStore.results.collectAsStateWithLifecycle()\n    val measuredSpeed = measuredSpeeds[row.guid]",
    "server cards observe measured throughput results",
)


manifest = Path("V2rayNG/app/src/main/AndroidManifest.xml")
edit(
    manifest,
    """        <activity
            android:name=".ui.main.MainActivity"
""",
    """        <activity
            android:name=".ui.transfer.TransferActivity"
            android:exported="false"
            android:excludeFromRecents="true" />
        <activity
            android:name=".ui.main.MainActivity"
""",
    "register V2 Plas local transfer activity",
)

# 12) Smart Connect: provide a dedicated, opt-in diagnostics screen. The page
# only reads Android network capabilities and the user's existing V2rayNG
# preferences; it does not rewrite DNS/Fragment/IPv6/HTTP proxy configuration.
settings_activity = Path("V2rayNG/app/src/main/java/com/v2ray/ang/ui/settings/SettingsActivity.kt")
edit(
    settings_activity,
    "import androidx.compose.ui.Modifier\n",
    "import androidx.compose.ui.Modifier\nimport androidx.compose.ui.platform.LocalContext\n",
    "SettingsActivity Smart Connect navigation context",
)
edit(
    settings_activity,
    "    val scrollState = rememberScrollState()\n",
    "    val context = LocalContext.current\n    val scrollState = rememberScrollState()\n",
    "SettingsActivity Smart Connect navigation context state",
)
edit(
    settings_activity,
    "            CollapsiblePreferenceGroupHeader(\n                title = stringResource(R.string.title_ui_settings),",
    "            SettingsMenuItem(\n                title = \"هوشمندسازی اتصال\",\n                subtitle = \"تحلیل وضعیت شبکه و ممیزی تنظیمات اتصال\",\n                onClick = { context.startActivity(Intent(context, V2PlasSmartConnectActivity::class.java)) },\n            )\n            CollapsiblePreferenceGroupHeader(\n                title = stringResource(R.string.title_ui_settings),",
    "SettingsActivity adds Smart Connect entry",
)

# Register the new screen and give the Android Quick Settings tile its own
# monochrome V2 Plas identity.
manifest = Path("V2rayNG/app/src/main/AndroidManifest.xml")
edit(
    manifest,
    '        <activity\n            android:name=".ui.settings.SettingsActivity"\n            android:exported="false" />',
    '        <activity\n            android:name=".ui.settings.SettingsActivity"\n            android:exported="false" />\n        <activity\n            android:name=".ui.settings.V2PlasSmartConnectActivity"\n            android:exported="false" />',
    "register Smart Connect settings activity",
)
edit(
    manifest,
    '            android:name=".service.QSTileService"\n            android:exported="true"\n            android:foregroundServiceType="specialUse"\n            android:icon="@drawable/ic_stat_name"',
    '            android:name=".service.QSTileService"\n            android:exported="true"\n            android:foregroundServiceType="specialUse"\n            android:icon="@drawable/ic_v2plas_brand_monochrome"',
    "Quick Settings manifest service uses V2 Plas monochrome icon",
)

qs_tile = Path("V2rayNG/app/src/main/java/com/v2ray/ang/service/QSTileService.kt")
edit(
    qs_tile,
    "Icon.createWithResource(applicationContext, R.drawable.ic_stat_name)",
    "Icon.createWithResource(applicationContext, R.drawable.ic_v2plas_brand_monochrome)",
    "Quick Settings tile runtime uses V2 Plas monochrome icon",
)

notification_helper = Path("V2rayNG/app/src/main/java/com/v2ray/ang/helper/NotificationHelper.kt")
edit_all(
    notification_helper,
    ".setSmallIcon(R.drawable.ic_stat_name)",
    ".setSmallIcon(R.drawable.ic_v2plas_brand_monochrome)",
    "standard notification small icon uses V2 Plas brand mark",
)
notification_manager = Path("V2rayNG/app/src/main/java/com/v2ray/ang/handler/NotificationManager.kt")
for old_icon in ("R.drawable.ic_stat_name", "R.drawable.ic_stat_proxy", "R.drawable.ic_stat_direct"):
    edit_all(
        notification_manager,
        old_icon,
        "R.drawable.ic_v2plas_brand_monochrome",
        "foreground notification icon uses V2 Plas brand mark: " + old_icon,
    )



# 13) Smart Connect runtime guards. These operate only on the current runtime
# configuration and never overwrite the user's persistent MMKV preferences.
core_vpn_service = Path("V2rayNG/app/src/main/java/com/v2ray/ang/service/CoreVpnService.kt")
edit(
    core_vpn_service,
    "if (MmkvManager.decodeSettingsBool(AppConfig.PREF_IPV6_ENABLED) == true) {",
    "if (com.v2ray.ang.core.V2PlasSmartConnectEngine.effectiveIpv6Enabled(this, MmkvManager.decodeSettingsBool(AppConfig.PREF_IPV6_ENABLED), recordExecution = true)) {",
    "Smart Connect applies a fail-open IPv6 compatibility guard to the current VPN interface",
)

core_config_manager = Path("V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreConfigManager.kt")
edit(
    core_config_manager,
    "        resolveOutboundDomainsToHosts(v2rayConfig)\n",
    "        resolveOutboundDomainsToHosts(configContext.context, v2rayConfig)\n",
    "Smart Connect passes app context to outbound address-family selection",
)
edit(
    core_config_manager,
    "    private fun resolveOutboundDomainsToHosts(v2rayConfig: V2rayConfig) {\n",
    "    private fun resolveOutboundDomainsToHosts(context: Context, v2rayConfig: V2rayConfig) {\n",
    "Smart Connect resolver receives network context",
)
edit(
    core_config_manager,
    "        val preferIpv6 = MmkvManager.decodeSettingsBool(AppConfig.PREF_PREFER_IPV6) == true\n",
    "        val preferIpv6 = com.v2ray.ang.core.V2PlasSmartConnectEngine.effectivePreferIpv6(\n            context, MmkvManager.decodeSettingsBool(AppConfig.PREF_PREFER_IPV6), recordExecution = true\n        )\n",
    "Smart Connect keeps outbound IPv6 preference aligned with the actual VPN family",
)

# Smooth size changes in reusable settings cards and collapsible preference
# headers. The change is shared across settings/routing screens and does not
# introduce an always-running animation loop.
edit(
    settings_item,
    "import androidx.compose.foundation.clickable\n",
    "import androidx.compose.animation.animateContentSize\nimport androidx.compose.foundation.clickable\n",
    "shared settings rows import content-size animation",
)
edit(
    settings_item,
    "            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.20f), RoundedCornerShape(16.dp))\n",
    "            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.20f), RoundedCornerShape(16.dp))\n            .animateContentSize()\n",
    "shared settings cards animate content changes",
)
edit(
    settings_item,
    "            .border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.24f), RoundedCornerShape(14.dp))\n            .clickable { onExpandedChange(!expanded) }\n",
    "            .border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.24f), RoundedCornerShape(14.dp))\n            .animateContentSize()\n            .clickable { onExpandedChange(!expanded) }\n",
    "collapsible settings headers animate expansion",
)


# 13b) Validate Android's advisory HTTP proxy endpoint before applying it.
# The preference remains user-owned and is never rewritten by this runtime guard.
core_vpn_service = Path("V2rayNG/app/src/main/java/com/v2ray/ang/service/CoreVpnService.kt")
edit(
    core_vpn_service,
    """            if (MmkvManager.decodeSettingsBool(AppConfig.PREF_APPEND_HTTP_PROXY)) {
                builder.setHttpProxy(ProxyInfo.buildDirectProxy(LOOPBACK, SettingsManager.getHttpPort()))
            }""",
    """            val httpProxyPort = SettingsManager.getHttpPort()
            if (com.v2ray.ang.core.V2PlasSmartConnectEngine.effectiveHttpProxyEnabled(
                    this,
                    MmkvManager.decodeSettingsBool(AppConfig.PREF_APPEND_HTTP_PROXY) == true,
                    httpProxyPort,
                    recordExecution = true,
                )) {
                builder.setHttpProxy(ProxyInfo.buildDirectProxy(LOOPBACK, httpProxyPort))
            }""",
    "Smart Connect validates HTTP proxy port without changing the saved preference",
)

# Pass the app context through the resolved-outbound builder so a runtime-only
# Fragment guard can run after a proxy chain's dialerProxy graph is finalized.
core_config_manager = Path("V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreConfigManager.kt")
edit(
    core_config_manager,
    """            buildOutbounds(
                resolvedOutbound = spec,
                prepend = index == 0,""",
    """            buildOutbounds(
                resolvedOutbound = spec,
                context = configContext.context,
                prepend = index == 0,""",
    "CoreConfigManager passes context into resolved outbound construction",
)
edit(
    core_config_manager,
    """    private fun buildOutbounds(
        resolvedOutbound: CoreConfigContext.ResolvedOutbound,""",
    """    private fun buildOutbounds(
        resolvedOutbound: CoreConfigContext.ResolvedOutbound,
        context: Context,""",
    "CoreConfigManager buildOutbounds receives context",
)
edit(
    core_config_manager,
    """            CoreResolvedType.PROXYCHAIN -> handleProxyChainResolvedOutbound(
                resolvedOutbound = resolvedOutbound,""",
    """            CoreResolvedType.PROXYCHAIN -> handleProxyChainResolvedOutbound(
                resolvedOutbound = resolvedOutbound,
                context = context,""",
    "CoreConfigManager passes context to proxy-chain builder",
)
edit(
    core_config_manager,
    """    private fun handleProxyChainResolvedOutbound(
        resolvedOutbound: CoreConfigContext.ResolvedOutbound,""",
    """    private fun handleProxyChainResolvedOutbound(
        resolvedOutbound: CoreConfigContext.ResolvedOutbound,
        context: Context,""",
    "proxy-chain builder receives context",
)
edit(
    core_config_manager,
    """        val chainOutbounds = resolvedOutbound.resolvedProfiles
            .mapNotNull { convertProfile2Outbound(it) }
            .toMutableList()""",
    """        val chainEntries = resolvedOutbound.resolvedProfiles.mapNotNull { profile ->
            convertProfile2Outbound(profile)?.let { outbound -> outbound to profile }
        }
        val chainOutbounds = chainEntries.map { it.first }.toMutableList()""",
    "proxy-chain keeps profile identity paired with each built outbound",
)
edit(
    core_config_manager,
    """        for (i in 0 until chainOutbounds.size - 1) {
            chainOutbounds[i].ensureSockopt().dialerProxy = chainOutbounds[i + 1].tag
        }""",
    """        var fragmentGuardChecked = 0
        var fragmentGuardRemoved = 0
        val guardFragmentOnChain = V2PlasSmartConnectEngine.shouldGuardFragmentInProxyChain(context)
        for (i in 0 until chainOutbounds.size - 1) {
            val currentOutbound = chainOutbounds[i]
            currentOutbound.ensureSockopt().dialerProxy = chainOutbounds[i + 1].tag
            val sourceProfile = chainEntries[i].second
            val security = currentOutbound.streamSettings?.security
            if (guardFragmentOnChain && sourceProfile.finalMask.isNullOrBlank() &&
                (security == AppConfig.TLS || security == AppConfig.REALITY)
            ) {
                fragmentGuardChecked++
                if (removeAutomaticFragmentFromChainedOutbound(currentOutbound)) {
                    fragmentGuardRemoved++
                }
            }
        }
        if (fragmentGuardChecked > 0) {
            V2PlasSmartConnectEngine.recordFragmentChainGuard(
                context, fragmentGuardChecked, fragmentGuardRemoved
            )
        }""",
    "Smart Connect removes auto Fragment only from intermediate dialerProxy hops",
)
edit(
    core_config_manager,
    """    /**
     * Build and insert a policy-group entry and its balancer metadata.
     */""",
    """    /**
     * Remove only auto-generated TLS/REALITY Fragment and Noise masks from an
     * intermediate proxy-chain hop. This helper is called only when the source
     * profile has no user Final Mask JSON; unknown mask types are preserved.
     */
    private fun removeAutomaticFragmentFromChainedOutbound(
        outbound: V2rayConfig.OutboundBean,
    ): Boolean {
        val streamSettings = outbound.streamSettings ?: return false
        val currentMask = streamSettings.finalmask ?: return false
        val root = JsonUtil.parseString(JsonUtil.toJson(currentMask))
            ?.takeIf { it.isJsonObject }?.asJsonObject ?: return false
        var removed = false
        listOf("tcp", "udp").forEach { scope ->
            val current = root.get(scope)?.takeIf { it.isJsonArray }?.asJsonArray ?: return@forEach
            val retained = JsonArray()
            current.forEach { item ->
                val type = item.takeIf { it.isJsonObject }?.asJsonObject
                    ?.get("type")?.takeIf { it.isJsonPrimitive }?.asString
                val generatedMask = (scope == "tcp" && type == "fragment") ||
                    (scope == "udp" && type == "noise")
                if (generatedMask) {
                    removed = true
                } else {
                    retained.add(item)
                }
            }
            if (retained.size() == 0) root.remove(scope) else root.add(scope, retained)
        }
        if (removed) {
            streamSettings.finalmask = if (root.entrySet().isEmpty()) null else root
        }
        return removed
    }

    /**
     * Build and insert a policy-group entry and its balancer metadata.
     */""",
    "CoreConfigManager adds precise automatic Fragment mask sanitation",
)


# 14) Apply tested DNS resolver ordering to the actual generated Xray config.
# The runtime override is network-scoped, expires, and never changes MMKV values.
core_config_manager = Path("V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreConfigManager.kt")
edit(
    core_config_manager,
    """        val remoteDns = SettingsManager.getRemoteDnsServers()
        val domesticDns = SettingsManager.getDomesticDnsServers()""",
    """        val remoteDns = V2PlasSmartConnectEngine.effectiveDnsServers(
            configContext.context, "remote", SettingsManager.getRemoteDnsServers()
        )
        val domesticDns = V2PlasSmartConnectEngine.effectiveDnsServers(
            configContext.context, "domestic", SettingsManager.getDomesticDnsServers()
        )""",
    "Smart Connect applies network-scoped DNS ordering to the actual Xray config",
)

# Apply the Fragment policy after the source profile has been converted, so
# only auto-generated masks can be adapted and custom Final Mask JSON is intact.
edit(
    core_config_manager,
    """            CoreResolvedType.NORMAL -> handleNormalResolvedOutbound(
                resolvedOutbound = resolvedOutbound,
                prepend = prepend,""",
    """            CoreResolvedType.NORMAL -> handleNormalResolvedOutbound(
                resolvedOutbound = resolvedOutbound,
                context = context,
                prepend = prepend,""",
    "Smart Connect passes context to normal outbound construction",
)
edit(
    core_config_manager,
    """    private fun handleNormalResolvedOutbound(
        resolvedOutbound: CoreConfigContext.ResolvedOutbound,
        prepend: Boolean,""",
    """    private fun handleNormalResolvedOutbound(
        resolvedOutbound: CoreConfigContext.ResolvedOutbound,
        context: Context,
        prepend: Boolean,""",
    "normal outbound builder receives app context",
)
edit(
    core_config_manager,
    """        outbound.tag = resolvedOutbound.tag
        if (prepend) {""",
    """        outbound.tag = resolvedOutbound.tag
        V2PlasSmartConnectEngine.adaptAutomaticFragment(
            context, outbound, !profile.finalMask.isNullOrBlank()
        )
        if (prepend) {""",
    "Smart Connect adapts the generated normal outbound Fragment mask",
)
edit(
    core_config_manager,
    """        if (chainOutbounds.size == 1) {
            val outbound = chainOutbounds.first()
            outbound.tag = resolvedOutbound.tag""",
    """        if (chainOutbounds.size == 1) {
            val outbound = chainOutbounds.first()
            val sourceProfile = resolvedOutbound.resolvedProfiles.firstOrNull()
            if (sourceProfile != null) {
                V2PlasSmartConnectEngine.adaptAutomaticFragment(
                    context, outbound, !sourceProfile.finalMask.isNullOrBlank()
                )
            }
            outbound.tag = resolvedOutbound.tag""",
    "Smart Connect adapts a single-hop proxy-chain outbound",
)
edit(
    core_config_manager,
    """        if (fragmentGuardChecked > 0) {
            V2PlasSmartConnectEngine.recordFragmentChainGuard(
                context, fragmentGuardChecked, fragmentGuardRemoved
            )
        }""",
    """        val finalChainEntry = chainEntries.lastOrNull()
        if (finalChainEntry != null) {
            V2PlasSmartConnectEngine.adaptAutomaticFragment(
                context, finalChainEntry.first, !finalChainEntry.second.finalMask.isNullOrBlank()
            )
        }
        if (fragmentGuardChecked > 0) {
            V2PlasSmartConnectEngine.recordFragmentChainGuard(
                context, fragmentGuardChecked, fragmentGuardRemoved
            )
        }""",
    "Smart Connect adapts only the final eligible hop in a proxy chain",
)


# 15) Track the exact upstream and run bounded DNS optimization on connect/handover.
core_service_manager = Path("V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreServiceManager.kt")
edit(
    core_service_manager,
    "import android.net.ConnectivityManager\n",
    "import android.net.ConnectivityManager\nimport android.net.Network\n",
    "CoreServiceManager imports the underlying Network type",
)
edit(
    core_service_manager,
    """        launchCore(service, vpnInterface)
        startNetworkMonitor(service)""",
    """        launchCore(service, vpnInterface)
        startNetworkMonitor(service)
        registerSmartConnectSettingsReceiver(service)
        scheduleSmartConnectDnsOptimization(service)""",
    "Core start schedules opt-in DNS optimization after the service is ready",
)
edit(
    core_service_manager,
    "import kotlinx.coroutines.Dispatchers\n",
    "import kotlinx.coroutines.Dispatchers\nimport kotlinx.coroutines.Job\n",
    "CoreServiceManager imports Job for cancellable DNS work",
)
edit(
    core_service_manager,
    "    private var networkMonitor: NetworkMonitor? = null\n",
    """    private var networkMonitor: NetworkMonitor? = null
    private var smartConnectSettingsReceiver: BroadcastReceiver? = null
    @Volatile
    private var smartConnectUnderlyingNetwork: Network? = null
    @Volatile
    private var smartConnectDnsJob: Job? = null
    private val smartConnectDnsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun currentSmartConnectUnderlyingNetwork(): Network? = smartConnectUnderlyingNetwork
""",
    "CoreServiceManager exposes upstream and owns a cancellable DNS task",
)
edit(
    core_service_manager,
    """        networkMonitor?.unregister()
        networkMonitor = null
        currentVpnInterface = null""",
    """        unregisterSmartConnectSettingsReceiver(service)
        networkMonitor?.unregister()
        networkMonitor = null
        smartConnectDnsJob?.cancel()
        smartConnectDnsJob = null
        smartConnectUnderlyingNetwork = null
        currentVpnInterface = null""",
    "CoreServiceManager cancels background DNS work on stop",
)
edit(
    core_service_manager,
    "            onUnderlyingNetworksChanged = { networks -> serviceControl?.get()?.setUnderlyingNetworks(networks) },",
    """            onUnderlyingNetworksChanged = { networks ->
                val previous = smartConnectUnderlyingNetwork
                smartConnectUnderlyingNetwork = networks?.firstOrNull()
                serviceControl?.get()?.setUnderlyingNetworks(networks)
                if (previous == null && smartConnectUnderlyingNetwork != null) {
                    scheduleSmartConnectDnsOptimization(service)
                }
            },""",
    "Smart Connect receives the first upstream and starts DNS optimization",
)
edit(
    core_service_manager,
    """            LogUtil.i(AppConfig.TAG, "StartCore-Manager: Core reload finished")
            true""",
    """            LogUtil.i(AppConfig.TAG, "StartCore-Manager: Core reload finished")
            scheduleSmartConnectDnsOptimization(service, force = true)
            true""",
    "Core handover reload triggers new network-scoped DNS optimization",
)
edit(
    core_service_manager,
    """    /**
     * Restarts the core in place after the upstream network changed: the service, the notification
     * and the VPN interface all stay up, so nothing of this is visible.""",
    """    /**
     * Run a bounded, opt-in resolver optimization only when the tunnel is ready.
     * Remote resolvers are measured through the live local Xray SOCKS route and
     * Domestic resolvers through the exact upstream selected by NetworkMonitor.
     * Successful results are scoped to that physical network and cached for six hours.
     */
    private fun registerSmartConnectSettingsReceiver(service: Service) {
        if (smartConnectSettingsReceiver != null) return
        val action = service.packageName + ".action.V2PLAS_SMART_CONNECT_DNS_SETTINGS_CHANGED"
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (!isRunning()) return
                scheduleSmartConnectDnsOptimization(service, force = true)
            }
        }
        try {
            ContextCompat.registerReceiver(
                service, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED
            )
            smartConnectSettingsReceiver = receiver
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Smart Connect: unable to register settings receiver", e)
        }
    }

    private fun unregisterSmartConnectSettingsReceiver(service: Service) {
        val receiver = smartConnectSettingsReceiver ?: return
        smartConnectSettingsReceiver = null
        try {
            service.unregisterReceiver(receiver)
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "Smart Connect: unable to unregister settings receiver", e)
        }
    }

    private fun scheduleSmartConnectDnsOptimization(service: Service, force: Boolean = false) {
        if (!V2PlasSmartConnectEngine.isDnsOptimizationEnabled(service)) {
            smartConnectDnsJob?.cancel()
            smartConnectDnsJob = null
            return
        }
        if (!force && smartConnectDnsJob?.isActive == true) return
        smartConnectDnsJob?.cancel()
        smartConnectDnsJob = smartConnectDnsScope.launch {
            try {
                delay(2_500L)
                if (!isRunning() || !V2PlasSmartConnectEngine.isDnsOptimizationEnabled(service)) return@launch

                var retries = 0
                while (retries < 5 && V2PlasSmartConnectEngine.currentPhysicalNetwork(service) == null) {
                    delay(1_000L)
                    retries++
                    if (!isRunning() || !V2PlasSmartConnectEngine.isDnsOptimizationEnabled(service)) return@launch
                }

                val remote = SettingsManager.getRemoteDnsServers()
                val domestic = SettingsManager.getDomesticDnsServers()
                val fingerprint = V2PlasSmartConnectEngine.currentPhysicalNetworkFingerprint(service)
                if (fingerprint == null) {
                    V2PlasSmartConnectEngine.recordDnsOptimizationAttempt(
                        service, false, "شبکهٔ بالادستی دقیق برای بهینه‌سازی خودکار DNS مشخص نشد؛ ترتیب اصلی حفظ شد."
                    )
                    return@launch
                }
                if (remote.isEmpty() && domestic.isEmpty()) {
                    V2PlasSmartConnectEngine.recordDnsOptimizationAttempt(
                        service, false, "هیچ Remote یا Domestic DNS پیکربندی‌شده‌ای برای آزمایش وجود ندارد؛ ترتیب فعلی حفظ شد."
                    )
                    return@launch
                }
                if (!V2PlasSmartConnectEngine.needsDnsOptimization(service, remote, domestic)) return@launch

                val result = V2PlasSmartConnectDnsProbe.optimize(service, remote, domestic)
                if (!isRunning() || !V2PlasSmartConnectEngine.isDnsOptimizationEnabled(service)) return@launch
                val stored = result.success && result.networkFingerprint == fingerprint &&
                    V2PlasSmartConnectEngine.saveDnsOptimization(
                        service, remote, domestic, result.remoteServers, result.domesticServers,
                        result.networkFingerprint, result.summary
                    )
                if (stored) {
                    LogUtil.i(AppConfig.TAG, "Smart Connect: DNS optimization stored for the current upstream")
                } else {
                    val reason = if (result.networkFingerprint != fingerprint) {
                        result.summary + " شبکه هنگام ثبت نتیجه تغییر کرد؛ ترتیب اصلی حفظ شد."
                    } else result.summary
                    V2PlasSmartConnectEngine.recordDnsOptimizationAttempt(service, false, reason)
                    LogUtil.w(AppConfig.TAG, "Smart Connect: DNS optimization was not stored: $reason")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                V2PlasSmartConnectEngine.recordDnsOptimizationAttempt(
                    service, false, "بهینه‌سازی خودکار DNS کامل نشد؛ تنظیمات ذخیره‌شده تغییر نکردند."
                )
                LogUtil.e(AppConfig.TAG, "Smart Connect: automatic DNS optimization failed", e)
            }
        }
    }

    /**
     * Restarts the core in place after the upstream network changed: the service, the notification
     * and the VPN interface all stay up, so nothing of this is visible.""",
    "CoreServiceManager adds the bounded automatic DNS optimizer",
)


# 16) V2 Plas tunnel: screen, settings entry, runtime-only config rewrite and
# "connected" reported only after traffic really passed through the tunnel.
tunnel_manager = Path("V2rayNG/app/src/main/java/com/v2ray/ang/core/CoreServiceManager.kt")
edit(
    tunnel_manager,
    """        val guid = MmkvManager.getSelectServer() ?: error("No server selected")
        val config = MmkvManager.decodeServerConfig(guid) ?: error("Failed to decode server config")

        LogUtil.i(AppConfig.TAG, "StartCore-Manager: Starting core loop for ${config.remarks}")
        val result = CoreConfigManager.getV2rayConfig(service, guid)
        LogUtil.d(AppConfig.TAG, result.content)
        if (!result.status) {
            error(result.errorMessage.ifBlank { "Failed to get V2Ray config" })
        }

        currentConfig = config
        var tunFd = vpnInterface?.fd ?: 0
        val dialerMode = BrowserDialerMode.from(config.browserDialerMode)
""",
    """        val aetherOnly = V2PlasAether.enabled &&
            V2PlasAether.mode == V2PlasAetherCore.ONLY_AETHER
        val guid = MmkvManager.getSelectServer()
        if (guid.isNullOrBlank() && !aetherOnly) error("No server selected")
        val config = if (aetherOnly) null else guid?.let { MmkvManager.decodeServerConfig(it) }
        if (!aetherOnly && guid != null && config == null) error("Failed to decode server config")
        val resultContent = if (aetherOnly) {
            Utils.readTextFromAssets(service, "v2ray_config_with_tun.json")
                ?: error("Missing asset: v2ray_config_with_tun.json")
        } else {
            val result = CoreConfigManager.getV2rayConfig(service, guid!!)
            if (!result.status) error(result.errorMessage.ifBlank { "Failed to get V2Ray config" })
            result.content
        }
        LogUtil.i(AppConfig.TAG, "StartCore-Manager: Starting core loop for ${config?.remarks ?: "Aether only"}")
        LogUtil.d(AppConfig.TAG, resultContent)

        currentConfig = config
        var tunFd = vpnInterface?.fd ?: 0
        val dialerMode = config?.browserDialerMode?.let { BrowserDialerMode.from(it) }
""",
    "Aether-only mode can start without a selected V2 Plas profile",
)
edit(
    tunnel_manager,
    "        currentConfig = config\n",
    "        val runtimeConfig = V2PlasTunnel.applyForConnect(service, guid.orEmpty(), resultContent)\n        currentConfig = config\n",
    "tunnel rewrites only the runtime configuration",
)
edit(
    tunnel_manager,
    "coreController.startLoop(result.content, tunFd)",
    "coreController.startLoop(runtimeConfig, tunFd)",
    "core starts with the tunnel configuration",
)

# Nullable profile references are expected in Aether-only mode. Keep all
# remaining profile metadata reads null-safe in the generated CoreServiceManager.
edit_optional(
    tunnel_manager,
    "config.browserDialerMode",
    "config?.browserDialerMode ?: 0",
    "keep browser dialer mode access safe when no profile is selected",
)
edit_optional(
    tunnel_manager,
    "config.remarks",
    'config?.remarks.orEmpty()',
    "keep profile label access safe when no profile is selected",
)

# Regression guard: the Aether-only path has no ProfileItem. Keep quota
# monitoring conditional on a real profile and fail the patch before Gradle
# if a future edit reintroduces an unsafe nullable access.
generated_core = tunnel_manager.read_text(encoding="utf-8")
safe_quota_start = "config?.let { FreeQuotaServiceMonitor.start(it.subscriptionId) }"
unsafe_quota_start = "FreeQuotaServiceMonitor.start(config.subscriptionId)"
if safe_quota_start not in generated_core or unsafe_quota_start in generated_core:
    sys.exit("ERROR: free quota monitor must be null-safe for Aether-only mode")
print("validated: free quota monitor is skipped when no V2 Plas profile is selected")
edit(
    Path("V2rayNG/app/src/main/java/com/v2ray/ang/ui/main/MainActivity.kt"),
    """        if (mainViewModel.uiState.value.selectedGuid.isNullOrEmpty()) {
            toast(R.string.title_file_chooser)
            return
        }
""",
    """        val aetherOnly = com.v2ray.ang.core.V2PlasAether.enabled &&
            com.v2ray.ang.core.V2PlasAether.mode == com.v2ray.ang.core.V2PlasAetherCore.ONLY_AETHER
        if (mainViewModel.uiState.value.selectedGuid.isNullOrEmpty() && !aetherOnly) {
            toast(R.string.title_file_chooser)
            return
        }
""",
    "allow Aether-only start without a selected profile",
)


edit(
    tunnel_manager,
    """        if (!isReload) {
            MessageHelper.sendMsg2UI(service, AppConfig.MSG_STATE_START_SUCCESS, "")
        }""",
    """        if (!isReload) {
            V2PlasTunnel.confirmStart(
                probe = { url -> coreController.measureDelay(url) },
                onSuccess = { MessageHelper.sendMsg2UI(service, AppConfig.MSG_STATE_START_SUCCESS, "") },
                onFailure = { message ->
                    MessageHelper.sendMsg2UI(service, AppConfig.MSG_STATE_START_FAILURE, message)
                    serviceControl?.get()?.stopService()
                },
            )
        }""",
    "report connected only after the tunnel passes traffic",
)
edit(
    tunnel_manager,
    """                    if (isRunning()) {
                        MessageHelper.sendMsg2UI(serviceControl.getService(), AppConfig.MSG_STATE_RUNNING, "")""",
    """                    if (isRunning() && !V2PlasTunnel.verifying) {
                        MessageHelper.sendMsg2UI(serviceControl.getService(), AppConfig.MSG_STATE_RUNNING, "")""",
    "an unverified tunnel is not reported as running",
)
edit(
    tunnel_manager,
    "    fun stopCoreLoop(): Boolean {\n",
    "    fun stopCoreLoop(): Boolean {\n        V2PlasTunnel.onCoreStop()\n",
    "stopping the service cancels tunnel verification",
)
edit(
    Path("V2rayNG/app/src/main/java/com/v2ray/ang/ui/settings/SettingsActivity.kt"),
    "            CollapsiblePreferenceGroupHeader(\n                title = stringResource(R.string.title_ui_settings),",
    "            SettingsMenuItem(\n                title = \"تونل V2 Plas\",\n                subtitle = \"IP تمیز و تونل زنجیره‌ای\",\n                onClick = { context.startActivity(Intent(context, V2PlasTunnelActivity::class.java)) },\n            )\n            SettingsMenuItem(\n                title = \"مسیریاب هوشمند V2 Plas\",\n                subtitle = \"پیدا کردن خودکار مسیر باز\",\n                onClick = { context.startActivity(Intent(context, V2PlasRouterActivity::class.java)) },\n            )\n            SettingsMenuItem(\n                title = \"موتور شبکهٔ داخلی\",\n                subtitle = \"اتصال با MASQUE و WireGuard\",\n                onClick = { context.startActivity(Intent(context, V2PlasAetherActivity::class.java)) },\n            )\n            SettingsMenuItem(\n                title = \"تونل Tor\",\n                subtitle = \"Tor همراه کانفیگ\",\n                onClick = { context.startActivity(Intent(context, V2PlasTorActivity::class.java)) },\n            )\n            CollapsiblePreferenceGroupHeader(\n                title = stringResource(R.string.title_ui_settings),",
    "SettingsActivity adds the tunnel entry",
)
edit(
    Path("V2rayNG/app/src/main/AndroidManifest.xml"),
    '        <activity\n            android:name=".ui.settings.SettingsActivity"\n            android:exported="false" />',
    '        <activity\n            android:name=".ui.settings.SettingsActivity"\n            android:exported="false" />\n        <activity\n            android:name=".ui.settings.V2PlasTunnelActivity"\n            android:exported="false" />\n        <activity\n            android:name=".ui.settings.V2PlasRouterActivity"\n            android:exported="false" />\n        <activity\n            android:name=".ui.settings.V2PlasAetherActivity"\n            android:exported="false" />\n        <activity\n            android:name=".ui.settings.V2PlasTorActivity"\n            android:exported="false" />\n        <service\n            android:name="org.torproject.jni.TorService"\n            android:exported="false"\n            android:process=":tor" />',
    "register tunnel activity",
)
edit(
    BASE / "MainViewModel.kt",
    "            is MainServiceEvent.StateStartFailure -> {\n",
    "            is MainServiceEvent.StateStartFailure -> {\n                com.v2ray.ang.core.V2PlasTunnel.startFailures++\n                if (com.v2ray.ang.core.V2PlasAether.enabled) com.v2ray.ang.core.V2PlasAether.note(\"failure: ${event.message}\")\n",
    "a failed start clears the connecting indicator",
)


# Tor tunnel: the official Guardian Project build from Maven Central, run in its own process.
edit(
    Path("V2rayNG/app/build.gradle.kts"),
    "    implementation(libs.gson)\n",
    "    implementation(libs.gson)\n    implementation(\"info.guardianproject:tor-android:0.4.9.18.1\")\n",
    "add the Tor library",
)


# 17) Aether core: pinned source built as an in-process shared library, with a V2 Plas JNI adapter.
# packaged as a native library so Android extracts it as an executable.
# Aether is built from its pinned source as a shared library by the workflow.
# No standalone executable is downloaded or launched.

