package fr.flal.navipk.player

import org.junit.Assert.assertEquals
import org.junit.Test

class LrcParserTest {
    @Test
    fun parsesMultipleTimestampsOnOneLine() {
        assertEquals(
            listOf(LyricLine(1_200L, "Shared line"), LyricLine(2_340L, "Shared line")),
            LrcParser.parse("[00:01.2][00:02.34]Shared line")
        )
    }

    @Test
    fun parsesMinuteAndMillisecondPrecision() {
        assertEquals(
            listOf(LyricLine(62_003L, "A line")),
            LrcParser.parse("[01:02.003]A line")
        )
    }

    @Test
    fun ignoresLinesWithoutValidTimestamps() {
        assertEquals(emptyList<LyricLine>(), LrcParser.parse("[ar:Artist]\nNo timestamp"))
    }
}
