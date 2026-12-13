<div align="center">

<img src="docs/banner.jpg" alt="V sky — Powerful, Stable, Free" width="100%" />

# V sky

**Powerful · Stable · Free**

A smart Android Config Changer & network diagnostic client built with **Kotlin**, **Jetpack Compose (Material 3 Glass)**, and **Xray-core**.

[English](README.md) | [فارسی](README.fa.md)

![Platform](https://img.shields.io/badge/Platform-Android%207.0%2B%20(API%2024%2B)-818CF8?style=flat-square)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.10-A5B4FC?style=flat-square)
![UI](https://img.shields.io/badge/UI-Jetpack%20Compose%20M3-C4B5FD?style=flat-square)
![Core](https://img.shields.io/badge/Core-Xray%20v26.12.11-F6A86E?style=flat-square)
![Languages](https://img.shields.io/badge/Languages-7%20Built--in-7DD3FC?style=flat-square)
![License](https://img.shields.io/badge/License-All%20Rights%20Reserved%20(View--Only)-FB7185?style=flat-square)

</div>

---

> [!CAUTION]
> **STRICT VIEW-ONLY SOURCE LICENSE — ALL RIGHTS RESERVED**
>
> This repository is published **strictly for public viewing**. Copying, cloning for reuse, imitating or adapting the code, architecture, UI/UX patterns, or assets, modifying, building derivative applications, or redistributing any part of this project (in source or binary form) is **strictly prohibited** without prior written permission from the author (**Dev Qissy**). See [LICENSE](LICENSE) for full legal terms.

> [!WARNING]
> **PERSONAL PROJECT & LEGAL DISCLAIMER**
>
> **V sky** is strictly an independent **personal project** developed for technical exploration and learning. It is **not** created with the intent to violate, bypass, or oppose the laws, regulations, or policies of any country, government, institution, organization, or association.
>
> - Users are **strongly advised NOT to install or use this application** in any country, network, or circumstance where the use of VPN, proxy, or tunneling tools is restricted or prohibited.
> - **The developer (`Dev Qissy`) assumes zero responsibility or liability** for how users choose to use this software, for any third-party configurations used with it, or for any legal, regulatory, or network consequences resulting from user activity. Every user is solely responsible for ensuring compliance with all applicable laws in their jurisdiction.

---

## What V sky Is (and Is NOT)

**V sky is strictly a client-side Config Changer and network routing/diagnostics tool — NOT a VPN or proxy service provider.**

- V sky does **not** own, rent, operate, control, or guarantee any VPN or proxy servers.
- All user-imported configurations (Exclusive Mode) and public community configurations (Free Mode) belong entirely to third-party server operators or public repository maintainers.
- **No Miracles**: As long as an ISP provides degraded or low-quality underlying connectivity, no intermediary routing client can magically surpass the physical/network limits of the user's ISP connection.

---

## Core Capabilities

| Category | Capabilities |
| :--- | :--- |
| **Multi-Protocol Support** | `VLESS` (Reality, XHTTP/SplitHTTP, WebSocket, gRPC, HTTPUpgrade, TCP), `VMess`, `Trojan`, `Shadowsocks`, `Hysteria2` (with `salamander` obfs & bandwidth controls), `WireGuard` (with optional UDP noise), `SOCKS5`, `HTTP`, and `Custom Xray JSON` (with automatic TUN inbound injection) |
| **Dual Operation Modes** | **Exclusive Mode**: Manage personal configs & subscription links with optional automatic failover.<br>**Free Mode**: Parallel race-to-first-working server selection from public GitHub pools + automatic **3-server hot-standby pool** verified in the background for fast drop-free failover |
| **Real Ping & Adaptive Engine** | Double-sample end-to-end HTTP 204 delay (`gstatic.com/generate_204`), TCP handshake latency, jitter measurement, composite quality scoring, adaptive TLS fragmentation presets (`AUTO`, `BALANCED`, `AGGRESSIVE`, `EXTREME_SNI`, `CUSTOM`), and circuit-breaker cooldowns |
| **DNS Guard** | RFC-1035 wire-level DNS poisoning scanner comparing system DNS against DoH/DoT resolvers, FakeDNS (`198.18.0.0/15`), UDP-53 leak blocking, DoH/DoT/Clean-IP presets (Cloudflare, Google, Quad9, AdGuard, AliDNS), and split domestic DNS routing |
| **CDN Clean IP Scanner** | Scans Cloudflare CIDR ranges and injects low-latency clean IPs automatically for CDN-backed profiles |
| **Hotspot VPN Sharing** | Optional LAN HTTP (`:10809`) and SOCKS5 (`:10808`) proxy sharing over Mobile Hotspot (disabled by default) with live tunnel reload and automatic hotspot IP detection |
| **Split Tunneling** | Dedicated searchable **App Picker** screen (`All Apps`, `Bypass Selected`, `Only Selected`) |
| **System Integration** | Quick Settings Tile (`VSkyTileService`) with custom lunar icons, minimal active-config notification, and dedicated English System Logs viewer with Copy & Clear actions |
| **Interface & Localization** | Dynamic Cosmic Twilight-to-Night Material 3 Glass UI with animated shooting stars, vertical Rising-Moon slide/tap connect switch, fixed LTR layout, and **7 languages** (`English`, `فارسی`, `Español`, `简体中文`, `हिन्दी`, `العربية`, `Русский`) auto-detected from device locale with Settings override priority |

---

## System Architecture

V sky follows a layered, reactive Android architecture built around Kotlin Coroutines + `StateFlow`, a dedicated foreground `VpnService`, and native `Xray-core` execution via `libv2ray.aar`.

```mermaid
flowchart TD
    subgraph UI["Presentation Layer (Jetpack Compose M3 Glass)"]
        Main["MainActivity + Glass Drawer"]
        Home["HomeScreen (Moon Switch, Mode Toggle, Quick Ping, Notice Dialog)"]
        Configs["ConfigsScreen (Add/Sub, Batch Ping, Auto-Switch)"]
        DnsUI["DnsGuardScreen (Poisoned DNS Audit & Presets)"]
        SettingsUI["SettingsScreen + AppPickerScreen (Split Tunnel, Hotspot, Clean IP, Language)"]
        LogsUI["LogsScreen (English System Telemetry)"]
        Tile["VSkyTileService (Quick Settings Tile)"]
    end

    subgraph State["State & Local Storage"]
        VM["VSkyViewModel (Reactive UI State & Actions)"]
        Repo["VSkyRepository (Local JSON Files + SharedPreferences)"]
        VpnState["VpnStateHolder (Live Connection, Speed, Ping, Standby State)"]
        Locale["LocaleHelper (7-Language Auto-Detect + Fixed LTR)"]
    end

    subgraph Core["Core Network & Routing Engine"]
        Parser["ConfigParser (Multi-Protocol URI, Base64, JSON)"]
        Builder["XrayConfigBuilder (TUN, DoH/DoT, FakeDNS, Fragment, UDP Noise, LAN Proxy)"]
        Ping["RealPingEngine (Double-Sample Real Delay, Jitter, Adaptive DPI Probe)"]
        Switcher["SmartConfigEngine (Parallel Racing, Quality Score, Circuit Breaker)"]
        FreePool["FreeConfigPoolManager (Public GitHub Aggregators + 3-Standby Pool)"]
        DnsGuard["PoisonedDnsDetector + DnsWireCodec (RFC-1035 Comparison)"]
        CleanIP["CleanIpScanner (Cloudflare CIDR Latency Probe)"]
        SubMgr["SubscriptionManager (Resilient DoH/DoT Subscription Fetcher)"]
        Hotspot["HotspotHelper (SoftAP / Tethering Interface IP Detector)"]
    end

    subgraph Runtime["Android VPN & Native Core"]
        VpnSvc["VSkyVpnService (Android VpnService, IPv4/IPv6 TUN, NetworkCallback)"]
        Xray["Xray-core via libv2ray.aar (Native TUN Loop, Stats, Outbounds)"]
        LanProxy["Optional LAN Proxy Inbounds (0.0.0.0:10809 HTTP / :10808 SOCKS5)"]
    end

    UI --> VM
    Tile --> VpnSvc
    VM --> Repo
    VM --> VpnState
    VM --> Core
    Main --> Locale
    VM --> VpnSvc
    VpnSvc --> Builder
    VpnSvc --> Switcher
    VpnSvc --> FreePool
    VpnSvc --> DnsGuard
    VpnSvc --> Xray
    Xray --> LanProxy
    SettingsUI --> Hotspot
```

### Module Structure

```text
app/src/main/java/com/devqissy/vsky/
├── MainActivity.kt               # Single-activity Compose host, BackHandler, VPN/notification permissions
├── VSkyApp.kt                    # Application entry point & Xray-core 32-byte XUDP environment init
├── core/
│   ├── cdn/CleanIpScanner.kt     # Cloudflare CIDR detection & clean IP latency scanner
│   ├── dns/
│   │   ├── DnsWireCodec.kt       # Lightweight RFC-1035 binary DNS packet encoder/decoder
│   │   └── PoisonedDnsDetector.kt# System vs DoH/DoT poisoning detection & auto-remediation
│   ├── free/FreeConfigPoolManager.kt # Third-party GitHub pool fetcher, race-to-connect & 3-standby manager
│   ├── ping/RealPingEngine.kt    # Real HTTP-204 ping, TCP probe, jitter, quality score & speed test
│   ├── protocol/
│   │   ├── ConfigParser.kt       # Parser/serializer for VLESS, VMess, Trojan, SS, Hy2, WG, SOCKS, HTTP, JSON
│   │   └── XrayConfigBuilder.kt  # Generates full Xray JSON (TUN, FakeDNS, Fragment, Routing, LAN Proxy)
│   ├── subscription/SubscriptionManager.kt # Subscription downloader with DoH/DoT DNS fallback & usage header parsing
│   └── switcher/SmartConfigEngine.kt       # Candidate ranking, parallel racing & circuit-breaker failover
├── data/VSkyRepository.kt        # Local-only persistence (vsky_profiles.json, vsky_subs.json, vsky_settings.json, prefs)
├── model/                        # AppSettings, VpnProfile, Subscription, Protocol & mode enums
├── service/
│   ├── VSkyVpnService.kt         # Foreground VpnService, IPv4/IPv6 TUN builder, live reload, health monitor
│   ├── VSkyTileService.kt        # Android Quick Settings Tile controller
│   └── VpnRuntimeState.kt        # Live connection state & traffic telemetry holder
├── ui/
│   ├── VSkyViewModel.kt          # ViewModel orchestrating UI state, batch pings, DNS audits & startup notice
│   ├── components/               # CosmicHorizonBackground, CosmicSlideSwitch, GlassComponents, GlassDrawer
│   ├── screens/                  # HomeScreen, ConfigsScreen, DnsGuardScreen, SettingsScreen, AppPickerScreen, LogsScreen
│   └── theme/                    # Material 3 Cosmic Twilight & Lunar Starlight color palette & typography
└── util/
    ├── HotspotHelper.kt          # Detects active hotspot/tethering IPv4 interface for LAN sharing
    └── LocaleHelper.kt           # Device-locale detection, Settings override priority & script-aware font mapping
```

---

## Hotspot VPN Sharing (LAN Proxy)

V sky includes an **optional** feature that lets other devices connected to your phone's Mobile Hotspot (laptops, tablets, other phones, consoles) route traffic through V sky's active tunnel **without requiring root access**.

- **Default State**: **Disabled (`OFF`)** by default. When disabled, Xray's local proxy listeners bind strictly to loopback (`127.0.0.1`), inaccessible from external devices.
- **How It Works**:
  1. Go to **Settings -> Hotspot VPN Sharing** and toggle **Share Active Config over Hotspot (LAN Proxy)** ON.
  2. `XrayConfigBuilder` switches the proxy inbound listener from `127.0.0.1` to `0.0.0.0`, exposing:
     - **HTTP Proxy**: `<Hotspot-IP>:10809`
     - **SOCKS5 Proxy**: `<Hotspot-IP>:10808`
  3. If a VPN tunnel is already active, `VSkyVpnService` triggers a seamless live reload (`ACTION_RELOAD_ACTIVE`) to apply the new inbound binding immediately.
  4. `HotspotHelper` inspects active network interfaces (`ap*`, `swlan*`, `softap*`, `rndis*`, `wlan1`/`wlan2`, `tether*`, `usb*`, or `192.168.43.x` / `192.168.42.x` / `192.168.49.x` / `192.168.137.x`) to display your exact hotspot proxy address with one-tap copy (falling back to `192.168.43.1` if hotspot is not yet turned on).
- **Client Device Setup**:
  1. Turn on your Android phone's **Mobile Hotspot** and connect the second device to it.
  2. Connect V sky to an active configuration (Exclusive or Free mode).
  3. On the connected device's Wi-Fi settings, set **Proxy -> Manual**:
     - **Host / Server**: the IP displayed in V sky Settings (typically `192.168.43.1`)
     - **Port**: `10809` (for HTTP proxy) or `10808` (if the client supports SOCKS5)

> [!IMPORTANT]
> **Hotspot Security Notice**: The LAN proxy runs with `noauth` for ease of use across local client devices. Only keep **Hotspot VPN Sharing** enabled on a private, password-protected personal hotspot — disable it when connected to public or untrusted Wi-Fi networks.

---

## Third-Party Free Config Sources & Liability

When **Free Mode** is selected, V sky automatically fetches publicly available configurations from independent, third-party GitHub aggregator repositories (with automatic `cdn.jsdelivr.net` mirror fallback if raw GitHub endpoints are unreachable), tests them via real end-to-end ping, connects to the fastest working node, and keeps up to **3 verified standby configs** ready in memory for instant failover.

### Curated Public Sources Used in Free Mode

| Pool | Repository | Public Source Feed (with jsDelivr Mirror) |
| :---: | :--- | :--- |
| **Pool 1** | [mahsanet/MahsaFreeConfig](https://github.com/mahsanet/MahsaFreeConfig) | `main/mci/sub_1.txt` |
| **Pool 2** | [mahsanet/MahsaFreeConfig](https://github.com/mahsanet/MahsaFreeConfig) | `main/mtn/sub_1.txt` |
| **Pool 3** | [Au1rxx/free-vpn-subscriptions](https://github.com/Au1rxx/free-vpn-subscriptions) | `main/output/v2ray-base64.txt` |
| **Pool 4** | [itsyebekhe/PSG](https://github.com/itsyebekhe/PSG) | `main/subscriptions/xray/mix` |
| **Pool 5** | [barry-far/V2ray-Config](https://github.com/barry-far/V2ray-Config) | `main/Splitted-By-Protocol/vless.txt` |
| **Pool 6** | [mahdibland/V2RayAggregator](https://github.com/mahdibland/V2RayAggregator) | `master/Eternity` |

> [!NOTE]
> **Third-Party Provider Responsibility**:
> - V sky is **only a Config Changer client**, not a VPN/proxy provider or server operator.
> - All free configurations originate exclusively from the third-party public repositories listed above (and all Exclusive configurations are supplied directly by the user).
> - **Uptime, speed, data handling, privacy policies, terms of service, and legal responsibilities associated with any configuration or remote server belong strictly to the respective configuration/server provider — never to V sky or its developer.**
> - Public free proxies should never be assumed private; avoid transmitting sensitive personal or financial credentials over untrusted third-party nodes.

---

## Privacy & Android Permissions

- **Zero Developer Telemetry**: V sky has no backend analytics server, no crash-reporting tracker, no ads, and no account system. All configs, subscriptions, settings, and system logs are stored strictly locally on the user's device.
- **Permissions Used**:
  - `INTERNET` & `ACCESS_NETWORK_STATE`: Establishing tunnels, testing latency, auditing DNS, and fetching subscriptions/pools.
  - `BIND_VPN_SERVICE`: Creating the local Android TUN interface via `VSkyVpnService`.
  - `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_SPECIAL_USE`: Keeping the active VPN tunnel alive reliably in the background with a persistent status notification.
  - `POST_NOTIFICATIONS`: Displaying active connection status in the Android notification shade (Android 13+).
  - `QUERY_ALL_PACKAGES`: Listing installed apps inside the local **App Picker** screen for Split Tunneling (never uploaded or shared anywhere).

---

## Technical Stack & Project Reference

| Component | Details |
| :--- | :--- |
| **Language & UI** | Kotlin `2.2.10`, Jetpack Compose (BOM `2026.02.01`), Material 3 |
| **Android SDK** | `minSdk 24` (Android 7.0), `targetSdk 36`, `compileSdk 37.1`, Java 11 |
| **Core Engine** | `Xray-core` via `AndroidLibXrayLite` (`libv2ray.aar` v26.12.11 — fetched externally via `scripts/fetch-core.ps1`, not stored in Git) |
| **Networking & Serialization** | OkHttp `4.12.0`, Gson `2.11.0`, Kotlin Coroutines `1.10.2` |
| **Typography** | `Changa One` (brand hero) & `Vazirmatn` (UI & multilingual legibility) |
| **Supported Languages** | English (default fallback), Persian (`fa`), Spanish (`es`), Simplified Chinese (`zh-CN`), Hindi (`hi`), Arabic (`ar`), Russian (`ru`) |

---

## License & Copyright

**Copyright © 2026 [Dev Qissy](https://github.com/DevQissy). All Rights Reserved.**

This project is released under a **Strict Proprietary View-Only Source License** ([LICENSE](LICENSE)):

- **Permitted**: Viewing and reading the source code directly on GitHub.
- **Prohibited**: Copying, reproducing, imitating/pattern-copying, modifying, compiling for distribution, rebranding, creating derivative works, or redistributing any part of the source code, UI, assets, or binaries without explicit written permission from **Dev Qissy**.
