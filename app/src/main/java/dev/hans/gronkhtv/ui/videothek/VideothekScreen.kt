package dev.hans.gronkhtv.ui.videothek

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.data.model.Tag
import dev.hans.gronkhtv.data.model.Video
import dev.hans.gronkhtv.ui.components.PaginatedVideoGrid
import kotlinx.coroutines.launch

/**
 * Sortierspalten wie auf den /streams der Web-App ("order"-Feld). Titel
 * der Chips kursiv wie ueberall; "views" zeigt die Web-App als "Aufrufe",
 * "meta_length" als Videodauer.
 */
private val ORDER_COLUMNS = listOf(
    "created_at" to "Gepostet",
    "title" to "Titel",
    "episode" to "Episode",
    "season" to "Staffel",
    "views" to "Aufrufe",
    "meta_length" to "Dauer",
)

/**
 * Videothek wie auf https://gronkh.tv/streams: Filter-Spalte links
 * (Zeitraum, Tags, geschaut ausschliessen, Sortierung auf-/absteigend)
 * und rechts das paginierte Video-Raster. Die Filter schicken ihre
 * Paare an grill API-Seite (siehe GronkhApi.videothekSearch).
 */
@Composable
fun VideothekScreen(loggedIn: Boolean, onOpenVideo: (Video) -> Unit) {
    var order by rememberSaveable { mutableStateOf("created_at") }
    var dir by rememberSaveable { mutableStateOf("desc") }
    // "2026-06-14"-Teilstrings; leer = kein Filter. Zeitraum wirkt nur,
    // wenn VON und BIS gesetzt sind (Server nimmt einseitige Grenzen mit
    // HTTP 422 ab).
    var after by rememberSaveable { mutableStateOf("") }
    var before by rememberSaveable { mutableStateOf("") }
    var excludeWatched by rememberSaveable { mutableStateOf(0) } // 0/1/2
    var tagIds by rememberSaveable { mutableStateOf(emptySet<Int>()) }
    // Editier-Modus fuer den Zeitraum: 0=zu, 1=VON, 2=BIS
    var dateEdit by rememberSaveable { mutableStateOf(0) }
    var dateInput by rememberSaveable { mutableStateOf("") }
    // Nach dem Schliessen des Editors wandert der Fokus zurueck auf den
    // zuletzt bearbeiteten Chip (sonst faellt er ins Video-Raster).
    var returnToChip by rememberSaveable { mutableStateOf(0) }
    val vonChipReq = remember { FocusRequester() }
    val bisChipReq = remember { FocusRequester() }
    var tags by remember { mutableStateOf<List<Tag>?>(null) }
    // RIGHT aus der Filterleiste springt in die aktuell sichtbare
    // Rasterzeile; der Requester wird vom Grid an die erste sichtbare
    // Karte gehaengt.
    val gridFocusReq = remember { FocusRequester() }
    var gridReady by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { GronkhApi.tags() }.onSuccess { tags = it }
    }

    // Die Geschaut-Filter brauchen eine Session. Nach einem Logout nicht
    // mit einem alten Filter weiterarbeiten (der Server ignoriert ihn dann
    // ohnehin).
    LaunchedEffect(loggedIn) {
        if (!loggedIn) excludeWatched = 0
    }

    LaunchedEffect(dateEdit) {
        when {
            dateEdit == 0 && returnToChip == 1 -> vonChipReq.requestFocus()
            dateEdit == 0 && returnToChip == 2 -> bisChipReq.requestFocus()
        }
    }

    // Zeitraum-Grenzen als ISO-Zeitstempel am Tag-Rand (Format wie die
    // Web-App:after am Tagesstart, before zum Tagesende, UTC).
    val afterIso = if (after.length == 10) "$after" + "T00:00:00.000Z" else ""
    val beforeIso = if (before.length == 10) "$before" + "T23:59:59.999Z" else ""

    val sortLabel = ORDER_COLUMNS.firstOrNull { it.first == order }?.second ?: order

    val rangeActive = afterIso.isNotBlank() && beforeIso.isNotBlank()
    // yyyy-mm-dd laesst sich lexikografisch vergleichen. Ein Von nach Bis
    // wuerde sonst als HTTP 422 beim Server landen.
    val rangeInvalid = rangeActive && after > before
    val rangeEffective = rangeActive && !rangeInvalid

    val loaderKey = listOf(
        order, dir,
        if (rangeEffective) afterIso else "", if (rangeEffective) beforeIso else "",
        excludeWatched.toString(), tagIds.sorted().joinToString(","),
    ).joinToString("|")

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(modifier = Modifier.fillMaxSize().padding(top = 24.dp)) {
            Box(
                modifier = Modifier
                    .width(430.dp)
                    .fillMaxHeight()
                    .padding(start = 24.dp, end = 12.dp),
            ) {
                if (dateEdit == 0) {
                    Filterslane(
                        order = order,
                        dir = dir,
                        after = after,
                        before = before,
                        rangeActive = rangeActive,
                        rangeInvalid = rangeInvalid,
                        loggedIn = loggedIn,
                        gridReady = gridReady && !rangeInvalid,
                        gridFocusReq = gridFocusReq,
                        excludeWatched = excludeWatched,
                        tagIds = tagIds,
                        tags = tags,
                        sortLabel = sortLabel,
                        vonChipReq = vonChipReq,
                        bisChipReq = bisChipReq,
                        onOrder = { order = it },
                        onDir = { dir = it },
                        onExclude = { excludeWatched = it },
                        onToggleTag = { id ->
                            tagIds = if (id in tagIds) tagIds - id else tagIds + id
                        },
                        onEditDate = { which ->
                            dateEdit = which
                            // ISO "yyyy-mm-dd" zurueck in den ddmmyyyy-
                            // Editier-Stream drehen (leer = neuer Start).
                            val stored = if (which == 1) after else before
                            dateInput = if (stored.length == 10)
                                stored.substring(8) + stored.substring(5, 7) + stored.substring(0, 4)
                            else ""
                        },
                        onClearRange = {
                            after = ""
                            before = ""
                        },
                    )
                } else {
                    DateEdit(
                        mode = dateEdit,
                        input = dateInput,
                        onInput = { dateInput = it },
                        onDone = { iso ->
                            if (iso.isNotBlank()) {
                                if (dateEdit == 1) after = iso else before = iso
                            }
                            returnToChip = dateEdit
                            dateEdit = 0
                        },
                        onCancel = {
                            returnToChip = dateEdit
                            dateEdit = 0
                        },
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (rangeInvalid) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.TopStart,
                    ) {
                        Text(
                            text = "Der Zeitraum ist ungueltig: Von muss vor Bis liegen. " +
                                "Bitte die Datumsfilter korrigieren oder zuruecksetzen.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                } else {
                    PaginatedVideoGrid(
                        loaderKey = loaderKey,
                        loader = { page ->
                            GronkhApi.videothekSearch(
                                page = page,
                                order = order,
                                dir = dir,
                                afterIso = if (rangeEffective) afterIso else null,
                                beforeIso = if (rangeEffective) beforeIso else null,
                                tagIds = tagIds.sorted(),
                                excludePartially = excludeWatched == 1,
                                excludeFully = excludeWatched == 2,
                            )
                        },
                        onVideoClick = onOpenVideo,
                        columns = 2,
                        focusRequester = gridFocusReq,
                        onReady = { gridReady = it },
                    )
                }
            }
        }
    }
}

