package dev.hans.gronkhtv.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.hans.gronkhtv.data.SettingsStore
import dev.hans.gronkhtv.ui.theme.GronkhGreen
import kotlinx.coroutines.launch

/**
 * Einstellungsseite (D-Pad bedienbar). Hier landen Optionen, die der
 * Spieler abstellt, wenn die App auf langsamer Hardware zu kaempfen hat.
 *
 * Aktuell:
 *  - Vorschaubild beim Spulen an/aus (Sprite-Sheet im Player)
 */
@Composable
fun SettingsScreen(settingsStore: SettingsStore) {
    val scope = rememberCoroutineScope()
    val scrubPreview by settingsStore.scrubPreview.collectAsState(initial = true)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Einstellungen",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "App-Optionen; aenderungen wirken ab sofort und bleiben gespeichert.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Feste Breite: der tv-Button skaliert beim Fokus (1.05x) - ein
        // fillMaxWidth-Button wuerde ueber den Screenrand hinausragen.
        Button(
            onClick = { scope.launch { settingsStore.setScrubPreview(!scrubPreview) } },
            modifier = Modifier.width(640.dp).height(88.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                // Keine expliziten Textfarben: der tv-Button faerbt den Inhalt
                // je nach Fokus-Zustand selbst (weiß auf dunkel, dunkel auf hell).
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Vorschaubild beim Spulen",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Bildvorschau im Player, wenn Links/Rechts gehalten wird. Bei langsamen Verbindungen auslassen, wenn die Vorschau nur grau erscheint.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.size(16.dp))
                Text(
                    text = if (scrubPreview) "An" else "Aus",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (scrubPreview) GronkhGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(12.dp))
                // Zustands-LED: gruen = an, grau = aus
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(if (scrubPreview) GronkhGreen else MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }
        }

        Text(
            text = "Tipp: Die Einstellung gilt für alle Videos und wird auch waehrend der Wiedergabe sofort angewendet.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
