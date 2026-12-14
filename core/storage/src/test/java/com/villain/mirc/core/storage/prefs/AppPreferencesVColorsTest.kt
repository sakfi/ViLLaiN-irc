package com.villain.mirc.core.storage.prefs

import org.junit.Assert.assertEquals
import org.junit.Test

class AppPreferencesVColorsTest {

    @Test
    fun defaultNickWrappersCarryRealMircColorBytes() {
        val snapshot = UserPreferencesSnapshot()
        assertEquals("\u000314[\u000304", UserPreferencesSnapshot.DEFAULT_VCOLORS_NICK_PREFIX)
        assertEquals("\u000314]", UserPreferencesSnapshot.DEFAULT_VCOLORS_NICK_SUFFIX)
        assertEquals("\u000314[\u000304", snapshot.vColorsNickPrefix)
        assertEquals("\u000314]", snapshot.vColorsNickSuffix)
    }

    @Test
    fun repairStrippedVColorsWrapperMigratesCorruptedAndLegacyStrings() {
        assertEquals("\u000314[\u000304", UserPreferencesSnapshot.repairStrippedVColorsWrapper("14[04"))
        assertEquals("\u000314]", UserPreferencesSnapshot.repairStrippedVColorsWrapper("14]"))
        assertEquals("\u000311\u00AB\u000300", UserPreferencesSnapshot.repairStrippedVColorsWrapper("11\u00AB00"))
        assertEquals("\u000311\u00BB", UserPreferencesSnapshot.repairStrippedVColorsWrapper("11\u00BB"))
        assertEquals("\u000304(\u000315", UserPreferencesSnapshot.repairStrippedVColorsWrapper("04(15"))
        assertEquals("\u000304)", UserPreferencesSnapshot.repairStrippedVColorsWrapper("04)"))
        assertEquals("\u000314[\u000304", UserPreferencesSnapshot.repairStrippedVColorsWrapper("\u0002\u000314[\u000304"))
        assertEquals("\u000314]", UserPreferencesSnapshot.repairStrippedVColorsWrapper("\u000314]\u000F"))
        assertEquals("» ", UserPreferencesSnapshot.repairStrippedVColorsWrapper("» "))
    }
}
