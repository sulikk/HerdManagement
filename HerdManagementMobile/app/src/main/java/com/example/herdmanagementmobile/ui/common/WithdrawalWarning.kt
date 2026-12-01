package com.example.herdmanagementmobile.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate

/** Treść ostrzeżenia o karencji przy ubyciu, wspólna dla karty i okna potwierdzenia. */
object WithdrawalText {
    const val CONSEQUENCE = "Mięso i mleko nie mogą trafić do obrotu, więc sztuka nie może " +
        "zostać oddana do uboju przed końcem karencji."
    const val TRANSFER = "Jeśli trafia do innego gospodarstwa, przekaż nabywcy informację " +
        "o leczeniu."

    fun until(date: LocalDate): String = "Karencja do ${date.format(dayFormat)}"
}

/**
 * Wyróżnione ostrzeżenie o trwającej karencji. Pokazywane tam, gdzie sztuka opuszcza
 * gospodarstwo albo jest wystawiana na sprzedaż — w tych miejscach pomyłka oznacza
 * ryzyko dla bezpieczeństwa żywności.
 */
@Composable
fun WithdrawalWarningCard(title: String, message: String, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(text = message, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/**
 * Potwierdzenie zapisu ubycia sztuki w karencji. Zapis nie jest zablokowany — sprzedaż
 * żywego zwierzęcia do innego gospodarstwa jest dozwolona — ale hodowca musi świadomie
 * potwierdzić, że sztuka nie jedzie do rzeźni.
 */
@Composable
fun WithdrawalConfirmDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.WarningAmber, contentDescription = null) },
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text("Rozumiem, zapisz") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Wróć") } },
    )
}
