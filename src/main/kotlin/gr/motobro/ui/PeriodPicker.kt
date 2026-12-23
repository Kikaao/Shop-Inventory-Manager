package gr.motobro.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth

/** Which days to show. Compared with today each time, as the app can stay open overnight. */
sealed interface Period {
    operator fun contains(date: LocalDate): Boolean

    enum class Preset(val label: String) : Period {
        TODAY("Σήμερα"),
        MONTH("Αυτός ο μήνας"),
        LAST_MONTH("Προηγούμενος μήνας"),
        ALL("Όλες");

        override fun contains(date: LocalDate): Boolean {
            val today = LocalDate.now()
            return when (this) {
                TODAY -> date == today
                MONTH -> YearMonth.from(date) == YearMonth.from(today)
                LAST_MONTH -> YearMonth.from(date) == YearMonth.from(today).minusMonths(1)
                ALL -> true
            }
        }
    }

    data class Day(val day: LocalDate) : Period {
        override fun contains(date: LocalDate) = date == day
    }

    /** Today and the days before it. */
    data class LastDays(val days: Long) : Period {
        override fun contains(date: LocalDate): Boolean {
            val today = LocalDate.now()
            return date > today.minusDays(days) && date <= today
        }
    }

    data class Range(val from: LocalDate, val to: LocalDate) : Period {
        override fun contains(date: LocalDate) = date in from..to
    }
}

private val lastDays = listOf(7L, 30L, 90L, 180L, 360L).map { Period.LastDays(it) }
private val allPeriods = listOf(Period.Preset.TODAY) + lastDays + listOf(Period.Preset.MONTH, Period.Preset.LAST_MONTH, Period.Preset.ALL)
private val accountPeriods = listOf(Period.Preset.ALL, Period.Preset.TODAY) + lastDays

/** short is for the page of suppliers and customers, where there is less space. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PeriodPicker(selected: Period, onSelect: (Period) -> Unit, short: Boolean = false) {
    var pickingDay by remember { mutableStateOf(false) }
    var pickingRange by remember { mutableStateOf(false) }

    val periods = if (short) accountPeriods else allPeriods
    val position = periods.indexOf(selected)
    Shortcut(Key.F8) { onSelect(periods[(position + 1) % periods.size]) }
    Shortcut(Key.F8, shift = true) { onSelect(periods[if (position <= 0) periods.lastIndex else position - 1]) }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        periods.forEach { period ->
            val label = if (period is Period.LastDays) "${period.days} ημ." else (period as Period.Preset).label
            PlainButton(label, { onSelect(period) }, selected = selected == period, small = true)
        }
        if (!short) {
            PlainButton(
                if (selected is Period.Day) formatDate(selected.day) else "Άλλη ημέρα…",
                { pickingDay = true },
                selected = selected is Period.Day,
                small = true,
            )
        }
        PlainButton(
            if (selected is Period.Range) "${formatDate(selected.from)} – ${formatDate(selected.to)}" else "Από – έως…",
            { pickingRange = true },
            selected = selected is Period.Range,
            small = true,
        )
        KeyHint("F8")
    }

    if (pickingDay) {
        OtherDayDialog(
            onOpen = { onSelect(Period.Day(it)); pickingDay = false },
            onClose = { pickingDay = false },
            title = "Επιλογή ημέρας",
        )
    }
    if (pickingRange) {
        RangeDialog(
            start = selected as? Period.Range ?: LocalDate.now().let { Period.Range(it.withDayOfMonth(1), it) },
            onOpen = { onSelect(it); pickingRange = false },
            onClose = { pickingRange = false },
        )
    }
}

@Composable
private fun RangeDialog(start: Period.Range, onOpen: (Period.Range) -> Unit, onClose: () -> Unit) {
    var from by remember { mutableStateOf(formatDate(start.from)) }
    var to by remember { mutableStateOf(formatDate(start.to)) }
    var error by remember { mutableStateOf<String?>(null) }

    fun open() {
        val first = parseDate(from)
        val last = parseDate(to)
        when {
            first == null || last == null -> error = "Η ημερομηνία δεν είναι έγκυρη (π.χ. 06/07/2026)."
            first > last -> error = "Το «Από» είναι μετά το «Έως»."
            else -> onOpen(Period.Range(first, last))
        }
    }

    Popup(
        "Επιλογή διαστήματος",
        onClose,
        width = 380.dp,
        closeOnClickOutside = true,
        actions = {
            PlainButton("Άκυρο", onClose)
            MainButton("Άνοιγμα", ::open)
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(from, { from = it }, Modifier.weight(1f).moveFocusOnEnter(::open), label = "Από (ηη/μμ/χχχχ)")
            Field(to, { to = it }, Modifier.weight(1f).moveFocusOnEnter(::open), label = "Έως (ηη/μμ/χχχχ)")
        }
        error?.let { ErrorText(it) }
    }
}
