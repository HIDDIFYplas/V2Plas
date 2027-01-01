# Third-party notices

## Circular country flag artwork

V2 Plas bundles circular country flag artwork from [HatScripts/circle-flags](https://github.com/HatScripts/circle-flags), distributed under the MIT License. The GitHub Actions build downloads the SVG artwork and converts it into local Android drawable PNG resources. Flags are bundled into the APK; the application does not request flag images at runtime.

The upstream project describes itself as a collection of circular SVG country flags and identifies the project license as MIT. See the upstream repository for the complete license text and attribution.

## Tor (tor-android)

The Tor tunnel uses `info.guardianproject:tor-android:0.4.9.18.1` from Maven Central
(Guardian Project, 3-clause BSD), which contains Tor (The Tor Project, 3-clause BSD),
libevent, OpenSSL, zlib, zstd and the Tor GeoIP data. https://github.com/guardianproject/tor-android

## lyrebird (Tor bridges)

obfs4, meek and Snowflake transports, built from source by the workflow at commit
`fc105a03c0e0` with Aether's `pt-build.sh`; its license files are packaged in the APK
under `assets/licenses/`. The default bridge lines are the Tor Project's public ones.
https://gitlab.torproject.org/tpo/anti-censorship/pluggable-transports/lyrebird

## Aether core

V2 Plas links the Aether v2.5.0 core as a native shared library through its published C ABI; it does not bundle or launch the standalone Aether application or CLI executable. The source is checked out from the official `CluvexStudio/Aether` repository at commit `88393a60b4976f334446ce59f125fa7426fa4ec7` (tag `v2.5.0`), patched only for the documented V2 Plas Fragment behavior by `overlay/patch_aether_fragment.py`, and rebuilt for Android ARM ABIs during CI. The Aether core is licensed under AGPL-3.0-only.

- Source: https://github.com/CluvexStudio/Aether/tree/v2.5.0
- License: https://github.com/CluvexStudio/Aether/blob/v2.5.0/LICENSE
- Trademark policy: https://github.com/CluvexStudio/Aether/blob/main/TRADEMARK.md

The name and logo of Aether are trademarks of CluvexStudio. Source-code licensing does not grant trademark permission; public distribution under the Aether name requires prior written permission from the project maintainers.
