package com.oxkrish.glyphiq.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.oxkrish.glyphiq.trigger.TriggerSettings
import com.oxkrish.glyphiq.ui.components.ChipRow
import com.oxkrish.glyphiq.ui.components.ChoiceModal
import com.oxkrish.glyphiq.ui.components.ChoiceRow
import com.oxkrish.glyphiq.ui.components.ModalAction
import com.oxkrish.glyphiq.ui.components.NoteText

// When Notification lights play: the schedule and reminders.

private val DAYS = listOf("M", "T", "W", "T", "F", "S", "S")
private val DAY_NAMES = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

/** Always, quiet hours or only during a window: from and until (any minute) and the days. */
@Composable
internal fun SchedulePanel(s: TriggerSettings) {
    val context = LocalContext.current
    var mode by remember { mutableIntStateOf(s.scheduleMode) }
    var from by remember { mutableIntStateOf(s.quietFrom) }
    var to by remember { mutableIntStateOf(s.quietTo) }
    var days by remember { mutableIntStateOf(s.scheduleDays) }
    var picking by remember { mutableStateOf<Boolean?>(null) } // true = from, false = until
    val h24 = DateFormat.is24HourFormat(context)
    ChoiceRow("Schedule") {
        ChipRow(
            listOf(TriggerSettings.SCHEDULE_ALWAYS to "Always", TriggerSettings.SCHEDULE_QUIET to "Quiet hours", TriggerSettings.SCHEDULE_ONLY to "Only during"),
            mode,
        ) {
            mode = it
            s.scheduleMode = it
        }
        NoteText(
            when (mode) {
                TriggerSettings.SCHEDULE_QUIET -> "No lights from ${clock(from, h24)} to ${clock(to, h24)} on ${dayList(days)}."
                TriggerSettings.SCHEDULE_ONLY -> "Lights only from ${clock(from, h24)} to ${clock(to, h24)} on ${dayList(days)}."
                else -> "Lights any time (Do Not Disturb is still respected)."
            },
        )
        if (mode != TriggerSettings.SCHEDULE_ALWAYS) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeButton("From", clock(from, h24), Modifier.weight(1f)) { picking = true }
                TimeButton("Until", clock(to, h24), Modifier.weight(1f)) { picking = false }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DAYS.forEachIndexed { i, d ->
                    val on = days and (1 shl i) != 0
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).clip(CircleShape)
                            .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                            .clickable {
                                val next = days xor (1 shl i)
                                if (next != 0) { // at least one day
                                    days = next
                                    s.scheduleDays = next
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            d,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
    picking?.let { isFrom ->
        TimeModal(if (isFrom) "From" else "Until", if (isFrom) from else to, h24, onClose = { picking = null }) { m ->
            if (isFrom) {
                from = m
                s.quietFrom = m
            } else {
                to = m
                s.quietTo = m
            }
            picking = null
        }
    }
}

@Composable
private fun TimeButton(label: String, time: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(time, style = MaterialTheme.typography.titleLarge)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeModal(title: String, minutes: Int, h24: Boolean, onClose: () -> Unit, onPick: (Int) -> Unit) {
    val state = rememberTimePickerState(minutes / 60, minutes % 60, is24Hour = h24)
    ChoiceModal(title, null, ModalAction("Set") { onPick(state.hour * 60 + state.minute) }, onDismiss = onClose) {
        TimePicker(state, Modifier.align(Alignment.CenterHorizontally))
    }
}

private fun clock(minutes: Int, h24: Boolean): String {
    val h = minutes / 60
    val m = minutes % 60
    return if (h24) "%02d:%02d".format(h, m) else "%d:%02d %s".format((h + 11) % 12 + 1, m, if (h < 12) "am" else "pm")
}

private fun dayList(days: Int): String = when (days) {
    TriggerSettings.ALL_DAYS -> "every day"
    0x1F -> "weekdays"
    0x60 -> "weekends"
    else -> DAY_NAMES.filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString(", ")
}

/** Remind: the light again while a notification waits unread and the phone lies unused. */
@Composable
internal fun RemindPanel(s: TriggerSettings) {
    var every by remember { mutableIntStateOf(s.remindEvery) }
    ChoiceRow(
        "Remind me",
        note = if (every == 0) {
            "Each light plays once."
        } else {
            "While a notification that lit up is still unread and you haven't used the phone, its light " +
                "plays again every ${plural(every, "minute", "minutes")}, for up to half an hour. Several " +
                "take turns."
        },
    ) {
        ChipRow(listOf(0 to "Off", 2 to "2 min", 5 to "5 min", 10 to "10 min"), every) {
            every = it
            s.remindEvery = it
        }
    }
}
