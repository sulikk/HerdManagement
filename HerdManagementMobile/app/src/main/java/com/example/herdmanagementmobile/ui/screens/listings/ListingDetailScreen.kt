package com.example.herdmanagementmobile.ui.screens.listings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkConfig
import com.example.herdmanagementmobile.data.remote.jarmark.JarmarkLoginState
import com.example.herdmanagementmobile.domain.model.Animal
import com.example.herdmanagementmobile.domain.model.JarmarkPublication
import com.example.herdmanagementmobile.domain.model.JarmarkStatus
import com.example.herdmanagementmobile.domain.model.Listing
import com.example.herdmanagementmobile.domain.model.ListingStatus
import com.example.herdmanagementmobile.ui.common.SectionCard
import com.example.herdmanagementmobile.ui.common.WithdrawalText
import com.example.herdmanagementmobile.ui.common.WithdrawalWarningCard
import com.example.herdmanagementmobile.ui.common.dayFormat
import com.example.herdmanagementmobile.ui.common.openInBrowser
import com.example.herdmanagementmobile.ui.common.openInCustomTab
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val stamp: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")

/** Karta ogłoszenia: weryfikacja w IRZplus, wystawienie w jarmark.pl i rozliczenie sprzedaży. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListingDetailScreen(
    onBack: () -> Unit,
    onEdit: (animalId: Long, listingId: Long) -> Unit,
    onDeleted: () -> Unit,
    viewModel: ListingDetailViewModel = hiltViewModel(),
) {
    val detail by viewModel.detail.collectAsState()
    val message by viewModel.message.collectAsState()
    val jarmarkAccount by viewModel.jarmarkAccount.collectAsState()
    val jarmarkMissing by viewModel.jarmarkMissing.collectAsState()
    val jarmarkLogin by viewModel.jarmarkLogin.collectAsState()
    val withdrawalUntil by viewModel.withdrawalUntil.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var confirmPublish by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.dismissMessage()
        }
    }

    LaunchedEffect(jarmarkLogin) {
        val text = when (val login = jarmarkLogin) {
            is JarmarkLoginState.Success -> "Połączono z jarmark.pl."
            is JarmarkLoginState.Failed -> login.message
            else -> null
        }
        if (text != null) {
            viewModel.acknowledgeJarmarkLogin()
            snackbarHostState.showSnackbar(text)
        }
    }

    val connectJarmark: () -> Unit = {
        scope.launch {
            runCatching { viewModel.beginJarmarkLogin() }
                .onSuccess { context.openInCustomTab(it) }
                .onFailure { snackbarHostState.showSnackbar(it.message ?: "Nie można rozpocząć logowania.") }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Ogłoszenie") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Wróć")
                    }
                },
                actions = {
                    detail?.listing?.let { current ->
                        if (current.isEditable) {
                            IconButton(onClick = { onEdit(current.animalId, current.id) }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Edytuj")
                            }
                        }
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Usuń")
                        }
                    }
                },
            )
        },
    ) { padding ->
        val current = detail
        if (current == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OfferHeader(listing = current.listing, animal = current.animal)
            if (current.listing.status != ListingStatus.SOLD) {
                withdrawalUntil?.let { until ->
                    WithdrawalWarningCard(
                        title = WithdrawalText.until(until),
                        message = "Sztuka nie może trafić do uboju przed końcem karencji. " +
                            "Poinformuj kupującego o leczeniu — najlepiej w opisie ogłoszenia.",
                    )
                }
            }
            VerificationSection(listing = current.listing, onVerify = viewModel::verify)
            ActionsSection(
                listing = current.listing,
                jarmarkConfigured = viewModel.jarmarkConfigured,
                jarmarkConnected = jarmarkAccount != null,
                jarmarkMissing = jarmarkMissing,
                onConnect = connectJarmark,
                onEdit = { onEdit(current.listing.animalId, current.listing.id) },
                onPublishRequested = { confirmPublish = true },
                onWithdraw = viewModel::withdraw,
                onMarkSold = viewModel::markSold,
            )
            // Stan w portalu ma znaczenie od chwili publikacji (albo gdy coś zostało po
            // wcześniejszej — np. przyczyna niepowodzenia lub zdjęcie z portalu).
            val jarmarkRelevant = current.listing.status == ListingStatus.PUBLISHED ||
                current.listing.jarmark.status != null
            if (viewModel.jarmarkConfigured && jarmarkRelevant) {
                JarmarkSection(
                    listing = current.listing,
                    connected = jarmarkAccount != null,
                    missing = jarmarkMissing,
                    onConnect = connectJarmark,
                    onPublish = viewModel::publishOnJarmark,
                    onOpen = { id -> context.openInBrowser(JarmarkConfig.publicUrl(id)) },
                )
            }
        }
    }

    if (confirmPublish) {
        PublishDialog(
            onJarmark = viewModel.jarmarkConfigured,
            withdrawalUntil = withdrawalUntil,
            onConfirm = {
                confirmPublish = false
                viewModel.publish()
            },
            onDismiss = { confirmPublish = false },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Usunąć ogłoszenie?") },
            text = { Text("Ogłoszenie zostanie trwale usunięte, także z portalu jarmark.pl.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.delete(onDeleted)
                }) { Text("Usuń") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Anuluj") }
            },
        )
    }
}

@Composable
private fun OfferHeader(listing: Listing, animal: Animal?) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatPrice(listing.price),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                StatusChip(listing.status)
            }

            if (animal != null) {
                Text(
                    text = animal.earTag,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = listOfNotNull(
                        animal.name?.takeIf { it.isNotBlank() },
                        animal.breed?.takeIf { it.isNotBlank() },
                        animal.birthDate?.let { "ur. ${it.format(dayFormat)}" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = "Zwierzę zostało usunięte z ewidencji.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            listing.description?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(4.dp))
                Text(text = it, style = MaterialTheme.typography.bodyMedium)
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = listOfNotNull(
                    "wystawiono ${listing.createdAt.format(dayFormat)}",
                    listing.publishedAt?.let { "opublikowano ${it.format(dayFormat)}" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatusChip(status: ListingStatus) {
    AssistChip(
        onClick = {},
        enabled = false,
        label = { Text(status.label()) },
        colors = AssistChipDefaults.assistChipColors(
            labelColor = when (status) {
                ListingStatus.PUBLISHED -> MaterialTheme.colorScheme.primary
                ListingStatus.SOLD -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        ),
    )
}

/** Sekcja weryfikacji w IRZplus: odznaka, przyczyna jej braku i ponowne sprawdzenie. */
@Composable
private fun VerificationSection(listing: Listing, onVerify: () -> Unit) {
    SectionCard(
        title = "Weryfikacja w IRZplus",
        hint = "Porównanie danych sztuki z rejestrem państwowym. " +
            "Potwierdzenie jest warunkiem publikacji ogłoszenia.",
    ) {
        IrzBadge(verified = listing.irzVerified)

        listing.irzMessage?.takeIf { it.isNotBlank() }?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = if (listing.irzVerified) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
        }

        listing.irzVerifiedAt?.let {
            Text(
                text = "Sprawdzono: ${it.format(stamp)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        OutlinedButton(onClick = onVerify, modifier = Modifier.fillMaxWidth()) {
            Text(if (listing.irzVerified) "Sprawdź ponownie" else "Sprawdź w IRZplus")
        }
    }
}

