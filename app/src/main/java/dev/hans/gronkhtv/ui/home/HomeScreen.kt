package dev.hans.gronkhtv.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import dev.hans.gronkhtv.data.AuthStore
import dev.hans.gronkhtv.data.ProgressEntry
import dev.hans.gronkhtv.data.ProgressStore
import dev.hans.gronkhtv.data.api.DiscoveryKind
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.data.model.Video
import dev.hans.gronkhtv.ui.components.ErrorBox
import dev.hans.gronkhtv.ui.components.VideoCard
import dev.hans.gronkhtv.ui.theme.GronkhGreen
import dev.hans.gronkhtv.util.formatDuration
import dev.hans.gronkhtv.util.shortName
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class HomeUiState(
    val newest: List<Video>? = null,
    val hot: List<Video>? = null,
    val random: List<Video>? = null,
    val error: String? = null,
)

/** Leisten-Reiter, auf den nach der Rueckkehr aus einem Unter-Screen der
 *  Fokus gelegt wird (siehe returnFocusTab in HomeScreen). */
enum class HomeFocusTab { AlleStreams, Videothek, Suche, Kategorien, Verlauf, Konto }

@Composable
fun HomeScreen(
    onOpenAll: () -> Unit,
    onOpenVideothek: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenVideo: (Video) -> Unit,
    onPlayVideo: (uuid: String, episode: Int, startMs: Long) -> Unit,
    progressStore: ProgressStore,
    authStore: AuthStore,
    returnFocusTab: HomeFocusTab? = null,
) {
    var state by remember { mutableStateOf(HomeUiState()) }
    var resumeEntries by remember { mutableStateOf<List<ProgressEntry>>(emptyList()) }
    val scope = rememberCoroutineScope()

    // Konto-Overlay ueber dem Home-Inhalt: eingeloggt oeffnet der
    // Username-Button das kleine Panel mit Abmelden und Zurueck;
    // ausgeloggt geht der Button direkt zum Anmelde-Screen. Der
    // Verlauf-Button haengt dafuer wieder in der Leiste (nur mit Session).
    var accountMenuOpen by remember { mutableStateOf(false) }
    var logoutBusy by remember { mutableStateOf(false) }
    var logoutError by remember { mutableStateOf<String?>(null) }
    var wasMenuOpen by remember { mutableStateOf(false) }
    // panelFocusOnBack merkt, welcher Panel-Button den Fokus hat, damit das
    // Panel Pfeile abfangen kann, die es sonst verlassen wuerden (hinten
    // liegen die Leisten-Buttons).
    var panelFocusOnBack by remember { mutableStateOf(true) }
    val userButtonFocus = remember { FocusRequester() }
    val overlayBackFocus = remember { FocusRequester() }
    val overlayAbmeldenFocus = remember { FocusRequester() }
    // Eine Requester-Referenz pro Leisten-Pill, damit returnFocusTab den
    // Fokus gezielt auf den Ursprungs-Reiter legen kann.
    val alleStreamsFocus = remember { FocusRequester() }
    val videothekFocus = remember { FocusRequester() }
    val sucheFocus = remember { FocusRequester() }
    val kategorienFocus = remember { FocusRequester() }
    val verlaufFocus = remember { FocusRequester() }

    suspend fun loadAll() {
        try {
            state = HomeUiState()
            val newest = GronkhApi.discovery(DiscoveryKind.NEWEST)
            val hot = GronkhApi.discovery(DiscoveryKind.HOT)
            val random = GronkhApi.discovery(DiscoveryKind.RANDOM)
            state = HomeUiState(newest = newest, hot = hot, random = random)
        } catch (e: Exception) {
            state = HomeUiState(error = e.message ?: "Unbekannter Fehler")
        }
    }

    LaunchedEffect(Unit) {
        resumeEntries = progressStore.all().filter { it.isResumable }
        loadAll()
    }

    // Beim Oeffnen liegt der Fokus sicherheitshalber auf Zurueck (Aktion
    // ohne Datenverlust; versehentliches OK meldet nicht ab). Beim
    // Schliessen kehrt er auf den Username-Button zurueck, sonst rutscht er
    // ins Leere. wasMenuOpen verhindert, dass der App-Start den
    // Username-Button fokussiert statt des bisherigen Standard-Fokus.
    LaunchedEffect(accountMenuOpen) {
        if (accountMenuOpen) {
            panelFocusOnBack = true
            delay(80)
            overlayBackFocus.requestFocus()
            wasMenuOpen = true
        } else if (wasMenuOpen) {
            wasMenuOpen = false
            userButtonFocus.requestFocus()
        }
    }

    // Menue zuerst schliessen, bevor System-Back die App beendet (Home
    // ist die Wurzel des Nav-Stacks und hat daher sonst keinen BackHandler).
    BackHandler(enabled = accountMenuOpen) { accountMenuOpen = false }

    // Nach Rueckkehr aus einem Unter-Screen (BACK) liegt der Fokus auf dem
    // Leisten-Reiter des Ursprungs-Screens statt pauschal auf "Alle
    // Streams". Das Leisten-Item ist das erste der Liste und sofort
    // komponiert; das kurze delay gibt dem Fokussystem Zeit, den neuen
    // Screen zu verankern. Ohne returnFocusTab (App-Start, restaurierter
    // Stack, Rueckkehr aus Detail/Player) kein Eingriff - dort gilt der
    // Standard-Fokus erster Button.
    LaunchedEffect(returnFocusTab) {
        if (returnFocusTab != null) {
            delay(100)
            when (returnFocusTab) {
                HomeFocusTab.AlleStreams -> alleStreamsFocus.requestFocus()
                HomeFocusTab.Videothek -> videothekFocus.requestFocus()
                HomeFocusTab.Suche -> sucheFocus.requestFocus()
                HomeFocusTab.Kategorien -> kategorienFocus.requestFocus()
                HomeFocusTab.Verlauf -> verlaufFocus.requestFocus()
                HomeFocusTab.Konto -> userButtonFocus.requestFocus()
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 24.dp),
    ) {
        item {
            Row(
                modifier = Modifier.padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "GRONKH.TV",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(16.dp))
                Button(
                    onClick = onOpenAll,
                    modifier = Modifier.focusRequester(alleStreamsFocus),
                ) { Text("Alle Streams") }
                Button(
                    onClick = onOpenVideothek,
                    modifier = Modifier.focusRequester(videothekFocus),
                ) { Text("Videothek") }
                Button(
                    onClick = onOpenSearch,
                    modifier = Modifier.focusRequester(sucheFocus),
                ) { Text("Suche") }
                Button(
                    onClick = onOpenCategories,
                    modifier = Modifier.focusRequester(kategorienFocus),
                ) { Text("Kategorien") }
                // Verlauf wieder mit in der Reihe, aber nur angemeldet
                // (ohne Session liefert die History-API nichts Nuetzliches).
                if (authStore.account != null) {
                    Button(
                        onClick = onOpenHistory,
                        modifier = Modifier.focusRequester(verlaufFocus),
                    ) { Text("Verlauf") }
                }
                // Konto-Einstieg: ausgeloggt direkt zum Anmelde-Screen;
                // eingeloggt oeffnet er das Konto-Overlay (Abmelden/
                // Zurueck). Nutzername auf 10
                // Zeichen gekuerzt, damit lange Namen die Leiste nicht
                // umbrechen; maxLines=1 ist der Fallback fuer schmale Screens.
                Button(
                    onClick = {
                        if (authStore.account == null) onOpenLogin() else accountMenuOpen = !accountMenuOpen
                    },
                    modifier = Modifier.focusRequester(userButtonFocus),
                ) {
                    val name = authStore.account?.displayname
                    Text(
                        text = if (name != null) shortName(name) else "Anmelden",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (state.error != null && state.newest == null) {
            item {
                ErrorBox(
                    message = "Verbindung zu gronkh.tv fehlgeschlagen:\n${state.error}",
                    onRetry = { scope.launch { loadAll() } },
                )
            }
        } else {
            if (resumeEntries.isNotEmpty()) {
                item { ResumeRow(entries = resumeEntries, onPlay = onPlayVideo) }
            }
            when (val newest = state.newest) {
                null -> item { SectionLoading("Neueste Videos") }
                else -> item { VideoRow(title = "Neueste Videos", videos = newest, onOpenVideo) }
            }
            when (val hot = state.hot) {
                null -> item { SectionLoading("Beliebt") }
                else -> item { VideoRow(title = "Beliebt", videos = hot, onOpenVideo) }
            }
            when (val random = state.random) {
                null -> item { SectionLoading("Zufällig") }
                else -> item { VideoRow(title = "Zufällig", videos = random, onOpenVideo) }
            }
        }
    }

    // Konto-Overlay ueber dem Home-Inhalt (nach der Liste deklariert,
    // damit es darueber zeichnet): dunkler Scrim, zentriert kleines
    // Panel mit Abmelden und Zurueck. Der Fokus bleibt bewusst im Panel
    // (Pfeil-Abfangen im onPreviewKeyEvent), damit kein Pfeil unter dem
    // Scrim auf verdeckt liegende Leisten-Buttons springt.
    if (accountMenuOpen) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .width(340.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.border, RoundedCornerShape(20.dp))
                    .padding(horizontal = 24.dp, vertical = 20.dp)
                    .onPreviewKeyEvent { event ->
                        // Alle vier Pfeilrichtungen schalten im Panel um:
                        // mit jedem Pfeil wandert der Fokus auf den
                        // anderen Button (Umlauf, egal aus welcher Richtung);
                        // ENTER und Aktionstasten unberuehrt lassen.
                        if (event.type != KeyEventType.KeyDown) {
                            return@onPreviewKeyEvent false
                        }
                        when (event.key) {
                            Key.DirectionUp, Key.DirectionDown,
                            Key.DirectionLeft, Key.DirectionRight -> {
                                if (panelFocusOnBack) overlayAbmeldenFocus.requestFocus()
                                else overlayBackFocus.requestFocus()
                                true
                            }
                            else -> false
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Konto",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = authStore.account?.displayname ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        // Abmelden schliesst das Overlay nur bei Erfolg;
                        // bei Fehler bleibt es offen und zeigt den Hinweis.
                        scope.launch {
                            logoutBusy = true
                            logoutError = null
                            val ok = runCatching { GronkhApi.logout() }.getOrDefault(false)
                            logoutBusy = false
                            if (ok) {
                                authStore.clearAuth()
                                accountMenuOpen = false
                            } else {
                                logoutError = "Abmeldung beim Backend fehlgeschlagen (lokal bleibt die Session)."
                            }
                        }
                    },
                    enabled = !logoutBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(overlayAbmeldenFocus)
                        .onFocusChanged { if (it.isFocused) panelFocusOnBack = false },
                ) {
                    Text(if (logoutBusy) "Abmelden ..." else "Abmelden")
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { accountMenuOpen = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(overlayBackFocus)
                        .onFocusChanged { if (it.isFocused) panelFocusOnBack = true },
                ) {
                    Text("Zurück")
                }
                logoutError?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLoading(label: String) {
    Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Lade …",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 24.dp),
        )
    }
}

@Composable
private fun VideoRow(title: String, videos: List<Video>, onOpenVideo: (Video) -> Unit) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            items(videos, key = { it.id }) { video ->
                VideoCard(
                    video = video,
                    onClick = { onOpenVideo(video) },
                    modifier = Modifier.width(250.dp),
                )
            }
        }
    }
}

@Composable
private fun ResumeRow(
    entries: List<ProgressEntry>,
    onPlay: (uuid: String, episode: Int, startMs: Long) -> Unit,
) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        Text(
            text = "Fortsetzen",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            items(entries, key = { it.episode }) { entry ->
                Card(
                    onClick = { onPlay(entry.uuid, entry.episode, entry.positionSec * 1000) },
                    modifier = Modifier.width(250.dp),
                    scale = CardDefaults.scale(focusedScale = 1.06f),
                ) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            AsyncImage(
                                model = entry.thumbnail,
                                contentDescription = entry.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                            )
                            val fraction = if (entry.durationSec > 0)
                                (entry.positionSec.toFloat() / entry.durationSec).coerceIn(0f, 1f)
                            else 0f
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                    .background(Color.Black.copy(alpha = 0.6f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction)
                                        .height(4.dp)
                                        .background(GronkhGreen)
                                )
                            }
                        }
                        Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) {
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Weiter bei ${formatDuration(entry.positionSec)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