/** Linke Filter-Spalte: Zeitraum, Sortierung, geschaut, Tags. */
@Composable
private fun Filterslane(
    order: String,
    dir: String,
    after: String,
    before: String,
    rangeActive: Boolean,
    rangeInvalid: Boolean,
    loggedIn: Boolean,
    gridReady: Boolean,
    gridFocusReq: FocusRequester,
    excludeWatched: Int,
    tagIds: Set<Int>,
    tags: List<Tag>?,
    sortLabel: String,
    vonChipReq: FocusRequester,
    bisChipReq: FocusRequester,
    onOrder: (String) -> Unit,
    onDir: (String) -> Unit,
    onExclude: (Int) -> Unit,
    onToggleTag: (Int) -> Unit,
    onEditDate: (Int) -> Unit,
    onClearRange: () -> Unit,
) {
    // Column + verticalScroll statt LazyColumn: eine LazyColumn kapselt die
    // Fokus-Suche in sich, sodass RIGHT nicht mehr ins Video-Raster fuehrt.
    // BringIntoViewOnFocus scrollt die Filter trotzdem ins Bild, wenn sie
    // per D-Pad fokussiert werden.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Videothek",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )

        BringIntoViewOnFocus {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Zeitraum",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (after.isNotBlank() || before.isNotBlank()) {
                        OutlinedButton(
                            onClick = onClearRange,
                            modifier = Modifier
                                .height(38.dp)
                                .rightToGrid(gridReady, gridFocusReq),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        ) {
                            Text("Zuruecksetzen")
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = { onEditDate(1) },
                        modifier = Modifier.focusRequester(vonChipReq),
                    ) {
                        Text(if (after.isNotBlank()) "Von: $after" else "Von …")
                    }
                    OutlinedButton(
                        onClick = { onEditDate(2) },
                        modifier = Modifier
                            .focusRequester(bisChipReq)
                            .rightToGrid(gridReady, gridFocusReq),
                    ) {
                        Text(if (before.isNotBlank()) "Bis: $before" else "Bis …")
                    }
                }
                if (after.isNotBlank() && !rangeActive) {
                    Text(
                        text = "Zeitraum erst wirksam, wenn Von und Bis gesetzt sind.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (rangeInvalid) {
                    Text(
                        text = "Von muss vor Bis liegen.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        BringIntoViewOnFocus {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Sortierung ($sortLabel)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ChipFlow(
                    pairs = ORDER_COLUMNS,
                    selected = order,
                    onSelect = onOrder,
                    rightmostModifier = Modifier.rightToGrid(gridReady, gridFocusReq),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { onDir("desc") }) {
                        Text(if (dir == "desc") "● Absteigend" else "Absteigend")
                    }
                    OutlinedButton(
                        onClick = { onDir("asc") },
                        modifier = Modifier.rightToGrid(gridReady, gridFocusReq),
                    ) {
                        Text(if (dir == "asc") "● Aufsteigend" else "Aufsteigend")
                    }
                }
            }
        }

        BringIntoViewOnFocus {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Geschaute ausschliessen",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!loggedIn) {
                    Text(
                        text = "Nur mit Anmeldung wirksam.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // enabled=false allein laesst TV-Buttons oft noch
                    // fokussierbar; ohne canFocus bleibt der Fokus nicht
                    // auf wirkungslosen, ausgegrauten Filtern haengen.
                    OutlinedButton(
                        onClick = { onExclude(0) },
                        enabled = loggedIn,
                        modifier = Modifier.focusProperties { canFocus = loggedIn },
                    ) {
                        Text(if (excludeWatched == 0) "● Nein" else "Nein")
                    }
                    OutlinedButton(
                        onClick = { onExclude(1) },
                        enabled = loggedIn,
                        modifier = Modifier.focusProperties { canFocus = loggedIn },
                    ) {
                        Text(if (excludeWatched == 1) "● Teilweise" else "Teilweise")
                    }
                    OutlinedButton(
                        onClick = { onExclude(2) },
                        enabled = loggedIn,
                        modifier = Modifier
                            .focusProperties { canFocus = loggedIn }
                            .rightToGrid(gridReady, gridFocusReq),
                    ) {
                        Text(if (excludeWatched == 2) "● Komplett" else "Komplett")
                    }
                }
            }
        }

        BringIntoViewOnFocus {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Tags",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (tags == null) {
                    Text(
                        text = "Lade Tags …",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(tags, key = { it.tagId }) { tag ->
                            val selected = tag.tagId in tagIds
                            val isLastTag = tag.tagId == tags.lastOrNull()?.tagId
                            OutlinedButton(
                                onClick = { onToggleTag(tag.tagId) },
                                modifier = if (isLastTag) {
                                    Modifier.rightToGrid(gridReady, gridFocusReq)
                                } else {
                                    Modifier
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp),
                            ) {
                                Text(if (selected) "● ${tag.title}" else tag.title)
                            }
                        }
                    }
                }
            }
        }

        Box(Modifier.height(8.dp))
    }
}