/**
 * Kolejne kroki ogłoszenia. Przed publikacją pokazuje ścieżkę: potwierdzenie danych
 * w IRZplus → połączenie konta jarmark.pl → komplet danych wymaganych przez portal.
 * Publikacja jest możliwa dopiero po spełnieniu wszystkich warunków.
 */
@Composable
private fun ActionsSection(
    listing: Listing,
    jarmarkConfigured: Boolean,
    jarmarkConnected: Boolean,
    jarmarkMissing: List<String>,
    onConnect: () -> Unit,
    onEdit: () -> Unit,
    onPublishRequested: () -> Unit,
    onWithdraw: () -> Unit,
    onMarkSold: () -> Unit,
) {
    SectionCard(title = "Co dalej") {
        when (listing.status) {
            ListingStatus.DRAFT, ListingStatus.WITHDRAWN -> {
                PublishStep(
                    number = 1,
                    done = listing.irzVerified,
                    title = "Dane potwierdzone w IRZplus",
                    hint = "Użyj przycisku „Sprawdź w IRZplus” powyżej.",
                )
                if (jarmarkConfigured) {
                    PublishStep(
                        number = 2,
                        done = jarmarkConnected,
                        title = "Konto jarmark.pl połączone",
                        hint = "Ogłoszenie zostanie wystawione na Twoim koncie w portalu.",
                    ) {
                        OutlinedButton(onClick = onConnect, modifier = Modifier.fillMaxWidth()) {
                            Text("Połącz konto jarmark.pl")
                        }
                    }
                    PublishStep(
                        number = 3,
                        done = jarmarkMissing.isEmpty(),
                        title = "Komplet danych do portalu",
                        hint = "Uzupełnij: ${jarmarkMissing.joinToString(", ")}.",
                    ) {
                        if (listing.isEditable) {
                            OutlinedButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) {
                                Text("Uzupełnij ogłoszenie")
                            }
                        }
                    }
                }

                val ready = listing.irzVerified &&
                    (!jarmarkConfigured || (jarmarkConnected && jarmarkMissing.isEmpty()))
                Button(
                    onClick = onPublishRequested,
                    enabled = ready,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (jarmarkConfigured) "Wystaw na jarmark.pl" else "Opublikuj ogłoszenie")
                }
                if (ready) {
                    Text(
                        text = if (jarmarkConfigured) {
                            "Ogłoszenie będzie publicznie widoczne w portalu jarmark.pl przez " +
                                "${JarmarkConfig.TERM_DAYS} dni."
                        } else {
                            "Po publikacji ogłoszenie będzie widoczne dla kupujących."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            ListingStatus.PUBLISHED -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onWithdraw, modifier = Modifier.weight(1f)) {
                        Text("Wycofaj")
                    }
                    Button(onClick = onMarkSold, modifier = Modifier.weight(1f)) {
                        Text("Sprzedane")
                    }
                }
                Text(
                    text = "Wycofanie lub sprzedaż zdejmuje ofertę z jarmark.pl; wycofaną " +
                        "możesz wystawić ponownie.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            ListingStatus.SOLD -> {
                Text(
                    text = "Ogłoszenie rozliczone jako sprzedane.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "Sprzedaż to nie to samo co zgłoszenie ubycia. Zarejestruj ubycie " +
                        "na karcie zwierzęcia i zgłoś je do IRZplus w ciągu 7 dni.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/** Jeden krok ścieżki publikacji: znacznik spełnienia, opis i — gdy niespełniony — działanie. */
@Composable
private fun PublishStep(
    number: Int,
    done: Boolean,
    title: String,
    hint: String,
    action: @Composable () -> Unit = {},
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = if (done) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = if (done) "Spełnione" else "Do zrobienia",
            tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text = "$number. $title", style = MaterialTheme.typography.bodyMedium)
            if (!done) {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                action()
            }
        }
    }
}

@Composable
private fun PublishDialog(
    onJarmark: Boolean,
    withdrawalUntil: LocalDate?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (onJarmark) "Wystawić w jarmark.pl?" else "Opublikować ogłoszenie?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (onJarmark) {
                        "Ogłoszenie zostanie opublikowane w portalu jarmark.pl i będzie " +
                            "widoczne dla wszystkich kupujących."
                    } else {
                        "Ogłoszenie stanie się widoczne dla kupujących."
                    },
                )
                Text(
                    text = "Tuż przed wysłaniem dane zostaną jeszcze raz sprawdzone w rejestrze " +
                        "IRZplus. Jeśli sztuka została w międzyczasie rozliczona, publikacja " +
                        "nie dojdzie do skutku.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                withdrawalUntil?.let { until ->
                    Text(
                        text = "${WithdrawalText.until(until)} — upewnij się, że opis informuje " +
                            "kupującego o leczeniu.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(if (onJarmark) "Wystaw" else "Opublikuj") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

/**
 * Stan ogłoszenia w portalu jarmark.pl: wystawienie, postęp wysyłki, przyczyna
 * niepowodzenia i odnośnik do publicznej strony ogłoszenia.
 */
@Composable
private fun JarmarkSection(
    listing: Listing,
    connected: Boolean,
    missing: List<String>,
    onConnect: () -> Unit,
    onPublish: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val state = listing.jarmark
    SectionCard(
        title = "Portal jarmark.pl",
        hint = "Ogłoszenie z aplikacji trafia do działu Zwierzęta gospodarskie portalu " +
            "jarmark.pl. Wycofanie lub sprzedaż zdejmuje je z portalu automatycznie.",
    ) {
        JarmarkStatusLine(state)

        state.message?.takeIf { it.isNotBlank() }?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = when (state.status) {
                    JarmarkStatus.FAILED, JarmarkStatus.NEEDS_CHANGES -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }

        when {
            state.isLive -> {
                state.expiresAt?.let {
                    Text(
                        text = "Widoczne do ${it.format(dayFormat)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.listingId?.let { id ->
                    OutlinedButton(onClick = { onOpen(id) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Zobacz na jarmark.pl")
                    }
                }
            }

            state.isInProgress -> Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(
                    text = "Trwa komunikacja z portalem. Bez zasięgu operacja poczeka w kolejce.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            state.status == JarmarkStatus.AWAITING_ENTITLEMENT -> Unit

            listing.status != ListingStatus.PUBLISHED -> Text(
                text = "Aby wystawić ogłoszenie ponownie, przejdź kroki w sekcji „Co dalej”.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            !connected -> {
                Text(
                    text = "Połącz konto jarmark.pl, aby wystawić ogłoszenie w portalu.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onConnect, modifier = Modifier.fillMaxWidth()) {
                    Text("Połącz konto jarmark.pl")
                }
            }

            missing.isNotEmpty() -> Text(
                text = "Przed wystawieniem uzupełnij: ${missing.joinToString(", ")}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )

            else -> Button(onClick = onPublish, modifier = Modifier.fillMaxWidth()) {
                Text(
                    when (state.status) {
                        JarmarkStatus.FAILED, JarmarkStatus.NEEDS_CHANGES, JarmarkStatus.DRAFT -> "Wyślij ponownie"
                        else -> "Wystaw na jarmark.pl"
                    },
                )
            }
        }
    }
}

@Composable
private fun JarmarkStatusLine(state: JarmarkPublication) {
    val (label, color) = when (state.status) {
        JarmarkStatus.ACTIVE -> "Opublikowane w portalu" to MaterialTheme.colorScheme.primary
        JarmarkStatus.SENDING -> "Wysyłanie…" to MaterialTheme.colorScheme.onSurfaceVariant
        JarmarkStatus.REMOVING -> "Zdejmowanie z portalu…" to MaterialTheme.colorScheme.onSurfaceVariant
        JarmarkStatus.NEEDS_CHANGES -> "Wymaga poprawek" to MaterialTheme.colorScheme.error
        JarmarkStatus.FAILED -> "Nie udało się wystawić" to MaterialTheme.colorScheme.error
        JarmarkStatus.DRAFT -> "Szkic w portalu (niepublikowany)" to MaterialTheme.colorScheme.onSurfaceVariant
        JarmarkStatus.AWAITING_ENTITLEMENT -> "Czeka na aktywację publikacji" to MaterialTheme.colorScheme.tertiary
        JarmarkStatus.REMOVED -> "Zdjęte z portalu" to MaterialTheme.colorScheme.onSurfaceVariant
        null -> "Niewystawione" to MaterialTheme.colorScheme.onSurfaceVariant
        else -> state.status to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(text = label, style = MaterialTheme.typography.titleSmall, color = color)
}

