# Threshold (Android skeleton)

Kotlin + Jetpack Compose. Open the folder in Android Studio (Koala or newer) and sync; Studio creates the Gradle wrapper.

## What is done
- Link and subscription parsing: vless, vmess, trojan, ss (`model/LinkParser.kt`)
- QR scanning via ZXing, paste from clipboard, server list kept in SharedPreferences
- `ThresholdVpnService`: VPN permission, TUN interface, start and stop
- `core/XrayConfig.kt`: builds an Xray JSON config from a server (TLS, Reality, WS, gRPC)

## What is left: connecting the core
`core/XrayEngine.kt` is a stub. The data path is:
apps -> TUN -> tun2socks -> SOCKS 127.0.0.1:10808 -> Xray -> server

1. Put an Xray AAR (for example libv2ray from 2dust/AndroidLibXrayLite) into `app/libs/`.
2. Add a tun2socks library (for example hev-socks5-tunnel, JNI) that reads from the TUN fd.
3. Fill in `XrayEngine.start()` and `stop()`; keep the `Engine` interface.
4. Core sockets must bypass the tunnel: either `protect(fd)` or `addDisallowedApplication` (already set).

Alternative: sing-box via `libbox`, which can take over TUN itself. Then replace `XrayConfig` with a sing-box config.

## Next steps
Subscription URL download with auto-update, ping test, per-app routing, IPv6, notification, DataStore instead of SharedPreferences.

Not compiled yet: the project was written without Android SDK access.

## Happ-style features (added)
- Subscriptions by URL: `Net.fetch` reads `profile-title`, `subscription-userinfo` (traffic, expiry), `profile-update-interval`; auto-refresh on launch when due; tap a group header to refresh
- Deeplink `threshold://add/<subscription URL>` (add more `<data android:scheme="...">` lines in the manifest for other schemes)
- URL or QR with a subscription link is fetched automatically; plain links and base64 go to the «Вручную» group
- TCP ping for all servers, «Лучший» picks the fastest
- Split tunneling: app picker, applied in `ThresholdVpnService` through `addDisallowedApplication`

Not done: routing modes («Мимо РФ», «Заблокированное») need geosite/geoip rules in `XrayConfig`; background auto-update (WorkManager); `routing` and `announce` provider headers.

## Xray core
CI downloads `libv2ray.aar` (2dust/AndroidLibXrayLite, the same core as v2rayNG) into `app/libs`. `XrayEngine` calls it by reflection, so any version compiles.
The VPN service hands Xray the TUN descriptor; the config uses Xray's built-in `tun` inbound (no separate tun2socks).
If connecting fails, the error text on the main screen names the missing method or the Xray config error.

## Updates and platforms
- Debug builds are signed with the fixed key `app/threshold.keystore` (password `threshold`), so every new APK installs over the previous one. versionCode follows the GitHub run number.
- Android TV: leanback launcher entry and banner, D-pad focus ring, QR button hidden when there is no camera.
- Apple platforms (iOS, macOS, tvOS) need a separate SwiftUI + NetworkExtension project and an Apple Developer account; not included.

## Performance, notifications, Reality
- CI builds a release APK (R8 + resource shrinking, same signing key); falls back to debug if release fails. Parsed links are cached, pings run on a thread pool, the timer recomposes alone.
- VLESS + Reality (pbk, sid, sni, fp, spx, flow=xtls-rprx-vision), TLS (alpn, fp), transports tcp, ws, grpc, httpupgrade, xhttp. The server list shows e.g. VLESS + REALITY.
- Ongoing notification with live timer and a Disconnect button; alerts when a subscription expires within 3 days or traffic passes 90%. Quick Settings tile toggles the VPN.

## Keys and selection
- Parsed: vless, vmess (JSON and URI), trojan, ss (SIP002, legacy, 2022), socks, wireguard, hysteria2/hy2, tuic (parsed only; Xray cannot run it), full Xray JSON configs and arrays of them.
- Selected server is stored by a stable id and restored after restarts and subscription refreshes; picking another server while connected reconnects at once.
- Notification: server name as the title, "Подключено", live timer, Disconnect action.

## More keys
- Transports: kcp, h2/http, tcp with HTTP header; ws early data (ed), grpc authority, xhttp extra, TLS ech, Reality mldsa65Verify (pqv).
- sing-box JSON subscriptions (vless, vmess, trojan, shadowsocks, socks, hysteria2) are converted to standard keys.
- Not runnable by Xray: TUIC, Hysteria v1, ShadowsocksR, Clash YAML, encrypted happ://crypt links. The app says why.

## Cyberpunk look
- Neon palettes (4 accents, dark and light), cut-corner panels, monospace type, glow, CRT scanlines, rotating HUD ring while connected.
- Home screen wallpaper: drawn presets (synthwave, city), or your own photo (copied into app storage, EXIF-rotated), dimming slider.

