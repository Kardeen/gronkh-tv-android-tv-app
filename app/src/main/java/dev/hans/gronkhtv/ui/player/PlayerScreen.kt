package dev.hans.gronkhtv.ui.player

import android.media.MediaCodecList
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Button
import dev.hans.gronkhtv.ui.components.SimpleSpinner
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import dev.hans.gronkhtv.data.AuthStore
import dev.hans.gronkhtv.data.ProgressEntry
import dev.hans.gronkhtv.data.ProgressStore
import dev.hans.gronkhtv.data.SettingsStore
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.data.model.Chapter
import dev.hans.gronkhtv.data.model.Video
import dev.hans.gronkhtv.ui.components.ErrorBox
import dev.hans.gronkhtv.ui.components.LoadingBox
import dev.hans.gronkhtv.ui.theme.GronkhGreen
import dev.hans.gronkhtv.util.formatDuration
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

private const val SEEK_STEP_MS = 10_000L
private const val CONTROLS_TIMEOUT_MS = 4000L
// Frist fuer pendierte Loslass-Ausloesungen bei Kurztaps: UP-DOWN-Nachhall
// von Fernbedienungen (Bluetooth-Bouncen) kommende Downs innerhalb dieser
// Zeit sollen die Geste fortsetzen, nicht neu starten (neue Starts dunkelten
// das Overlay staendig ab -> Flackern beim Halten). Menschen tippen deutlich
// langsamer, echte Doppel-Taps flushen nach diesem Fristablauf normal.
private const val SCRUB_RELEASE_GRACE_MS = 90L
// Nachhall-Fenster nach dem Ausloesen: Bluetooth-Bounces koennen deutlich
// spaeter als die 90-ms-Frist kommen. Ein Repeat-DOWN in diesem Fenster gilt
// weiterhin als Fortsetzung derselben Haltegeste; ohne das Fenster fiel ein
// spaeter Repeat in den Neustart-Zweig und loeste mitten im Halten einen
// echten Seek aus (sichtbarer Haenger + Reset der Spulzeit).
private const val SCRUB_RESUME_WINDOW_MS = 1000L
// Halten darf erst nach dem Nachhall-Fenster springen: sonst fuehrt ein
// spaeter Repeat-DOWN (Taste weiterhin unten) nach dem Auto-Release zu einem
// Seek mitten im Halten; das Overlay waere kurz aus und die Zielzeit spraenge.
// Ein Repeat innerhalb dieser Frist setzt die Geste stattdessen ohne Seek fort.
private const val SCRUB_HOLD_RELEASE_GRACE_MS = SCRUB_RESUME_WINDOW_MS
// Sammelfenster fuer Kurztaps: mehrere Taps in dieselbe Richtung werden zu
// EINEM Seek gebuendelt. Ein Seek pro Tap unterbricht sonst jedes Mal den
// laufenden HLS-Ladevorgang (Ruckeln beim schnellen Tippen).
private const val TAP_COALESCE_MS = 180L

    // Wiedergabegeschwindigkeit: ein zyklischer Button in der Steuerleiste
    // (vorwaerts, wie der Qualitaetszyklus). Gueltig nur fuer die laufende
    // Wiedergabe; bei einem Qualitaetswechsel (komplette Re-Preparation) wird
    // sie in applyQuality erneut gesetzt, um dem Player keine Chance zu
    // lassen, PlaybackParameters zwischen stop() und prepare() zu verwerfen.
    private val SPEED_OPTIONS: List<Pair<Float, String>> =
        listOf(1f to "1x", 1.25f to "1.25x", 1.5f to "1.5x", 2f to "2x")

/**
 * Videoplayer mit komplett per Fernbedienung steuerbarem Overlay:
 *  - Links/Rechts: ±10 s je Tap (halten = beschleunigtes Spulen)
 *  - Mitte: Play/Pause
 *  - Hoch/Runter: Bedienelemente einblenden
 *  - Kapitelliste als Overlay (nur dort kann man Kapitel ansteuern)
 *  - Fortschritt wird alle 5 Sekunden gespeichert und beim Verlassen
 *  - Sprite-Vorschau beim Spulen kann in den Einstellungen abgestellt werden
 */
