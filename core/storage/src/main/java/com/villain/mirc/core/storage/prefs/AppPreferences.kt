package com.villain.mirc.core.storage.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.villainDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "villain_mirc_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler(
        produceNewData = { emptyPreferences() },
    ),
)

enum class AppThemeMode {
    MONOCHROME_STATE,
    MIRC_CLASSIC,
}

enum class ChatFontFamily(val label: String) {
    SYSTEM("System default"),
    SANS_SERIF("Sans-serif"),
    SERIF("Serif"),
    MONOSPACE("Monospace"),
}

data class UserPreferencesSnapshot(
    // Appearance
    val themeMode: AppThemeMode = AppThemeMode.MONOCHROME_STATE,
    val wallpaperOverlayEnabled: Boolean = true,
    val wallpaperAlpha: Float = DEFAULT_WALLPAPER_OPACITY,
    val messageFontFamily: ChatFontFamily = ChatFontFamily.SYSTEM,
    val messageFontSizeSp: Int = 13,
    val messageSpacingDp: Int = 3,

    // Display & UI
    val showTimestamps: Boolean = true,
    val timestampFormat: String = "[HH:mm]",
    val showUnreadMarker: Boolean = true,
    val renderMircColors: Boolean = true,
    val colorizeNicks: Boolean = true,
    val showSendButton: Boolean = true,
    val showRawCommands: Boolean = false,
    val tabSortAlphabetical: Boolean = false,
    val keepScreenAwake: Boolean = false,

    // Messages & History
    val partMessage: String = DEFAULT_PART_MESSAGE,
    val quitMessage: String = DEFAULT_QUIT_MESSAGE,
    val ctcpVersionReply: String = DEFAULT_CTCP_VERSION,
    val hideJoinMessages: Boolean = false,
    val hidePartMessages: Boolean = false,
    val hideQuitMessages: Boolean = false,
    val loggingEnabled: Boolean = true,
    val maxScrollbackLines: Int = 500,

    // Identity & Connection / Network
    val defaultNick: String = DEFAULT_NICK,
    val defaultAltNick: String = DEFAULT_ALT_NICK,
    val defaultIdent: String = DEFAULT_IDENT,
    val defaultRealName: String = DEFAULT_REAL_NAME,
    val autoReconnectEnabled: Boolean = true,
    val autoReconnectDelaySec: Int = 2,
    val autoRejoinOnKick: Boolean = false,
    val autoConnectOnStartup: Boolean = false,
    val lagPingIntervalSec: Int = 30,
    val reconnectOnNetworkHandoff: Boolean = true,
    val dccPassiveDefault: Boolean = true,
    val dccBlockDangerousExts: Boolean = true,

    // Away
    val awayDefaultReason: String = "Away from keyboard",
    val awayNickPattern: String = "<me>|away",
    val autoAwayEnabled: Boolean = false,
    val autoAwayMinutes: Int = 15,
    val autoUnawayOnSend: Boolean = true,
    val awayDisableNotifications: Boolean = false,

    // Notifications & Highlighting
    val notificationsEnabled: Boolean = true,
    val notifyOnMentions: Boolean = true,
    val notifyOnPrivateMessages: Boolean = true,
    val notifyOnAllMessages: Boolean = false,
    val doNotDisturb: Boolean = false,
    val highlightWords: List<String> = emptyList(),

    // Writing & Input
    val enterKeySends: Boolean = true,
    val nickCompleteEnabled: Boolean = true,
    val nickCompleteSuffix: String = ": ",
    val decorEnabled: Boolean = false,
    val decorBold: Boolean = false,
    val decorUnderline: Boolean = false,

    // V-Colors Studio
    val vColorsEnabled: Boolean = false,
    val vColorsMode: String = "NORMAL",
    val vColorsSelectedPresetId: String = "kool_1",
    val vColorsFg: Int = 99,
    val vColorsBg: Int? = null,
    val vColorsBold: Boolean = false,
    val vColorsUnderline: Boolean = false,
    val vColorsItalic: Boolean = false,
    val vColorsTextPrefix: String = "",
    val vColorsTextSuffix: String = "",
    val vColorsNickWrapEnabled: Boolean = false,
    val vColorsNickIncludeRank: Boolean = true,
    val vColorsNickPrefix: String = DEFAULT_VCOLORS_NICK_PREFIX,
    val vColorsNickSuffix: String = DEFAULT_VCOLORS_NICK_SUFFIX,
    val vColorsEmotionsClassicEnabled: Boolean = false,
    val vColorsEmotionsBdchatEnabled: Boolean = false,
    val vColorsMatrixOled: Boolean = false,

    // Protection & Defense (UDS)
    val udsEnabled: Boolean = true,
    val floodProtectionEnabled: Boolean = true,
    val inviteProtectionEnabled: Boolean = true,
    val profanityProtectionEnabled: Boolean = true,
    val banManagerEnabled: Boolean = true,
    val badNickKickerEnabled: Boolean = true,
    val pmBanEnabled: Boolean = false,
    val autoOpEnabled: Boolean = true,
    val defaultBanDurationSec: Long = 1_800L,
    val defaultBanType: Int = 2,
    val confirmBeforeKickBan: Boolean = true,

    // Security & Privacy
    val allowScreenshots: Boolean = true,

    // Background & Battery
    val keepConnectionAlive: Boolean = true,
    val batteryPromptDismissed: Boolean = false,

    // Services
    val serviceNicks: List<String> = DEFAULT_SERVICE_NICKS,

    // Channel Organization & Notify Watch List
    val bookmarkedChannels: Set<String> = emptySet(),
    val favoriteChannels: Set<String> = emptySet(),
    val channelNotes: Map<String, String> = emptyMap(),
    val blacklistedChannels: Set<String> = emptySet(),
    val notifyNicks: List<String> = emptyList(),
    val defaultLiberaCleaned: Boolean = false,
    val defaultIdentityMigratedV2: Boolean = false,
    val defaultIdentityMigratedV3: Boolean = false,
    val defaultBdchatAutoJoinSeeded: Boolean = false,
    val dismissedUpdateTag: String = "",
) {
    companion object {
        const val DEFAULT_NICK = "Vill_User"
        const val DEFAULT_ALT_NICK = "Vill_user2"
        const val DEFAULT_IDENT = "Vill_User"
        const val DEFAULT_REAL_NAME = "ViLLaiN Irc Android"
        const val DEFAULT_WALLPAPER_OPACITY = 0.20f
        const val DEFAULT_PART_MESSAGE = "Leaving — ViLLaiN mIRC Android"
        const val DEFAULT_QUIT_MESSAGE = "ViLLaiN mIRC Android"
        const val DEFAULT_CTCP_VERSION = "ViLLaiN mIRC Android"
        const val DEFAULT_VCOLORS_NICK_PREFIX = "\u000314[\u000304"
        const val DEFAULT_VCOLORS_NICK_SUFFIX = "\u000314]"
        val DEFAULT_SERVICE_NICKS = listOf(
            "NickServ",
            "ChanServ",
            "MemoServ",
            "OperServ",
            "HostServ",
            "BotServ",
        )

        private val STRIPPED_WRAPPER_BOTH_REGEX =
            Regex("^(\\d{1,2}(?:,\\d{1,2})?)([^\\d\\s]+)(\\d{1,2}(?:,\\d{1,2})?)$")
        private val STRIPPED_WRAPPER_LEAD_REGEX =
            Regex("^(\\d{1,2}(?:,\\d{1,2})?)([\\[\\]<>()\\u00AB\\u00BB{}|\\u2022\\u00B7*_~:=\\-]+)$")
        private val STRIPPED_WRAPPER_TRAIL_REGEX =
            Regex("^([\\[\\]<>()\\u00AB\\u00BB{}|\\u2022\\u00B7*_~:=\\-]+)(\\d{1,2}(?:,\\d{1,2})?)$")
        private const val WRAPPER_DELIMITERS = "[]<>()\u00AB\u00BB{}|\u2022\u00B7*_~:-="

        private fun formatColorToken(token: String): String? {
            val parts = token.split(',')
            val fg = parts[0].toIntOrNull() ?: return null
            if (fg !in 0..15 && fg != 99) return null
            if (parts.size == 1) return "\u0003${"%02d".format(fg)}"
            val bg = parts[1].toIntOrNull() ?: return null
            if (bg !in 0..15 && bg != 99) return null
            return "\u0003${"%02d".format(fg)},${"%02d".format(bg)}"
        }

        /**
         * Repairs already-persisted V-Colors nick/text wrappers whose `\u0003` (Ctrl+K) bytes
         * were stripped by an editable text field (e.g. `"14[04"` -> `"\u000314[\u000304"`,
         * `"14]"` -> `"\u000314]"`), and normalizes legacy defaults with stray `\u0002`/`\u000F`.
         */
        fun repairStrippedVColorsWrapper(raw: String): String {
            if (raw.isEmpty()) return raw
            if (raw == "\u0002\u000314[\u000304") return DEFAULT_VCOLORS_NICK_PREFIX
            if (raw == "\u000314]\u000F") return DEFAULT_VCOLORS_NICK_SUFFIX
            if (raw.indexOf('\u0003') >= 0) return raw

            STRIPPED_WRAPPER_BOTH_REGEX.matchEntire(raw)?.let { m ->
                val mid = m.groupValues[2]
                if (mid.any { it in WRAPPER_DELIMITERS }) {
                    val left = formatColorToken(m.groupValues[1])
                    val right = formatColorToken(m.groupValues[3])
                    if (left != null && right != null) return "$left$mid$right"
                }
            }
            STRIPPED_WRAPPER_LEAD_REGEX.matchEntire(raw)?.let { m ->
                val left = formatColorToken(m.groupValues[1])
                if (left != null) return "$left${m.groupValues[2]}"
            }
            STRIPPED_WRAPPER_TRAIL_REGEX.matchEntire(raw)?.let { m ->
                val right = formatColorToken(m.groupValues[2])
                if (right != null) return "${m.groupValues[1]}$right"
            }
            return raw
        }

        fun channelKey(network: String, channel: String): String =
            "${network.trim().lowercase()}|${channel.trim().lowercase()}"
    }
}