## Home, smart features, Material 3
- UI built from Material 3 components (NavigationBar, ModalBottomSheet, FilterChip, SegmentedButton, ListItem, Cards) in a neon cyberpunk scheme; Material You accent on Android 12+.
- Home: favourites quick switch + full list sheet, live speed graph (Xray stats), IP / DNS / IPv6 indicators and "bypass active" status, split tunneling (all / except / only), Games and Streaming profiles, speed test with and without VPN, IP check.
- Smart: auto-connect rules (Wi-Fi, mobile, network restored, app launch), soft kill switch (watchdog, traffic blocked while the core reconnects) and a link to system Always-on VPN with lockdown (hard), multihop, autoselect by ping, ad/tracker blocking.
- Traffic: big remaining value, forecast, daily usage bars, low-traffic alerts, connection history, export and QR sharing, home-screen widget, notification actions (Disconnect, Next server).

## Quiet dark neon
Near-black flat surfaces with hairline outlines and a very faint accent tint at the top. One neon accent, used only for state: power button, status, ping and speed, active controls. No scanlines, rotating rings, cut corners or all-caps. Monospace only for numbers (timer, ping, speed, IP). Wallpapers are off by default; the built-in ones (Horizon, Skyline) are muted and follow the accent.

## Home polish
Readable server name with a protocol badge instead of the raw config line; coloured, labelled protection statuses (IP hidden / DNS in tunnel / IPv6 protected); remaining traffic as the hero number with a thick gradient bar and a highlighted forecast; segmented controls with a filled, softly glowing active segment; shorter split-tunnel captions and a prominent "choose apps" action; primary "Speed test" and secondary "Check IP"; tighter vertical rhythm; custom Servers tab icon.

## Disconnect and a lighter home screen
- VPN teardown: the core is stopped on a worker thread with a 4 s limit, then the service closes its own TUN descriptor and the copy handed to the core, so Android no longer keeps the VPN "active" after the power button.
- Home shows only essentials: status, power button, ping and speed, server, one protection line, one subscription card, one parameters row. Modes and split tunneling open in a sheet; pills, IP check and speed test live in the protection dialog; the daily usage chart opens from the subscription card.

## Distribution and polish
- Splash screen (androidx splashscreen), first-run welcome, app shortcut "Вкл/выкл VPN", haptic feedback on the power button, cross-fade between tabs, predictive back, version 1.0.<build>.
- Speed: server list cached with derivedStateOf, reflection lookups cached, baseline profile (+ profileinstaller), R8 release build.
- In-app updates from the GitHub release (Settings, Приложение) and an install sheet for Downloader by AFTVnews: direct link `https://github.com/bradsy2/threshold/releases/latest/download/Threshold.apk`, QR, a place for an aftv.news short code, step-by-step instructions. The repository must be public for TV downloads and the update check.

## Faster connect
Core library is loaded in the background at app start and initialised once per process; no waiting for a core that is not running; the UI shows "Подключение…" with a spinner at once; autoselect reuses pings younger than two minutes (and refreshes them shortly after launch); ping timeout 1.2 s.
## Downloader code
Set `Release.DL_CODE` in `model/Updater.kt` to the digits of your aftv.news short link (it points at the permanent `latest/download/Threshold.apk` URL, so it never changes between builds).

## Xray config layout
Newer Xray cores removed `vnext` / `servers`; configs now use flat `settings`. The service tries the flat layout first and falls back to the legacy one for older cores. The install sheet has a "check link" button that tests the APK link as an anonymous client (a private repository gives 404 to Downloader).

## IP check and the tile
IP lookups ask Cloudflare trace, ipwho.is and ipify at once (first answer wins, 3.5-4.5 s timeouts), run for "without VPN" and "through VPN" in parallel, and fetch reputation flags afterwards. The Quick Settings tile opens Threshold on a tap and on a long press (setting in Приложение to make a tap switch the VPN instead).

## Mobile networks
Removed the 4 KB per-connection buffer cap and QUIC sniffing; MTU is automatic (1400 on mobile, 1500 on Wi-Fi); the core is restarted and the VPN's underlying network updated when the physical network changes; two DNS servers; optional core-side DNS (cache, IPv4 only). Operator-side throttling or blocking of the server address cannot be fixed by the client: pick another server or transport.

## IP / DNS / IPv6 check removed
The protection card, the leak pills and the IP check dialog are gone, and nothing queries IP services on connect any more. The speed test moved to Settings, Приложение.

## Home trimmed, updates
Home ends with the subscription card; modes and split tunneling moved to the top of Settings. In-app update: banner with a progress bar on Home when a newer build exists, Settings, Приложение, "Проверить обновление"; a failed check now explains why (404 = private repository).
