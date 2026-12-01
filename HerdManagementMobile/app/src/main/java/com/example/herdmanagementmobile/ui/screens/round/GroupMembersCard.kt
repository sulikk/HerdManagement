package com.example.herdmanagementmobile.ui.screens.round

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.herdmanagementmobile.domain.model.Animal
import com.example.herdmanagementmobile.domain.text.sztuk
import com.example.herdmanagementmobile.ui.common.SectionCard

/**
 * Nagłówek formularza akcji grupowej: lista sztuk z obchodu, których dotyczy zapis.
 *
 * @param highlighted kolczyki wyróżnione kolorem ostrzeżenia (np. sztuki w karencji).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GroupMembersCard(
    members: List<Animal>,
    hint: String,
    highlighted: Set<String> = emptySet(),
) {
    SectionCard(
        title = "Dotyczy ${members.size} ${sztuk(members.size)}",
        hint = hint,
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            members.forEach { animal ->
                MemberTag(animal = animal, warn = animal.earTag in highlighted)
            }
        }
    }
}

@Composable
private fun MemberTag(animal: Animal, warn: Boolean) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (warn) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (warn) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = animal.name?.takeIf { it.isNotBlank() }
                ?.let { "$it · …${animal.earTag.takeLast(5)}" }
                ?: animal.earTag,
            style = MaterialTheme.typography.labelLarge,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}
