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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import dev.hans.gronkhtv.data.AuthStore
import dev.hans.gronkhtv.data.SettingsStore
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.ui.theme.GronkhGreen
import kotlinx.coroutines.launch

/**
 * Einstellungsseite (D-Pad bedienbar). Hier landen Optionen, die der
 * Spieler abstellt, wenn die App auf langsamer Hardware zu kaempfen hat.
 *
 * Aktuell:
 *  - Konto (Anmelden/Abmelden; bei eingeloggt Account-Name)
 *  - Vorschaubild beim Spulen an/aus (Sprite-Sheet im Player)
 *  - Bestaetigungs-Dialog vor dem Kapitelsprung an/aus
 */
@Composable
fun SettingsScreen(
    settingsStore: SettingsStore,
    authStore: AuthStore,
    onOpenLogin: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val scrubPreview by settingsStore.scrubPreview.collectAsState(initial = true)
    val chapterConfirm by settingsStore.chapterConfirm.collectAsState(initial = true)
    val account = authStore.account
    var logoutBusy by remember { mutableStateOf(false) }
    var logoutError by remember { mutableStateOf<String?>(null) }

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

        // Konto-Sektion: ausgeloggt ein Anmeldungs-Button, sonst Name plus Abmelden.
        Button(
            onClick = {
                if (account == null) {
                    onOpenLogin()
                } else {
                    scope.launch {
                        logoutBusy = true
                        logoutError = null
                        val ok = runCatching { GronkhApi.logout() }.getOrDefault(false)
                        logoutBusy = false
                        if (ok) authStore.clearAuth() else logoutError = "Abmeldung beim Backend fehlgeschlagen (lokal bleibt die Session)."
                    }
                }
            },
            enabled = !logoutBusy,
            modifier = Modifier.width(640.dp).height(88.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (account == null) "Konto: nicht angemeldet" else "Konto: ${account.displayname}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = if (account == null)
                            "Zum Anmelden mit E-Mail und Passwort (per D-Pad tippen)."
                        else
                            "Session im Backend beenden und ausloggen.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.size(16.dp))
                Text(
                    text = if (account == null) "Anmelden" else "Abmelden",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.size(12.dp))
                // Zustands-LED: gruen = angemeldet, grau = ausgeloggt
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(if (account != null) GronkhGreen else MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }
        }
        logoutError?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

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

        // Bestaetigungs-Dialog vor dem Kapitelsprung: ausgestellt springen
        // 3+ Kurztaps sofort (Verhalten wie frueher ohne Nachfrage).
        Button(
            onClick = { scope.launch { settingsStore.setChapterConfirm(!chapterConfirm) } },
            modifier = Modifier.width(640.dp).height(88.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Bestätigung vor Kapitelsprung",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Bei mehrfachem Links/Rechts tippen zuerst nachfragen, wohin gesprungen wird. Ausgestellt springt die App sofort zum Kapitel.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.size(16.dp))
                Text(
                    text = if (chapterConfirm) "An" else "Aus",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (chapterConfirm) GronkhGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(12.dp))
                // Zustands-LED: gruen = an, grau = aus
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(if (chapterConfirm) GronkhGreen else MaterialTheme.colorScheme.onSurfaceVariant)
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
