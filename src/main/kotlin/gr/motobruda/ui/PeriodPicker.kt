package gr.motobruda.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth

/** Which days to show. Compared with today each time, as the app can stay open overnight. */
sealed interface Period {
    operator fun contains(date: LocalDate): Boolean

    enum class Preset(val label: String) : Period {
        TODAY("Σήμερα"),
        WEEK("7 ημέρες"),
        MONTH("Αυτός ο μήνας"),
        LAST_MONTH("Προηγούμενος μήνας"),
        ALL("Όλες");

        override fun contains(date: LocalDate): Boolean {
            val today = LocalDate.now()
            return when (this) {
                TODAY -> date == today
                WEEK -> date > today.minusDays(7) && date <= today
                MONTH -> YearMonth.from(date) == YearMonth.from(today)
                LAST_MONTH -> YearMonth.from(date) == YearMonth.from(today).minusMonths(1)
                ALL -> true
            }
        }
    }

    data class Day(val day: LocalDate) : Period {
        override fun contains(date: LocalDate) = date == day
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PeriodPicker(selected: Period, onSelect: (Period) -> Unit) {
    var pickingDay by remember { mutableStateOf(false) }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Period.Preset.entries.forEach { preset ->
            FilterChip(selected = selected == preset, onClick = { onSelect(preset) }, label = { Text(preset.label) })
        }
        FilterChip(
            selected = selected is Period.Day,
            onClick = { pickingDay = true },
            label = { Text(if (selected is Period.Day) formatDate(selected.day) else "Άλλη ημέρα…") },
        )
    }

    if (pickingDay) {
        OtherDayDialog(
            onOpen = { onSelect(Period.Day(it)); pickingDay = false },
            onClose = { pickingDay = false },
            title = "Επιλογή ημέρας",
        )
    }
}
