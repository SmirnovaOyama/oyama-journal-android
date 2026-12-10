@file:OptIn(ExperimentalMaterial3Api::class)

package uk.mahiro.journal.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import uk.mahiro.journal.core.clockOf
import uk.mahiro.journal.core.dayLabel
import uk.mahiro.journal.core.tr
import java.util.Calendar
import java.util.TimeZone

/* A moment to choose: the day and the time as two chips, each opening
   Material's own picker. Nothing ahead of now can be chosen. */

@Composable
fun WhenRow(time: Long, onChange: (Long) -> Unit, modifier: Modifier = Modifier) {
    var day by remember { mutableStateOf(false) }
    var clock by remember { mutableStateOf(false) }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip(dayLabel(time), on = false) { day = true }
        Chip(clockOf(time), on = false) { clock = true }
        Chip(tr("Now"), on = false) { onChange(System.currentTimeMillis()) }
    }
    if (clock) {
        val at = Calendar.getInstance().apply { timeInMillis = time }
        val st = rememberTimePickerState(initialHour = at.get(Calendar.HOUR_OF_DAY), initialMinute = at.get(Calendar.MINUTE), is24Hour = true)
        TimePickerDialog(
            onDismissRequest = { clock = false },
            title = {},
            confirmButton = {
                Btn(tr("Done"), kind = BtnKind.Text) {
                    val next = (at.clone() as Calendar).apply {
                        set(Calendar.HOUR_OF_DAY, st.hour)
                        set(Calendar.MINUTE, st.minute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    onChange(next.coerceAtMost(System.currentTimeMillis()))
                    clock = false
                }
            },
            dismissButton = { Btn(tr("Cancel"), kind = BtnKind.Text) { clock = false } },
        ) { TimePicker(st) }
    }
    if (day) {
        // The picker counts days in UTC: the day shown is the local one, carried over as it is.
        val local = Calendar.getInstance().apply { timeInMillis = time }
        val asUtc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
        }.timeInMillis
        val st = rememberDatePickerState(
            initialSelectedDateMillis = asUtc,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= System.currentTimeMillis()
            },
        )
        DatePickerDialog(
            onDismissRequest = { day = false },
            confirmButton = {
                Btn(tr("Done"), kind = BtnKind.Text) {
                    st.selectedDateMillis?.let { picked ->
                        val d = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = picked }
                        val next = (local.clone() as Calendar).apply { set(d.get(Calendar.YEAR), d.get(Calendar.MONTH), d.get(Calendar.DAY_OF_MONTH)) }.timeInMillis
                        onChange(next.coerceAtMost(System.currentTimeMillis()))
                    }
                    day = false
                }
            },
            dismissButton = { Btn(tr("Cancel"), kind = BtnKind.Text) { day = false } },
        ) { DatePicker(st, showModeToggle = false) }
    }
}
