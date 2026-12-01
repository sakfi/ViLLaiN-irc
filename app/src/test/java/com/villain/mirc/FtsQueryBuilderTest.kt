package com.villain.mirc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FtsQueryBuilderTest {

    @Test
    fun rejectsTooShortOrPunctuationOnlyQueries() {
        assertNull(MainViewModel.buildFts4Query(""))
        assertNull(MainViewModel.buildFts4Query("a"))
        assertNull(MainViewModel.buildFts4Query("   "))
        assertNull(MainViewModel.buildFts4Query("#*\"():-"))
    }

    @Test
    fun sanitizesSpecialCharactersAndMultiWordQueriesForFts4() {
        assertEquals("bangladesh*", MainViewModel.buildFts4Query("#bangladesh"))
        assertEquals("hello* world*", MainViewModel.buildFts4Query("Hello, World!"))
        assertEquals("kick* or* ban*", MainViewModel.buildFts4Query("kick OR ban"))
        assertEquals("foo* bar*", MainViewModel.buildFts4Query("\"foo-bar\"*"))
    }
}