@Composable
fun PlayerScreen(
    uuid: String,
    startMs: Long,
    progressStore: ProgressStore,
    settingsStore: SettingsStore,
    authStore: AuthStore,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Spul-Vorschau kann in den Einstellungen abgestellt werden (live wirksam)
    val scrubPreviewEnabled by settingsStore.scrubPreview.collectAsState(initial = true)

    var video by remember { mutableStateOf<Video?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var controlsVisible by remember { mutableStateOf(false) }
    var controlsTick by remember { mutableStateOf(0) }
    var chapterOverlay by remember { mutableStateOf(false) }

    // --- Spulen (Taste halten) ---
    // scrubDir: 0 = aus, +1 vor / -1 zurueck. Halten spuelt beschleunigt mit
    // Live-Vorschau (Sprite-Bild aus der *_preview.vtt, inkl. Fortschritts-
    // balken im Overlay); Loslassen springt zur Zielposition. Ein kurzer Tap
    // spult +/-10 s (schnelle Taps in dieselbe Richtung werden gebuendelt).
    // Es gibt nur EINE Spul-Anzeige (das Overlay) - ein zusaetzlicher Chip
    // flackerte bei mehrfachem Tippen (UP setzte ihn, der naechste DOWN riss
    // ihn wieder weg). Kapitel steuert man ausschliesslich ueber den
    // "Kapitel (N)"-Button.
    var scrubDir by remember { mutableStateOf(0) }
    var scrubTargetMs by remember { mutableStateOf(0L) }
    var scrubStartAt by remember { mutableStateOf(0L) }
    // Playhead beim ECHTEN Geste-Beginn (Loop-Anker): Fortsetzungen nach
    // UP-DOWN-Nachhall/Phantom-UP rechnen mit demselben Anker und derselben
    // Haltezeit weiter - sonst springt die Zielzeit auf den Playhead zurueck.
    var scrubAnchorMs by remember { mutableStateOf(0L) }
    var spriteCues by remember { mutableStateOf<List<SpriteCue>>(emptyList()) }
    // Overlay nur ab 400 ms Halten zeigen (kurze Taps flackern sonst die Karte)
    var scrubOverlayLive by remember { mutableStateOf(false) }
    // Zeitpunkt des ersten NOTIERTEN DOWN bei sichtbarer Steuerleiste: dort
    // wandert der echte DOWN an die Buttons verloren; erst die Key-Repeats
    // verraten, dass gehalten wurde. Damit das Loslassen nicht wie ein kurzer
    // Tap zaehlt, startet das Spulen dann ab der ORIGINAL-Druckzeit.
    var pendingDownAt by remember { mutableStateOf(0L) }

    // Pendierte Loslass-Ausloesung (Release-Fenster):
    // Jedes UP spult NICHT sofort - es meldet die Ausloesung an und wartet
    // SCRUB_RELEASE_GRACE_MS. Kommt innerhalb der Frist ein DOWN derselben
    // Richtung (Phantom-UP bzw. UP-DOWN-Nachhall bei gehaltener Taste),
    // wird die Ausloesung verworfen und die Geste unveraendert fortgesetzt
    // (kein Overlay-Blink, keine +10-s-Mehrfachausloesungen). Ohne Nachhall
    // loest die Frist aus - fuer Tap (+/-10 s) wie fuer Haltsprung (Ziel).
    var pendingReleaseDir by remember { mutableStateOf(0) }
    var pendingReleaseIsTap by remember { mutableStateOf(false) }
    var pendingReleaseTargetMs by remember { mutableStateOf(0L) }
    var pendingReleaseAt by remember { mutableStateOf(0L) }
    var pendingReleaseJob by remember { mutableStateOf<Job?>(null) }

    // Tap-Buendelung (wie 3144c22): kurze Taps in dieselbe Richtung zaehlen
    // zusammen und werden nach TAP_COALESCE_MS als EIN Seek angewendet. Der
    // Zaehler bleibt beim DOWN stehen (das naechste UP re-armiert), damit
    // jeder zweite Druck nicht wieder bei 1 beginnt.
    var tapDir by remember { mutableStateOf(0) }
    var tapCount by remember { mutableStateOf(0) }
    var tapLastAt by remember { mutableStateOf(0L) }
    var tapFlushJob by remember { mutableStateOf<Job?>(null) }
    // Tap-Serie, die beim letzten echten DOWN bereits offen war. Sie stammt
    // aus einem abgeschlossenen Kurztap und darf beim Uebergang zum Halten
    // in den Zielpunkt einfliessen. Taps, die erst waehrend der Geste
    // dazukommen (Phantom-UP), werden verworfen.
    var gestureStartTapCount by remember { mutableStateOf(0) }
    var gestureStartTapDir by remember { mutableStateOf(0) }

    // Zeitpunkt des letzten ausgeloesten Geste-Endes (nach der 90-ms-Frist).
    // Ein Repeat-DOWN kurz danach ist ein spaeter Nachhall derselben Geste
    // und setzt sie fort, statt mit frischem Anker neu zu beginnen.
    var lastScrubEndAt by remember { mutableStateOf(0L) }

    val player = remember { ExoPlayer.Builder(context).build() }
    val rootFocus = remember { FocusRequester() }
    // Eigener Fokus-Anker je Button (0=−10s, 1=Play, 2=+10s, 3=Kapitel,
    // 4=Qualität, 5=Geschwindigkeit, 6=Beenden), damit nach Re-Preparation
    // der aktive Button wieder angewählt wird.
    val buttonFocuses = remember { List(7) { FocusRequester() } }
    var activeBtn by remember { mutableStateOf(1) }

    fun currentDurationMs(): Long =
        player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: durationMs

    fun saveProgress() {
        val v = video ?: return
        val pos = player.currentPosition.coerceAtLeast(0L) / 1000
        if (pos <= 0) return
        val dur = currentDurationMs() / 1000
        progressStore.saveAsync(
            ProgressEntry(
                episode = v.episode,
                uuid = v.id,
                title = v.title,
                thumbnail = v.urls.thumbnail,
                positionSec = pos,
                durationSec = if (dur > 0) dur else v.meta.duration,
                updatedAt = System.currentTimeMillis(),
            )
        )
        // Angemeldet: Position parallel ans Backend melden (gleicher Takt wie
        // lokal). Fire-and-forget: Sync ist Bonus, kein kritischer Pfad - Netz-
        // oder CSRF-Fehler werden still geschluckt, der naechste 5-s-Takt
        // probiert es wieder.
        if (authStore.account != null) {
            scope.launch {
                runCatching { GronkhApi.sendWatched(v.id, pos) }
            }
        }
    }

    fun seekBy(deltaMs: Long) {
        val target = (player.currentPosition + deltaMs)
            .coerceIn(0L, currentDurationMs().coerceAtLeast(0L))
        player.seekTo(target)
        positionMs = target
    }

    // Tap-Serie verwerfen (Halten oder ein anderer Kontext ist kein Tap).
    fun discardTapSeries() {
        tapFlushJob?.cancel()
        tapFlushJob = null
        tapDir = 0
        tapCount = 0
        tapLastAt = 0L
        gestureStartTapCount = 0
        gestureStartTapDir = 0
    }

    // Gebuendelte Tap-Serie anwenden: N Taps = EIN Seek um N * 10 s.
    fun flushTapSeries() {
        val count = tapCount
        val dir = tapDir
        tapFlushJob?.cancel()
        tapFlushJob = null
        tapDir = 0
        tapCount = 0
        tapLastAt = 0L
        gestureStartTapCount = 0
        gestureStartTapDir = 0
        if (count > 0 && dir != 0) seekBy(dir * SEEK_STEP_MS * count)
    }

    // Tap-Serie aus der Zeit VOR der aktuellen Geste in die Haltegeste
    // uebernehmen: Der Tap verschiebt Anker und Ziel, ohne einen eigenen Seek
    // auszuloesen. Eine erst waehrend der Geste entstandene Serie ist dagegen
    // ein Phantom-Tap und wird verworfen.
    fun consumeGestureStartTap(): Long {
        val count = gestureStartTapCount
        val dir = gestureStartTapDir
        gestureStartTapCount = 0
        gestureStartTapDir = 0
        if (count <= 0 || dir == 0 || tapDir != dir || tapCount <= 0) {
            discardTapSeries()
            return 0L
        }
        val applied = minOf(count, tapCount)
        val delta = dir * SEEK_STEP_MS * applied
        discardTapSeries()
        return delta
    }

    // Den uebernommenen Tap-Versatz auf eine bereits laufende Haltegeste
    // anwenden; der naechste Loop-Tick rechnet mit dem verschobenen Anker.
    fun shiftScrubBy(deltaMs: Long) {
        if (deltaMs == 0L) return
        val dur = currentDurationMs().coerceAtLeast(0L)
        scrubAnchorMs = (scrubAnchorMs + deltaMs).coerceIn(0L, dur)
        scrubTargetMs = (scrubTargetMs + deltaMs).coerceIn(0L, dur)
    }

    // Kurztap einreihen: gleiche Richtung innerhalb der Serie zaehlt weiter,
    // ein Richtungswechsel oder zu grosser Abstand beginnt eine neue Serie
    // (gleiches Verhalten wie der Tap-Zaehler aus 3144c22). Die alte Serie
    // wird dabei angewendet, nicht verworfen - sonst ginge z. B. bei einem
    // schnellen RIGHT-then-LEFT der erste +10-s-Seek verloren. armFlush=false
    // sammelt nur (z. B. wenn direkt danach ein neuer Druck beginnt und erst
    // dessen UP ueber die Ausfuehrung entscheidet).
    fun queueTapSeek(dir: Int, armFlush: Boolean = true) {
        val now = SystemClock.elapsedRealtime()
        if (tapDir != dir || now - tapLastAt > 700L) {
            if (tapCount > 0) {
                flushTapSeries()
            } else {
                discardTapSeries()
            }
            tapDir = dir
        }
        tapCount++
        tapLastAt = now
        // Laufende Ausfuehrung anhalten: die Serie wird entweder gleich neu
        // armiert oder (armFlush=false) erst durch das naechste UP entschieden.
        tapFlushJob?.cancel()
        tapFlushJob = null
        if (!armFlush) return
        tapFlushJob = scope.launch {
            delay(TAP_COALESCE_MS)
            if (scrubDir != 0) {
                // Inzwischen laeuft eine Haltegeste: die Serie stammt aus
                // einem Phantom-Tap dieser Geste und darf nicht dazwischen-
                // funken.
                discardTapSeries()
                return@launch
            }
            if (tapDir == dir) flushTapSeries()
        }
    }

    // Pendente Loslass-Ausloesung abbrechen (Nachhall/Bounce im Halten).
    fun discardPendingRelease() {
        pendingReleaseJob?.cancel()
        pendingReleaseJob = null
        pendingReleaseDir = 0
        pendingReleaseIsTap = false
        pendingReleaseTargetMs = 0L
        pendingReleaseAt = 0L
    }

    // Pendierte Loslass-Ausloesung ausfuehren: Tap = +/-10 s (gebuendelt),
    // Haltsprung = zur zuletzt gezeigten Zielposition. Danach ist das Overlay
    // zu; lastScrubEndAt erlaubt einem spaeten Nachhall die Fortsetzung.
    // armTapFlush=false, wenn direkt eine neue Taste folgt (erst deren UP
    // entscheidet, ob gesammelt oder als Halten verworfen wird).
    fun executePendingRelease(armTapFlush: Boolean = true) {
        val relDir = pendingReleaseDir
        val isTap = pendingReleaseIsTap
        val target = pendingReleaseTargetMs
        discardPendingRelease()
        if (relDir == 0) return
        if (isTap) {
            // NICHT sofort seeken: mehrere schnelle Taps werden gesammelt.
            queueTapSeek(relDir, armTapFlush)
        } else {
            val t = target.coerceIn(0L, currentDurationMs().coerceAtLeast(0L))
            if (t != player.currentPosition) {
                player.seekTo(t)
                positionMs = t
            }
        }
        scrubOverlayLive = false
        lastScrubEndAt = SystemClock.elapsedRealtime()
    }

    // Loslassen INS Frist-Fenster melden; erst ohne Nachhall loest es aus.
    // Kurztaps warten nur 90 ms (der Seek wird ohnehin 180 ms gebuendelt),
    // Haltegesten dagegen das ganze Nachhall-Fenster: ein spaeter Repeat-DOWN
    // darf den Zielsprung nicht mitten im Halten ausloesen.
    fun schedulePendingRelease(dir: Int, isTap: Boolean, targetMs: Long) {
        pendingReleaseDir = dir
        pendingReleaseIsTap = isTap
        pendingReleaseTargetMs = targetMs
        pendingReleaseAt = SystemClock.elapsedRealtime()
        pendingReleaseJob?.cancel()
        pendingReleaseJob = scope.launch {
            delay(if (isTap) SCRUB_RELEASE_GRACE_MS else SCRUB_HOLD_RELEASE_GRACE_MS)
            if (pendingReleaseDir == dir) executePendingRelease()
        }
    }

    // Kapitel-Navigation laeuft ausschliesslich ueber den "Kapitel (N)"-
    // Button (Overlay mit Kapitelliste); D-Pad-Richtungstasten spulen nur
    // (Halten mit Beschleunigung, kurzer Tap = +/-10 s). Kein Kapitelsprung
    // per Mehrfach-Taps - bei schnellem Tippen kam sonst ploetzlich die
    // Kapitel-Abfrage und das Spulen verhuette sich dahinter.

    fun scrubGesture(event: androidx.compose.ui.input.key.KeyEvent, dir: Int) {
        when (event.nativeKeyEvent.action) {
            KeyEvent.ACTION_DOWN -> {
                // Neue Taste: laufenden Tap-Flush anhalten, damit schnelle
                // Taps weiter in derselben Serie gesammelt werden.
                tapFlushJob?.cancel()
                tapFlushJob = null
                val now = SystemClock.elapsedRealtime()
                val inGrace = pendingReleaseDir == dir &&
                    (now - pendingReleaseAt) <= SCRUB_RELEASE_GRACE_MS
                if (inGrace) {
                    // UP-DOWN-Nachhall / Phantom-UP im Halten: das pendierte
                    // Loslassen verwerfen und die Geste unaufgeloest fort-
                    // fuehren (Overlay bleibt an). Neue Starts hier wuerden
                    // das Overlay immer wieder abdunkeln -> Flackern beim
                    // Halten.
                    discardPendingRelease()
                    if (scrubDir != dir) {
                        scrubDir = dir
                        if (now - scrubStartAt >= 400L) scrubOverlayLive = true
                    }
                } else if (event.nativeKeyEvent.repeatCount > 0) {
                    // Repeat-Downs gibt es NUR, solange die Taste physisch
                    // unten ist - unabhaengig vom Alter der Geste. Frueher
                    // galt das nur in den ersten 2 s; bei laengeren Halte-
                    // gesten fiel ein spaeter Phantom-UP deshalb in den
                    // Neustart-Zweig und loeste mitten im Halten einen
                    // echten Seek samt Reset aus (sichtbarer Haenger).
                    // Eine als Tap eingereihte Serie ist jetzt hinfaellig:
                    // Repeat heisst gehalten, nicht getippt. Nur eine Serie,
                    // die schon VOR dieser Geste getippt wurde, wird in den
                    // Halte-Zielpunkt uebernommen (kein Seek mitten im Halten).
                    discardPendingRelease()
                    val tapDelta = consumeGestureStartTap()
                    if (scrubDir == 0 && pendingDownAt > 0L) {
                        // Der DOWN kam noch bei sichtbarer Steuerleiste an
                        // (holdOrScrub), die Leiste ist inzwischen aber zu:
                        // Spulmodus ab Original-Druckzeit starten.
                        val dur = currentDurationMs().coerceAtLeast(0L)
                        val anchor = (player.currentPosition + tapDelta).coerceIn(0L, dur)
                        scrubOverlayLive = false
                        scrubDir = dir
                        scrubStartAt = pendingDownAt
                        scrubAnchorMs = anchor
                        scrubTargetMs = anchor
                        pendingDownAt = 0L
                        lastScrubEndAt = 0L
                    } else {
                        // Laufende Geste: den uebernommenen Tap-Versatz auf
                        // Anker und Ziel legen, ohne selbst zu seeken.
                        shiftScrubBy(tapDelta)
                        if (scrubDir != dir) {
                            scrubDir = dir
                            if (now - scrubStartAt >= 400L) scrubOverlayLive = true
                        }
                    }
                } else {
                    // Echter erster Druck: angehaengte Ausloesung flushen und
                    // Spuelmodus neu starten (Key-Repeats ignorieren). Das
                    // Overlay nur beim ECHTEN Start auf falsch setzen - Repeats
                    // beruehren es nie, sonst blinkt es. Ein Tap aus dem
                    // vorigen Druck wird nur gesammelt: erst das Loslassen
                    // entscheidet, ob es ein weiterer Tap oder ein Halten ist.
                    executePendingRelease(armTapFlush = false)
                    // Eine bereits offene Tap-Serie stammt aus einem echten,
                    // abgeschlossenen Kurztap; erst Taps NACH diesem DOWN
                    // koennten Phantoms der laufenden Geste sein.
                    gestureStartTapCount = tapCount
                    gestureStartTapDir = tapDir
                    val anchor = player.currentPosition
                    scrubOverlayLive = false
                    scrubDir = dir
                    scrubStartAt = now
                    scrubAnchorMs = anchor
                    scrubTargetMs = anchor
                    // Neue Geste: ein altes Geste-Ende darf keinen spaeten
                    // Repeat mehr auf den alten Anker zurueckziehen.
                    lastScrubEndAt = 0L
                    pendingDownAt = 0L
                }
            }
            // Loslassen: die Ausloesung pendiert (Tap 90 ms, Halten das
            // Nachhall-Fenster); kommt innerhalb der Frist ein DOWN derselben
            // Richtung zurueck (Bounce), gilt der UP als Phantom und die
            // Geste laeuft weiter. Sonst loest die Frist aus: +10 s (Kurztap)
            // bzw. Zielposition des Haltsprungs.
            KeyEvent.ACTION_UP -> {
                // Streupende UPs ohne laufende Geste ignorieren (sonst
                // veraltete scrubTargetMs angewandt). Ein noch offener
                // Tap-Kandidat aus dem Sichtbar-Modus ist damit erledigt.
                if (scrubDir == 0) {
                    pendingDownAt = 0L
                    return
                }
                val heldMs = SystemClock.elapsedRealtime() - scrubStartAt
                val targetViable = heldMs >= 400
                scrubDir = 0
                if (targetViable) {
                    // Halten beendet eine Tap-Serie (Halten ist kein Tap) und
                    // das Overlay bleibt durch das kurze Fristfenster an
                    // (sonst dunkelte es bei Phantom-UPs kurz ab); nach der
                    // Frist liegt der Zielsprung an und es blendet zu. Eine
                    // Tap-Serie von VOR der Geste wird in das Ziel einge-
                    // rechnet, damit ein Kurztap vor dem Halten nicht verloren
                    // geht.
                    shiftScrubBy(consumeGestureStartTap())
                    schedulePendingRelease(dir, false, scrubTargetMs)
                } else {
                    scrubOverlayLive = false
                    schedulePendingRelease(dir, true, 0L)
                }
            }
        }
    }

    val focusManager = LocalFocusManager.current

    /**
     * Richtungstasten bei sichtbarer Steuerleiste: Kurtaps verschieben den
     * Fokus einen Button weiter, ein HALTEN (erkennbar an Key-Repeats)
     * startet das Spulen. Beides muss getrennt laufen: Der Fokus-Highlight
     * darf NIE beim Spulen mitwackeln (frueher huepfte er bei jedem
     * Nachhall-DOWN einen Button weiter - Flackern vom Play-Button weg und
     * zurueck). Deshalb werden hier ALLE Left/Right-Ereignisse konsumiert
     * und der Tap-Schritt erst beim Loslassen manuell ausgeloest; die
     * gependeten Loslass-Ausloesungen (Tap-Seek bzw. Haltsprung) laufen
     * unveraendert weiter.
     */
    fun holdOrScrub(event: androidx.compose.ui.input.key.KeyEvent, dir: Int): Boolean {
        if (scrubDir != 0) {
            // Schon am Spulen: alle weiteren Ereignisse gehoeren zur Geste.
            scrubGesture(event, dir)
            return true
        }
        val action = event.nativeKeyEvent.action
        val now = SystemClock.elapsedRealtime()
        if (action == KeyEvent.ACTION_DOWN) {
            // Neue Taste: laufenden Tap-Flush anhalten (Serie bleibt stehen,
            // das naechste UP wendet sie an). Sonst funkte der Auto-Flush
            // waehrend der Fokus-Navigation dazwischen.
            tapFlushJob?.cancel()
            tapFlushJob = null
        }
        if (action == KeyEvent.ACTION_DOWN && event.nativeKeyEvent.repeatCount > 0) {
            val inGrace = pendingReleaseDir == dir &&
                (now - pendingReleaseAt) <= SCRUB_RELEASE_GRACE_MS
            // Spaeter Nachhall: die Geste wurde bereits ausgeloest, die Taste
            // ist laut Repeat aber noch unten. Nur dann fortsetzen, wenn das
            // Ende frisch ist (sonst entstuende aus einem alten Anker eine
            // riesige Haltezeit). Ein noch nicht ausgeloester Halte-Release
            // zaehlt ebenfalls: der Repeat verwirft ihn, statt ihn spaeter
            // mitten in der neuen/fortgesetzten Geste zu auszufuehren.
            val pendingHold = pendingReleaseDir == dir && !pendingReleaseIsTap
            val resumable = inGrace || pendingHold ||
                (scrubStartAt > 0L && lastScrubEndAt > 0L &&
                    now - lastScrubEndAt <= SCRUB_RESUME_WINDOW_MS)
            if (pendingDownAt > 0L) {
                // Wird gehalten: Spuelmodus ab Original-Druckzeit starten.
                // pendingDownAt ist nur bei einem frischen echten DOWN gesetzt
                // (nach dem Start einer Haltegeste wird es geloescht); ein noch
                // pendedes Loslassen vom ersten Druck wird vorab ausgeloest.
                // Eine echte Tap-Serie von vor diesem DOWN wird in den
                // Halte-Zielpunkt uebernommen, ohne einen eigenen Seek.
                executePendingRelease()
                gestureStartTapCount = tapCount
                gestureStartTapDir = tapDir
                val tapDelta = consumeGestureStartTap()
                val dur = currentDurationMs().coerceAtLeast(0L)
                val anchor = (player.currentPosition + tapDelta).coerceIn(0L, dur)
                scrubOverlayLive = false
                scrubDir = dir
                scrubStartAt = pendingDownAt
                scrubAnchorMs = anchor
                scrubTargetMs = anchor
                pendingDownAt = 0L
                lastScrubEndAt = 0L
            } else if (resumable) {
                // UP-DOWN-Nachhall / Phantom-UP: pendierte Ausloesung
                // verwerfen und Geste unaufgeloest fortfuehren. Auch ein
                // spaeter Repeat (> 90 ms) setzt hier an, statt neu zu
                // starten - sonst seekte der Auto-Release mitten im Halten
                // und die Spulzeit sprang zurueck. Eine faelschlich als Tap
                // eingereihte Serie wird dabei verworfen (jetzt ist klar:
                // gehalten, nicht getippt).
                discardPendingRelease()
                shiftScrubBy(consumeGestureStartTap())
                if (scrubDir != dir) {
                    scrubDir = dir
                    if (now - scrubStartAt >= 400L) scrubOverlayLive = true
                }
            } else {
                // Kein fortfuehrbarer Zustand (z. B. Phantom-UP vor dem
                // ersten Repeat): ab jetzt spulen, sonst entstuende aus einem
                // alten scrubStartAt eine riesige Haltezeit. Einen noch
                // offenen Release einer anderen Richtung verwerfen, damit er
                // nicht spaeter mitten in dieser Geste ausloest. Eine echte
                // Tap-Serie von vor diesem DOWN verschiebt den Startpunkt.
                discardPendingRelease()
                val tapDelta = consumeGestureStartTap()
                val dur = currentDurationMs().coerceAtLeast(0L)
                val anchor = (player.currentPosition + tapDelta).coerceIn(0L, dur)
                scrubOverlayLive = false
                scrubDir = dir
                scrubStartAt = now
                scrubAnchorMs = anchor
                scrubTargetMs = anchor
                lastScrubEndAt = 0L
            }
            return true
        }
        if (action == KeyEvent.ACTION_DOWN) {
            val inGrace = pendingReleaseDir == dir &&
                (now - pendingReleaseAt) <= SCRUB_RELEASE_GRACE_MS
            if (inGrace && pendingReleaseIsTap && event.nativeKeyEvent.repeatCount == 0) {
                // Nachhall nach Kurtap: pendierte Ausloesung sofort anwenden.
                // Kein neuer Tap-Kandidat - der Bounce-UP darf nicht noch-
                // mal navigieren (sonst doppelte Fokus-Schritte pro Tap).
                executePendingRelease()
                // Der neue DOWN bestaetigt den Tap als echten Kurztap; beim
                // spaeteren Halten darf er in den Zielpunkt einfliessen.
                gestureStartTapCount = tapCount
                gestureStartTapDir = tapDir
                return true
            }
            if (inGrace) {
                // Nachhall nach Halten (oder Repeat nach Phantom-Tap):
                // Geste ohne Overlay-Reset fortsetzen (Anker/Haltezeit
                // bleiben an der urspruenglichen Geste). Eine echte Tap-Serie
                // von vor der Geste verschiebt den Anker, ein Phantom-Tap
                // wird verworfen.
                discardPendingRelease()
                shiftScrubBy(consumeGestureStartTap())
                scrubDir = dir
                if (now - scrubStartAt >= 400L) scrubOverlayLive = true
                return true
            }
            // Tap-Kandidat: Druck konsumieren, damit der Fokus nie schon
            // beim Drucken wandert; der Schritt folgt beim Loslassen.
            // Einen aelteren Release (z. B. den verlaengerten Halte-Sprung)
            // vorher ausloesen, damit er nicht waehrend der Fokus-Navigation
            // oder einer neuen Geste dazwischenfunkt.
            executePendingRelease(armTapFlush = false)
            pendingDownAt = now
            // Eine offene Tap-Serie stammt aus der Zeit vor diesem echten
            // DOWN und ist damit ein echter Tap; beim Halten uebernehmen.
            gestureStartTapCount = tapCount
            gestureStartTapDir = tapDir
            lastScrubEndAt = 0L
            return true
        }
        if (action == KeyEvent.ACTION_UP) {
            val wasTap = pendingDownAt > 0L && now - pendingDownAt < 3000L
            pendingDownAt = 0L
            if (wasTap) {
                // Kurtap: Fokus einen Button in Druckrichtung verschieben.
                focusManager.moveFocus(
                    if (dir > 0) FocusDirection.Right else FocusDirection.Left
                )
                // Der DOWN hat den Auto-Flush angehalten; hier nachholen.
                // Sonst ginge ein bereits getippter Seek verloren und die
                // alte Serie liefe in einen spaeteren Tap hinein.
                flushTapSeries()
            }
            return true
        }
        return false
    }

    // --- Qualitaetswahl ---
    // Feste Qualitaeten werden gegen die Device-Decoder kompabilitaet geprueft
    // (dar H264-Software-Decoder von Emulatoren schafft oft nur 360p30 und
    // zeigt sonst eingefrorene, ueberskalierte Frames). "Auto" bleibt immer
    // verfuegbar; TV-Hardware dekodiert 1080p60 normalerweise problemlos.
    var qualityOptions by remember {
        mutableStateOf(
            buildQualityOptions()
        )
    }
    var qualityIdx by remember { mutableStateOf(0) }
    var speedIdx by remember { mutableStateOf(0) }

    fun applySpeed(idx: Int) {
        player.setPlaybackSpeed(SPEED_OPTIONS[idx].first)
        controlsTick++
    }

    fun applyQuality(idx: Int) {
        val opt = qualityOptions.getOrNull(idx) ?: return
        val b = player.trackSelectionParameters.buildUpon()
        if (opt.isAuto) {
            b.setMaxVideoSize(Integer.MAX_VALUE, Integer.MAX_VALUE)
                .setMaxVideoBitrate(Integer.MAX_VALUE)
        } else {
            b.setMaxVideoSize(opt.w, opt.h).setMaxVideoBitrate(Integer.MAX_VALUE)
        }
        player.trackSelectionParameters = b.build()
        // Qualitaetswechsel NIE mitten im Stream anwenden: live Trackwechsel auf
        // hoehere Aufloesungen bringen Dekoder/Surface in "gezoomtes/eingefrorenes"
        // Rendering (Phaenomen "Viertel/zerfressen"). Komplette Re-Preparation.
        val resume = if (player.playbackState == Player.STATE_IDLE) startMs else player.currentPosition
        val item = player.currentMediaItem
        if (item != null) {
            player.stop()
            player.setMediaItem(item)
            if (resume > 0) player.seekTo(resume)
            player.prepare()
            // Nach der Re-Preparation die gewaehlte Geschwindigkeit erneut
            // setzen; exoPlayer sollte PlaybackParameters halten, wir wollen
            // uns aber nicht darauf verlassen.
            player.setPlaybackSpeed(SPEED_OPTIONS[speedIdx].first)
        }
        controlsTick++
    }

    fun togglePlay() {
        if (player.isPlaying) player.pause() else player.play()
        controlsTick++
    }

    fun showControls() {
        controlsVisible = true
        controlsTick++
    }

    // --- Video laden und Startposition setzen ---
    LaunchedEffect(uuid) {
        try {
            video = GronkhApi.videoByUuid(uuid)
        } catch (e: Exception) {
            loadError = e.message ?: "Unbekannter Fehler"
        }
    }
    LaunchedEffect(video?.id) {
        val v = video ?: return@LaunchedEffect
        // Wichtig: explizit HLS-MIME setzen, da die /playlist-URL keine
        // .m3u8-Endung hat – sonst nutzt ExoPlayer progressive Extractors
        // und wirft UnrecognizedInputFormatException.
        // Achtung: MimeTypes.APPLICATION_M3U8 = "application/x-mpegURL"
        // (NICHT "application/vnd.apple.mpegurl"!)
        player.setMediaItem(
            MediaItem.Builder()
                .setUri(v.urls.playlist)
                .setMimeType(MimeTypes.APPLICATION_M3U8)
                .build()
        )
        player.prepare()
        if (startMs > 0) player.seekTo(startMs)
        player.playWhenReady = true
    }

    // --- Player-Events ---
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                android.util.Log.e("GronkhTV", "Player-Fehler: ${error.errorCodeName}", error)
                val decodeErr = error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                        error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
                        error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
                if (decodeErr && qualityOptions[qualityIdx].w > 0) {
                    // Gewaehlte Qualitaet ist von diesem Dekoder nicht machbar:
                    // Rueckfall auf Auto; applyQuality startet sauber neu.
                    qualityIdx = 0
                    applyQuality(0)
                } else {
                    loadError = "Wiedergabefehler: ${error.errorCodeName}"
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                val d = player.duration
                if (d != C.TIME_UNSET && d > 0) durationMs = d
            }

            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                val sel = tracks.groups.firstOrNull {
                    it.type == C.TRACK_TYPE_VIDEO && it.isTrackSelected(0)
                }
                val f = sel?.getTrackFormat(0)
                android.util.Log.v(
                    "GronkhTV",
                    "TRACK video=${f?.width}x${f?.height} fps=${f?.frameRate?.toInt() ?: 0} kbps=${(f?.bitrate ?: 0) / 1000}",
                )
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    // --- Positions-Ticker für die UI ---
    // 250 ms: Label und Balken laufen sonst in halben Sekunden-Schritten
    // und wirken beim Lesen gelaehmt.
    LaunchedEffect(player) {
        while (true) {
            positionMs = player.currentPosition
            delay(250)
        }
    }

    // --- Spul-Loop: beschleunigt weiterspulen waehrend die Taste gehalten wird ---
    // Tempo in Stufen nach zurueckgelegter Videozeit (rueckwaerts analog):
    //   bis 30 s Abstand   : feines Spulen, ~8 s Videozeit pro Haltesekunde
    //   30 s bis ~12,5 min : Minutenspruenge, +60 s Videozeit pro Haltesekunde
    //   darueber           : 10-Minuten-Spruenge, +600 s Videozeit pro Haltesekunde
    // Verlauf: 0,75 s -> 6 s | 3,75 s -> 30 s | 13,75 s -> 750 s | 20 s -> ca. 75 min
    // Rueckwaerts gilt dieselbe Tempo-Kurve (Richtung kommt aus scrubDir).
    LaunchedEffect(scrubDir) {
        if (scrubDir == 0) return@LaunchedEffect
        while (scrubDir != 0) {
            // Anker und Haltezeit haengen AN DER GESTE, nicht am Loop: der
            //Effekt startet bei jeder Fortsetzung (UP-DOWN-Nachhall bzw.
            // Phantom-UP) neu - mit lokalen Werten sprang die Zielzeit
            // jedes Mal auf den Playhead zurueck ("Zeiten resetten").
            val heldSec = (SystemClock.elapsedRealtime() - scrubStartAt) / 1000f
            val distSec = when {
                heldSec < 3.75f -> 8f * heldSec
                heldSec < 13.75f -> 30f + 60f * (heldSec - 3.75f)
                else -> 750f + 600f * (heldSec - 13.75f)
            }
            // Schwellwert erreicht: erst ab ~400 ms Halten das Overlay zeigen
            if (!scrubOverlayLive && heldSec >= 0.4f) scrubOverlayLive = true
            val dur = currentDurationMs()
            scrubTargetMs = if (dur > 0) {
                (scrubAnchorMs + scrubDir * (distSec * 1000f)).roundToLong().coerceIn(0L, dur)
            } else scrubAnchorMs
            delay(40)
        }
    }

    // --- Sprite-Preview-Index einmalig pro Video laden ---
    // Ist die Vorschau in den Einstellungen abgestellt, entfaellt auch der
    // Download (mehrere MB pro Video); der Spul-Overlay bleibt ohne Bild.
    LaunchedEffect(video?.id, scrubPreviewEnabled) {
        val v = video ?: return@LaunchedEffect
        if (!scrubPreviewEnabled) {
            spriteCues = emptyList()
            return@LaunchedEffect
        }
        val vtt = v.urls.vtt
        if (vtt.isNullOrEmpty()) return@LaunchedEffect
        runCatching {
            spriteCues = SpritePreviewIndex.load(vtt)
            // Sheet vorab in den Cache laden, damit kurze Spuelfenster das
            // Bild nicht jedes Mal neu (und erfolglos) laden muessen.
            if (spriteCues.isNotEmpty()) preloadSpriteSheet(context, spriteCues)
        }
    }

    // --- Fortschritt alle 5 s speichern ---
    LaunchedEffect(player, video?.id) {
        while (true) {
            delay(5000)
            saveProgress()
        }
    }

    // --- Bedienelemente automatisch ausblenden ---
    LaunchedEffect(controlsVisible, controlsTick, playing, chapterOverlay) {
        if (controlsVisible && playing && !chapterOverlay) {
            delay(CONTROLS_TIMEOUT_MS)
            controlsVisible = false
        }
    }

    // Kapitel-Overlay zuerst schliessen (sonst Beenden gefaehrlich)
    BackHandler(enabled = chapterOverlay) {
        chapterOverlay = false
        controlsTick++
    }
    BackHandler(enabled = !chapterOverlay) {
        saveProgress()
        onExit()
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(rootFocus)
                // Nur fokusierbar, wenn die Bedienelemente zu sind: sonst mounted
                // DPAD_UP den Fokus hier und CENTER clickt versehentlich "Beenden".
                .focusable(enabled = !controlsVisible && !chapterOverlay)
                .onPreviewKeyEvent { event ->
                    val keyCode = event.nativeKeyEvent.keyCode
                    if (controlsVisible && !chapterOverlay &&
                        (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                        // Mit sichtbarer Leiste: Kurtaps verschieben den Fokus,
                        // Halten spult trotzdem (Repeats arm den Modus).
                        holdOrScrub(event, if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1)
                    } else if (chapterOverlay || controlsVisible) {
                        // Fokus-Navigation der Buttons nicht stoeren; nur Medientasten global.
                        when (keyCode) {
                            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { togglePlay(); true }
                            KeyEvent.KEYCODE_MEDIA_PLAY -> { if (!playing) togglePlay(); true }
                            KeyEvent.KEYCODE_MEDIA_PAUSE -> { if (playing) togglePlay(); true }
                            else -> false
                        }
                    } else {
                        when (keyCode) {
                            KeyEvent.KEYCODE_DPAD_LEFT -> { scrubGesture(event, -1); true }
                            KeyEvent.KEYCODE_DPAD_RIGHT -> { scrubGesture(event, +1); true }
                            KeyEvent.KEYCODE_DPAD_CENTER,
                            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                            KeyEvent.KEYCODE_MEDIA_PLAY,
                            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                                // Nur beim Druck-Kick (DOWN) schalten, nicht auch beim Loslassen
                                if (event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN && scrubDir == 0) togglePlay()
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_UP,
                            KeyEvent.KEYCODE_DPAD_DOWN -> {
                                // Waehrend des Spulens die Overlay-Steuerung nicht wechseln
                                if (scrubDir == 0) showControls()
                                true
                            }
                            else -> false
                        }
                    }
                }
        ) {
            when {
                loadError != null -> ErrorBox(
                    message = "Stream konnte nicht geladen werden:\n$loadError",
                    onRetry = {
                        loadError = null
                        video = null
                        scope.launch {
                            try {
                                video = GronkhApi.videoByUuid(uuid)
                            } catch (e: Exception) {
                                loadError = e.message
                            }
                        }
                    },
                )

                video == null -> LoadingBox(label = "Lade Stream …")

                else -> {
                    val v = video!!

                    // Video-Flaeche
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = false
                                keepScreenOn = true
                                // Explizit FIT: Video komplett, ohne Zoom/Crop einpassen
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            }
                        },
                        update = { it.player = player },
                        modifier = Modifier.fillMaxSize(),
                    )

                    // Puffer-Indikator
                    if (buffering) {
                        SimpleSpinner(modifier = Modifier.align(Alignment.Center))
                    }

                    // Spul-Vorschau (Taste halten) - die einzige Spul-Anzeige;
                    // bei abgestellter Einstellung ohne Bildzelle
                    if (scrubOverlayLive) {
                        ScrubOverlay(
                            targetMs = scrubTargetMs,
                            // Im Release-Fenster nach einem UP steht scrubDir
                            // auf 0 (Overlay bleibt fuer Haltegesten an): der
                            // Pfeil faellt sonst fuer Vorwaertsspulen kurz auf
                            // das Zurueck-Icon zurueck. pendingReleaseDir ist
                            // in genau diesem Fenster die echte Richtung
                            // (jedes UP der Geste meldet seine Ausloesung an).
                            direction = if (scrubDir != 0) scrubDir else pendingReleaseDir,
                            positionMs = player.currentPosition,
                            durationMs = currentDurationMs(),
                            chapters = v.chapters,
                            cues = if (scrubPreviewEnabled) spriteCues else emptyList(),
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
                        )
                    }

                    // Titel oben
                    AnimatedVisibility(
                        visible = controlsVisible && !chapterOverlay,
                        enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
                        exit = fadeOut() + slideOutVertically(targetOffsetY = { -it }),
                        modifier = Modifier.align(Alignment.TopCenter),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent)
                                    )
                                )
                                .padding(24.dp),
                        ) {
                            Text(
                                text = v.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            v.chapters.lastOrNull { it.startOffset * 1000 <= positionMs }?.let { chapter ->
                                Text(
                                    text = "Kapitel: ${chapter.title ?: chapter.category?.title ?: "—"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.7f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // Steuerleiste unten
                    AnimatedVisibility(
                        visible = controlsVisible && !chapterOverlay,
                        enter = fadeIn() + slideInVertically(initialOffsetY = { it }),
                        exit = fadeOut() + slideOutVertically(targetOffsetY = { it }),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        PlayerControls(
                            playing = playing,
                            positionMs = positionMs,
                            durationMs = currentDurationMs(),
                            chapters = v.chapters,
                            qualityLabel = "Qualität: ${qualityOptions[qualityIdx].label}",
                            speedLabel = "Geschwindigkeit: ${SPEED_OPTIONS[speedIdx].second}",
                            buttonFocuses = buttonFocuses,
                            onRowClick = { activeBtn = it },
                            onTogglePlay = { activeBtn = 1; togglePlay() },
                            onSeek = ::seekBy,
                            onShowChapters = { chapterOverlay = true },
                            onExit = { saveProgress(); onExit() },
                            onCycleQuality = {
                                qualityIdx = (qualityIdx + 1) % qualityOptions.size
                                applyQuality(qualityIdx)
                            },
                            onCycleSpeed = {
                                speedIdx = (speedIdx + 1) % SPEED_OPTIONS.size
                                applySpeed(speedIdx)
                            },
                        )
                    }

                    // Kapitel-Overlay rechts
                    if (chapterOverlay) {
                        ChapterOverlay(
                            chapters = v.chapters,
                            positionMs = positionMs,
                            modifier = Modifier.align(Alignment.CenterEnd),
                            onJump = { chapter ->
                                player.seekTo(chapter.startOffset * 1000)
                                chapterOverlay = false
                                controlsTick++
                            },
                            onClose = { chapterOverlay = false },
                        )
                    }
                }
                }
        }
    }

    // Beim Start Bedienelemente einblenden
    LaunchedEffect(video?.id) {
        if (video != null) showControls()
    }
    // Fokusmanagement: aktiven Button (auch nach Re-Preparation) fokussieren,
    // solange die Leiste sichtbar ist; sonst den Root-Knoten für D-Pad-Seek.
    LaunchedEffect(controlsVisible, chapterOverlay, controlsTick, video?.id) {
        if (video == null) return@LaunchedEffect
        if (controlsVisible && !chapterOverlay) {
            delay(50)
            buttonFocuses.getOrNull(activeBtn)?.requestFocus()
        } else if (!controlsVisible) {
            delay(50)
            rootFocus.requestFocus()
        }
    }
}

