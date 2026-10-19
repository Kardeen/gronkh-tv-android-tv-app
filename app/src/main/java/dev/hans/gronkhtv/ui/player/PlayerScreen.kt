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
// Frist fuer pendierte Loslass-Ausloesungen: UP-DOWN-Nachhall von Fernbe-
// dienungen (Bluetooth-Bouncen) kommende Downs innerhalb dieser Zeit sol-
// len die Geste fortsetzen, nicht neu starten (neue Starts dunkelten das
// Overlay staendig ab -> Flackern beim Halten). Menschen tippen deutlich
// langsamer, echte Doppel-Taps flushen nach diesem Fristablauf normal.
private const val SCRUB_RELEASE_GRACE_MS = 90L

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
    // spult sofort +/-10 s. Es gibt nur EINE Spul-Anzeige (das Overlay) - ein
    // zusaetzlicher Chip flackerte bei mehrfachem Tippen (UP setzte ihn,
    // der naechste DOWN riss ihn wieder weg). Kapitel steuert man
    // ausschliesslich ueber den "Kapitel (N)"-Button.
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

    val player = remember { ExoPlayer.Builder(context).build() }
    val rootFocus = remember { FocusRequester() }
    // Eigener Fokus-Anker je Button (0=−10s,1=Play,2=+10s,3=Kapitel,4=Qualität,5=Beenden),
    // damit nach Re-Preparation der aktive Button wieder angewählt wird.
    val buttonFocuses = remember { List(6) { FocusRequester() } }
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

    // Pendente Loslass-Ausloesung abbrechen (Nachhall/Bounce im Halten).
    fun discardPendingRelease() {
        pendingReleaseJob?.cancel()
        pendingReleaseJob = null
        pendingReleaseDir = 0
        pendingReleaseIsTap = false
        pendingReleaseTargetMs = 0L
        pendingReleaseAt = 0L
    }

    // Pendierte Loslass-Ausloesung ausfuehren: Tap = +/-10 s, Haltsprung =
    // zur zuletzt gezeigten Zielposition. Danach ist das Overlay zu.
    fun executePendingRelease() {
        val relDir = pendingReleaseDir
        val isTap = pendingReleaseIsTap
        val target = pendingReleaseTargetMs
        discardPendingRelease()
        if (relDir == 0) return
        if (isTap) {
            seekBy(relDir * SEEK_STEP_MS)
        } else {
            val t = target.coerceIn(0L, currentDurationMs().coerceAtLeast(0L))
            if (t != player.currentPosition) {
                player.seekTo(t)
                positionMs = t
            }
        }
        scrubOverlayLive = false
    }

    // Loslassen INS Frist-Fenster melden; erst ohne Nachhall loest es aus.
    fun schedulePendingRelease(dir: Int, isTap: Boolean, targetMs: Long) {
        pendingReleaseDir = dir
        pendingReleaseIsTap = isTap
        pendingReleaseTargetMs = targetMs
        pendingReleaseAt = SystemClock.elapsedRealtime()
        pendingReleaseJob?.cancel()
        pendingReleaseJob = scope.launch {
            delay(SCRUB_RELEASE_GRACE_MS)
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
                } else if (event.nativeKeyEvent.repeatCount > 0 &&
                    now - scrubStartAt < 2000L
                ) {
                    // Phantom-UP mit spaeter weiterlaufender Taste (> 90 ms):
                    // Geste ohne Overlay-Reset fortsetzen (Repeat gibts nur
                    // bei noch unten gehaltener Taste - kein neuer Druck).
                    // Siehe auch Fix aus 3144c22.
                    discardPendingRelease()
                    if (scrubDir != dir) {
                        scrubDir = dir
                        if (now - scrubStartAt >= 400L) scrubOverlayLive = true
                    }
                } else {
                    // Echter erster Druck: angehaengte Ausloesung flushen und
                    // Spuelmodus neu starten (Key-Repeats ignorieren). Das
                    // Overlay nur beim ECHTEN Start auf falsch setzen - Repeats
                    // beruehren es nie, sonst blinkt es.
                    executePendingRelease()
                    val anchor = player.currentPosition
                    scrubOverlayLive = false
                    scrubDir = dir
                    scrubStartAt = now
                    scrubAnchorMs = anchor
                    scrubTargetMs = anchor
                }
            }
            // Loslassen: die Ausloesung pendiert 90 ms; kommt innerhalb der
            // Frist ein DOWN derselben Richtung zurueck (Bounce), gilt der
            // UP als Phantom und die Geste laeuft weiter. Sonst loest die
            // Frist aus: +10 s (Kurztap) bzw. Zielposition des Haltsprungs.
            KeyEvent.ACTION_UP -> {
                // Streupende UPs ohne laufende Geste ignorieren (sonst
                // veraltete scrubTargetMs angewandt).
                if (scrubDir == 0) return
                val heldMs = SystemClock.elapsedRealtime() - scrubStartAt
                val targetViable = heldMs >= 400
                scrubDir = 0
                if (targetViable) {
                    // Halten: Overlay bleibt durch das kurze Fristfenster an
                    // (sonst dunkelte es bei Phantom-UPs kurz ab); nach der
                    // Frist liegt der Zielsprung an und es blendet zu.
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
        if (action == KeyEvent.ACTION_DOWN && event.nativeKeyEvent.repeatCount > 0) {
            val inGrace = pendingReleaseDir == dir &&
                (now - pendingReleaseAt) <= SCRUB_RELEASE_GRACE_MS
            if (pendingDownAt > 0L && now - pendingDownAt < 3000L) {
                // Wird gehalten: Spuelmodus ab Original-Druckzeit starten.
                // Nur frische Downs gelten hier (pendingDownAt ist nach
                // einem Phantom-UP bereits 0 und faellt in die unten
                // stehenden Fortsetzungs-Zweige). Ein noch pendedes Los-
                // lassen vom ersten Druck wird vorab ausgeloest.
                executePendingRelease()
                val anchor = player.currentPosition
                scrubOverlayLive = false
                scrubDir = dir
                scrubStartAt = pendingDownAt
                scrubAnchorMs = anchor
                scrubTargetMs = anchor
            } else if (inGrace) {
                // UP-DOWN-Nachhall / Phantom-UP: pendierte Ausloesung
                // verwerfen und Geste unaufgeloest fortfuehren.
                discardPendingRelease()
                if (scrubDir != dir) {
                    scrubDir = dir
                    if (now - scrubStartAt >= 400L) scrubOverlayLive = true
                }
            } else if (now - scrubStartAt < 2000L) {
                // Phantom-UP mit weiterlaufender Taste (> 90 ms): ohne
                // Overlay-Reset fortsetzen (kein Flackern).
                discardPendingRelease()
                if (scrubDir != dir) {
                    scrubDir = dir
                    if (now - scrubStartAt >= 400L) scrubOverlayLive = true
                }
            } else {
                // Veralteter Zustand ohne frischen Druck: trotzdem
                // starten, sonst entstaende eine riesen lange Haltezeit
                // aus der Boot-Uptime.
                scrubOverlayLive = false
                scrubDir = dir
                scrubStartAt = now
                scrubAnchorMs = player.currentPosition
                scrubTargetMs = player.currentPosition
            }
            return true
        }
        if (action == KeyEvent.ACTION_DOWN) {
            val inGrace = pendingReleaseDir == dir &&
                (now - pendingReleaseAt) <= SCRUB_RELEASE_GRACE_MS
            if (inGrace && pendingReleaseIsTap) {
                // Nachhall nach Kurtap: pendierte Ausloesung sofort anwenden.
                // Kein neuer Tap-Kandidat - der Bounce-UP darf nicht noch-
                // mal navigieren (sonst doppelte Fokus-Schritte pro Tap).
                executePendingRelease()
                return true
            }
            if (inGrace) {
                // Nachhall nach Halten: Geste ohne Overlay-Reset fortsetzen
                // (Anker/Haltezeit bleiben an der urspruenglichen Geste).
                discardPendingRelease()
                scrubDir = dir
                if (now - scrubStartAt >= 400L) scrubOverlayLive = true
                return true
            }
            // Tap-Kandidat: Druck konsumieren, damit der Fokus nie schon
            // beim Drucken wandert; der Schritt folgt beim Loslassen.
            pendingDownAt = now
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
    buttonFocuses: List<FocusRequester>,
    onRowClick: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onShowChapters: () -> Unit,
    onExit: () -> Unit,
    onCycleQuality: () -> Unit,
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
            Text(
                text = "−${formatDuration((durationMs - positionMs).coerceAtLeast(0) / 1000)}",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.7f),
            )
            OutlinedButton(
                onClick = onExit,
                modifier = Modifier.focusRequester(buttonFocuses[5]),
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