private fun Modifier.rightToGrid(enabled: Boolean, requester: FocusRequester): Modifier =
    if (enabled) {
        focusProperties { right = requester }
    } else {
        this
    }

/**
 * Scrollt den umschlossenen Filterbereich ins Bild, sobald ein Kind den
 * Fokus bekommt. Noetig, weil eine normale Column mit verticalScroll
 * fokussierte Kinder nicht automatisch sichtbar macht.
 */
@Composable
private fun BringIntoViewOnFocus(content: @Composable () -> Unit) {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    Box(
        modifier = Modifier
            .bringIntoViewRequester(requester)
            .onFocusChanged { state ->
                if (state.hasFocus) {
                    scope.launch { runCatching { requester.bringIntoView() } }
                }
            },
    ) {
        content()
    }
}

/** Sortier-Chips als Zeilenverlauf (6 Spalten, 3 pro Zeile). */
@Composable
private fun ChipFlow(
    pairs: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    rightmostModifier: Modifier = Modifier,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        pairs.chunked(3).forEach { rowPairs ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowPairs.forEachIndexed { index, (value, label) ->
                    OutlinedButton(
                        onClick = { onSelect(value) },
                        modifier = if (index == rowPairs.lastIndex) rightmostModifier else Modifier,
                    ) {
                        Text(if (selected == value) "● $label" else label)
                    }
                }
            }
        }
    }
}