@Composable
private fun PlayerControls(
    playing: Boolean,
    positionMs: Long,
    durationMs: Long,
    chapters: List<Chapter>,
    qualityLabel: String,
    speedLabel: String,
    buttonFocuses: List<FocusRequester>,
    onRowClick: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onShowChapters: () -> Unit,
    onExit: () -> Unit,
    onCycleQuality: () -> Unit,
    onCycleSpeed: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))
            )
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Fortschrittsbalken mit Kapitel-Markierungen
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().height(6.dp)) {
            val trackWidth = maxWidth
            val fraction =
                if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.25f), RoundedCornerShape(3.dp))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .background(GronkhGreen, RoundedCornerShape(3.dp))
            )
            chapters.forEach { chapter ->
                val chapterFraction = if (durationMs > 0)
                    (chapter.startOffset * 1000f / durationMs).coerceIn(0f, 1f) else 0f
                Box(
                    modifier = Modifier
                        .padding(start = trackWidth * chapterFraction)
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(Color.White.copy(alpha = 0.8f))
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatDuration(positionMs / 1000),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
            )
            OutlinedButton(
                onClick = { onRowClick(0); onSeek(-SEEK_STEP_MS) },
                modifier = Modifier.focusRequester(buttonFocuses[0]),
            ) { Text("−10s") }
            Button(
                onClick = onTogglePlay,
                modifier = Modifier.focusRequester(buttonFocuses[1]),
            ) { Text(if (playing) "❚❚ Pause" else "▶ Play") }
            OutlinedButton(
                onClick = { onRowClick(2); onSeek(SEEK_STEP_MS) },
                modifier = Modifier.focusRequester(buttonFocuses[2]),
            ) { Text("+10s") }
            OutlinedButton(
                onClick = { onRowClick(3); onShowChapters() },
                modifier = Modifier.focusRequester(buttonFocuses[3]),
            ) { Text("Kapitel (${chapters.size})") }
            OutlinedButton(
                onClick = { onRowClick(4); onCycleQuality() },
                modifier = Modifier.focusRequester(buttonFocuses[4]),
            ) { Text(qualityLabel) }
            OutlinedButton(
                onClick = { onRowClick(5); onCycleSpeed() },
                modifier = Modifier.focusRequester(buttonFocuses[5]),
            ) { Text(speedLabel) }
            Text(
                text = "−${formatDuration((durationMs - positionMs).coerceAtLeast(0) / 1000)}",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.7f),
            )
            OutlinedButton(
                onClick = onExit,
                modifier = Modifier.focusRequester(buttonFocuses[6]),
            ) { Text("Beenden") }
        }
    }
}