@Singleton
class AppPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        // Appearance
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val WALLPAPER_ENABLED = booleanPreferencesKey("wallpaper_enabled")
        val WALLPAPER_ALPHA = floatPreferencesKey("wallpaper_alpha")
        val MESSAGE_FONT_FAMILY = stringPreferencesKey("message_font_family")
        val MESSAGE_FONT_SIZE_SP = intPreferencesKey("message_font_size_sp")
        val MESSAGE_SPACING_DP = intPreferencesKey("message_spacing_dp")

        // Display & UI
        val SHOW_TIMESTAMPS = booleanPreferencesKey("show_timestamps")
        val TIMESTAMP_FORMAT = stringPreferencesKey("timestamp_format")
        val SHOW_UNREAD_MARKER = booleanPreferencesKey("show_unread_marker")
        val RENDER_MIRC_COLORS = booleanPreferencesKey("render_mirc_colors")
        val COLORIZE_NICKS = booleanPreferencesKey("colorize_nicks")
        val SHOW_SEND_BUTTON = booleanPreferencesKey("show_send_button")
        val SHOW_RAW_COMMANDS = booleanPreferencesKey("show_raw_commands")
        val TAB_SORT_ALPHABETICAL = booleanPreferencesKey("tab_sort_alphabetical")
        val KEEP_SCREEN_AWAKE = booleanPreferencesKey("keep_screen_awake")

        // Messages & History
        val PART_MESSAGE = stringPreferencesKey("part_message")
        val QUIT_MESSAGE = stringPreferencesKey("quit_message")
        val CTCP_VERSION_REPLY = stringPreferencesKey("ctcp_version_reply")
        val HIDE_JOIN_MESSAGES = booleanPreferencesKey("hide_join_messages")
        val HIDE_PART_MESSAGES = booleanPreferencesKey("hide_part_messages")
        val HIDE_QUIT_MESSAGES = booleanPreferencesKey("hide_quit_messages")
        val LOGGING_ENABLED = booleanPreferencesKey("logging_enabled")
        val MAX_SCROLLBACK_LINES = intPreferencesKey("max_scrollback_lines")

        // Identity & Connection / Network
        val DEFAULT_NICK = stringPreferencesKey("default_nick")
        val DEFAULT_ALT_NICK = stringPreferencesKey("default_alt_nick")
        val DEFAULT_IDENT = stringPreferencesKey("default_ident")
        val DEFAULT_REAL_NAME = stringPreferencesKey("default_real_name")
        val AUTO_RECONNECT_ENABLED = booleanPreferencesKey("auto_reconnect_enabled")
        val AUTO_RECONNECT_DELAY_SEC = intPreferencesKey("auto_reconnect_delay_sec")
        val AUTO_REJOIN_ON_KICK = booleanPreferencesKey("auto_rejoin_on_kick")
        val AUTO_CONNECT_ON_STARTUP = booleanPreferencesKey("auto_connect_on_startup")
        val LAG_PING_INTERVAL_SEC = intPreferencesKey("lag_ping_interval_sec")
        val RECONNECT_ON_HANDOFF = booleanPreferencesKey("reconnect_on_handoff")
        val DCC_PASSIVE_DEFAULT = booleanPreferencesKey("dcc_passive_default")
        val DCC_BLOCK_DANGEROUS_EXTS = booleanPreferencesKey("dcc_block_dangerous_exts")

        // Away
        val AWAY_DEFAULT_REASON = stringPreferencesKey("away_default_reason")
        val AWAY_NICK_PATTERN = stringPreferencesKey("away_nick_pattern")
        val AUTO_AWAY_ENABLED = booleanPreferencesKey("auto_away_enabled")
        val AUTO_AWAY_MINUTES = intPreferencesKey("auto_away_minutes")
        val AUTO_UNAWAY_ON_SEND = booleanPreferencesKey("auto_unaway_on_send")
        val AWAY_DISABLE_NOTIFICATIONS = booleanPreferencesKey("away_disable_notifications")

        // Notifications & Highlighting
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val NOTIFY_ON_MENTIONS = booleanPreferencesKey("notify_on_mentions")
        val NOTIFY_ON_PM = booleanPreferencesKey("notify_on_pm")
        val NOTIFY_ON_ALL = booleanPreferencesKey("notify_on_all")
        val DO_NOT_DISTURB = booleanPreferencesKey("do_not_disturb")
        val HIGHLIGHT_WORDS = stringPreferencesKey("highlight_words")

        // Writing & Input
        val ENTER_KEY_SENDS = booleanPreferencesKey("enter_key_sends")
        val NICK_COMPLETE_ENABLED = booleanPreferencesKey("nick_complete_enabled")
        val NICK_COMPLETE_SUFFIX = stringPreferencesKey("nick_complete_suffix")
        val DECOR_ENABLED = booleanPreferencesKey("decor_enabled")
        val DECOR_BOLD = booleanPreferencesKey("decor_bold")
        val DECOR_UNDERLINE = booleanPreferencesKey("decor_underline")

        // V-Colors Studio
        val VCOLORS_ENABLED = booleanPreferencesKey("vcolors_enabled")
        val VCOLORS_MODE = stringPreferencesKey("vcolors_mode")
        val VCOLORS_SELECTED_PRESET_ID = stringPreferencesKey("vcolors_selected_preset_id")
        val VCOLORS_FG = intPreferencesKey("vcolors_fg")
        val VCOLORS_BG = intPreferencesKey("vcolors_bg")
        val VCOLORS_BOLD = booleanPreferencesKey("vcolors_bold")
        val VCOLORS_UNDERLINE = booleanPreferencesKey("vcolors_underline")
        val VCOLORS_ITALIC = booleanPreferencesKey("vcolors_italic")
        val VCOLORS_TEXT_PREFIX = stringPreferencesKey("vcolors_text_prefix")
        val VCOLORS_TEXT_SUFFIX = stringPreferencesKey("vcolors_text_suffix")
        val VCOLORS_NICK_WRAP_ENABLED = booleanPreferencesKey("vcolors_nick_wrap_enabled")
        val VCOLORS_NICK_INCLUDE_RANK = booleanPreferencesKey("vcolors_nick_include_rank")
        val VCOLORS_NICK_PREFIX = stringPreferencesKey("vcolors_nick_prefix")
        val VCOLORS_NICK_SUFFIX = stringPreferencesKey("vcolors_nick_suffix")
        val VCOLORS_EMOTIONS_CLASSIC_ENABLED = booleanPreferencesKey("vcolors_emotions_classic_enabled")
        val VCOLORS_EMOTIONS_BDCHAT_ENABLED = booleanPreferencesKey("vcolors_emotions_bdchat_enabled")
        val VCOLORS_MATRIX_OLED = booleanPreferencesKey("vcolors_matrix_oled")

        // Protection & Defense
        val UDS_ENABLED = booleanPreferencesKey("uds_enabled")
        val FLOOD_PROTECTION_ENABLED = booleanPreferencesKey("flood_protection_enabled")
        val INVITE_PROTECTION_ENABLED = booleanPreferencesKey("invite_protection_enabled")
        val PROFANITY_PROTECTION_ENABLED = booleanPreferencesKey("profanity_protection_enabled")
        val BAN_MGR_ENABLED = booleanPreferencesKey("ban_mgr_enabled")
        val BAD_NICK_ENABLED = booleanPreferencesKey("bad_nick_enabled")
        val PM_BAN_ENABLED = booleanPreferencesKey("pm_ban_enabled")
        val AUTO_OP_ENABLED = booleanPreferencesKey("auto_op_enabled")
        val DEFAULT_BAN_DURATION_SEC = longPreferencesKey("default_ban_duration_sec")
        val DEFAULT_BAN_TYPE = intPreferencesKey("default_ban_type")
        val CONFIRM_BEFORE_KICK_BAN = booleanPreferencesKey("confirm_before_kick_ban")

        // Security & Privacy
        val ALLOW_SCREENSHOTS = booleanPreferencesKey("allow_screenshots")

        // Background & Battery
        val KEEP_CONNECTION_ALIVE = booleanPreferencesKey("keep_connection_alive")
        val BATTERY_PROMPT_DISMISSED = booleanPreferencesKey("battery_prompt_dismissed")

        // Services
        val SERVICE_NICKS = stringPreferencesKey("service_nicks")

        // Channel Organization & Notify Watch List
        val BOOKMARKED_CHANNELS = stringPreferencesKey("bookmarked_channels")
        val FAVORITE_CHANNELS = stringPreferencesKey("favorite_channels")
        val CHANNEL_NOTES = stringPreferencesKey("channel_notes")
        val BLACKLISTED_CHANNELS = stringPreferencesKey("blacklisted_channels")
        val NOTIFY_NICKS = stringPreferencesKey("notify_nicks")
        val DEFAULT_LIBERA_CLEANED = booleanPreferencesKey("default_libera_cleaned")
        val DEFAULT_IDENTITY_MIGRATED_V2 = booleanPreferencesKey("default_identity_migrated_v2")
        val DEFAULT_IDENTITY_MIGRATED_V3 = booleanPreferencesKey("default_identity_migrated_v3")
        val DEFAULT_BDCHAT_AUTO_JOIN_SEEDED = booleanPreferencesKey("default_bdchat_auto_join_seeded")
        val DISMISSED_UPDATE_TAG = stringPreferencesKey("dismissed_update_tag")
    }

    val preferencesFlow: Flow<UserPreferencesSnapshot> = context.villainDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let {
            runCatching { AppThemeMode.valueOf(it) }.getOrDefault(AppThemeMode.MONOCHROME_STATE)
        } ?: AppThemeMode.MONOCHROME_STATE

        val fontFamily = prefs[Keys.MESSAGE_FONT_FAMILY]?.let {
            runCatching { ChatFontFamily.valueOf(it) }.getOrDefault(ChatFontFamily.SYSTEM)
        } ?: ChatFontFamily.SYSTEM

        val highlightWords = decodeList(prefs[Keys.HIGHLIGHT_WORDS])
        val serviceNicks = prefs[Keys.SERVICE_NICKS]?.let { decodeList(it) }
            ?: UserPreferencesSnapshot.DEFAULT_SERVICE_NICKS

        UserPreferencesSnapshot(
            themeMode = theme,
            wallpaperOverlayEnabled = prefs[Keys.WALLPAPER_ENABLED] ?: true,
            wallpaperAlpha = (prefs[Keys.WALLPAPER_ALPHA] ?: UserPreferencesSnapshot.DEFAULT_WALLPAPER_OPACITY)
                .coerceIn(0f, 1f),
            messageFontFamily = fontFamily,
            messageFontSizeSp = (prefs[Keys.MESSAGE_FONT_SIZE_SP] ?: 13).coerceIn(10, 22),
            messageSpacingDp = (prefs[Keys.MESSAGE_SPACING_DP] ?: 3).coerceIn(0, 12),

            showTimestamps = prefs[Keys.SHOW_TIMESTAMPS] ?: true,
            timestampFormat = prefs[Keys.TIMESTAMP_FORMAT] ?: "[HH:mm]",
            showUnreadMarker = prefs[Keys.SHOW_UNREAD_MARKER] ?: true,
            renderMircColors = prefs[Keys.RENDER_MIRC_COLORS] ?: true,
            colorizeNicks = prefs[Keys.COLORIZE_NICKS] ?: true,
            showSendButton = prefs[Keys.SHOW_SEND_BUTTON] ?: true,
            showRawCommands = prefs[Keys.SHOW_RAW_COMMANDS] ?: false,
            tabSortAlphabetical = prefs[Keys.TAB_SORT_ALPHABETICAL] ?: false,
            keepScreenAwake = prefs[Keys.KEEP_SCREEN_AWAKE] ?: false,

            partMessage = prefs[Keys.PART_MESSAGE] ?: UserPreferencesSnapshot.DEFAULT_PART_MESSAGE,
            quitMessage = prefs[Keys.QUIT_MESSAGE] ?: UserPreferencesSnapshot.DEFAULT_QUIT_MESSAGE,
            ctcpVersionReply = prefs[Keys.CTCP_VERSION_REPLY] ?: UserPreferencesSnapshot.DEFAULT_CTCP_VERSION,
            hideJoinMessages = prefs[Keys.HIDE_JOIN_MESSAGES] ?: false,
            hidePartMessages = prefs[Keys.HIDE_PART_MESSAGES] ?: false,
            hideQuitMessages = prefs[Keys.HIDE_QUIT_MESSAGES] ?: false,
            loggingEnabled = prefs[Keys.LOGGING_ENABLED] ?: true,
            maxScrollbackLines = (prefs[Keys.MAX_SCROLLBACK_LINES] ?: 500).coerceIn(100, 5000),

            defaultNick = prefs[Keys.DEFAULT_NICK] ?: UserPreferencesSnapshot.DEFAULT_NICK,
            defaultAltNick = prefs[Keys.DEFAULT_ALT_NICK] ?: UserPreferencesSnapshot.DEFAULT_ALT_NICK,
            defaultIdent = prefs[Keys.DEFAULT_IDENT] ?: UserPreferencesSnapshot.DEFAULT_IDENT,
            defaultRealName = prefs[Keys.DEFAULT_REAL_NAME] ?: UserPreferencesSnapshot.DEFAULT_REAL_NAME,
            autoReconnectEnabled = prefs[Keys.AUTO_RECONNECT_ENABLED] ?: true,
            autoReconnectDelaySec = (prefs[Keys.AUTO_RECONNECT_DELAY_SEC] ?: 2).coerceIn(1, 120),
            autoRejoinOnKick = prefs[Keys.AUTO_REJOIN_ON_KICK] ?: false,
            autoConnectOnStartup = prefs[Keys.AUTO_CONNECT_ON_STARTUP] ?: false,
            lagPingIntervalSec = (prefs[Keys.LAG_PING_INTERVAL_SEC] ?: 30).coerceIn(10, 300),
            reconnectOnNetworkHandoff = prefs[Keys.RECONNECT_ON_HANDOFF] ?: true,
            dccPassiveDefault = prefs[Keys.DCC_PASSIVE_DEFAULT] ?: true,
            dccBlockDangerousExts = prefs[Keys.DCC_BLOCK_DANGEROUS_EXTS] ?: true,

            awayDefaultReason = prefs[Keys.AWAY_DEFAULT_REASON] ?: "Away from keyboard",
            awayNickPattern = prefs[Keys.AWAY_NICK_PATTERN] ?: "<me>|away",
            autoAwayEnabled = prefs[Keys.AUTO_AWAY_ENABLED] ?: false,
            autoAwayMinutes = (prefs[Keys.AUTO_AWAY_MINUTES] ?: 15).coerceIn(1, 240),
            autoUnawayOnSend = prefs[Keys.AUTO_UNAWAY_ON_SEND] ?: true,
            awayDisableNotifications = prefs[Keys.AWAY_DISABLE_NOTIFICATIONS] ?: false,

            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            notifyOnMentions = prefs[Keys.NOTIFY_ON_MENTIONS] ?: true,
            notifyOnPrivateMessages = prefs[Keys.NOTIFY_ON_PM] ?: true,
            notifyOnAllMessages = prefs[Keys.NOTIFY_ON_ALL] ?: false,
            doNotDisturb = prefs[Keys.DO_NOT_DISTURB] ?: false,
            highlightWords = highlightWords,

            enterKeySends = prefs[Keys.ENTER_KEY_SENDS] ?: true,
            nickCompleteEnabled = prefs[Keys.NICK_COMPLETE_ENABLED] ?: true,
            nickCompleteSuffix = prefs[Keys.NICK_COMPLETE_SUFFIX] ?: ": ",
            decorEnabled = prefs[Keys.DECOR_ENABLED] ?: false,
            decorBold = prefs[Keys.DECOR_BOLD] ?: false,
            decorUnderline = prefs[Keys.DECOR_UNDERLINE] ?: false,

            vColorsEnabled = prefs[Keys.VCOLORS_ENABLED] ?: false,
            vColorsMode = prefs[Keys.VCOLORS_MODE] ?: "NORMAL",
            vColorsSelectedPresetId = prefs[Keys.VCOLORS_SELECTED_PRESET_ID] ?: "kool_1",
            vColorsFg = (prefs[Keys.VCOLORS_FG] ?: 99).let { if (it in 0..99) it else 99 },
            vColorsBg = prefs[Keys.VCOLORS_BG]?.takeIf { it in 0..98 },
            vColorsBold = prefs[Keys.VCOLORS_BOLD] ?: false,
            vColorsUnderline = prefs[Keys.VCOLORS_UNDERLINE] ?: false,
            vColorsItalic = prefs[Keys.VCOLORS_ITALIC] ?: false,
            vColorsTextPrefix = UserPreferencesSnapshot.repairStrippedVColorsWrapper(
                prefs[Keys.VCOLORS_TEXT_PREFIX].orEmpty(),
            ),
            vColorsTextSuffix = UserPreferencesSnapshot.repairStrippedVColorsWrapper(
                prefs[Keys.VCOLORS_TEXT_SUFFIX].orEmpty(),
            ),
            vColorsNickWrapEnabled = prefs[Keys.VCOLORS_NICK_WRAP_ENABLED] ?: false,
            vColorsNickIncludeRank = prefs[Keys.VCOLORS_NICK_INCLUDE_RANK] ?: true,
            vColorsNickPrefix = UserPreferencesSnapshot.repairStrippedVColorsWrapper(
                prefs[Keys.VCOLORS_NICK_PREFIX] ?: UserPreferencesSnapshot.DEFAULT_VCOLORS_NICK_PREFIX,
            ),
            vColorsNickSuffix = UserPreferencesSnapshot.repairStrippedVColorsWrapper(
                prefs[Keys.VCOLORS_NICK_SUFFIX] ?: UserPreferencesSnapshot.DEFAULT_VCOLORS_NICK_SUFFIX,
            ),
            vColorsEmotionsClassicEnabled = prefs[Keys.VCOLORS_EMOTIONS_CLASSIC_ENABLED] ?: false,
            vColorsEmotionsBdchatEnabled = prefs[Keys.VCOLORS_EMOTIONS_BDCHAT_ENABLED] ?: false,
            vColorsMatrixOled = prefs[Keys.VCOLORS_MATRIX_OLED] ?: false,

            udsEnabled = prefs[Keys.UDS_ENABLED] ?: true,
            floodProtectionEnabled = prefs[Keys.FLOOD_PROTECTION_ENABLED] ?: true,
            inviteProtectionEnabled = prefs[Keys.INVITE_PROTECTION_ENABLED] ?: true,
            profanityProtectionEnabled = prefs[Keys.PROFANITY_PROTECTION_ENABLED] ?: true,
            banManagerEnabled = prefs[Keys.BAN_MGR_ENABLED] ?: true,
            badNickKickerEnabled = prefs[Keys.BAD_NICK_ENABLED] ?: true,
            pmBanEnabled = prefs[Keys.PM_BAN_ENABLED] ?: false,
            autoOpEnabled = prefs[Keys.AUTO_OP_ENABLED] ?: true,
            defaultBanDurationSec = (prefs[Keys.DEFAULT_BAN_DURATION_SEC] ?: 1_800L).coerceIn(60L, 86_400L),
            defaultBanType = (prefs[Keys.DEFAULT_BAN_TYPE] ?: 2).coerceIn(0, 4),
            confirmBeforeKickBan = prefs[Keys.CONFIRM_BEFORE_KICK_BAN] ?: true,

            allowScreenshots = prefs[Keys.ALLOW_SCREENSHOTS] ?: true,

            keepConnectionAlive = prefs[Keys.KEEP_CONNECTION_ALIVE] ?: true,
            batteryPromptDismissed = prefs[Keys.BATTERY_PROMPT_DISMISSED] ?: false,

            serviceNicks = serviceNicks,

            bookmarkedChannels = decodeList(prefs[Keys.BOOKMARKED_CHANNELS]).toSet(),
            favoriteChannels = decodeList(prefs[Keys.FAVORITE_CHANNELS]).toSet(),
            channelNotes = decodeMap(prefs[Keys.CHANNEL_NOTES]),
            blacklistedChannels = decodeList(prefs[Keys.BLACKLISTED_CHANNELS]).toSet(),
            notifyNicks = decodeList(prefs[Keys.NOTIFY_NICKS]),
            defaultLiberaCleaned = prefs[Keys.DEFAULT_LIBERA_CLEANED] ?: false,
            defaultIdentityMigratedV2 = prefs[Keys.DEFAULT_IDENTITY_MIGRATED_V2] ?: false,
            defaultIdentityMigratedV3 = prefs[Keys.DEFAULT_IDENTITY_MIGRATED_V3] ?: false,
            defaultBdchatAutoJoinSeeded = prefs[Keys.DEFAULT_BDCHAT_AUTO_JOIN_SEEDED] ?: false,
            dismissedUpdateTag = prefs[Keys.DISMISSED_UPDATE_TAG].orEmpty(),
        )
    }

    // --- Appearance ---
    suspend fun setThemeMode(mode: AppThemeMode) {
        context.villainDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setWallpaperOverlay(enabled: Boolean, alpha: Float? = null) {
        context.villainDataStore.edit {
            it[Keys.WALLPAPER_ENABLED] = enabled
            if (alpha != null) it[Keys.WALLPAPER_ALPHA] = alpha.coerceIn(0f, 1f)
        }
    }

    suspend fun setWallpaperAlpha(alpha: Float) {
        context.villainDataStore.edit { it[Keys.WALLPAPER_ALPHA] = alpha.coerceIn(0f, 1f) }
    }

    suspend fun setMessageFontFamily(family: ChatFontFamily) {
        context.villainDataStore.edit { it[Keys.MESSAGE_FONT_FAMILY] = family.name }
    }

    suspend fun setMessageFontSizeSp(sizeSp: Int) {
        context.villainDataStore.edit { it[Keys.MESSAGE_FONT_SIZE_SP] = sizeSp.coerceIn(10, 22) }
    }

    suspend fun setMessageSpacingDp(spacingDp: Int) {
        context.villainDataStore.edit { it[Keys.MESSAGE_SPACING_DP] = spacingDp.coerceIn(0, 12) }
    }

    // --- Display & UI ---
    suspend fun setShowTimestamps(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.SHOW_TIMESTAMPS] = enabled }
    }

    suspend fun setTimestampFormat(format: String) {
        context.villainDataStore.edit { it[Keys.TIMESTAMP_FORMAT] = format }
    }

    suspend fun setShowUnreadMarker(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.SHOW_UNREAD_MARKER] = enabled }
    }

    suspend fun setRenderMircColors(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.RENDER_MIRC_COLORS] = enabled }
    }

    suspend fun setColorizeNicks(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.COLORIZE_NICKS] = enabled }
    }

    suspend fun setShowSendButton(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.SHOW_SEND_BUTTON] = enabled }
    }

    suspend fun setShowRawCommands(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.SHOW_RAW_COMMANDS] = enabled }
    }

    suspend fun setTabSortAlphabetical(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.TAB_SORT_ALPHABETICAL] = enabled }
    }

    suspend fun setKeepScreenAwake(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.KEEP_SCREEN_AWAKE] = enabled }
    }

    // --- Messages & History ---
    suspend fun setPartMessage(message: String) {
        context.villainDataStore.edit { it[Keys.PART_MESSAGE] = message }
    }

    suspend fun setQuitMessage(message: String) {
        context.villainDataStore.edit { it[Keys.QUIT_MESSAGE] = message }
    }

    suspend fun setCtcpVersionReply(reply: String) {
        context.villainDataStore.edit { it[Keys.CTCP_VERSION_REPLY] = reply }
    }

    suspend fun setHideJoinMessages(hide: Boolean) {
        context.villainDataStore.edit { it[Keys.HIDE_JOIN_MESSAGES] = hide }
    }

    suspend fun setHidePartMessages(hide: Boolean) {
        context.villainDataStore.edit { it[Keys.HIDE_PART_MESSAGES] = hide }
    }

    suspend fun setHideQuitMessages(hide: Boolean) {
        context.villainDataStore.edit { it[Keys.HIDE_QUIT_MESSAGES] = hide }
    }

    suspend fun setLoggingEnabled(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.LOGGING_ENABLED] = enabled }
    }

    suspend fun setMaxScrollbackLines(lines: Int) {
        context.villainDataStore.edit { it[Keys.MAX_SCROLLBACK_LINES] = lines.coerceIn(100, 5000) }
    }

    // --- Identity & Connection / Network ---
    suspend fun setDefaultIdentity(
        nick: String,
        altNick: String,
        ident: String? = null,
        realName: String? = null,
    ) {
        context.villainDataStore.edit {
            if (nick.isNotBlank()) it[Keys.DEFAULT_NICK] = nick.trim()
            if (altNick.isNotBlank()) it[Keys.DEFAULT_ALT_NICK] = altNick.trim()
            if (!ident.isNullOrBlank()) it[Keys.DEFAULT_IDENT] = ident.trim()
            if (!realName.isNullOrBlank()) it[Keys.DEFAULT_REAL_NAME] = realName.trim()
        }
    }

    suspend fun setAutoReconnect(enabled: Boolean, delaySec: Int? = null) {
        context.villainDataStore.edit {
            it[Keys.AUTO_RECONNECT_ENABLED] = enabled
            if (delaySec != null) it[Keys.AUTO_RECONNECT_DELAY_SEC] = delaySec.coerceIn(1, 120)
        }
    }

    suspend fun setAutoRejoinOnKick(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.AUTO_REJOIN_ON_KICK] = enabled }
    }

    suspend fun setAutoConnectOnStartup(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.AUTO_CONNECT_ON_STARTUP] = enabled }
    }

    suspend fun setLagPingIntervalSec(seconds: Int) {
        context.villainDataStore.edit { it[Keys.LAG_PING_INTERVAL_SEC] = seconds.coerceIn(10, 300) }
    }

    suspend fun setReconnectOnNetworkHandoff(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.RECONNECT_ON_HANDOFF] = enabled }
    }

    suspend fun setDccPassiveDefault(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.DCC_PASSIVE_DEFAULT] = enabled }
    }

    suspend fun setDccBlockDangerousExts(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.DCC_BLOCK_DANGEROUS_EXTS] = enabled }
    }

    // --- Away ---
    suspend fun setAwayDefaultReason(reason: String) {
        context.villainDataStore.edit { it[Keys.AWAY_DEFAULT_REASON] = reason }
    }

    suspend fun setAwayNickPattern(pattern: String) {
        context.villainDataStore.edit { it[Keys.AWAY_NICK_PATTERN] = pattern.trim() }
    }

    suspend fun setAutoAway(enabled: Boolean, minutes: Int? = null) {
        context.villainDataStore.edit {
            it[Keys.AUTO_AWAY_ENABLED] = enabled
            if (minutes != null) it[Keys.AUTO_AWAY_MINUTES] = minutes.coerceIn(1, 240)
        }
    }

    suspend fun setAutoUnawayOnSend(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.AUTO_UNAWAY_ON_SEND] = enabled }
    }

    suspend fun setAwayDisableNotifications(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.AWAY_DISABLE_NOTIFICATIONS] = enabled }
    }

    // --- Notifications & Highlighting ---
    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setNotifyOnMentions(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.NOTIFY_ON_MENTIONS] = enabled }
    }

    suspend fun setNotifyOnPrivateMessages(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.NOTIFY_ON_PM] = enabled }
    }

    suspend fun setNotifyOnAllMessages(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.NOTIFY_ON_ALL] = enabled }
    }

    suspend fun setDoNotDisturb(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.DO_NOT_DISTURB] = enabled }
    }

    suspend fun setHighlightWords(words: List<String>) {
        context.villainDataStore.edit { it[Keys.HIGHLIGHT_WORDS] = encodeList(words) }
    }

    // --- Writing & Input ---
    suspend fun setEnterKeySends(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.ENTER_KEY_SENDS] = enabled }
    }

    suspend fun setNickCompleteEnabled(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.NICK_COMPLETE_ENABLED] = enabled }
    }

    suspend fun setNickCompleteSuffix(suffix: String) {
        context.villainDataStore.edit { it[Keys.NICK_COMPLETE_SUFFIX] = suffix }
    }

    suspend fun setDecorEnabled(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.DECOR_ENABLED] = enabled }
    }

    suspend fun setDecorBold(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.DECOR_BOLD] = enabled }
    }

    suspend fun setDecorUnderline(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.DECOR_UNDERLINE] = enabled }
    }

    // --- V-Colors Studio ---
    suspend fun setVColorsEnabled(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.VCOLORS_ENABLED] = enabled }
    }

    suspend fun updateVColors(
        enabled: Boolean? = null,
        mode: String? = null,
        selectedPresetId: String? = null,
        fg: Int? = null,
        bg: Int? = null,
        clearBg: Boolean = false,
        bold: Boolean? = null,
        underline: Boolean? = null,
        italic: Boolean? = null,
        textPrefix: String? = null,
        textSuffix: String? = null,
        nickWrapEnabled: Boolean? = null,
        nickIncludeRank: Boolean? = null,
        nickPrefix: String? = null,
        nickSuffix: String? = null,
        emotionsClassicEnabled: Boolean? = null,
        emotionsBdchatEnabled: Boolean? = null,
        matrixOled: Boolean? = null,
    ) {
        context.villainDataStore.edit { prefs ->
            enabled?.let { prefs[Keys.VCOLORS_ENABLED] = it }
            mode?.let { prefs[Keys.VCOLORS_MODE] = it }
            selectedPresetId?.let { prefs[Keys.VCOLORS_SELECTED_PRESET_ID] = it }
            fg?.let { prefs[Keys.VCOLORS_FG] = if (it in 0..99) it else 99 }
            if (clearBg) {
                prefs.remove(Keys.VCOLORS_BG)
            } else if (bg != null) {
                if (bg in 0..98) prefs[Keys.VCOLORS_BG] = bg else prefs.remove(Keys.VCOLORS_BG)
            }
            bold?.let { prefs[Keys.VCOLORS_BOLD] = it }
            underline?.let { prefs[Keys.VCOLORS_UNDERLINE] = it }
            italic?.let { prefs[Keys.VCOLORS_ITALIC] = it }
            textPrefix?.let {
                prefs[Keys.VCOLORS_TEXT_PREFIX] = UserPreferencesSnapshot.repairStrippedVColorsWrapper(it)
            }
            textSuffix?.let {
                prefs[Keys.VCOLORS_TEXT_SUFFIX] = UserPreferencesSnapshot.repairStrippedVColorsWrapper(it)
            }
            nickWrapEnabled?.let { prefs[Keys.VCOLORS_NICK_WRAP_ENABLED] = it }
            nickIncludeRank?.let { prefs[Keys.VCOLORS_NICK_INCLUDE_RANK] = it }
            nickPrefix?.let {
                prefs[Keys.VCOLORS_NICK_PREFIX] = UserPreferencesSnapshot.repairStrippedVColorsWrapper(it)
            }
            nickSuffix?.let {
                prefs[Keys.VCOLORS_NICK_SUFFIX] = UserPreferencesSnapshot.repairStrippedVColorsWrapper(it)
            }
            emotionsClassicEnabled?.let { prefs[Keys.VCOLORS_EMOTIONS_CLASSIC_ENABLED] = it }
            emotionsBdchatEnabled?.let { prefs[Keys.VCOLORS_EMOTIONS_BDCHAT_ENABLED] = it }
            matrixOled?.let { prefs[Keys.VCOLORS_MATRIX_OLED] = it }
        }
    }

    /**
     * Permanently heals any already-persisted V-Colors wrapper strings in DataStore whose
     * `\u0003` control bytes were stripped (e.g. `"14[04"` / `"14]"`) or that still hold
     * legacy defaults with stray `\u0002`/`\u000F`.
     */
    suspend fun migrateVColorsWrappersIfNeeded() {
        context.villainDataStore.edit { prefs ->
            listOf(
                Keys.VCOLORS_NICK_PREFIX,
                Keys.VCOLORS_NICK_SUFFIX,
                Keys.VCOLORS_TEXT_PREFIX,
                Keys.VCOLORS_TEXT_SUFFIX,
            ).forEach { key ->
                val current = prefs[key] ?: return@forEach
                val repaired = UserPreferencesSnapshot.repairStrippedVColorsWrapper(current)
                if (repaired != current) {
                    prefs[key] = repaired
                }
            }
        }
    }

    // --- Protection & Defense ---
    suspend fun setDefenseFlags(
        udsEnabled: Boolean? = null,
        floodEnabled: Boolean? = null,
        inviteEnabled: Boolean? = null,
        profanityEnabled: Boolean? = null,
        banManagerEnabled: Boolean? = null,
        badNickEnabled: Boolean? = null,
        pmBanEnabled: Boolean? = null,
        autoOpEnabled: Boolean? = null,
        banDurationSec: Long? = null,
        banType: Int? = null,
        confirmBeforeKickBan: Boolean? = null,
    ) {
        context.villainDataStore.edit { prefs ->
            udsEnabled?.let { prefs[Keys.UDS_ENABLED] = it }
            floodEnabled?.let { prefs[Keys.FLOOD_PROTECTION_ENABLED] = it }
            inviteEnabled?.let { prefs[Keys.INVITE_PROTECTION_ENABLED] = it }
            profanityEnabled?.let { prefs[Keys.PROFANITY_PROTECTION_ENABLED] = it }
            banManagerEnabled?.let { prefs[Keys.BAN_MGR_ENABLED] = it }
            badNickEnabled?.let { prefs[Keys.BAD_NICK_ENABLED] = it }
            pmBanEnabled?.let { prefs[Keys.PM_BAN_ENABLED] = it }
            autoOpEnabled?.let { prefs[Keys.AUTO_OP_ENABLED] = it }
            banDurationSec?.let { prefs[Keys.DEFAULT_BAN_DURATION_SEC] = it.coerceIn(60L, 86_400L) }
            banType?.let { prefs[Keys.DEFAULT_BAN_TYPE] = it.coerceIn(0, 4) }
            confirmBeforeKickBan?.let { prefs[Keys.CONFIRM_BEFORE_KICK_BAN] = it }
        }
    }

    // --- Security & Privacy ---
    suspend fun setAllowScreenshots(allowed: Boolean) {
        context.villainDataStore.edit { it[Keys.ALLOW_SCREENSHOTS] = allowed }
    }

    // --- Background & Battery ---
    suspend fun setKeepConnectionAlive(enabled: Boolean) {
        context.villainDataStore.edit { it[Keys.KEEP_CONNECTION_ALIVE] = enabled }
    }

    suspend fun setBatteryPromptDismissed(dismissed: Boolean) {
        context.villainDataStore.edit { it[Keys.BATTERY_PROMPT_DISMISSED] = dismissed }
    }

    // --- Services ---
    suspend fun setServiceNicks(nicks: List<String>) {
        context.villainDataStore.edit { it[Keys.SERVICE_NICKS] = encodeList(nicks) }
    }

    // --- Channel Bookmarks, Favorites, Notes, Blacklist & Notify List ---
    suspend fun toggleBookmarkedChannel(network: String, channel: String): Boolean {
        val key = UserPreferencesSnapshot.channelKey(network, channel)
        var added = false
        context.villainDataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.BOOKMARKED_CHANNELS]).toMutableSet()
            added = if (key in current) {
                current.remove(key)
                false
            } else {
                current.add(key)
                true
            }
            prefs[Keys.BOOKMARKED_CHANNELS] = encodeList(current.toList())
        }
        return added
    }

    suspend fun toggleFavoriteChannel(network: String, channel: String): Boolean {
        val key = UserPreferencesSnapshot.channelKey(network, channel)
        var added = false
        context.villainDataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.FAVORITE_CHANNELS]).toMutableSet()
            added = if (key in current) {
                current.remove(key)
                false
            } else {
                current.add(key)
                true
            }
            prefs[Keys.FAVORITE_CHANNELS] = encodeList(current.toList())
        }
        return added
    }

    suspend fun setChannelNote(network: String, channel: String, note: String) {
        val key = UserPreferencesSnapshot.channelKey(network, channel)
        context.villainDataStore.edit { prefs ->
            val current = decodeMap(prefs[Keys.CHANNEL_NOTES]).toMutableMap()
            val cleaned = note.trim().replace("\n", " ")
            if (cleaned.isEmpty()) current.remove(key) else current[key] = cleaned
            prefs[Keys.CHANNEL_NOTES] = encodeMap(current)
        }
    }

    suspend fun toggleBlacklistedChannel(network: String, channel: String): Boolean {
        val key = UserPreferencesSnapshot.channelKey(network, channel)
        var added = false
        context.villainDataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.BLACKLISTED_CHANNELS]).toMutableSet()
            added = if (key in current) {
                current.remove(key)
                false
            } else {
                current.add(key)
                true
            }
            prefs[Keys.BLACKLISTED_CHANNELS] = encodeList(current.toList())
        }
        return added
    }

    suspend fun toggleNotifyNick(nick: String): Boolean {
        val cleaned = nick.trim()
        if (cleaned.isEmpty()) return false
        var added = false
        context.villainDataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.NOTIFY_NICKS]).toMutableList()
            val existingIdx = current.indexOfFirst { it.equals(cleaned, ignoreCase = true) }
            added = if (existingIdx >= 0) {
                current.removeAt(existingIdx)
                false
            } else {
                current.add(cleaned)
                true
            }
            prefs[Keys.NOTIFY_NICKS] = encodeList(current)
        }
        return added
    }

    suspend fun markDefaultLiberaCleaned() {
        context.villainDataStore.edit { it[Keys.DEFAULT_LIBERA_CLEANED] = true }
    }

    suspend fun markDefaultBdchatAutoJoinSeeded() {
        context.villainDataStore.edit { it[Keys.DEFAULT_BDCHAT_AUTO_JOIN_SEEDED] = true }
    }

    /**
     * Migrates unmodified legacy default identity values (`ViLLaiN` / `FeaR` / `V-irc_User` /
     * `V-irc_User2` / `ViLLaiN_Irc` / `ViLLaiN mIRC Android`) to the updated `Vill_User` /
     * `Vill_user2` defaults while preserving custom user-edited values.
     */
    suspend fun migrateLegacyDefaultIdentityIfNeeded(): Boolean {
        var ranMigration = false
        context.villainDataStore.edit { prefs ->
            if (prefs[Keys.DEFAULT_IDENTITY_MIGRATED_V3] == true) return@edit
            ranMigration = true
            val curNick = prefs[Keys.DEFAULT_NICK]
            if (
                curNick.isNullOrBlank() ||
                curNick == "ViLLaiN" ||
                curNick.equals("V-irc_User", ignoreCase = true)
            ) {
                prefs[Keys.DEFAULT_NICK] = UserPreferencesSnapshot.DEFAULT_NICK
            }
            val curAlt = prefs[Keys.DEFAULT_ALT_NICK]
            if (
                curAlt.isNullOrBlank() ||
                curAlt == "FeaR" ||
                curAlt.equals("V-irc_User2", ignoreCase = true)
            ) {
                prefs[Keys.DEFAULT_ALT_NICK] = UserPreferencesSnapshot.DEFAULT_ALT_NICK
            }
            val curIdent = prefs[Keys.DEFAULT_IDENT]
            if (
                curIdent.isNullOrBlank() ||
                curIdent == "ViLLaiN" ||
                curIdent.equals("ViLLaiN_Irc", ignoreCase = true) ||
                curIdent.equals("V-irc_User", ignoreCase = true)
            ) {
                prefs[Keys.DEFAULT_IDENT] = UserPreferencesSnapshot.DEFAULT_IDENT
            }
            val curReal = prefs[Keys.DEFAULT_REAL_NAME]
            if (curReal.isNullOrBlank() || curReal == "ViLLaiN mIRC Android") {
                prefs[Keys.DEFAULT_REAL_NAME] = UserPreferencesSnapshot.DEFAULT_REAL_NAME
            }
            prefs[Keys.DEFAULT_IDENTITY_MIGRATED_V2] = true
            prefs[Keys.DEFAULT_IDENTITY_MIGRATED_V3] = true
        }
        return ranMigration
    }

    suspend fun setDismissedUpdateTag(tag: String) {
        context.villainDataStore.edit { it[Keys.DISMISSED_UPDATE_TAG] = tag.trim() }
    }

    // --- Reset ---
    suspend fun resetAllToDefaults() {
        context.villainDataStore.edit {
            val cleaned = it[Keys.DEFAULT_LIBERA_CLEANED] ?: false
            val autoJoinSeeded = it[Keys.DEFAULT_BDCHAT_AUTO_JOIN_SEEDED] ?: false
            it.clear()
            if (cleaned) it[Keys.DEFAULT_LIBERA_CLEANED] = true
            if (autoJoinSeeded) it[Keys.DEFAULT_BDCHAT_AUTO_JOIN_SEEDED] = true
            it[Keys.DEFAULT_IDENTITY_MIGRATED_V2] = true
            it[Keys.DEFAULT_IDENTITY_MIGRATED_V3] = true
        }
    }

    internal companion object {
        fun encodeList(items: List<String>): String =
            items.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")

        fun decodeList(raw: String?): List<String> =
            raw.orEmpty().split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

        fun encodeMap(map: Map<String, String>): String =
            map.entries
                .filter { it.key.isNotBlank() && it.value.isNotBlank() }
                .joinToString("\n") { "${it.key}\t${it.value.replace("\t", " ").replace("\n", " ")}" }

        fun decodeMap(raw: String?): Map<String, String> =
            raw.orEmpty()
                .split('\n')
                .mapNotNull { line ->
                    val idx = line.indexOf('\t')
                    if (idx > 0) line.substring(0, idx) to line.substring(idx + 1) else null
                }
                .toMap()
    }
}
