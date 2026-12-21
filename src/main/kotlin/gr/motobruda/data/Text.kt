package gr.motobruda.data

import java.text.Normalizer

private const val LATIN = "abezhikmnoptyx"
private const val GREEK = "αβεζηικμνορτυχ"

/**
 * The capital A, B, E... look the same in Greek and Latin, so a code can be typed with any keyboard.
 * Both become the same leter here, only for comparing.
 */
internal fun foldLetters(s: String): String = s.lowercase()
    .map { c -> LATIN.indexOf(c).let { if (it >= 0) GREEK[it] else if (c == 'ς') 'σ' else c } }
    .joinToString("")

// The Latin key under each Greek leter, for when the keyboard was left in the wrong language.
private const val GREEK_KEYS = "αβγδεζηθικλμνξοπρστυφχψως"
private const val LATIN_KEYS = "abgdezhuiklmnjoprstyfxcvw"

/** What the same keys would write in English, "ΛΑΔ" is "lad". The ; is the key of the Greek accent. */
internal fun latinKeys(s: String): String = stripAccents(s).lowercase().replace(";", "")
    .map { c -> GREEK_KEYS.indexOf(c).let { if (it >= 0) LATIN_KEYS[it] else c } }
    .joinToString("")

private val spaces = Regex("\\s+")
private const val SEPARATORS = "[\\s\\-–—_./]+"
private val separators = Regex(SEPARATORS)
private val betweenDigits = Regex("(?<=\\d)$SEPARATORS(?=\\d)")

/** Without dashes and spaces, but 1-10 and 11-0 must stay different so one is kept between digits. */
private fun compact(code: String): String = code.replace(betweenDigits, "|").replace(separators, "")

/** The two ways to read a code: as it looks, and as the keys that were pressed. */
internal fun codeKeys(code: String): List<String> = listOf(compact(foldLetters(stripAccents(code))), compact(latinKeys(code)))

internal fun sameCode(a: String, b: String): Boolean = codeKeys(a).zip(codeKeys(b)).any { (x, y) -> x == y }

internal fun nameKey(name: String): String = foldLetters(stripAccents(name)).trim().replace(spaces, " ")

/** "Νίκος Παπάς" and "ΝΙΚΟΣ ΠΑΠΑΣ" are the same person for someone reading the list. */
internal fun sameName(a: String, b: String): Boolean = nameKey(a) == nameKey(b)

private val accents = Regex("\\p{Mn}+")

internal fun stripAccents(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(accents, "")

/** Alphabetical order that ignores accents and capitals, SQLite would put "Έ" before "Α". */
internal fun <T> List<T>.sortedByName(name: (T) -> String): List<T> =
    map { stripAccents(name(it)).lowercase().replace('ς', 'σ') to it }.sortedBy { it.first }.map { it.second }
