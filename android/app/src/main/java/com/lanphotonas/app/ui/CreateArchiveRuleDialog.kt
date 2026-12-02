package com.lanphotonas.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import com.lanphotonas.app.i18n.AppStrings
import com.lanphotonas.app.i18n.LocalAppStrings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateArchiveRuleDialog(
    onDismiss: () -> Unit,
    onSubmit: (
        folderName: String,
        startDate: String,
        endDate: String,
        applyImmediately: Boolean,
    ) -> Unit,
) {
    val strings = LocalAppStrings.current
    val today = remember { LocalDate.now() }
    var folderName by remember { mutableStateOf("") }
    var startDate by remember { mutableStateOf(today) }
    var endDate by remember { mutableStateOf(today) }
    var applyImmediately by remember { mutableStateOf(true) }
    var isDateManuallyEdited by remember { mutableStateOf(false) }
    var pickerTarget by remember { mutableStateOf<DateField?>(null) }
    var validationMessage by remember { mutableStateOf("") }

    val selectedDays = ChronoUnit.DAYS.between(startDate, endDate) + 1L
    val folderNameError = validateFolderName(folderName, strings)
    val rangeError = when {
        selectedDays < 1L -> strings["rules.endBeforeStart"]
        selectedDays > MAX_ARCHIVE_SPAN_DAYS ->
            strings.format("rules.spanLimit", "days" to MAX_ARCHIVE_SPAN_DAYS)
        else -> ""
    }
    val canSubmit =
        folderNameError.isEmpty() &&
            rangeError.isEmpty() &&
            selectedDays in 1L..MAX_ARCHIVE_SPAN_DAYS

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings["rules.create"]) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { value ->
                        folderName = value
                        validationMessage = ""
                        if (!isDateManuallyEdited) {
                            parseDatePrefix(value)?.let { (parsedStart, parsedEnd) ->
                                startDate = parsedStart
                                endDate = parsedEnd
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(strings["rules.folderName"]) },
                    placeholder = { Text(strings["rules.folderPlaceholder"]) },
                    supportingText = {
                        Text(strings["rules.dateHint"])
                    },
                    singleLine = true,
                )

                Text(
                    strings["rules.archiveDate"],
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DateCard(
                        label = strings["rules.startDate"],
                        date = startDate,
                        modifier = Modifier.weight(1f),
                        onClick = { pickerTarget = DateField.START },
                    )
                    DateCard(
                        label = strings["rules.endDate"],
                        date = endDate,
                        modifier = Modifier.weight(1f),
                        onClick = { pickerTarget = DateField.END },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (!isDateManuallyEdited) {
                            strings["rules.dateAuto"]
                        } else {
                            strings["rules.dateManual"]
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = {
                            endDate = startDate
                            isDateManuallyEdited = true
                            validationMessage = ""
                        },
                    ) {
                        Icon(
                            Icons.Rounded.Today,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(strings["rules.singleDay"])
                    }
                }

                val spanColor = if (selectedDays in 1L..MAX_ARCHIVE_SPAN_DAYS) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                }
                Text(
                    strings.format(
                        "rules.spanSelected",
                        "days" to selectedDays,
                        "limit" to MAX_ARCHIVE_SPAN_DAYS,
                    ),
                    color = spanColor,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Switch(
                        checked = applyImmediately,
                        onCheckedChange = { applyImmediately = it },
                    )
                    Text(
                        strings["rules.applyNow"],
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                val visibleError = validationMessage.ifBlank {
                    folderNameError.ifBlank { rangeError }
                }
                if (visibleError.isNotBlank()) {
                    Text(
                        visibleError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalFolderError = validateFolderName(folderName, strings)
                    if (
                        finalFolderError.isNotBlank() ||
                        selectedDays !in 1L..MAX_ARCHIVE_SPAN_DAYS
                    ) {
                        validationMessage =
                            finalFolderError.ifBlank { rangeError }
                    } else {
                        onSubmit(
                            folderName.trim(),
                            startDate.toString(),
                            endDate.toString(),
                            applyImmediately,
                        )
                    }
                },
                enabled = canSubmit,
            ) {
                Text(strings["rules.confirmCreate"])
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings["common.cancel"])
            }
        },
    )

    when (pickerTarget) {
        DateField.START -> {
            val pickerState = rememberDatePickerState(
                initialSelectedDateMillis = startDate.toUtcMillis(),
            )
            DatePickerDialog(
                onDismissRequest = { pickerTarget = null },
                confirmButton = {
                    TextButton(
                        enabled = pickerState.selectedDateMillis != null,
                        onClick = {
                            pickerState.selectedDateMillis
                                ?.toLocalDateUtc()
                                ?.let { selected ->
                                    startDate = selected
                                    if (
                                        endDate.isBefore(selected) ||
                                        ChronoUnit.DAYS.between(selected, endDate) >=
                                        MAX_ARCHIVE_SPAN_DAYS
                                    ) {
                                        endDate = selected
                                    }
                                    isDateManuallyEdited = true
                                    validationMessage = ""
                                }
                            pickerTarget = null
                        },
                    ) {
                        Text(strings["common.confirm"])
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pickerTarget = null }) {
                        Text(strings["common.cancel"])
                    }
                },
            ) {
                DatePicker(
                    state = pickerState,
                    showModeToggle = false,
                )
            }
        }

        DateField.END -> {
            val minimum = startDate
            val maximum = startDate.plusDays(MAX_ARCHIVE_SPAN_DAYS - 1L)
            val selectableDates = remember(minimum) {
                object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                        val date = utcTimeMillis.toLocalDateUtc()
                        return !date.isBefore(minimum) && !date.isAfter(maximum)
                    }

                    override fun isSelectableYear(year: Int): Boolean =
                        year in minimum.year..maximum.year
                }
            }
            val pickerState = rememberDatePickerState(
                initialSelectedDateMillis = endDate.coerceToRange(minimum, maximum)
                    .toUtcMillis(),
                selectableDates = selectableDates,
            )
            DatePickerDialog(
                onDismissRequest = { pickerTarget = null },
                confirmButton = {
                    TextButton(
                        enabled = pickerState.selectedDateMillis != null,
                        onClick = {
                            pickerState.selectedDateMillis
                                ?.toLocalDateUtc()
                                ?.let { selected ->
                                    if (!selected.isBefore(minimum) && !selected.isAfter(maximum)) {
                                        endDate = selected
                                        isDateManuallyEdited = true
                                        validationMessage = ""
                                    }
                                }
                            pickerTarget = null
                        },
                    ) {
                        Text(strings["common.confirm"])
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pickerTarget = null }) {
                        Text(strings["common.cancel"])
                    }
                },
            ) {
                DatePicker(
                    state = pickerState,
                    showModeToggle = false,
                )
            }
        }

        null -> Unit
    }
}

@Composable
private fun DateCard(
    label: String,
    date: LocalDate,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
        ),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
        ),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 11.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.Rounded.CalendarMonth,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp),
                )
                Text(
                    date.toString(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private fun validateFolderName(value: String, strings: AppStrings): String {
    val normalized = value.trim()
    if (normalized.isEmpty()) return strings["rules.invalidFolder"]
    if (normalized.any { it in INVALID_PATH_CHARACTERS } || normalized.any { it.isISOControl() }) {
        return strings["rules.invalidChars"]
    }
    return ""
}

private fun LocalDate.toUtcMillis(): Long =
    atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.toLocalDateUtc(): LocalDate =
    Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

private fun LocalDate.coerceToRange(
    minimum: LocalDate,
    maximum: LocalDate,
): LocalDate = when {
    isBefore(minimum) -> minimum
    isAfter(maximum) -> maximum
    else -> this
}

private enum class DateField {
    START,
    END,
}

private val INVALID_PATH_CHARACTERS = setOf(
    '/',
    '\\',
    ':',
    '*',
    '?',
    '"',
    '<',
    '>',
    '|',
)
