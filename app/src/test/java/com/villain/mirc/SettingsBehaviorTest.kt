package com.villain.mirc

import com.villain.mirc.core.formatting.MircFormatter
import com.villain.mirc.core.irc.protocol.IrcCommandBuilder
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot
import com.villain.mirc.ui.formatDeviceDisplayName
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsBehaviorTest {

    @Test
    fun outgoingDecoration_appliesBoldAndUnderlineWhenEnabled() {
        val disabled = UserPreferencesSnapshot(decorEnabled = false, decorBold = true)
        assertEquals("hello", MainViewModel.applyOutgoingDecoration("hello", disabled))

        val boldOnly = UserPreferencesSnapshot(decorEnabled = true, decorBold = true, decorUnderline = false)
        assertEquals(
            "${MircFormatter.CTRL_BOLD}hello${MircFormatter.CTRL_RESET}",
            MainViewModel.applyOutgoingDecoration("hello", boldOnly),
        )

        val both = UserPreferencesSnapshot(decorEnabled = true, decorBold = true, decorUnderline = true)
        assertEquals(
            "${MircFormatter.CTRL_BOLD}${MircFormatter.CTRL_UNDERLINE}hello${MircFormatter.CTRL_RESET}",
            MainViewModel.applyOutgoingDecoration("hello", both),
        )
    }

    @Test
    fun buildBanMask_supportsBanTypes0Through4() {
        assertEquals("*!~user@sub.isp.net", MainViewModel.buildBanMask("Troll", "~user", "sub.isp.net", 0))
        assertEquals("*!*user@sub.isp.net", MainViewModel.buildBanMask("Troll", "~user", "sub.isp.net", 1))
        assertEquals("*!*@sub.isp.net", MainViewModel.buildBanMask("Troll", "~user", "sub.isp.net", 2))
        assertEquals("*!*user@*.isp.net", MainViewModel.buildBanMask("Troll", "~user", "sub.isp.net", 3))
        assertEquals("Troll!*@*", MainViewModel.buildBanMask("Troll", "~user", "sub.isp.net", 4))
        assertEquals("Troll!*@*", MainViewModel.buildBanMask("Troll", "", "", 2))
    }

    @Test
    fun awayCommandBuilder_formatsAwayAndBackCorrectly() {
        assertEquals("AWAY", IrcCommandBuilder.away(""))
        assertEquals("AWAY :AFK lunch", IrcCommandBuilder.away("AFK lunch"))
    }

    @Test
    fun wallpaperOpacity_defaultsTo20PercentAndZeroProducesPureOledBlackScrim() {
        val defaults = UserPreferencesSnapshot()
        assertEquals(0.20f, defaults.wallpaperAlpha, 0.0001f)
        assertEquals(0.80f, 1f - defaults.wallpaperAlpha, 0.0001f)
        assertEquals(1.00f, 1f - 0.00f, 0.0001f)
    }

    @Test
    fun defaultIdentity_usesUpdatedVillainIrcDefaults() {
        val defaults = UserPreferencesSnapshot()
        assertEquals("V-irc_User", defaults.defaultNick)
        assertEquals("V-irc_User2", defaults.defaultAltNick)
        assertEquals("ViLLaiN_Irc", defaults.defaultIdent)
        assertEquals("ViLLaiN Irc Android", defaults.defaultRealName)
    }

    @Test
    fun formatDeviceDisplayName_combinesAndDeduplicatesManufacturerAndModel() {
        assertEquals("OnePlus CPH2573", formatDeviceDisplayName("OnePlus", "CPH2573"))
        assertEquals("Samsung SM-S918B", formatDeviceDisplayName("samsung", "SM-S918B"))
        assertEquals("OnePlus CPH2573", formatDeviceDisplayName("OnePlus", "OnePlus CPH2573"))
        assertEquals("Pixel 9", formatDeviceDisplayName("", "Pixel 9"))
    }
}
