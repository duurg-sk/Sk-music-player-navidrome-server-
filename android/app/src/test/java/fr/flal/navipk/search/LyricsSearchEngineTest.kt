package fr.flal.navipk.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsSearchEngineTest {
    private val engine = LyricsSearchEngine().apply {
        put("tumhiho", listOf("हम तेरे बिन अब रह नहीं सकते", "तुम ही हो, अब तुम ही हो"))
        put("kabhi", listOf("कभी जो बादल बरसे", "मैं देखूं तुझे आँखें भर के"))
        put("terebina", listOf("तेरे बिना ज़िंदगी"))
        put("channa", listOf("अच्छा चलता हूँ", "चन्ना मेरेया मेरेया"))
        put("dilse", listOf("दिल से रे"))
        put("love", listOf("ये मोहब्बत है"))
        put("numb", listOf("I tried so hard and got so far", "But in the end it doesn't even matter"))
        put("other", listOf("Hard times are far behind"))
    }

    private fun top(query: String) = engine.search(query).firstOrNull()?.songId

    @Test fun romanHindiFindsDevanagari() {
        assertEquals("tumhiho", top("tum hi ho"))
        assertEquals("kabhi", top("kabhi jo badal barse"))
        assertEquals("terebina", top("tere bina"))
        assertEquals("channa", top("channa mereya"))
        assertEquals("dilse", top("dil se"))
    }

    @Test fun spellingVariants() {
        for (q in listOf("mohabbat", "muhabbat", "mohobbat", "mohabat")) assertEquals(q, "love", top(q))
        assertEquals("kabhi", top("kabhi jo baadal barsey").also { })
        assertEquals("terebina", top("tere bina zindagi"))
        assertEquals("kabhi", top("mein dekhun tujhe"))
    }

    @Test fun devanagariQuery() {
        assertEquals("tumhiho", top("तुम ही हो"))
        assertEquals("kabhi", top("आंखें"))
    }

    @Test fun englishPhraseRanksFirstAndHighlights() {
        val result = engine.search("I tried so hard and got so far").first()
        assertEquals("numb", result.songId)
        assertEquals("I tried so hard and got so far", result.excerpt)
        assertEquals("tried", result.excerpt.substring(result.highlights[1]))
        assertEquals("numb", top("doesnt even matt"))
    }

    @Test fun missingAndRemoved() {
        assertTrue(engine.search("zzzz qqqq").isEmpty())
        assertTrue(engine.search("").isEmpty())
        engine.put("empty", emptyList())
        engine.remove("dilse")
        assertTrue(engine.search("dil se").none { it.songId == "dilse" })
    }

    @Test fun largeLibraryStaysFast() {
        val big = LyricsSearchEngine()
        repeat(10_000) { i -> big.put("s$i", List(30) { l -> "word${(i * 7 + l) % 3000} तुम ही हो line$l" }) }
        val start = System.nanoTime()
        big.search("tum hi ho word12")
        val ms = (System.nanoTime() - start) / 1_000_000
        println("search over 10000 songs: $ms ms")
        assertTrue("took $ms ms", ms < 5_000)
    }
}
