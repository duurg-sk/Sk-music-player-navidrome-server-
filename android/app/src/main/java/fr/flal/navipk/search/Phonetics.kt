package fr.flal.navipk.search

import java.text.Normalizer

/** A word of a lyric line, with its character range in the original text. */
data class Token(val word: String, val start: Int, val end: Int)

/**
 * Turns Devanagari and Roman Hindi into comparable sound keys. Keys are only held in
 * memory for searching; lyrics are always stored in their original script.
 */
object Phonetics {
    private const val NUKTA = '\u093C'
    private const val VIRAMA = '\u094D'
    private const val ANUSVARA = '\u0902'
    private const val CHANDRABINDU = '\u0901'
    private const val VISARGA = '\u0903'

    private val consonants = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "n",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "n",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'ळ' to "l",
        'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h"
    )
    private val vowels = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ii", 'उ' to "u", 'ऊ' to "uu",
        'ऋ' to "ri", 'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऑ' to "o", 'ऍ' to "e"
    )
    private val matras = mapOf(
        '\u093E' to "aa", '\u093F' to "i", '\u0940' to "ii", '\u0941' to "u", '\u0942' to "uu",
        '\u0943' to "ri", '\u0947' to "e", '\u0948' to "ai", '\u094B' to "o", '\u094C' to "au",
        '\u0949' to "o", '\u0945' to "e"
    )
    private val nasalConjunct = Regex("[ङञणनम]\u094D(?=[क-ह])")
    private val combiningLatin = Regex("[\u0300-\u036F]")

    fun isDevanagari(text: String): Boolean = text.any { it in '\u0900'..'\u097F' }

    /** Canonical spelling within the word's own script. */
    fun normalize(word: String): String {
        val decomposed = Normalizer.normalize(word.lowercase(), Normalizer.Form.NFD)
        return if (isDevanagari(decomposed)) {
            decomposed.filter { it != NUKTA && it != '\u200C' && it != '\u200D' }
                .replace(CHANDRABINDU, ANUSVARA)
                .replace(nasalConjunct, ANUSVARA.toString())
        } else {
            // Only Latin accents are removed; marks of other Indic scripts carry vowels.
            Normalizer.normalize(decomposed.replace(combiningLatin, ""), Normalizer.Form.NFC)
        }
    }

    fun tokenize(text: String): List<Token> {
        val tokens = ArrayList<Token>()
        var start = -1
        fun flush(end: Int) {
            if (start >= 0) {
                val word = normalize(text.substring(start, end).replace("'", "").replace("’", ""))
                if (word.isNotEmpty()) tokens.add(Token(word, start, end))
                start = -1
            }
        }
        for (i in text.indices) {
            val c = text[i]
            val type = Character.getType(c)
            val partOfWord = Character.isLetterOrDigit(c) ||
                type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt() ||
                c == '\u200C' || c == '\u200D' ||
                ((c == '\'' || c == '’') && start >= 0)
            if (partOfWord) {
                if (start < 0) start = i
            } else flush(i)
        }
        flush(text.length)
        return tokens
    }

    private class Syllable(val consonant: String, var vowel: String, var inherent: Boolean, var tail: String = "")

    /** Devanagari to Roman, with Hindi schwa deletion (बरसे -> barse, not barase). */
    fun romanize(word: String): String {
        if (!isDevanagari(word)) return word
        val syllables = ArrayList<Syllable>()
        for (c in word) {
            val consonant = consonants[c]
            val vowel = vowels[c]
            val matra = matras[c]
            val last = syllables.lastOrNull()
            when {
                consonant != null -> syllables.add(Syllable(consonant, "a", true))
                vowel != null -> syllables.add(Syllable("", vowel, false))
                matra != null && last != null -> { last.vowel = matra; last.inherent = false }
                c == VIRAMA && last != null -> { last.vowel = ""; last.inherent = false }
                c == ANUSVARA && last != null -> last.tail += "n"
                c == VISARGA && last != null -> last.tail += "h"
            }
        }
        if (syllables.size > 1) {
            val end = syllables.last()
            if (end.inherent && end.tail.isEmpty()) end.vowel = ""
            for (i in syllables.size - 2 downTo 1) {
                val s = syllables[i]
                val next = syllables[i + 1]
                if (s.inherent && s.tail.isEmpty() && syllables[i - 1].vowel.isNotEmpty() &&
                    next.consonant.isNotEmpty() && next.vowel.isNotEmpty()
                ) s.vowel = ""
            }
        }
        return syllables.joinToString("") { it.consonant + it.vowel + it.tail }
    }

    private val rewrites = listOf(
        "chh" to "ch", "sh" to "s", "ph" to "f", "w" to "v", "z" to "j", "q" to "k",
        "x" to "ks", "ck" to "k", "aa" to "a", "ee" to "i", "ii" to "i", "oo" to "u",
        "uu" to "u", "ai" to "e", "ei" to "e", "au" to "o", "ou" to "o"
    )

    /** Sound key shared by "tum"/तुम, "badal"/बादल, "main"/"mein"/मैं. */
    fun key(word: String): String {
        var s = romanize(word)
        for ((from, to) in rewrites) s = s.replace(from, to)
        val out = StringBuilder()
        for (c in s) if (out.isEmpty() || out.last() != c || c.isDigit()) out.append(c)
        // A silent final h: woh/vo, yeh/ye.
        if (out.length > 2 && out.last() == 'h' && out[out.length - 2] in "aeiou") out.setLength(out.length - 1)
        return out.toString()
    }

    /** Consonant skeleton for spelling variants (mohabbat, muhabbat, mohobbat). */
    fun looseKey(key: String): String {
        if (key.isEmpty()) return key
        var s = key
        // Final nasal is often dropped when typing: nahin / nahi.
        if (s.length > 3 && s.last() == 'n' && s[s.length - 2] in "aeiou") s = s.dropLast(1)
        val first = if (s[0] in "aeiou") "a" else s[0].toString()
        return first + s.drop(1).filter { it !in "aeiou" }
    }

    /** True when the two strings differ by at most one insertion, deletion or substitution. */
    fun withinOneEdit(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        return when {
            a.length == b.length -> i == a.length || a.substring(i + 1) == b.substring(i + 1)
            a.length > b.length -> a.substring(i + 1) == b.substring(i)
            else -> a.substring(i) == b.substring(i + 1)
        }
    }
}
