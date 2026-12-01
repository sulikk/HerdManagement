package com.example.herdmanagementmobile.ui.screens.round

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.herdmanagementmobile.domain.model.DeadlineText
import com.example.herdmanagementmobile.domain.text.sztuk
import com.example.herdmanagementmobile.ui.common.DateField
import com.example.herdmanagementmobile.ui.common.DatePickerModal
import com.example.herdmanagementmobile.ui.common.SectionCard
import com.example.herdmanagementmobile.ui.common.WithdrawalConfirmDialog
import com.example.herdmanagementmobile.ui.common.WithdrawalText
import com.example.herdmanagementmobile.ui.common.WithdrawalWarningCard
import com.example.herdmanagementmobile.ui.common.dayFormat
import com.example.herdmanagementmobile.ui.screens.events.IrzSubmitDialog
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupDepartureScreen(
    onSaved: (count: Int) -> Unit,
    onCancel: () -> Unit,
    viewModel: GroupDepartureViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    var showDatePicker by remember { mutableStateOf(false) }
    var showWithdrawalDialog by remember { mutableStateOf(false) }
    var showSubmitDialog by remember { mutableStateOf(false) }
    val count = state.departing.size

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ubycie grupowe") },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Wróć")
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(modifier = Modifier.padding(16.dp)) {
                    state.saveError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                    }
                    Button(
                        onClick = {
                            if (viewModel.validate()) {
                                if (state.inWithdrawal.isNotEmpty()) {
                                    showWithdrawalDialog = true
                                } else {
                                    showSubmitDialog = true
                                }
                            }
                        },
                        enabled = !state.isSaving && count > 0,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Zapisz ubycie $count ${sztuk(count)}")
                    }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            GroupMembersCard(
                members = state.departing,
                hint = "Dla każdej sztuki powstanie osobne zdarzenie ubycia i osobne zgłoszenie do IRZplus.",
                highlighted = state.inWithdrawal.map { it.first.earTag }.toSet(),
            )

            if (state.inWithdrawal.isNotEmpty()) {
                WithdrawalWarningCard(
                    title = withdrawalTitle(state.inWithdrawal.size),
                    message = state.inWithdrawal.joinToString("\n") { (animal, until) ->
                        "• ${animal.earTag} — do ${until.format(dayFormat)}"
                    } + "\n\n" + WithdrawalText.CONSEQUENCE + " " + WithdrawalText.TRANSFER,
                )
            }

            if (state.skipped.isNotEmpty()) {
                SectionCard(
                    title = "Pominięte (${state.skipped.size})",
                    hint = "Te sztuki według ewidencji już opuściły gospodarstwo.",
                ) {
                    Text(
                        text = state.skipped.joinToString(", ") { it.earTag },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            SectionCard(title = "Termin") {
                DateField(
                    label = "Data ubycia *",
                    date = state.eventDate,
                    onPick = { showDatePicker = true },
                    isError = state.dateError != null,
                    supportingText = state.dateError,
                )
                val daysLeft = ChronoUnit.DAYS.between(LocalDate.now(), state.deadline)
                Text(
                    text = "Termin zgłoszenia do IRZplus: ${state.deadline.format(dayFormat)} — " +
                        "${DeadlineText.timeLeft(daysLeft)}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (daysLeft < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard(
                title = "Dokąd",
                hint = "Siedziba stada nabywcy (np. skupu lub rzeźni). Rejestr wymaga jej przy ubyciu.",
            ) {
                OutlinedTextField(
                    value = state.partnerHolding,
                    onValueChange = viewModel::onPartnerHoldingChange,
                    label = { Text("Siedziba, do której ubywają *") },
                    placeholder = { Text("PL000111222") },
                    supportingText = { Text(state.partnerError ?: "PL + 9 cyfr") },
                    isError = state.partnerError != null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            SectionCard(title = "Notatki") {
                OutlinedTextField(
                    value = state.notes,
                    onValueChange = viewModel::onNotesChange,
                    label = { Text("Notatki (opcjonalnie)") },
                    placeholder = { Text("np. sprzedaż do skupu, nr faktury") },
                    supportingText = { Text("Trafią do każdego zdarzenia; nie są wysyłane do IRZplus.") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (showWithdrawalDialog) {
        WithdrawalConfirmDialog(
            title = withdrawalTitle(state.inWithdrawal.size),
            message = WithdrawalText.CONSEQUENCE + "\n\n" + WithdrawalText.TRANSFER +
                "\n\nPotwierdź, że sztuki w karencji nie jadą do rzeźni.",
            onConfirm = {
                showWithdrawalDialog = false
                showSubmitDialog = true
            },
            onDismiss = { showWithdrawalDialog = false },
        )
    }

    if (showSubmitDialog) {
        IrzSubmitDialog(
            title = "Zgłosić do IRZplus?",
            description = "Ubycie $count ${sztuk(count)} z dnia ${state.eventDate.format(dayFormat)} " +
                "zostanie zapisane i zgłoszone do systemu ARiMR — każda sztuka osobnym " +
                "zgłoszeniem. Zgłoszeń nie można cofnąć z poziomu aplikacji.\n\n" +
                "Możesz też tylko zapisać ubycie i zgłosić je później — termin upływa " +
                "${state.deadline.format(dayFormat)}.",
            confirmLabel = "Zapisz i zgłoś",
            onConfirm = {
                showSubmitDialog = false
                viewModel.save(submitToIrz = true, onSuccess = onSaved)
            },
            secondaryLabel = "Tylko zapisz",
            onSecondary = {
                showSubmitDialog = false
                viewModel.save(submitToIrz = false, onSuccess = onSaved)
            },
            onDismiss = { showSubmitDialog = false },
        )
    }

    if (showDatePicker) {
        DatePickerModal(
            initial = state.eventDate,
            onPick = viewModel::onDateChange,
            onDismiss = { showDatePicker = false },
        )
    }
}

private fun withdrawalTitle(count: Int): String =
    if (count == 1) "1 sztuka w okresie karencji" else "$count ${sztuk(count)} w okresie karencji"
