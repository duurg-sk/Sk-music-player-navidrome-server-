package fr.flal.navipk.search

import kotlin.math.ceil

data class LyricsMatch(
    val songId: String,
    val score: Double,
    val excerpt: String,
    /** Character ranges of the matched words inside [excerpt]. */
    val highlights: List<IntRange>
)

/**
 * In-memory inverted index over cached lyrics. A query is compared against the list of
 * distinct words first, so cost grows with vocabulary size rather than total lyric text.
 */
class LyricsSearchEngine {
    private class Word(val text: String) {
        val key = Phonetics.key(text)
        val loose = Phonetics.looseKey(key)
        val devanagari = Phonetics.isDevanagari(text)
        val songs = HashSet<String>()
    }

    private class Doc(val lines: List<String>, val words: IntArray, val lineOf: IntArray, val starts: IntArray, val ends: IntArray)

    private val wordIds = HashMap<String, Int>()
    private val words = ArrayList<Word>()
    private val docs = HashMap<String, Doc>()

    @Synchronized
    fun put(songId: String, lines: List<String>) {
        remove(songId)
        val ids = ArrayList<Int>()
        val lineOf = ArrayList<Int>()
        val starts = ArrayList<Int>()
        val ends = ArrayList<Int>()
        lines.forEachIndexed { lineIndex, line ->
            for (token in Phonetics.tokenize(line)) {
                val id = wordIds.getOrPut(token.word) { words.add(Word(token.word)); words.size - 1 }
                words[id].songs.add(songId)
                ids.add(id); lineOf.add(lineIndex); starts.add(token.start); ends.add(token.end)
            }
        }
        if (ids.isNotEmpty()) {
            docs[songId] = Doc(lines, ids.toIntArray(), lineOf.toIntArray(), starts.toIntArray(), ends.toIntArray())
        }
    }

    @Synchronized
    fun remove(songId: String) {
        val doc = docs.remove(songId) ?: return
        for (id in doc.words) words[id].songs.remove(songId)
    }

    @Synchronized
    fun clear() {
        docs.clear(); words.clear(); wordIds.clear()
    }

    /** Word id to match quality (1.0 = identical spelling) for one query word. */
    private fun matches(query: String, allowPrefix: Boolean): Map<Int, Double> {
        val key = Phonetics.key(query)
        val loose = Phonetics.looseKey(key)
        val result = HashMap<Int, Double>()
        words.forEachIndexed { id, word ->
            if (word.songs.isEmpty()) return@forEachIndexed
            val quality = when {
                word.text == query -> 1.0
                key.isNotEmpty() && word.key == key -> 0.9
                allowPrefix && query.length >= 2 && word.text.startsWith(query) -> 0.75
                allowPrefix && key.length >= 3 && word.key.startsWith(key) -> 0.7
                // Skeletons are noisy for English, so require a long word or Hindi lyrics.
                loose.length >= 3 && word.loose == loose && (word.devanagari || query.length >= 6) -> 0.6
                key.length >= 5 && Phonetics.withinOneEdit(key, word.key) -> 0.5
                else -> return@forEachIndexed
            }
            result[id] = quality
        }
        return result
    }

    @Synchronized
    fun search(query: String, limit: Int = 30): List<LyricsMatch> {
        val terms = Phonetics.tokenize(query).map { it.word }.take(12)
        if (terms.isEmpty() || terms.sumOf { it.length } < 2) return emptyList()
        // The last word may still be being typed.
        val matched = terms.mapIndexed { i, term -> matches(term, i == terms.lastIndex) }
        val needed = if (terms.size <= 2) terms.size else ceil(terms.size * 0.6).toInt()

        val hits = HashMap<String, Int>()
        for (termMatches in matched) {
            val songs = HashSet<String>()
            termMatches.keys.forEach { songs.addAll(words[it].songs) }
            songs.forEach { hits[it] = (hits[it] ?: 0) + 1 }
        }
        return hits.asSequence()
            .filter { it.value >= needed }
            .mapNotNull { (songId, _) -> docs[songId]?.let { score(songId, it, matched) } }
            .sortedWith(compareByDescending<LyricsMatch> { it.score }.thenBy { it.songId })
            .take(limit)
            .toList()
    }

    private fun score(songId: String, doc: Doc, matched: List<Map<Int, Double>>): LyricsMatch? {
        val n = matched.size
        val best = DoubleArray(n)
        val lineTerms = HashMap<Int, HashSet<Int>>()
        val hitTokens = HashSet<Int>()
        var phraseAt = -1
        var phraseQuality = 0.0
        for (i in doc.words.indices) {
            for (t in 0 until n) {
                val quality = matched[t][doc.words[i]] ?: continue
                if (quality > best[t]) best[t] = quality
                lineTerms.getOrPut(doc.lineOf[i]) { HashSet() }.add(t)
                hitTokens.add(i)
            }
            if (n > 1 && i + n <= doc.words.size) {
                var total = 0.0
                var all = true
                for (t in 0 until n) {
                    val quality = matched[t][doc.words[i + t]]
                    if (quality == null) { all = false; break }
                    total += quality
                }
                if (all && total / n > phraseQuality) { phraseQuality = total / n; phraseAt = i }
            }
        }
        val found = best.count { it > 0.0 }
        if (found == 0) return null
        val bestLine = lineTerms.entries.maxWithOrNull(
            compareBy<Map.Entry<Int, HashSet<Int>>> { it.value.size }.thenByDescending { it.key }
        ) ?: return null

        var score = 100.0 * found / n + 50.0 * bestLine.value.size / n + 60.0 * best.sum() / n
        if (phraseAt >= 0) score += 200.0 * phraseQuality

        val firstLine = if (phraseAt >= 0) doc.lineOf[phraseAt] else bestLine.key
        val lastLine = if (phraseAt >= 0) doc.lineOf[phraseAt + n - 1] else bestLine.key
        val excerpt = StringBuilder()
        val offsets = HashMap<Int, Int>()
        for (line in firstLine..lastLine) {
            if (excerpt.isNotEmpty()) excerpt.append(" / ")
            offsets[line] = excerpt.length
            excerpt.append(doc.lines[line])
        }
        val highlights = hitTokens.sorted().mapNotNull { i ->
            val offset = offsets[doc.lineOf[i]] ?: return@mapNotNull null
            (offset + doc.starts[i]) until (offset + doc.ends[i])
        }
        return LyricsMatch(songId, score, excerpt.toString(), highlights)
    }
}
