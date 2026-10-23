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
import androidx.tv.material3.Text
import dev.hans.gronkhtv.data.AuthStore
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.ui.theme.GronkhGreen
import dev.hans.gronkhtv.util.shortName
import kotlinx.coroutines.launch

/**
 * Konto-Seite (D-Pad bedienbar): Anmelden (ausgeloggt) bzw. Abmelden
 * (eingeloggt, mit Account-Namen).
 */
@Composable
fun SettingsScreen(
    authStore: AuthStore,
    onOpenLogin: () -> Unit,
) {
    val scope = rememberCoroutineScope()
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
            text = "Konto",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Anmelden oder im Backend ausloggen.",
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
                        text = if (account == null) "Konto: nicht angemeldet" else "Konto: ${shortName(account.displayname)}",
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
    }
}
