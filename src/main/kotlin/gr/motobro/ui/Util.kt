package gr.motobro.ui

import gr.motobro.data.Part
import gr.motobro.data.PartWithFitments
import gr.motobro.data.codeKeys
import gr.motobro.data.foldLetters
import gr.motobro.data.latinKeys
import gr.motobro.data.nameKey
import gr.motobro.data.sortedByName
import gr.motobro.data.stripAccents
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 123450 -> "1.234,50 €" */
fun formatCents(cents: Long): String {
    val sign = if (cents < 0) "-" else ""
    val abs = kotlin.math.abs(cents)
    return "%s%s,%02d €".format(sign, "%,d".format(Locale.GERMANY, abs / 100), abs % 100)
}

private val thousandsFormat = Regex("[1-9]\\d{0,2}(\\.\\d{3})+(,\\d{0,2})?")
private val amountFormat = Regex("(\\d{0,9})(\\.(\\d{0,2}))?")

/** "12,50" or "12.50" -> 1250, "1.500" -> 150000. Returns null if not a valid amount. */
fun parseEuroToCents(text: String): Long? {
    val cleaned = text.trim().replace("€", "").replace(" ", "")
    if (cleaned.isEmpty()) return 0
    // In Greece the dot separates the thousands, but many type it for the cents to.
    val plain = if (thousandsFormat.matches(cleaned)) cleaned.replace(".", "") else cleaned
    val match = amountFormat.matchEntire(plain.replace(',', '.')) ?: return null
    val euros = match.groupValues[1]
    val cents = match.groupValues[3]
    if (euros.isEmpty() && cents.isEmpty()) return null
    return euros.ifEmpty { "0" }.toLong() * 100 + cents.padEnd(2, '0').toLong()
}

/** "24" or "24%". Null if it isn't a rate. */
fun parseVatRate(text: String): Int? = text.trim().removeSuffix("%").trim().toIntOrNull()?.takeIf { it in 0..100 }

/** An error if the text doesn't fit in its column (the limits are in Tables.kt), or null if it's ok. */
fun tooLongError(label: String, text: String, max: Int): String? =
    if (text.trim().length > max) "Το πεδίο «$label» είναι πολύ μεγάλο (έως $max χαρακτήρες)." else null

/** 1250 -> "12,50" (for editing in a text field) */
fun centsToEditText(cents: Long): String = "%d,%02d".format(cents / 100, cents % 100)

/**
 * Greek-aware search normalization: lowercase + strip accents,
 * so "μπαταρια" matches "Μπαταρία" and "FILTRO" matches "filtro".
 */
fun normalizeForSearch(s: String): String {
    // foldLetters also fixes the last Σ, or else "ΔΙΣ" would never find "Δισκόπλακα".
    return foldLetters(stripAccents(s))
}

/** True if every word is there, in any order. */
fun matchesQuery(haystack: String, normalizedQuery: String): Boolean {
    if (normalizedQuery.isEmpty()) return true
    val text = normalizeForSearch(haystack)
    return normalizedQuery.split(' ').all { it in text }
}

/**
 * Every word must be somewhere in the part, so "φίλτρο innova" finds a filter that fits the Innova.
 * Words typed with the keyboard in the wrong language count to, and codes without their dash.
 */
fun matchesPart(pw: PartWithFitments, query: String): Boolean {
    if (query.isBlank()) return true
    val text = "${pw.part.sku} ${pw.part.name} ${pw.part.category} ${pw.fitments.joinToString(" ") { it.display }}"
    val looks = normalizeForSearch(text)
    val keys = latinKeys(text)
    return query.trim().split(' ').all { normalizeForSearch(it) in looks || latinKeys(it) in keys } ||
        codeKeys(pw.part.sku).zip(codeKeys(query)).any { (code, typed) -> typed.isNotEmpty() && typed in code }
}

/** One per category even if it was written "Φίλτρα" and "ΦΙΛΤΡΑ", with the spelling that is used the most. */
fun categoriesOf(parts: List<PartWithFitments>): List<String> = parts.map { it.part.category }
    .filter { it.isNotBlank() }
    .groupBy { nameKey(it) }
    .map { (_, spellings) -> spellings.groupingBy { it }.eachCount().maxBy { it.value }.key }
    .sortedByName { it }

private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** LocalDate(2026,7,6) -> "06/07/2026" */
fun formatDate(date: LocalDate): String = date.format(dateFormatter)

/** The small text under a title, without the parts that are empty. */
fun joinDetails(vararg parts: String): String = parts.filter { it.isNotBlank() }.joinToString("  ·  ")

/** Which invoices a payment was for, empty when it was all prepaid. */
fun paidForText(dates: List<LocalDate>): String = when (dates.size) {
    0 -> ""
    1 -> "για το τιμολόγιο ${formatDate(dates.single())}"
    else -> "για τα τιμολόγια ${dates.joinToString(", ", transform = ::formatDate)}"
}

private val typedDate = Regex("(\\d{1,2})[/.\\- ](\\d{1,2})[/.\\- ](\\d{4}|\\d{2})|(\\d{2})(\\d{2})(\\d{4})")

/** Also takes 6/7/26, 06-07-2026 and 06072026. Returns null if not a real date, or if the year is clearly a typo. */
fun parseDate(text: String): LocalDate? {
    val match = typedDate.matchEntire(text.trim()) ?: return null
    val (day, month, year) = match.groupValues.drop(1).filter { it.isNotEmpty() }.map { it.toInt() }
    return try {
        LocalDate.of(if (year < 100) 2000 + year else year, month, day).takeIf { it.year in 2000..2099 }
    } catch (e: DateTimeException) {
        null
    }
}

private const val OLD_DATE_DAYS = 90L

/** A question for a date that is posible but strange, usualy a wrong year. */
fun dateWarning(date: LocalDate): String? {
    val today = LocalDate.now()
    return when {
        date > today -> "Η ημερομηνία ${formatDate(date)} είναι στο μέλλον."
        date < today.minusDays(OLD_DATE_DAYS) -> "Η ημερομηνία ${formatDate(date)} είναι πολύ παλιά."
        else -> null
    }
}

/** Paying in advance is fine, but most times it's an extra zero. */
fun overpayWarning(cents: Long, owedCents: Long): String? = when {
    cents <= owedCents -> null
    owedCents > 0 -> "Η πληρωμή ${formatCents(cents)} είναι μεγαλύτερη από την οφειλή ${formatCents(owedCents)}. Τα υπόλοιπα θα μείνουν ως προπληρωμή."
    else -> "Δεν υπάρχει οφειλή, οπότε τα ${formatCents(cents)} θα μείνουν ως προπληρωμή."
}

private val dateTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/** LocalDateTime -> "06/07/2026 14:30" */
fun formatDateTime(dateTime: LocalDateTime): String = dateTime.format(dateTimeFormatter)

/** Both amounts are without VAT, netCents is for all the pieces. */
internal fun belowCostWarning(part: Part, pieces: Int, netCents: Long): String? {
    val cost = part.netCost(pieces) ?: return null
    // The VAT is rounded on every piece, so up to half a cent for each isn't a real loss.
    if (pieces == 0 || (cost - netCents) * 2 <= pieces) return null
    return "Πουλάτε κάτω από το κόστος: «${part.name}» με ${formatCents(netCents / pieces)}, ενώ το αγοράσατε ${formatCents(cost / pieces)} (χωρίς ΦΠΑ, το ένα)."
}
