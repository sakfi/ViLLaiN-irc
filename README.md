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
├── app/                # Application shell, Hilt DI, ForegroundService, adaptive Material 3 OLED UI
├── core/
│   ├── irc/            # Ktor TCP/TLS sockets, IRCv3 CAP/SASL, IAL/IBL tracker, flood pacer, DCC
│   ├── formatting/     # mIRC control-code renderer (Ctrl+K 0–99, Hex, B/U/I/R/O) & Auto-Color engine
│   ├── scripting/      # Native Kotlin defense suite, slash-aliases & .mrc/.ini/.spo runtime interpreter
│   └── storage/        # Room SQLite + FTS, 300ms batched logger, DataStore, Keystore vault, SAF importer
└── feature/
    ├── chat/           # Swipeable buffer tabs, unread markers, role-aware Nick/Channel sheets, FTS search
    └── defense/        # Live @UDS_Radar threat dashboard, module toggles & active timed-ban manager
```

---

## Key Features

- **Full IRCv3 & Persistent Background Engine:**
  - Pure-Kotlin Ktor TCP/TLS sockets with IRCv3 `CAP LS 302`, **SASL PLAIN**, Keystore-backed NickServ Auto-ID, automatic `WHO` (IAL) and `MODE +b` (IBL) syncing, and token-bucket anti-flood pacing.
  - Sticky Android `ForegroundService` (`remoteMessaging`) with `ConnectivityManager` Wi-Fi ↔ 5G handoff recovery, exponential backoff reconnect, and a 60-second `PING`/`PONG` lag watchdog.
- **Role-Aware Channel & Nick Action Sheets:**
  - Context-sensitive Material 3 action sheets dynamically adapting across **Regular User**, **Channel OP (`%` / `@` / `&` / `~`)**, and **IRCop / Network Admin** privilege tiers (`WHOIS`, `Query`, `Op/Deop`, `Kick`, `Ban`, `Kick+Ban`, `Lockdown`, and Oper controls).
- **ViLLaiN Auto-Color Engine & Macro Studio:**
  - Complete mIRC formatting renderer (`Ctrl+K` 99-color palette, `0x04` 6-digit Hex RGB, Bold, Italic, Underline, Strikethrough, Reverse, Reset).
  - **90+ decorative presets**, normal color/affix builder, nick auto-wrappers, and emotion shortcuts.
- **Native mIRC Script Importer & Runtime Interpreter:**
  - Storage Access Framework (SAF) importer for `.mrc`, `.ini`, `.spo`, `servers.ini`, `control.ini`, `users.ini`, `whitelist.txt`, `badnick.txt`, `banpatterns.txt`, and `kick_msgs.txt`.
  - Hardware-backed **Android Keystore (`EncryptedSharedPreferences`)** credential vault — legacy plaintext credentials are never imported or bundled.
- **`@UDS_Radar` Active Defense & Timed Ban Suite:**
  - Sliding-window flood, repeat spam, CTCP flood, join/part cycle, invite/ad link blocker, and Bangla/English leetspeak profanity normalizer with deterministic `0–100` heuristic threat scoring.
  - 8-hex hostmask token banning, Bad Nick Join Kicker, PM Spam Auto-Ban, Clone Scanner (`/clonescan`, `/clonekill`), Auto-Op, Nick Mimic, and coroutine-scheduled auto-unban watchdog.
- **Zero-Lag Logging & Passive/Reverse DCC:**
  - Incoming messages buffer through a Kotlin `Channel` and batch-insert into Room SQLite + FTS every `300ms` (or `50` messages) on `Dispatchers.IO`, with 1-tap SAF daily `.log` export.
  - Outbound **DCC GET** and CGNAT-safe **Passive/Reverse DCC SEND** saving via Android `MediaStore` (`Downloads/ViLLaiN-mIRC/`) with `mirc.ini`'s dangerous-extension blocklist enforced.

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
