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
import gr.motobro.data.PaidChoice
import gr.motobro.data.PaidInput
import gr.motobro.data.Part
import gr.motobro.data.PartOffer
import gr.motobro.data.VAT_RATE
import gr.motobro.data.discountFor
import gr.motobro.data.invoiceVat
import gr.motobro.data.vatOf
import gr.motobro.data.withoutVat
import java.time.LocalDate

/**
 * One line while it's being edited. When selling, the saved price is what the customer pays, but the page
 * shows it without VAT. startRate = the VAT of the line now, 0 when the invoice is without it.
 */
class InvoiceLineState(
    private val line: InvoiceLine,
    var justAdded: Boolean = false,
    private val selling: Boolean = false,
    startRate: Int? = line.vatRate,
    invoiceRate: Int = if (selling) 0 else VAT_RATE, // for old lines that don't have their own
) {
    private val startPrice = if (selling) withoutVat(line.unitPriceCents, line.vatRate ?: 0) else line.unitPriceCents

    // On a new line the quantity starts selected, so typing replaces the 1.
    var qty by mutableStateOf(line.quantity.toString().let { TextFieldValue(it, TextRange(if (justAdded) 0 else it.length, it.length)) })
    var price by mutableStateOf(centsToEditText(startPrice))
    var code by mutableStateOf(line.supplierCode)
    val qtyFocus = FocusRequester()
    val priceFocus = FocusRequester()

    val id get() = line.id
    val name get() = line.name
    val hasPart get() = line.partId != null
    var vatRate by mutableStateOf(startRate)
        private set
    /** What is typed for the VAT. */
    var vatText by mutableStateOf((startRate ?: invoiceRate).toString().let { TextFieldValue(it, TextRange(it.length)) })
        private set
    val vatFocus = FocusRequester()
    val vatIsValid: Boolean get() = parseVatRate(vatText.text) != null
    val quantity: Int? get() = qty.text.trim().toIntOrNull()?.takeIf { it in 1..MAX_QUANTITY }
    val priceCents: Long? get() = if (price.isBlank()) null else parseEuroToCents(price)
    /** The price that gets saved. */
    private val unitCents: Long?
        get() {
            val typed = priceCents ?: return null
            return when {
                !selling -> typed
                // Taking the VAT out and adding it back can lose a cent, so an untouched price stays exact.
                typed == startPrice && vatRate == line.vatRate -> line.unitPriceCents
                else -> typed + vatOf(typed, vatRate ?: 0)
            }
        }
    private val fullCents: Long get() = (unitCents ?: 0L) * (quantity ?: 0)
    /** A new price is agreed again, so it doesn't keep the old discount. */
    val discountCents: Long
        get() = if (line.discountCents == 0L || priceCents != startPrice) 0 else discountFor(quantity ?: 0, line.discountCents, line.quantity)
    val totalCents: Long get() = fullCents - discountCents
    /** Only when selling. The VAT is the one of the full price, also with a discount. */
    val netCents: Long get() = withoutVat(fullCents, vatRate ?: 0) - discountCents

    /** Only when selling. An old line that keeps its price isn't asked again, free ones are asked on their own. */
    fun costWarning(parts: List<Part>): String? {
        if (id != null && priceCents == startPrice || fullCents == 0L) return null
        val part = parts.firstOrNull { it.id == line.partId } ?: return null
        return belowCostWarning(part, quantity ?: 0, netCents)
    }

    /** Only when selling. An old entry without a part keeps its price as it is. */
    fun switchVat(on: Boolean, partRate: (Long) -> Int) {
        val partId = line.partId ?: return
        vatRate = if (!on) 0 else listOf(parseVatRate(vatText.text), line.vatRate).firstOrNull { (it ?: 0) > 0 } ?: partRate(partId)
        // Off keeps the text, so a typed rate is still there when it's turned on again.
        if (on) vatText = vatRate.toString().let { TextFieldValue(it, TextRange(it.length)) }
    }

    fun typeVat(value: TextFieldValue) {
        // Moving the cursor isn't a change, an old line keeps following its invoice.
        if (value.text != vatText.text) vatRate = parseVatRate(value.text)
        vatText = value
    }

    /** Selected only while the cursor is there, so typing replaces it. */
    fun selectVat(on: Boolean) {
        val end = vatText.text.length
        vatText = vatText.copy(selection = TextRange(if (on) 0 else end, end))
    }

    fun toLine() = line.copy(quantity = quantity!!, unitPriceCents = unitCents!!, supplierCode = code.trim(), vatRate = vatRate, discountCents = discountCents)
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
    private val selling: Boolean = false,
    private val startPaidCents: Long = 0,
) {
    var date by mutableStateOf(formatDate(startDate))
    var number by mutableStateOf(startNumber)
    var dueDate by mutableStateOf(startDueDate?.let(::formatDate) ?: "")
    var notes by mutableStateOf(startNotes)
    var vatRate by mutableStateOf(startVatRate)
    val lines = mutableStateListOf<InvoiceLineState>().apply { addAll(startLines.map { InvoiceLineState(it, selling = selling, invoiceRate = if (selling) 0 else if (startVatRate > 0) startVatRate else VAT_RATE) }) }
    val removedLineIds = mutableListOf<Long>()

    val netCents: Long get() = lines.sumOf { if (selling) it.netCents else it.totalCents }
    val vatCents: Long
        get() = if (selling) lines.sumOf { it.totalCents } - netCents
        else invoiceVat(lines.map { it.vatRate to it.totalCents }, vatRate)
    val totalCents: Long get() = netCents + vatCents

    /** Null untill someone picks, so an invoice that is only corrected keeps its payments. */
    var pickedPaid by mutableStateOf<PaidChoice?>(null)
    private var typedPaid by mutableStateOf<String?>(null)
    var byCard by mutableStateOf(false)
    val paidText: String get() = typedPaid ?: if (startPaidCents > 0) centsToEditText(startPaidCents) else ""
    val paidChoice: PaidChoice
        get() = pickedPaid ?: when {
            startPaidCents == 0L -> PaidChoice.UNPAID
            startPaidCents >= totalCents -> PaidChoice.PAID
            else -> PaidChoice.PARTIAL
        }
    private val partCents: Long? get() = if (paidText.isBlank()) null else parseEuroToCents(paidText)
    val leftCents: Long
        get() = when (paidChoice) {
            PaidChoice.UNPAID -> totalCents
            PaidChoice.PARTIAL -> (totalCents - (partCents ?: 0)).coerceAtLeast(0)
            PaidChoice.PAID -> 0
        }

    fun typePaid(text: String) {
        typedPaid = text
        pickedPaid = PaidChoice.PARTIAL
    }

    fun paidInput(): PaidInput? = pickedPaid?.let { PaidInput(it, if (it == PaidChoice.PARTIAL) partCents!! else 0, byCard) }

    private val saved = contents()
    val hasChanges: Boolean get() = contents() != saved

    private fun contents() =
        listOf(date, number, dueDate, notes, vatRate, pickedPaid, typedPaid, lines.map { listOf(it.id, it.name, it.qty.text, it.price, it.code, it.vatText.text) })

    /** priceHasVat is only for selling, the wholesale price doesn't have it. */
    fun add(part: Part, priceCents: Long, supplierCode: String = "", priceHasVat: Boolean = true) {
        val line = InvoiceLine(null, part.id, part.name, 1, priceCents, vatRate = if (priceHasVat) part.vatRate else 0, supplierCode = supplierCode)
        val rate = if (selling && vatRate == 0) 0 else part.vatRate
        lines.add(InvoiceLineState(line, justAdded = true, selling = selling, startRate = rate))
    }

    /** Electricity, water or rent. It isn't a part, so it has no stock and the price is always typed. */
    fun addExpense(name: String, vatRate: Int) {
        val line = InvoiceLine(null, null, name, 1, 0, vatRate = vatRate)
        lines.add(InvoiceLineState(line, justAdded = true).apply { price = "" })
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

    fun setVat(on: Boolean, partRate: (Long) -> Int) {
        vatRate = if (on) VAT_RATE else 0
        if (selling) lines.forEach { it.switchVat(on, partRate) }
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
            lessPaidWarning(),
        )
    }

    /** The items sold for less than they cost us. */
    fun costWarnings(parts: List<Part>): List<String> = if (selling) lines.mapNotNull { it.costWarning(parts) } else emptyList()

    /** Payments of the invoice will get smaller or be deleted, so it's asked first. */
    private fun lessPaidWarning(): String? {
        val input = paidInput() ?: return null
        val before = minOf(startPaidCents, totalCents)
        val less = before - input.cents
        if (id == null || input.choice == PaidChoice.PAID || less <= 0) return null
        return "Έχουν πληρωθεί ${formatCents(before)}. Θα αφαιρεθούν ${formatCents(less)} από τις πληρωμές αυτού του τιμολογίου."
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
            if (vatRate > 0 && !line.vatIsValid) return "Το ΦΠΑ για «${line.name}» πρέπει να είναι αριθμός από 0 έως 100."
        }
        if (pickedPaid == PaidChoice.PARTIAL) {
            val part = partCents
            if (part == null || part <= 0) return "Γράψτε πόσα πληρώθηκαν (π.χ. 50,00)."
            if (part > totalCents) return "Το ποσό που πληρώθηκε είναι μεγαλύτερο από το σύνολο ${formatCents(totalCents)}."
        }
        return null
    }
}
