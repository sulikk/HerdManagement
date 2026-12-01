package com.example.herdmanagementmobile.ui.screens.round

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.herdmanagementmobile.domain.round.RoundEntry
import com.example.herdmanagementmobile.domain.round.RoundScanResult
import com.example.herdmanagementmobile.domain.round.RoundStatus
import com.example.herdmanagementmobile.domain.text.sztuk
import com.example.herdmanagementmobile.domain.validation.EarTag
import com.example.herdmanagementmobile.ui.common.dayFormat
import com.example.herdmanagementmobile.ui.common.rememberScanFeedback
import com.example.herdmanagementmobile.ui.screens.nfc.NfcEarTagReader
import com.example.herdmanagementmobile.ui.screens.scanner.CameraBarcodeReader
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Ten sam kolczyk widziany przez aparat w tym czasie jest traktowany jak jeden odczyt. */
private const val SAME_TAG_WINDOW_MS = 2_500L

private data class LastScan(val text: String, val tone: Tone) {
    enum class Tone { OK, WARNING }
}

/**
 * Obchód — skanowanie seryjne. Aparat i NFC działają jednocześnie: każdy odczytany
 * kolczyk trafia na listę z sygnałem dźwiękowym, a po zebraniu grupy hodowca jedną
 * akcją zapisuje leczenie (np. szczepienie) albo ubycie wszystkich sztuk.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoundScreen(
    onBack: () -> Unit,
    onAnimalClick: (Long) -> Unit,
    onGroupTreatment: (List<Long>) -> Unit,
    onGroupDeparture: (List<Long>) -> Unit,
    resultMessage: String?,
    onResultConsumed: () -> Unit,
    viewModel: RoundViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val feedback = rememberScanFeedback()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var hasCamera by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasCamera = it
    }
    LaunchedEffect(Unit) { if (!hasCamera) permission.launch(Manifest.permission.CAMERA) }

    var camera by remember { mutableStateOf<Camera?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var lastScan by remember { mutableStateOf<LastScan?>(null) }
    var lastTag by remember { mutableStateOf<String?>(null) }
    var lastTagAt by remember { mutableLongStateOf(0L) }
    var confirmClear by remember { mutableStateOf(false) }

    // Wynik akcji grupowej: komunikat i odświeżenie stanu sztuk (np. po ubyciu).
    LaunchedEffect(resultMessage) {
        if (resultMessage != null) {
            onResultConsumed()
            viewModel.refresh()
            snackbar.showSnackbar(resultMessage)
        }
    }

    LaunchedEffect(lastScan) {
        if (lastScan != null) {
            delay(3_000)
            lastScan = null
        }
    }

    fun handle(earTag: String) {
        val now = SystemClock.elapsedRealtime()
        // Aparat widzi kolczyk w wielu kolejnych klatkach — to wciąż jeden odczyt.
        if (earTag == lastTag && now - lastTagAt < SAME_TAG_WINDOW_MS) {
            lastTagAt = now
            return
        }
        lastTag = earTag
        lastTagAt = now
        scope.launch {
            when (val result = viewModel.onScanned(earTag)) {
                is RoundScanResult.Added -> {
                    val entry = result.entry
                    if (entry.actionable) feedback.success() else feedback.warning()
                    lastScan = entry.toLastScan()
                }

                is RoundScanResult.Duplicate -> {
                    feedback.warning()
                    lastScan = LastScan("$earTag jest już na liście", LastScan.Tone.WARNING)
                }
            }
        }
    }

    NfcEarTagReader(onEarTag = ::handle)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Obchód")
                        Text(
                            text = "Skanuj kolejne kolczyki",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Wróć")
                    }
                },
                actions = {
                    if (hasCamera && camera?.cameraInfo?.hasFlashUnit() == true) {
                        IconButton(onClick = {
                            torchOn = !torchOn
                            camera?.cameraControl?.enableTorch(torchOn)
                        }) {
                            Icon(
                                if (torchOn) Icons.Default.FlashlightOn else Icons.Default.FlashlightOff,
                                contentDescription = if (torchOn) "Wyłącz latarkę" else "Włącz latarkę",
                            )
                        }
                    }
                    if (state.entries.isNotEmpty()) {
                        IconButton(onClick = { confirmClear = true }) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = "Wyczyść listę")
                        }
                    }
                },
            )
        },
        bottomBar = {
            GroupActions(
                count = state.actionableIds.size,
                onTreatment = { onGroupTreatment(state.actionableIds) },
                onDeparture = { onGroupDeparture(state.actionableIds) },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            ScannerPanel(
                hasCamera = hasCamera,
                onRequestCamera = { permission.launch(Manifest.permission.CAMERA) },
                onCameraReady = { camera = it },
                onRawCode = { raw ->
                    val tag = EarTag.parseBarcode(raw)
                    if (tag != null && EarTag.hasValidCheckDigit(tag)) handle(tag)
                },
                lastScan = lastScan,
            )

            if (state.entries.isEmpty()) {
                EmptyRound()
            } else {
                Summary(state)
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    items(state.entries, key = { it.earTag }) { entry ->
                        EntryRow(
                            entry = entry,
                            onClick = entry.animal?.let { animal -> { onAnimalClick(animal.id) } },
                            onRemove = { viewModel.remove(entry.earTag) },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Wyczyścić listę?") },
            text = { Text("Zeskanowane kolczyki zostaną usunięte z obchodu. Ewidencja się nie zmieni.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    viewModel.clear()
                }) { Text("Wyczyść") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Anuluj") } },
        )
    }
}

private fun RoundEntry.toLastScan(): LastScan = when (status) {
    RoundStatus.IN_HERD -> {
        val who = animal?.name?.takeIf { it.isNotBlank() } ?: earTag
        if (withdrawalUntil != null) {
            LastScan("$who — dodano (karencja do ${withdrawalUntil.format(dayFormat)})", LastScan.Tone.WARNING)
        } else {
            LastScan("$who — dodano", LastScan.Tone.OK)
        }
    }

    RoundStatus.LEFT_HERD -> LastScan("$earTag — sztuka poza stadem, pominięta", LastScan.Tone.WARNING)
    RoundStatus.UNKNOWN -> LastScan("$earTag — brak w ewidencji, pominięta", LastScan.Tone.WARNING)
}

@Composable
private fun ScannerPanel(
    hasCamera: Boolean,
    onRequestCamera: () -> Unit,
    onCameraReady: (Camera) -> Unit,
    onRawCode: (String) -> Unit,
    lastScan: LastScan?,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(240.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        if (hasCamera) {
            CameraBarcodeReader(
                modifier = Modifier.fillMaxSize(),
                onCameraReady = onCameraReady,
                onRawCode = onRawCode,
            )
            Box(
                modifier = Modifier
                    .width(240.dp)
                    .height(110.dp)
                    .border(2.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(12.dp)),
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(24.dp),
            ) {
                Text(
                    text = "Bez dostępu do aparatu obchód działa na samym NFC.",
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                )
                FilledTonalButton(onClick = onRequestCamera) { Text("Włącz aparat") }
            }
        }

        AnimatedContent(
            targetState = lastScan,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            label = "lastScan",
        ) { scan ->
            val (text, icon, color) = when (scan?.tone) {
                LastScan.Tone.OK -> Triple(scan.text, Icons.Default.CheckCircle, Color(0xFF2E7D32))
                LastScan.Tone.WARNING -> Triple(scan.text, Icons.Default.WarningAmber, Color(0xFFB26A00))
                null -> Triple(
                    "Wyceluj w kod kolczyka albo przyłóż kolczyk elektroniczny",
                    Icons.Default.QrCodeScanner,
                    Color.Black.copy(alpha = 0.55f),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(color.copy(alpha = if (scan == null) 0.55f else 0.92f))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                Text(
                    text = text,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (scan != null) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun Summary(state: RoundState) {
    val count = state.actionableIds.size
    val parts = buildList {
        add("$count ${sztuk(count)} do akcji")
        if (state.inWithdrawal > 0) add("${state.inWithdrawal} w karencji")
        if (state.skipped > 0) add("${state.skipped} pominięte")
    }
    Text(
        text = parts.joinToString(" · "),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun EntryRow(entry: RoundEntry, onClick: (() -> Unit)?, onRemove: () -> Unit) {
    val animal = entry.animal
    ListItem(
        leadingContent = { StatusDot(entry) },
        headlineContent = { Text(entry.earTag, fontFamily = FontFamily.Monospace) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val details = listOfNotNull(
                    animal?.name?.takeIf { it.isNotBlank() },
                    animal?.breed?.takeIf { it.isNotBlank() },
                )
                if (details.isNotEmpty()) Text(details.joinToString(" · "))
                entryNote(entry)?.let { (text, warning) ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        trailingContent = {
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.Close, contentDescription = "Usuń z obchodu")
            }
        },
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    )
}

private fun entryNote(entry: RoundEntry): Pair<String, Boolean>? = when (entry.status) {
    RoundStatus.IN_HERD -> entry.withdrawalUntil?.let {
        "Karencja do ${it.format(dayFormat)} — nie może trafić do uboju" to true
    }
    RoundStatus.LEFT_HERD -> "Sztuka już rozliczona — nie weźmie udziału w akcji" to false
    RoundStatus.UNKNOWN -> "Brak w ewidencji — nie weźmie udziału w akcji" to false
}

@Composable
private fun StatusDot(entry: RoundEntry) {
    val (icon, tint) = when {
        !entry.actionable -> Icons.Default.Info to MaterialTheme.colorScheme.outline
        entry.withdrawalUntil != null -> Icons.Default.WarningAmber to MaterialTheme.colorScheme.error
        else -> Icons.Default.CheckCircle to MaterialTheme.colorScheme.primary
    }
    Box(
        modifier = Modifier
            .size(36.dp)
            .background(tint.copy(alpha = 0.12f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun EmptyRound() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                Icons.Default.QrCodeScanner,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
            )
            Icon(
                Icons.Default.Nfc,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Zeskanuj kolejne sztuki",
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Każdy odczytany kolczyk trafi na listę. Potem jedną akcją zapiszesz " +
                "leczenie albo ubycie dla całej grupy.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Dolny pasek z akcjami grupowymi; aktywny, gdy na liście są sztuki ze stada. */
@Composable
private fun GroupActions(count: Int, onTreatment: () -> Unit, onDeparture: () -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ActionButton(
                label = "Leczenie",
                count = count,
                icon = Icons.Default.MedicalServices,
                onClick = onTreatment,
                primary = true,
                modifier = Modifier.weight(1f),
            )
            ActionButton(
                label = "Ubycie",
                count = count,
                icon = Icons.Default.LocalShipping,
                onClick = onDeparture,
                primary = false,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ActionButton(
    label: String,
    count: Int,
    icon: ImageVector,
    onClick: () -> Unit,
    primary: Boolean,
    modifier: Modifier = Modifier,
) {
    val content: @Composable () -> Unit = {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (count > 0) "$label ($count)" else label)
    }
    if (primary) {
        Button(onClick = onClick, enabled = count > 0, modifier = modifier) { content() }
    } else {
        FilledTonalButton(onClick = onClick, enabled = count > 0, modifier = modifier) { content() }
    }
}

