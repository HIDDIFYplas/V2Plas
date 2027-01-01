#!/usr/bin/env python3
"""Install the seasonal visual layer without changing the approved V2 Plas UI."""
from pathlib import Path
import shutil
import sys

ROOT = Path(__file__).resolve().parents[1]
APP = Path("V2rayNG/app/src/main")
KT = APP / "java/com/v2ray/ang/ui/main"
RES = APP / "res/drawable-nodpi"


def replace_once(source: str, old: str, new: str, label: str) -> str:
    count = source.count(old)
    if count != 1:
        raise SystemExit(f"ERROR: seasonal theme anchor '{label}' expected once, found {count}")
    return source.replace(old, new, 1)


def main() -> None:
    try:
        default_theme = int((ROOT / "themes/theme.txt").read_text(encoding="utf-8").strip())
    except (OSError, ValueError):
        raise SystemExit("ERROR: themes/theme.txt must contain an integer from 0 to 3")
    if default_theme not in range(4):
        raise SystemExit("ERROR: themes/theme.txt supports only 0, 1, 2, or 3")

    theme_path = KT / "SeasonTheme.kt"
    if not theme_path.is_file():
        raise SystemExit(f"ERROR: {theme_path} is missing; overlay copy did not run")
    theme = theme_path.read_text(encoding="utf-8")
    theme = replace_once(theme, "private const val BUILD_DEFAULT_THEME = __V2PLAS_DEFAULT_THEME__",
                          f"private const val BUILD_DEFAULT_THEME = {default_theme}", "build default theme")
    theme_path.write_text(theme, encoding="utf-8")

    RES.mkdir(parents=True, exist_ok=True)
    assets = ("v2plas_bg_xmas.webp", "v2plas_bg_nowruz.webp", "v2plas_blossom.webp",
              "v2plas_hat.webp", "v2plas_holly.webp")
    for name in assets:
        source = ROOT / "themes/assets" / name
        # GitHub uploads may preserve WebP backgrounds with a trailing .jpg extension.
        # Accept that source filename while installing the canonical drawable name.
        if not source.is_file() and name.endswith(".webp"):
            jpg_source = ROOT / "themes/assets" / f"{name}.jpg"
            if jpg_source.is_file():
                source = jpg_source
        if not source.is_file() or source.stat().st_size < 100:
            raise SystemExit(f"ERROR: seasonal asset is missing or empty: {source}")
        shutil.copy2(source, RES / name)

    app_path = KT / "V2PlasApp.kt"
    app = app_path.read_text(encoding="utf-8")
    app = replace_once(
        app,
        "    TrackLiveStats(uiState.isRunning, isFreeSelected, freeSettings, stats, freeLimitCallback)\n",
        "    TrackLiveStats(uiState.isRunning, isFreeSelected, freeSettings, stats, freeLimitCallback)\n\n"
        "    // Theme delivery is independent from app navigation and connection actions.\n"
        "    LaunchedEffect(uiState.isRunning) {\n"
        "        while (true) {\n"
        "            SeasonTheme.refresh(uiState.isRunning)\n"
        "            delay(5L * 60L * 1000L)\n"
        "        }\n"
        "    }\n",
        "theme refresh loop",
    )
    app = replace_once(app, "    Box(modifier = cardModifier) {\n",
                       "    Box(modifier = cardModifier.seasonDecor(22.dp)) {\n",
                       "glass cards seasonal edge decoration")
    app = replace_once(
        app,
        "                .clickable(\n"
        "                    interactionSource = smartConnectInteraction,\n"
        "                    indication = LocalV2PlasTvFocusIndication.current,\n"
        "                ) {\n"
        "                    context.startActivity(Intent(context, com.v2ray.ang.ui.settings.V2PlasSmartConnectActivity::class.java))\n"
        "                },\n",
        "                .clickable(\n"
        "                    interactionSource = smartConnectInteraction,\n"
        "                    indication = LocalV2PlasTvFocusIndication.current,\n"
        "                ) {\n"
        "                    context.startActivity(Intent(context, com.v2ray.ang.ui.settings.V2PlasSmartConnectActivity::class.java))\n"
        "                }\n"
        "                .seasonDecor(14.dp, small = true, accent = true),\n",
        "Smart Connect lightning seasonal decoration",
    )
    app = replace_once(app, "                    onClick = onTransfer,\n                ),\n",
                       "                    onClick = onTransfer,\n                )\n"
                       "                .seasonDecor(14.dp, small = true),\n",
                       "transfer shortcut seasonal decoration")
    app = replace_once(app, "                    onClick = onHotspotShare,\n                ),\n",
                       "                    onClick = onHotspotShare,\n                )\n"
                       "                .seasonDecor(14.dp, small = true),\n",
                       "VPN sharing shortcut seasonal decoration")
    app = replace_once(app, "                    ) { menuOpen = true },\n",
                       "                    ) { menuOpen = true }\n"
                       "                    .seasonDecor(14.dp, small = true),\n",
                       "home menu seasonal decoration")
    app = replace_once(
        app,
        "                connected = isRunning,\n            )\n        }\n    }\n}\n\n@Composable\nprivate fun RunningRing",
        "                connected = isRunning,\n            )\n        }\n"
        "        SeasonPowerDecor(Modifier.fillMaxSize().graphicsLayer {\n"
        "            scaleX = buttonScale\n            scaleY = buttonScale\n        })\n"
        "    }\n}\n\n@Composable\nprivate fun RunningRing",
        "power ring seasonal decor without altering power action",
    )
    app = replace_once(
        app,
        "private fun SpaceBackground(modifier: Modifier = Modifier, animated: Boolean = true) {\n"
        "    val stars = remember {\n",
        "private fun SpaceBackground(modifier: Modifier = Modifier, animated: Boolean = true) {\n"
        "    val theme = SeasonTheme.current\n"
        "    if (theme == SeasonTheme.CHRISTMAS || theme == SeasonTheme.NOWRUZ) {\n"
        "        Image(\n"
        "            painter = painterResource(if (theme == SeasonTheme.CHRISTMAS) R.drawable.v2plas_bg_xmas else R.drawable.v2plas_bg_nowruz),\n"
        "            contentDescription = null,\n"
        "            contentScale = androidx.compose.ui.layout.ContentScale.Crop,\n"
        "            alignment = Alignment.TopCenter,\n"
        "            modifier = modifier,\n"
        "        )\n"
        "        SeasonParticles(modifier = modifier, animated = animated)\n"
        "        return\n"
        "    }\n"
        "    val stars = remember {\n",
        "seasonal background selection",
    )
    app = replace_once(
        app,
        "        }\n    }\n}\n\n@Composable\nprivate fun PowerButton",
        "        }\n    }\n"
        "    if (theme == SeasonTheme.SNOW) SeasonParticles(modifier = modifier, animated = animated)\n"
        "}\n\n@Composable\nprivate fun PowerButton",
        "snow particles over the original star background",
    )
    app_path.write_text(app, encoding="utf-8")

    topbar_path = KT / "MainTopBar.kt"
    topbar = topbar_path.read_text(encoding="utf-8")
    topbar = replace_once(
        topbar,
        ".clickable(interactionSource = interaction, indication = LocalV2PlasTvFocusIndication.current, onClick = onClick),\n",
        ".clickable(interactionSource = interaction, indication = LocalV2PlasTvFocusIndication.current, onClick = onClick)\n"
        "            .seasonDecor(12.dp, small = true),\n",
        "toolbar icon seasonal decoration",
    )
    topbar = replace_once(
        topbar,
        "                onClick()\n            },\n        contentAlignment = Alignment.Center,\n",
        "                onClick()\n            }\n            .seasonDecor(12.dp, small = true),\n"
        "        contentAlignment = Alignment.Center,\n",
        "speed test icon seasonal decoration",
    )
    topbar_path.write_text(topbar, encoding="utf-8")

    app_check = app_path.read_text(encoding="utf-8")
    topbar_check = topbar_path.read_text(encoding="utf-8")
    if ".seasonPress(" in app_check or ".seasonPress(" in topbar_check:
        raise SystemExit("ERROR: theme must not alter original touch animations")
    if "SeasonPowerDecor(" not in app_check or "IP خروجی" not in app_check:
        raise SystemExit("ERROR: original power decor insertion or exit IP UI could not be verified")
    if app_check.count("SeasonTheme.refresh(uiState.isRunning)") != 1:
        raise SystemExit("ERROR: theme refresh integration did not install exactly once")

    print(f"Seasonal theme layer installed (default theme {default_theme}).")
    print(f"Copied {len(assets)} seasonal assets into {RES}.")
    print("Original layout, button callbacks, settings, connection logic, and touch animations are preserved.")


if __name__ == "__main__":
    main()
