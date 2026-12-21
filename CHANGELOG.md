# Changelog

All notable changes to **ViLLaiN Irc Android** are documented in this file.

## [v1.3.3] - 2026-12-21

### Added
- **Right-Edge Swipe-to-Open Nicklist Gesture (`ChannelNicklistPanel.kt`, `VillainShellScreen.kt`):** Added `RightSideNicklistDragState` and `rightEdgeNicklistSwipe` (72dp right-edge zone clearing Android's system back gesture strip) on `ChannelNicklistPanel` for finger-tracked swipe-to-open on active `#`/`&` channels and swipe-right-to-dismiss, keeping the top-bar button intact.

### Fixed
- **Fresh Channel Logs on Quit/Rejoin (PM History Preserved):** Channels (`#`/`&`) now open fresh without re-hydrating old Room history after an explicit quit/part/rejoin while live in-memory messages remain intact during active sessions; PM buffers continue hydrating prior conversation logs from Room across quits and restarts.
- **Auto-Close Nicklist on PM Open:** Selecting a nick and opening a PM from the right-side nicklist panel now automatically dismisses the panel so you land directly in the PM window.
- **Full Shutdown on Exit:** Added `ACTION_SHUTDOWN` (`START_NOT_STICKY`) handling in `IrcConnectionService`, guarded alert notifications during shutdown, released all wake/Wi-Fi locks, flushed/stopped `BatchedMessageLogger`, reset `LiveBufferStore`, cancelled all notifications (`NotificationManagerCompat.from(context).cancelAll()`), and closed all activities via `finishAffinity()`.

---

## [v1.3.2] - 2026-12-14

### Fixed
- **Resilient In-App Update Checker (`HTTP 403` Rate-Limit & Header Fix):**
  - Added explicit `User-Agent` (`ViLLaiN-irc-Android/<version>`) and `Accept: application/vnd.github+json` headers to all GitHub Releases API requests so GitHub never rejects requests due to missing client headers.
  - Added an automatic zero-rate-limit fallback when `api.github.com` returns `HTTP 403` or `HTTP 429` (such as shared mobile carrier NAT IP rate limits), resolving the latest release tag directly via `https://github.com/sakfi/ViLLaiN-irc/releases/latest` HTTPS redirect and constructing the matching `ViLLaiN-Irc-<tag>-release.apk` download URL, with clear `X-RateLimit-Remaining` and fallback diagnostics if both paths fail.

---

## [v1.3.1] - 2026-12-14

### Fixed
- **Cross-Client V-Colors Studio Rendering Overhaul:**
  - **Global `ActiveColorContext` Restoration (`VColorsEngine.kt`):** Eliminated mid-line `\u000F` resets and bare `\u0003` clears across Stage 1 (Nick Auto-Wrapper) and Stage 2 (Emotion Expander), restoring the active frame's inner foreground/background immediately after every wrapped nick or emotion token so dark frames never split into white background gaps on desktop mIRC or web IRC clients.
  - **Zero Literal Color Digits & Caret-Code Editing (`AppPreferences.kt`, `VColorsStudioSheet.kt`):** Restored `\u0003` control bytes on default nick wrappers (`\u000314[\u000304...\u000314]`), added automatic DataStore migration (`migrateVColorsWrappersIfNeeded`) for legacy `"14[04"` / `"14]"` values, and added `encodeEditableMirc` / `decodeEditableMirc` (`^K`, `^B`, `^U`, `^I`, `^R`, `^O`) so Android IMEs never strip control codes when editing affixes.
  - **Continuous Frame Backgrounds & Clean Right Borders (`VColorsPresets.kt`, `VColorsEmotions.kt`):** Normalized all 85 static frames (`Design-1`, `Design-16`, `Color-*`, `KooLColorS-*`, `KooL.*`, `ColorZ.*`) with continuous `,BG` background codes across internal spacing and a single closing `\u000F` with zero trailing space overhang, ensured `[B][L][O][C][K]` and `Ascii` transformers always emit explicit `\u0003` color codes, and cleaned trailing spaces/resets across all 80 emotion expansions.
- **Strict PM Buffer Event Isolation:**
  - **Atomic Channel Tracking (`IrcStateTracker.kt`, `IrcEventBus.kt`, `IrcConnectionClient.kt`):** Captured affected member channels atomically before mutating user maps on `QUIT` and `NICK`.
  - **PM Window Isolation & Peer Nick Migration (`BufferStateCoordinator.kt`, `LiveBufferStore.kt`):** Routed third-party `QUIT`, `NICK`, `JOIN`, `PART`, `KICK`, `MODE`, and `TOPIC` notices strictly to their matching `#`/`&` member channels so unrelated server/channel events never leak into open PM buffers, while preserving direct PM peer `QUIT` notices and seamless PM buffer migration (`renamePmBuffer`) when a PM peer changes nick.

---

## [v1.3.0] - 2026-12-14

### Added
- **V-Colors Studio (`V-Colors` Native Kotlin/Compose Port):**
  - **91-Preset Color & Frame Catalog (`VColorsPresets.kt`):** 6 algorithmic text transformers (`[B][L][O][C][K]`, `Random-Color`, `Ascii`, `Confusion`, `Black-White`, `Matrix`) plus 85 curated OLED-friendly decorative frames across Classic, KooL, Design, ColorZ, Saku, and AriF collections.
  - **80 Emotion & BDCHAT/Banglish Shortcuts (`VColorsEmotions.kt`):** Toggleable Classic IRC (`34`) and BDCHAT/Banglish (`46`) packs expanded inline on outgoing messages.
  - **Channel Nick Auto-Wrapper & Local Preview (`VColorsEngine.kt`):** Wraps mentioned channel nicks with custom prefix/suffix + optional op/voice rank prefix, includes `/testcolor` local preview command, and enforces a 400-byte UTF-8 IRC safety fallback.
  - **4-Tab Material 3 `VColorsStudioSheet`:** Live dark chat preview, Normal FG/BG/Bold/Underline/Affix builder, Preset browser, Nick Wrapper, and Emotions toggles—accessible from both the chat composer palette toggle and **Settings → Appearance**.

### Fixed
- **Strict PM Buffer Event Isolation:**
  - Atomically captured affected member channels on `QUIT` and `NICK` inside `IrcStateTracker` (`onUserQuit`, `onNickChanged`) and propagated `affectedChannels` through `IrcEventBus` and `IrcConnectionClient`.
  - Routed third-party `QUIT`, `NICK`, `JOIN`, `PART`, `KICK`, `MODE`, and `TOPIC` events strictly to matching `#`/`&` member channel buffers so unrelated server activity never leaks into open PM/query windows.
  - Added peer-only `QUIT`/`NICK` notices in open PM buffers and seamless PM buffer migration (`renamePmBuffer`) when a PM peer changes nickname.

---

## [v1.2.2] - 2026-12-13

### Added
- **Background Connection & Socket Resilience:**
  - Enabled TCP `SO_KEEPALIVE` and `TCP_NODELAY` on raw sockets before optional TLS wrapping (`IrcConnectionClient.kt`).
  - Added a 45-second idle `PING :keepalive` probe with a 20-second stalled-socket watchdog (`runKeepaliveWatchdog`) that closes half-open sockets and reconnects immediately.
  - Upgraded `ConnectivityManager.NetworkCallback` handover recovery (`onLost` → `onAvailable` and default network handle changes) across `IrcConnectionService` and `IrcConnectionManager`.
  - Added reference-counted `PARTIAL_WAKE_LOCK` and `WifiLock` per active server, `remoteMessaging|dataSync` foreground service declarations, and a top-bar + Settings one-tap **"Disable Battery Optimization"** prompt.
- **Right-Side Persistent Channel Nicklist Panel:** Replaced the bottom-sheet channel nicklist with an in-window right-anchored slide-in drawer (`ChannelNicklistPanel`) featuring built-in nick filtering, outside-scrim and back-gesture dismissal, and `imePadding()` so it stays open and properly sized above the soft keyboard while keeping `NickActionSheet` separate.

### Fixed
- **Channel History Preservation Across App Switches & Notification Taps:** Moved live buffer state into `@ApplicationScope` singleton `LiveBufferStore`, added `singleTop` + `onNewIntent` buffer routing (`openBufferFromNotification`) so tapping a PM notification keeps active channel state intact, and extended Room history backfill (`hydrateBufferFromRoomSuspend`) to all channel and PM buffers on switch/resume.

---

## [v1.2.1] - 2026-12-08

### Fixed
- **Silent Ban-List Sync on Join:** Suppressed automatic `RPL_BANLIST` (`367`) and `RPL_ENDOFBANLIST` (`368`) chat feed output during post-`JOIN` background syncs so channel logs stay clean on connect, while preserving silent internal sync for the Ban List sheet and `UltimateDefenseEngine` and still displaying output on manual `/mode #channel +b`.
- **Nick Autocomplete Cursor & Spacing Polish:** Updated inline nick suggestion completion to insert `"<nick> "` with a single trailing space and position the cursor immediately at the end after the space.

### Included from v1.2.0
- **UI, Architecture & Accessibility Upgrades:** Intentional-disconnect PM auto-close, left-drawer long-press context menus, case-insensitive PM Room history backfill, IME auto-scroll, bold nick mention highlights, unread PM badges + one-time in-channel notices, modularized state holders & `@Immutable` shell contracts, TalkBack merged semantics + `48dp` touch targets, and Compose UI + Robolectric service lifecycle tests.

---

## [v1.2.0] - 2026-12-08

### Added
- **Drawer Long-Press Context Menus:** Added long-press context menus (`Whois`, `Ignore / Defense`, `Clear Buffer Logs`, `Close PM`, `Part & Close Channel`, `Reconnect / Disconnect`, `Remove Server`) across left-drawer Server, Status, Channel, and PM tabs.
- **PM Unread Badges & In-Channel Alerts:** Added per-buffer unread PM counter badges (`1`, `3`, `9+`) on drawer tabs and a one-time tappable in-channel notice (`"* <nick> sent you a new message"`) throttled until the PM tab is viewed.
- **IME Auto-Scroll & Nick Mention Highlighting:** Added soft-keyboard (`IME`) viewport-shrink auto-scroll so the newest messages stay visible while typing, plus bold + crimson accent highlighting for channel messages mentioning your active nickname.
- **Automated UI & Service Test Coverage:** Added Compose UI tests (`AccessibilityAndChatUiTest`) and Robolectric foreground service lifecycle tests (`IrcConnectionServiceLifecycleTest`).

### Changed
- **UI Architecture & Recomposition Isolation:**
  - Decomposed `MainViewModel` into four focused state holders (`ChatBufferStateHolder`, `ServerSettingsStateHolder`, `DccAndUpdateStateHolder`, `ScriptingAndDefenseStateHolder`).
  - Localized `collectAsStateWithLifecycle()` into leaf host composables (`TopBarStatusTitleHost`, `ChatPaneHost`, `DefenseRadarPaneHost`, `NicklistPaneHost`, `DrawerSidebarHost`, `SettingsPaneHost`) backed by `@Immutable` state contracts (`ShellModels.kt`), eliminating root recomposition fan-out.
  - Modularized `SettingsScreen` into independent section composables (`SettingsSections.kt`, `SettingsComponents.kt`).
- **Accessibility Polish:** Merged TalkBack focus semantics (`Modifier.toggleable` / `Modifier.selectable`) across settings switches, mode checkboxes, and choice dialogs; enforced `48dp` minimum touch targets; and added `LiveRegionMode.Polite` announcements for status banners and `"Jump to Latest"`.

### Fixed
- **PM Session Lifecycle & History Backfill:** Automatically close open PM/query tabs on intentional disconnect (`/quit` or manual Disconnect) while preserving them across unexpected drops and auto-reconnects; fixed missing PM history when switching from channels by persisting incoming PMs under sender nick, normalizing buffer keys case-insensitively, and backfilling persisted Room messages on tab switch.

---

## [v1.1.0] - 2026-12-03

### Added
- **IRCv3 & Networking Reliability:** Decoupled post-`JOIN` `WHO`/`MODE` queries, `KICK` auto-rejoin delays, and `autoJoinJob` from the socket read loop so `PING` heartbeats never stall; added multi-line `CAP LS 302` + `SASL` ordering, 512-byte RFC line splitting, 400-byte SASL chunking, Windows-1252/ISO-8859-1 fallback decoding, TLS handshake socket leak cleanup, atomic `IrcConnectionManager` lifecycle management, and immediate `forceReconnectNow()` backoff wakeup.
- **Room v4 Database & Defense Scalability:** Added `MIGRATION_3_4` with `@Upsert` server persistence, cascading foreign keys, query indices (`timestampMillis`, `bannedAtMillis`, `score`), mIRC control-code stripping for clean FTS4 search, automatic log retention pruning (30 days / 50k rows), and TTL + capacity bounds across `UltimateDefenseEngine`, `BadNickAndPmBanEngine`, and `UltimateBanManager`.
- **Official Website (`vircbd.vercel.app`) & CI/Release Hardening:** Redesigned in Tactical Carbon & Crimson with an unscripted procedural `#bangladesh` IRC simulator (`Vill_User`), interactive `@UDS_Radar` defense and mIRC formatting previews, device-aware Android install guide, dynamic APK size + cumulative Total Downloads counter, tactile scroll animations, mobile sticky download bar, and hardened `.github/workflows/release.yml` and `ci.yml`.

### Changed
- **Background Service & Battery Efficiency:** Bound `BatchedMessageLogger`, DCC transfers, mSL timers, and timed unbans to `@ApplicationScope`; replaced 300ms idle polling with event-driven batching and transient `SQLiteException` recovery; deduplicated foreground notification updates; and hardened `START_STICKY` restarts, idle shutdown races, and WAL-safe `QUIT` teardown.

### Fixed & Hardened
- **Security, DCC & UX Confirmations:** Hardened mSL sandbox path validation, `/raw` frame sanitization, `$str` output length caps, ReDoS-safe linear wildcard matching, DCC private/loopback SSRF blocking + atomic single-accept + upload ACK draining + idle timeouts, HTTPS-only `GitHubUpdateManager` verification, resilient `CredentialVault` Keystore recovery, smart chat auto-scroll with "Jump to Latest", and confirmation dialogs for kick/ban, server deletion, and vault wipes.

---

## [v1.0.5] - 2026-12-02

### Added
- **Exit Confirmation Dialog:** Added a confirmation dialog (`Exit ViLLaiN Irc?`) when tapping **Exit** in the navigation drawer to prevent accidental disconnection of active IRC sessions.

### Changed
- **Default Identity & Automatic Migration (`Vill_User` / `Vill_user2`):** Replaced legacy hyphenated default nick/ident (`V-irc_User` / `V-irc_User2` / `ViLLaiN_Irc`) with `Vill_User`, `Vill_user2`, and ident `Vill_User`, automatically migrating unmodified defaults while preserving custom user identities.
- **Randomized `433` Nick Collision Fallback:** Appends random two-digit suffixes (`10–99`) when both primary and alternate nicks are already in use on a network.
- **CI Release Action Upgrade:** Migrated GitHub Release publishing from `softprops/action-gh-release@v2` to `@v3` (Node 24 runtime).

---

## [v1.0.4] - 2026-12-02

### Added
- **Automatic BDCHAT Port Fallback (`6667` → `7000` → `9000`):** Starts on `irc.bdchat.com:6667` and automatically cycles to `7000` and `9000` if a port fails or times out.
- **Side Drawer Exit Button:** Added a clean **Exit** button below **Settings** in the navigation drawer (`VillainShellScreen.kt`) to send `QUIT`, close all active Ktor sockets, stop `IrcConnectionService`, dismiss notifications, and exit cleanly.
- **Official Website Link:** Added clickable `Website: https://vircbd.vercel.app/` under **Settings → About & Update** (`SettingsScreen.kt`).

### Fixed
- **IRC Registration & `#bangladesh` Auto-Join:** Fixed pre-registration `PING` cookie replies, `CAP` timeout handling, `433` nick collision recovery, and automatic `#bangladesh` join upon `001` (`RPL_WELCOME`) on `happy.bdchat.com`.

---

## [v1.0.3] - 2026-12-02

### Added
- **Per-Server Auto-Join Channels:** Configure comma-separated auto-join channels per server in Settings (supporting `#`/`&` prefixes and optional `+k` channel keys via `AutoJoinParser`).
- **Per-Server Auto-Identify (`NickServ` & `IRCv3 SASL PLAIN`):** Choose between NickServ Identify and SASL PLAIN authentication per network, backed by the hardware-encrypted Android Keystore `CredentialVault`.
- **Direct APK Download Page (`website/`):** Added a minimalist, mobile-first OLED landing page for Vercel that resolves the latest signed release APK directly from GitHub Releases.
- **Database Schema v2 & Preset Tests:** Upgraded Room database to schema v2 with automatic migration and added comprehensive unit tests (`ServerAutomationTest`, `DefaultServerPresetsTest`).

### Changed
- **Default Server Preset (`BDCHAT`):** Set **BDCHAT** (`irc.bdchat.com:6667`, plaintext TCP) as the default server out of the box.
- **Automatic `#bangladesh` Join:** Configured `#bangladesh` as the default auto-join channel upon registration on BDCHAT, with refined startup connection and settings flows.

---

## [v1.0.2] - 2026-12-01

### Changed
- **Dynamic Tag Versioning:** Injected Git release tag (`VERSION_NAME` & semantic `VERSION_CODE`) directly into `BuildConfig` during CI builds so compiled APKs always match their release tag.
- **Launcher Branding:** Renamed Android launcher `app_name` from `ViLLaiN mIRC` to **`ViLLaiN Irc`**.

---

## [v1.0.1] - 2026-12-01

### Added
- **In-App GitHub Releases Updater:** Added `GitHubUpdateManager`, `FileProvider`, and Settings UI update checker/installer for seamless APK upgrades.
- **Signed Release Pipeline:** Configured GitHub Actions release signing via encrypted secrets with `apksigner verify --print-certs` validation.

### Changed
- Updated Cybernetic V-Crown logo asset and `README.md` presentation.

---

## [v1.0.0] - 2026-12-01

### Added
- Initial native Kotlin + Jetpack Compose + Material 3 OLED release targeting **Android 17 (API 37)** (`minSdk = 27`).
- Full IRCv3/TLS/SASL Ktor socket engine with sticky `ForegroundService`, Wi-Fi ↔ 5G handoff recovery, and 60s lag watchdog.
- Role-aware Nick & Channel Action Sheets, full mIRC `Ctrl+K/B/U/I/R/O`/Hex formatter, Auto-Color & Macro Studio, and native SAF `.mrc`/`.ini`/`.spo` importer.
- Pure-Kotlin `@UDS_Radar` channel defense & timed ban suite, zero-lag Room FTS logger + SAF `.log` export, and Passive/Reverse DCC via `MediaStore`.
