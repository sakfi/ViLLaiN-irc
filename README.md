<div align="center">

<img src="docs/assets/villain-irc-logo.png" alt="ViLLaiN Irc Logo" width="250" />

# ViLLaiN Irc Android

**Once a ViLLaiN, always a ViLLaiN — a modern native Kotlin + Jetpack Compose IRC client & active channel defense suite for Android.**

[![Release](https://img.shields.io/github/v/release/sakfi/ViLLaiN-irc?display_name=tag&style=flat-square&color=00E5FF)](https://github.com/sakfi/ViLLaiN-irc/releases)
[![Total Downloads](https://img.shields.io/github/downloads/sakfi/ViLLaiN-irc/total?style=flat&label=Downloads&color=e11d48)](https://github.com/sakfi/ViLLaiN-irc/releases)
[![Build & Release](https://img.shields.io/github/actions/workflow/status/sakfi/ViLLaiN-irc/release.yml?branch=main&label=Release%20CI&style=flat-square)](https://github.com/sakfi/ViLLaiN-irc/actions/workflows/release.yml)
[![CI](https://img.shields.io/github/actions/workflow/status/sakfi/ViLLaiN-irc/ci.yml?branch=main&label=Build%20%26%20Tests&style=flat-square)](https://github.com/sakfi/ViLLaiN-irc/actions/workflows/ci.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.x-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Android](https://img.shields.io/badge/Android-API%2027%E2%80%9337-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/)
[![License](https://img.shields.io/badge/License-MIT-blue?style=flat-square)](LICENSE)

</div>

---

## Overview & Architecture

**ViLLaiN Irc** ports the core power-user workflows, OLED aesthetic, and active channel protection of the classic Windows `ViLLaiN mIRC` distribution into a fast, zero-bloat, 100% native Android application built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Hilt**, **Ktor**, and **Room**.

Targeting **Android 17 (API 37)** (`minSdk = 27`, Android 9+), the app uses adaptive Material 3 `WindowSizeClass` layouts — providing swipeable drawers and sheets on phones (`< 600dp`) and permanent sidebars on tablets, foldables, and DeX (`>= 600dp`).

### Multi-Module Gradle Structure

```text
ViLLaiN-irc/
├── app/                # Adaptive M3 OLED shell, modular state holders, @ApplicationScope LiveBufferStore, ForegroundService, Hilt DI
├── core/
│   ├── irc/            # Ktor TCP/TLS sockets (SO_KEEPALIVE/TCP_NODELAY), IRCv3 CAP/SASL, 45s/20s keepalive watchdog, IAL/IBL, DCC
│   ├── formatting/     # mIRC control-code renderer (Ctrl+K 0–99, Hex, B/U/I/R/O) & Auto-Color engine
│   ├── scripting/      # Native Kotlin defense suite, slash-aliases & .mrc/.ini/.spo runtime interpreter
│   └── storage/        # Room v4 SQLite + stripped FTS4, event-driven batched logger & retention pruning, DataStore, Keystore vault, SAF
└── feature/
    ├── chat/           # Swipeable buffers, right-side IME-aware Nicklist drawer, unread badges, role-aware Nick/Channel sheets, FTS search
    └── defense/        # Live @UDS_Radar threat dashboard, module toggles & active timed-ban manager
```

---

## Key Features

- **Full IRCv3 & Doze-Proof Persistent Background Engine:**
  - Pure-Kotlin Ktor TCP/TLS sockets (`SO_KEEPALIVE` + `TCP_NODELAY`) with multi-line IRCv3 `CAP LS 302`, 400-byte chunked **SASL PLAIN**, 512-byte RFC line splitting, Keystore-backed NickServ Auto-ID, silent post-`JOIN` `WHO` (IAL) / `MODE +b` (IBL) syncing, and token-bucket anti-flood pacing.
  - Sticky Android `ForegroundService` (`remoteMessaging|dataSync`) with reference-counted `PARTIAL_WAKE_LOCK` + `WifiLock` per active server, `ConnectivityManager.NetworkCallback` Wi-Fi ↔ 5G handover recovery (`onLost` → `onAvailable`), 45-second idle `PING :keepalive` / 20-second stalled-socket watchdog, and one-tap battery optimization exemption.
- **Modular UI State, Drawer Context Menus, Strict PM Isolation & Right-Side Nicklist:**
  - `@ApplicationScope` singleton `LiveBufferStore` preserves live channel & PM state across app switches and notification taps (`singleTop` + `onNewIntent`) while keeping rejoined `#`/`&` channels fresh and hydrating PM conversation logs from Room v4, backed by modular state holders and leaf `collectAsStateWithLifecycle()` hosts.
  - Strict PM buffer event isolation routes third-party `QUIT`/`NICK`/`JOIN`/`PART`/`KICK`/`MODE`/`TOPIC` notices exclusively to `#`/`&` member channels—never leaking into open PM windows—with peer-only PM notices and seamless `renamePmBuffer` migration on peer nick change.
  - Left-drawer long-press context menus (`Whois`, `Ignore / Defense`, `Clear Buffer Logs`, `Close PM`, `Part & Close Channel`, `Reconnect / Disconnect`, `Remove Server`), unread PM counter badges + tappable in-channel notices, IME viewport-shrink auto-scroll, and a persistent right-side slide-in `ChannelNicklistPanel` with right-edge swipe-to-open/dismiss, auto-close on PM open, nick filtering, and `imePadding()`.
  - Role-aware Material 3 action sheets dynamically adapting across **Regular User**, **Channel OP (`%` / `@` / `&` / `~`)**, and **IRCop / Network Admin** privilege tiers (`WHOIS`, `Query`, `Op/Deop`, `Kick`, `Ban`, `Kick+Ban`, `Lockdown`, and Oper controls).
- **V-Colors Studio (`V-Colors` Native Auto-Color & Macro Engine):**
  - Cross-client mIRC formatting engine (`Ctrl+K` 99-color palette, `0x04` 6-digit Hex RGB, Bold, Italic, Underline, Strikethrough, Reverse, Reset) with global `ActiveColorContext` restoration (zero mid-line `\u000F` breaks on desktop mIRC / web clients), IME-safe caret-code affix editing (`^K`/`^B`/`^U`), and 400-byte UTF-8 IRC safety fallback.
  - **91-preset catalog** (`6` algorithmic transformers + `85` curated static decorative frames with continuous `,BG` backgrounds), Normal color/affix builder, live-rank channel nick auto-wrapper, **80 toggleable Classic IRC & BDCHAT/Banglish emotion shortcuts**, `/testcolor` local preview, and a 4-tab Material 3 `VColorsStudioSheet` with a composer palette toggle.
  - Backed by **28 automated test suites (173 unit tests, including 44 in `:app`)** plus Compose UI and Robolectric service lifecycle coverage, and a resilient in-app GitHub Releases updater with explicit API headers and zero-rate-limit `HTTP 403`/`429` redirect fallback.
- **Native mIRC Script Importer & Runtime Interpreter:**
  - Storage Access Framework (SAF) importer for `.mrc`, `.ini`, `.spo`, `servers.ini`, `control.ini`, `users.ini`, `whitelist.txt`, `badnick.txt`, `banpatterns.txt`, and `kick_msgs.txt`.
  - Hardware-backed **Android Keystore (`EncryptedSharedPreferences`)** credential vault — legacy plaintext credentials are never imported or bundled.
- **`@UDS_Radar` Active Defense & Timed Ban Suite:**
  - Sliding-window flood, repeat spam, CTCP flood, join/part cycle, invite/ad link blocker, and Bangla/English leetspeak profanity normalizer with deterministic `0–100` heuristic threat scoring and bounded TTL/capacity caches.
  - 8-hex hostmask token banning, Bad Nick Join Kicker, PM Spam Auto-Ban, Clone Scanner (`/clonescan`, `/clonekill`), Auto-Op, Nick Mimic, and coroutine-scheduled auto-unban watchdog.
- **Zero-Lag Room v4 Logging & Passive/Reverse DCC:**
  - Event-driven batched logger writing to Room v4 SQLite + stripped-text FTS4 with automatic 30-day / 50k-row retention pruning and 1-tap SAF daily `.log` export.
  - Outbound **DCC GET** and CGNAT-safe **Passive/Reverse DCC SEND** with private/loopback SSRF filtering, idle I/O timeouts, upload ACK draining, and `MediaStore` (`Downloads/ViLLaiN-mIRC/`) storage enforcing `mirc.ini`'s dangerous-extension blocklist.

---

## Quick Start & User Guide

Download the latest signed APK from [vircbd.vercel.app](https://vircbd.vercel.app/) or [GitHub Releases](https://github.com/sakfi/ViLLaiN-irc/releases). **BDCHAT** (`irc.bdchat.com:6667` with automatic `6667 → 7000 → 9000` failover and `#bangladesh` auto-join) is pre-configured out of the box.

### Step 1 — Set Your Nickname & Identity
1. Open the side navigation drawer (tap **☰** at the top-left or swipe from the left edge) and tap **Settings**.
2. Expand **Connection & Network → Default Identity**.
3. Update **Nickname**, **Alt Nickname**, **Ident / Username**, and **Real Name**, then tap **Save**.
4. *(Optional)* To customize your disconnect message, open **Settings → Message & History → Quit Message** (and **Part Message**).
5. **Instant Change:** While connected, type `/nick YourNewNick` in any chat input bar to switch nicknames immediately.

### Step 2 — Add & Connect to a Server (e.g., BDCHAT)
1. Open **Settings → Connection & Network → Manage Servers & Networks**.
2. Tap **BDCHAT** to edit the pre-loaded profile, or tap **Add** (**Add IRC Server**) to create a new network:
   - **Network (e.g. BDCHAT):** `BDCHAT`
   - **Display Name:** `BDCHAT`
   - **Host (e.g. irc.bdchat.com):** `irc.bdchat.com`
   - **Port (6667 / 7000 / 9000 TCP • 6697 TLS):** `6667` (BDCHAT automatically fails over `6667 → 7000 → 9000` on timeout; toggle **Use TLS/SSL** for `6697` on TLS networks)
   - **Nickname:** Optional per-server override
   - **Auto-Identify on Connect:** Toggle on to select **NickServ Identify** (default **Service Nick**: `NickServ`) or **IRCv3 SASL**, then enter your **Account / Nick (Optional)** and **Password** (stored in hardware-encrypted Android Keystore `CredentialVault` and masked in raw logs).
3. Tap **Save**, return to the side drawer, and tap **Join** next to your server to connect (tap **Drop** to disconnect).

### Step 3 — Join Channels & Auto-Join
- **Per-Server Auto-Join:** Inside **Settings → Connection & Network → Manage Servers & Networks → Edit IRC Server**, add comma-separated rooms under **Auto-Join Channels** (e.g. `#bangladesh, #friends, #vip secretkey`) or use **Quick add #channel [key]**.
- **Manual Join:** Type `/join #bangladesh` (or `/j #channel [key]`) in the chat bar at any time.

### Essential IRC Commands

| Command | Alias | Description | Example |
|---|---|---|---|
| `/nick <NewNick>` | — | Change your active nickname immediately | `/nick Vill_BD` |
| `/join <#channel> [key]` | `/j` | Join a channel (with optional `+k` key) | `/join #bangladesh` |
| `/part [#channel] [reason]` | `/p` | Leave the current or specified channel | `/part #bangladesh brb` |
| `/msg <target> <text>` | — | Send a private message or service command | `/msg NickServ IDENTIFY mypass` |
| `/whois <nick>` | `/w` | Inspect a user's hostmask, channels, and server | `/whois ViLLaiN` |
| `/query <nick>` | `/q` | Open a private message (PM) buffer tab | `/query ViLLaiN` |
| `/quit [reason]` | — | Disconnect from the active server | `/quit Goodnight!` |

---

## Build & Installation

### Prerequisites

- **JDK 17** (or JDK 21)
- **Android SDK** with Platform **37** (`android-37.0`) and Build-Tools **37.0.0**

### Clone & Build

```bash
git clone https://github.com/sakfi/ViLLaiN-irc.git
cd ViLLaiN-irc

# Run all unit tests
./gradlew testDebugUnitTest --no-daemon

# Build Debug APK
./gradlew assembleDebug --no-daemon

# Build R8-minified Release APK
./gradlew assembleRelease --no-daemon
```

### Install on Android

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or download pre-built APKs directly from the [GitHub Releases](https://github.com/sakfi/ViLLaiN-irc/releases) page.

---

## Credits & Author

- **Author:** **SakFi (`ViLLaiN`)**
- **GitHub Profile:** [https://github.com/sakfi](https://github.com/sakfi)
- **Repository:** [https://github.com/sakfi/ViLLaiN-irc](https://github.com/sakfi/ViLLaiN-irc)
