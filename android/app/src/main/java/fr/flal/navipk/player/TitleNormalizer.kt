package fr.flal.navipk.player

import java.text.Normalizer

/**
 * Normalizes song and candidate titles to match the Python implementation:
 *
 * _BRACKETED = re.compile(r"\([^)]*\)|\[[^\]]*\]|\{[^}]*\}")
 * _NON_WORD = re.compile(r"[\W_]+")
 *
 * def clean_title(title):
 *     if not title:
 *         return ""
 *     title = unicodedata.normalize("NFKC", title)
 *     prev = None
 *     while prev != title:
 *         prev = title
 *         title = _BRACKETED.sub(" ", title)
 *     return _NON_WORD.sub(" ", title.casefold()).strip()
 */
object TitleNormalizer {
    private val BRACKETED_REGEX = Regex("""\([^)]*\)|\[[^\]]*\]|\{[^}]*\}""")
    private val NON_WORD_REGEX = Regex("""[\W_]+""")

    fun cleanTitle(title: String?): String {
        if (title.isNullOrBlank()) return ""

        var normalized = Normalizer.normalize(title, Normalizer.Form.NFKC)

        var prev: String? = null
        while (prev != normalized) {
            prev = normalized
            normalized = BRACKETED_REGEX.replace(normalized, " ")
        }

        return NON_WORD_REGEX.replace(normalized.lowercase(), " ").trim()
    }

    /**
     * Scores how well a Navidrome song matches a recommendation candidate.
     * Normalized title is the primary signal (weight 0.60).
     * Artist (weight 0.25) and duration (weight 0.15) act as secondary signals.
     */
    fun scoreMatch(
        candidateTitle: String,
        candidateArtist: String?,
        candidateDurationSec: Int?,
        songTitle: String,
        songArtist: String?,
        songDurationSec: Int?
    ): Double {
        val cleanCandidate = cleanTitle(candidateTitle)
        val cleanSong = cleanTitle(songTitle)

        if (cleanCandidate.isBlank() || cleanSong.isBlank()) return 0.0

        val titleScore = when {
            cleanCandidate == cleanSong -> 1.0
            cleanCandidate.contains(cleanSong) || cleanSong.contains(cleanCandidate) -> 0.75
            else -> 0.0
        }

        if (titleScore == 0.0) return 0.0

        var artistScore = 0.5 // neutral default
        if (!candidateArtist.isNullOrBlank() && !songArtist.isNullOrBlank()) {
            val cleanCArtist = cleanTitle(candidateArtist)
            val cleanSArtist = cleanTitle(songArtist)
            artistScore = when {
                cleanCArtist == cleanSArtist -> 1.0
                cleanCArtist.contains(cleanSArtist) || cleanSArtist.contains(cleanCArtist) -> 0.85
                else -> {
                    val cWords = cleanCArtist.split(" ").filter { it.length > 1 }.toSet()
                    val sWords = cleanSArtist.split(" ").filter { it.length > 1 }.toSet()
                    val intersection = cWords.intersect(sWords)
                    if (intersection.isNotEmpty()) 0.7 else 0.2
                }
            }
        }

        var durationScore = 0.7 // neutral default
        val sDur = songDurationSec ?: 0
        val cDur = candidateDurationSec ?: 0
        if (sDur > 0 && cDur > 0) {
            val diff = kotlin.math.abs(sDur - cDur)
            durationScore = when {
                diff <= 10 -> 1.0
                diff <= 25 -> 0.85
                diff <= 45 -> 0.6
                diff <= 90 -> 0.3
                else -> 0.1
            }
        }

        return (titleScore * 0.60) + (artistScore * 0.25) + (durationScore * 0.15)
    }
}
