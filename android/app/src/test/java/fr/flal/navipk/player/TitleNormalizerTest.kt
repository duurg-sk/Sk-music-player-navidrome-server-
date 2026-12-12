package fr.flal.navipk.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleNormalizerTest {
    @Test
    fun removesVersionMetadataAndPunctuation() {
        assertEquals(
            "tum hi ho",
            TitleNormalizer.cleanTitle("Tum Hi Ho (Aashiqui 2) [Slowed + Reverb]")
        )
    }

    @Test
    fun variantsRemoveFeaturingAndDashSuffix() {
        val variants = TitleNormalizer.variants("Song Name - Remastered 2024 feat. Artist")
        assertTrue(variants.contains("song name"))
    }

    @Test
    fun exactTitleScoresAboveDifferentTitle() {
        val exact = TitleNormalizer.scoreMatch("Kesariya", "Arijit Singh", 268, "Kesariya", "Arijit Singh", 268)
        val different = TitleNormalizer.scoreMatch("Kesariya", "Arijit Singh", 268, "Kehariya", "Other Artist", 200)
        assertTrue(exact > different)
        assertEquals(1.0, exact, 0.0001)
    }
}
