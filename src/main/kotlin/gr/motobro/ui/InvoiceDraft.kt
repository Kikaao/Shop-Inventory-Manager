package gr.motobro.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import gr.motobro.data.InvoiceLine
import gr.motobro.data.MAX_QUANTITY
import gr.motobro.data.Part
import gr.motobro.data.PartOffer
import gr.motobro.data.VAT_RATE
import gr.motobro.data.invoiceVat
import gr.motobro.data.withoutVat
import java.time.LocalDate

/** One line while it's being edited. */
class InvoiceLineState(private val line: InvoiceLine, var justAdded: Boolean = false) {
    // On a new line the quantity starts selected, so typing replaces the 1.
    var qty by mutableStateOf(line.quantity.toString().let { TextFieldValue(it, TextRange(if (justAdded) 0 else it.length, it.length)) })
    var price by mutableStateOf(centsToEditText(line.unitPriceCents))
    var code by mutableStateOf(line.supplierCode)
    val qtyFocus = FocusRequester()
    val priceFocus = FocusRequester()

    val id get() = line.id
    val name get() = line.name
    val vatRate get() = line.vatRate
    val quantity: Int? get() = qty.text.trim().toIntOrNull()?.takeIf { it in 1..MAX_QUANTITY }
    val priceCents: Long? get() = if (price.isBlank()) null else parseEuroToCents(price)
    val totalCents: Long get() = (priceCents ?: 0L) * (quantity ?: 0)

    fun toLine() = line.copy(quantity = quantity!!, unitPriceCents = priceCents!!, supplierCode = code.trim())
}

/** The open invoice. Nothing goes to the database untill it's saved. */
class InvoiceDraft(
    val id: Long?,
    private val startDate: LocalDate,
    startNumber: String = "",
    private val startDueDate: LocalDate? = null,
    startNotes: String = "",
    startVatRate: Int = 0,
    startLines: List<InvoiceLine> = emptyList(),
) {
    var date by mutableStateOf(formatDate(startDate))
    var number by mutableStateOf(startNumber)
    var dueDate by mutableStateOf(startDueDate?.let(::formatDate) ?: "")
    var notes by mutableStateOf(startNotes)
    var vatRate by mutableStateOf(startVatRate)
    val lines = mutableStateListOf<InvoiceLineState>().apply { addAll(startLines.map { InvoiceLineState(it) }) }
    val removedLineIds = mutableListOf<Long>()

    val netCents: Long get() = lines.sumOf { it.totalCents }
    val vatCents: Long get() = invoiceVat(lines.map { it.vatRate to it.totalCents }, vatRate)

    private val saved = contents()
    val hasChanges: Boolean get() = contents() != saved

    private fun contents() =
        listOf(date, number, dueDate, notes, vatRate, lines.map { listOf(it.id, it.name, it.qty.text, it.price, it.code) })

    fun add(part: Part, priceCents: Long, supplierCode: String = "") {
        lines.add(InvoiceLineState(InvoiceLine(null, part.id, part.name, 1, priceCents, vatRate = part.vatRate, supplierCode = supplierCode), justAdded = true))
    }

    /** A part from the low stock page, with the last price of this supplier if there is one. */
    fun addOrdered(part: Part, offer: PartOffer?) {
        val plusVat = vatRate > 0
        val price = when {
            offer == null || offer.priceCents == 0L -> part.costForInvoice(plusVat)
            plusVat -> withoutVat(offer.priceCents, part.vatRate)
            else -> offer.priceCents
        }
        lines.add(InvoiceLineState(InvoiceLine(null, part.id, part.name, part.orderQuantity, price, vatRate = part.vatRate, supplierCode = offer?.code.orEmpty())))
    }

    fun remove(line: InvoiceLineState) {
        line.id?.let { removedLineIds.add(it) }
        lines.remove(line)
    }

    fun setVat(on: Boolean) {
        vatRate = if (on) VAT_RATE else 0
    }

    /** New lines without a price, usually because the part doesn't have one yet. */
    fun freeLines(): List<String> = lines.filter { it.id == null && it.priceCents == 0L }.map { it.name }

    /** Strange dates to ask about. An old invoice that is only corrected isn't asked again. */
    fun doubts(): List<String> {
        val day = parseDate(date) ?: return emptyList()
        val due = parseDate(dueDate)
        val dayChanged = id == null || day != startDate
        return listOfNotNull(
            if (dayChanged) dateWarning(day) else null,
            if (due != null && due < day && (dayChanged || due != startDueDate)) {
                "Η λήξη ${formatDate(due)} είναι πριν από την ημερομηνία του τιμολογίου."
            } else null,
        )
    }

    /** What is wrong with the invoice, or null if it can be saved. */
    fun problem(): String? {
        if (parseDate(date) == null) return "Η ημερομηνία δεν είναι έγκυρη (π.χ. 06/07/2026)."
        if (dueDate.isNotBlank() && parseDate(dueDate) == null) return "Η ημερομηνία λήξης δεν είναι έγκυρη."
        tooLongError("Αριθμός", number, 64)?.let { return it }
        if (lines.isEmpty()) return "Προσθέστε τουλάχιστον ένα είδος. Για να σβήσετε όλο το τιμολόγιο, πατήστε «Διαγραφή»."
        lines.forEach { line ->
            tooLongError("Κωδικός προμηθευτή", line.code, 64)?.let { return it }
            if (line.quantity == null) return "Η ποσότητα για «${line.name}» πρέπει να είναι αριθμός από 1 έως $MAX_QUANTITY."
            if (line.priceCents == null) return "Η τιμή για «${line.name}» δεν είναι έγκυρη (π.χ. 12,50)."
        }
        return null
    }
}