/**
 * Zeitraum-Eingabe per On-Screen-Keyboard: dd.mm.yyyy als Ziffernfolge
 * (dd = Tag, mm = Monat, yyyy = Jahr), 42-dp-Raster wie die Suchtastatur.
 * Der Fokus landet auf der ersten Taste; mit der 8. gueltigen Ziffer
 * wird das Datum automatisch uebernommen (kein extra "OK"-Weg nötig).
 * onDone liefert das ISO-Datum "yyyy-mm-dd" (der Screen haengt den
 * Tag-Rand an ISO-Zeitstempel).
 */
@Composable
private fun DateEdit(
    mode: Int,
    input: String,
    onInput: (String) -> Unit,
    onDone: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val padReq = remember { FocusRequester() }
    LaunchedEffect(Unit) { padReq.requestFocus() }

    val iso = isoOf(input)
    val day = if (input.length >= 2) input.substring(0, 2) else input.take(2).padEnd(2, '_')
    val month = if (input.length > 2) input.substring(2, minOf(4, input.length)) else ""
    val year = if (input.length > 4) input.substring(4, minOf(8, input.length)) else ""
    val display = when {
        input.isEmpty() -> "dd.mm.yyyy"
        else -> buildString {
            append(day)
            if (input.length >= 2) append(".")
            if (input.length > 2) append(month)
            if (input.length >= 4) append(".")
            if (input.length > 4) append(year)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = if (mode == 1) "Zeitraum: Von" else "Zeitraum: Bis",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = display,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (iso == null && input.isNotEmpty()) {
            Text(
                text = "Datum unvollstaendig oder ungueltig",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { iso?.let(onDone) },
                enabled = iso != null,
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .focusProperties { canFocus = iso != null },
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    text = "Uebernehmen",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.weight(1f).height(42.dp),
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    text = "Abbrechen",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
            OutlinedButton(
                onClick = { onInput("") },
                enabled = input.isNotEmpty(),
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .focusProperties { canFocus = input.isNotEmpty() },
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    text = "Leeren",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
        }
        val rows = listOf(
            listOf("7", "8", "9", "⌫"),
            listOf("4", "5", "6", "✕"),
            listOf("1", "2", "3", "0"),
        )
        rows.forEach { rowKeys ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowKeys.forEach { keyChar ->
                    OutlinedButton(
                        onClick = {
                            when (keyChar) {
                                "⌫" -> if (input.isNotEmpty()) onInput(input.dropLast(1))
                                "✕" -> onInput("")
                                else -> {
                                    val next = input + keyChar
                                    if (next.length <= 8) {
                                        onInput(next)
                                        isoOf(next)?.let(onDone)
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .then(if (keyChar == "7") Modifier.focusRequester(padReq) else Modifier),
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Text(
                            text = keyChar,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        }
    }
}

/**
 * "01062026" -> "2026-06-01" oder null: Positionen fest (dd, mm, yyyy),
 * Monatslaengen entsprechen dem Kalender (Schaltjahre inklusive).
 */
private fun isoOf(input: String): String? {
    if (input.length != 8) return null
    val day = input.substring(0, 2).toIntOrNull() ?: return null
    val month = input.substring(2, 4).toIntOrNull() ?: return null
    val year = input.substring(4, 8).toIntOrNull() ?: return null
    if (year !in 2000..2099 || month !in 1..12 || day < 1) return null
    val leap = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0
    val monthDays = intArrayOf(31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
    if (day > monthDays[month - 1] + (if (month == 2 && leap) 1 else 0)) return null
    return "%04d-%02d-%02d".format(year, month, day)
}
