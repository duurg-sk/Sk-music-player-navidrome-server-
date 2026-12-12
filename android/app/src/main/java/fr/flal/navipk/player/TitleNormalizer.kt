package fr.flal.navipk.player

import java.text.Normalizer
import java.util.Locale

/**
 * Title matching ported from the user's Python auto-queue script:
 * NFKC, remove bracketed metadata, strip accents, normalize punctuation,
 * ignore spaces for a second pass, and use conservative fuzzy matching.
 */
object TitleNormalizer {
    private val bracketed = Regex("""\\([^)]*\\)|\\[[^\\]]*\\]|\\{[^}]*\\}""")
    private val dashSuffix = Regex("""\\s[-–—:|]\\s""")
    private val featuring = Regex("""\\b(?:feat|ft|featuring)\\b\\.?""", RegexOption.IGNORE_CASE)

    fun cleanTitle(title: String?): String {
        if (title.isNullOrBlank()) return ""
        var value = Normalizer.normalize(title, Normalizer.Form.NFKC)
        var previous: String
        do {
            previous = value
            value = bracketed.replace(value, " ")
        } while (previous != value)

        value = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFKD)
            .filterNot { Character.getType(it) == Character.NON_SPACING_MARK.toInt() }
            .replace("&", " and ")

        return value.map { if (it.isLetterOrDigit()) it else ' ' }
            .joinToString("")
            .trim()
            .replace(Regex("""\\s+"""), " ")
    }

    fun compactTitle(title: String?): String = cleanTitle(title).replace(" ", "")

    /** Candidate forms mirror the Python title_variants() helper. */
    fun variants(title: String?): List<String> {
        if (title.isNullOrBlank()) return emptyList()
        val values = mutableListOf(title)
        val head = dashSuffix.split(title, limit = 2).firstOrNull() ?: title
        values.add(head)
        values.add(featuring.split(head, limit = 2).firstOrNull() ?: head)
        return values.map(::cleanTitle).filter { it.isNotBlank() }.distinct()
    }

    /**
     * Returns a conservative normalized edit similarity in [0, 1].
     * Used only after exact and compact matching fail.
     */
    fun similarity(first: String, second: String): Double {
        if (first == second) return 1.0
        if (first.isBlank() || second.isBlank()) return 0.0
        val a = first
        val b = second
        if (kotlin.math.abs(a.length - b.length) > maxOf(a.length, b.length) * 0.12) return 0.0

        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                current[j + 1] = minOf(
                    current[j] + 1,
                    previous[j + 1] + 1,
                    previous[j] + cost
                )
            }
            previous = current
        }
        return 1.0 - previous[b.length].toDouble() / maxOf(a.length, b.length)
    }

    fun scoreMatch(
        candidateTitle: String,
        candidateArtist: String?,
        candidateDurationSec: Int?,
        songTitle: String,
        songArtist: String?,
        songDurationSec: Int?
    ): Double {
        val candidate = cleanTitle(candidateTitle)
        val song = cleanTitle(songTitle)
        if (candidate.isBlank() || song.isBlank()) return 0.0

        val titleScore = when {
            candidate == song -> 1.0
            compactTitle(candidate) == compactTitle(song) -> 0.99
            else -> similarity(compactTitle(candidate), compactTitle(song))
        }
        if (titleScore < 0.88) return 0.0

        var artistScore = 0.5
        if (!candidateArtist.isNullOrBlank() && !songArtist.isNullOrBlank()) {
            val c = cleanTitle(candidateArtist)
            val s = cleanTitle(songArtist)
            artistScore = when {
                c == s -> 1.0
                c.contains(s) || s.contains(c) -> 0.85
                c.split(" ").intersect(s.split(" ").toSet()).isNotEmpty() -> 0.7
                else -> 0.2
            }
        }

        var durationScore = 0.7
        val cDuration = candidateDurationSec ?: 0
        val sDuration = songDurationSec ?: 0
        if (cDuration > 0 && sDuration > 0) {
            val difference = kotlin.math.abs(cDuration - sDuration)
            durationScore = when {
                difference <= 10 -> 1.0
                difference <= 25 -> 0.85
                difference <= 45 -> 0.6
                difference <= 90 -> 0.3
                else -> 0.1
            }
        }

        return titleScore * 0.60 + artistScore * 0.25 + durationScore * 0.15
    }
}