@Composable
private fun ChapterOverlay(
    chapters: List<Chapter>,
    positionMs: Long,
    modifier: Modifier = Modifier,
    onJump: (Chapter) -> Unit,
    onClose: () -> Unit,
) {
    val firstChapterFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50)
        firstChapterFocus.requestFocus()
    }
    val currentIndex = chapters.indexOfLast { it.startOffset * 1000 <= positionMs }
    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(420.dp)
            .background(Color.Black.copy(alpha = 0.92f), RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Kapitel",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                )
                OutlinedButton(onClick = onClose) { Text("Schließen") }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(
                    chapters,
                    key = { it.id.ifEmpty { "${it.startOffset}" } },
                ) { chapter ->
                    val index = chapters.indexOf(chapter)
                    Button(
                        onClick = { onJump(chapter) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (index == currentIndex) Modifier.focusRequester(firstChapterFocus)
                                else Modifier
                            ),
                    ) {
                        Text(
                            text = "${formatDuration(chapter.startOffset)}  ·  " +
                                (chapter.title ?: chapter.category?.title ?: "Kapitel") +
                                if (index == currentIndex) "  (aktiv)" else "",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (index == currentIndex) GronkhGreen else Color.White,
                        )
                    }
                }
            }
        }
    }
}

private data class QualityOption(val label: String, val w: Int, val h: Int, val fps: Int) {
    val isAuto get() = w <= 0
}

// fps entspricht der Master-Playlist: 360p30, 720p30, 1080p60
private val ALL_QUALITY_OPTIONS = listOf(
    QualityOption("360p", 640, 360, 30),
    QualityOption("720p", 1280, 720, 30),
    QualityOption("1080p60", 1920, 1080, 60),
)

private fun buildQualityOptions(): List<QualityOption> {
    val auto = listOf(QualityOption("Auto", 0, 0, 0))
    return try {
        auto + ALL_QUALITY_OPTIONS.filter {
            var ok = false
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            for (info in list.codecInfos) {
                if (info.isEncoder) continue
                val caps = try {
                    info.getCapabilitiesForType("video/avc")
                } catch (_: IllegalArgumentException) { continue }
                val video = caps.videoCapabilities ?: continue
                if (video.areSizeAndRateSupported(it.w, it.h, it.fps.toDouble())) {
                    ok = true
                    break
                }
            }
            ok
        }
    } catch (_: Exception) {
        auto + ALL_QUALITY_OPTIONS
    }
}
