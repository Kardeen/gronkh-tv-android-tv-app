# TODO / Übergabe — Videothek

Stand: 06.12.2026 (Release-Workflow v1.0.0 verifiziert)

## Aktueller Git-Stand

- Basis: `8f0510d` (Videothek-Feature)
- `cc45e3d` — Grid: Scroll-Reset bei Filterwechsel und Fokus-Ziel
- `efb7e33` — Videothek: Filter-Layout, Zustand und Login-Hinweis fixen
- `b772f1f` — TODO/Übergabe
- `79cd00b` — TODO: Login-Tests der Geschaut-Filter abgehakt
- `219ed4c` — Videothek: Schaltflaechen im Datumseditor zentrieren
- `889ee82` — Videothek: Sortierung und Tags als Dropdown-Picker
- `24e9465` — Verlauf-Reiter: History-Screen mit Fortsetzen-Kacheln
- `1fd92db` — Player: Wiedergabegeschwindigkeit zyklisch in der Steuerleiste
- `0b70a11` — Kategorie-Badge auf VideoCards und Verlauf-Kacheln
- `23ff2e6` — Vorschaubild beim Spulen entfernt, Einstellungen zum Konto-Button vereinfacht
- `a91d24a` — Verlauf als Option im Konto-Menue: Leisten-Reiter entfernt, Abmelden ins Menue
- `c0a031d` — Konto-Overlay statt Inline-Menue: Verlauf wieder in der Leiste (nur eingeloggt)
- `6f29a60` — TODO: Konto-Overlay Endstand dokumentiert
- `ade58a7` — Konto-Overlay: Umlauf-Fokus, jeder Pfeil schaltet zwischen Abmelden und Zurueck
- `2a0f36b` — TODO: Umlauf-Fokus im Konto-Overlay
- `8946d8c` — Home: Fokus nach Rueckkehr auf den Ursprungs-Reiter statt Alle Streams
- `fd63995` — TODO: Reiter-Restauration dokumentiert
- `aee3b38` — Theme: immer dunkel - TV-Systeme melden oft hell (Light-Fallback entfernt)
- `83cd228` — TODO: Darkmode-Fix dokumentiert
- `ee0a7b7` — Kategorien: Raster erst mit fertiger Liste + Fokus auf oberste Karte
- `693b014` — Suche: System-Tastatur statt eigenem Keyboard - Feld oben, Ergebnisse unten
- `074c734` — Suche: Kategorien als scrollbares Raster neben den Video-Treffern
- `8c1aac7` — Suche: IME-Aktion schliesst Tastatur, Fokus auf erstes Video, Raster kompakter
- Fire TV Stick `192.168.178.65:5555`: APK-Update installiert (nur Update, kein Hardware-Testlauf)
- `8c7703c` — Suche/IME: Tastatur schliesst beim Verlassen des Feldes, adjustResize im Manifest
- `23e82e2` — TODO/AGENTS: IME-Suchlauf-Fix dokumentiert
- `6e064b4` — TODO: Such-IME und Rasterkorrekturen dokumentieren
- `943ef4b` — App: Fokus und Karten aufraeumen
- `40ebc90` — Videothek: Fokus auf Video wiederherstellen
- `de28ce0` — Videokacheln: Mehr Kategorien zeigen
- `940f3ca` — Bauen: rtk-Token-Sparer dokumentieren
- `3c37b20` — API: Videos ueber `order` statt `sort` sortieren (Datum + 422)
- `1b5a4d1` — Kategorien: verschachtelte API-Antwort wieder lesen
- `72c8e68` — Design: Release-Workflow fuer Tags dokumentieren
- `ff5824a` — Plan: Release-Workflow fuer Tags
- `833b2d3` — Build: Version und Release-Signing aus Properties
- `769a4e4` — CI: Release-Workflow fuer Tags `v*` (erster Run scheiterte an setup-android@v3)
- `b8c8ca9` — CI: setup-android v4, versionCode-Offset, Signing-Validierung
- Tag `v1.0.0` → GitHub-Release mit `gronkh-tv-v1.0.0.apk` (Run #2 gruen)
- Arbeitsbaum sauber; Build erfolgreich.
- **Push-Status:** alle Commits bis `b8c8ca9` sind auf `origin/main`, Tag `v1.0.0` gepusht.

## Erledigt 06.12.2026 (GitHub-Release bei Tag)

- [x] `.github/workflows/release.yml`: Push auf Tag `v*` oder manueller Start baut
      `:app:assembleRelease` und legt ein GitHub-Release mit APK-Asset an.
- [x] `versionName` aus Tag (`v1.0.0` → `1.0.0`), `versionCode` = Run-Nummer + 100
      (monoton, sicher ueber der lokal installierten 1).
- [x] Signing mit dem lokalen `debug.keystore` aus Secret `ANDROID_KEYSTORE_BASE64`
      (gleiche Signatur wie Fire-TV-Installation, SHA-256 `2df8d8c9…`).
- [x] Lokale Builds unveraendert: ohne Properties `1.0.0`/`1` und unsigniertes Release.
- [x] Fehlerquelle Run #1: `android-actions/setup-android@v3` verlangt das entfernte
      SDK-Paket `tools` → auf `v4` + `packages: 'platform-tools'` umgestellt.
- [x] Release `v1.0.0` verifiziert: Asset `gronkh-tv-v1.0.0.apk`, `apksigner`
      bestaetigt `CN=Android Debug`, `versionCode=102`, `versionName=1.0.0`.

## Erledigt 06.12.2026 (API-Sortierung, AVD geprueft)

- [x] „Alle Streams“ sortiert wieder nach Datum: `order=uploaded` statt `sort=date`
      (Server ignoriert `sort`; API-Probe: 03.12.2026 → 27.11.2026 → …).
- [x] „Aelteste zuerst“ stimmt ebenfalls (10.12.2014 → 26.12.2014 → …).
- [x] Videothek laedt ohne 422: Default-Order `created_at` → `uploaded`,
      `meta_length` → `duration`, `season` → `episode` (Server lehnt alte Werte ab).
- [x] Suche mit „mine“ liefert live 6 Videos, kein 422.
- [x] Kategorien-Seite wieder gefuellt (`/categories/search`: slug/Zaehler unter
      `meta`, Cover aus `urls.cover`/`game.cover.url` statt `urls.boxarts`).
- [x] Such-Split: mit Kategorie-Treffern links Kategorien (2 Spalten) und rechts
      Videos (3 Spalten); DOWN aus dem Feld → erste Kategorie, RIGHT → Video,
      UP zurueck ins Feld. Ohne Kategorie-Treffer volle Breite (2 Spalten).

## Erledigt (ohne Login getestet)

- [x] Filterleiste kompakt: Tags werden bei 960×540 nicht mehr vertikal abgeschnitten.
- [x] Zeitraum-Reset inline im Kopf; Tag-Chips kompakter.
- [x] Datumseditor: `Uebernehmen` / `Abbrechen` / `Leeren` passen in eine Zeile.
- [x] `Uebernehmen` nur bei vollständigem, gültigem Datum aktiv; deaktivierte Buttons werden vom D-Pad übersprungen.
- [x] Scroll-Reset im Video-Raster bei Sortier-/Filterwechsel und beim Wiedereintritt.
- [x] Videothek-Filter/Sortierung bleiben beim Öffnen eines Videos und Zurück erhalten (`SaveableStateHolder`).
- [x] Ungültiger Zeitraum (`Von > Bis`) wird clientseitig abgefangen; kein HTTP 422 mehr.
- [x] Geschaut-Filter ohne Login ausgegraut, nicht fokussierbar, mit Hinweis „Nur mit Anmeldung wirksam.“
- [x] D-Pad-Fokus: rechts aus den Filtern ins Raster, links zurück; auch nach Scrollen.
- [x] Verifiziert: 782 Videos; Tag `Special Events` = 88; Sortierung `Titel`; Detail öffnen/zurück; Datumseditor; ungültiger Zeitraum; Tag-Auswahl.
- [x] Keine App-Crashes im Logcat während der Tests.

## Erledigt (mit Login auf dem AVD `GTV` getestet)

Die App lief dort mit bestehender Session (Chip „Kardeen"), weshalb der Anmelde-Schritt entfiel.

- [x] Geschaut-Filter sind nach Login fokussierbar/aktiv.
- [x] `Teilweise` → API-Flag `exclude_partially_watched`: 782 → **678 Videos**.
- [x] `Komplett` → API-Flag `exclude_fully_watched`: 782 → **765 Videos**.
- [x] Filter + Sortierung bleiben beim Wechsel Videothek → Detail → Zurück erhalten (765 Videos, „● Komplett", Gepostet absteigend).
- [x] Fokus-Bridge: RIGHT aus der Filterleiste landet auf der ersten Raster-Karte.
- [x] BACK aus der Videothek poppt sauber zum Home.
- [x] Sortierung als Dropdown-Picker (12 Kombinationen aus Spalte + Richtung); Tags als Dropdown mit Mehrfachauswahl — Toggling bleibt offen, `Fertig`/BACK schließt.
- [x] BACK aus den Dropdowns schließt den Picker statt die Videothek zu verlassen; Fokus kehrt auf den Auslöser zurück.
  - Grundursache war, dass `orderBtnReq`/`tagsBtnReq` deklariert und angefragt, aber nie per `focusRequester(...)` an die Buttons angehängt waren; `requestFocus()` ging still ins Leere und der Rescue-Fokus landete zufällig (Raster-Karte bzw. `Von …`).
- [x] Verlauf-Reiter: `GET /v3/watched/history` (nur mit Session), Dedupe pro Video-ID (neueste Session gewinnt), Kacheln im Stil der Fortsetzen-Zeile (Fortschrittsbalken, `Weiter bei …`, `Zuletzt am …`), CENTER startet den Player direkt bei `offset_end`.
- [x] Verlauf live verifiziert: Play-Test bei 5:40:31 → nach Rückkehr „9 Videos", Karte vorn mit `Weiter bei 5:41:03` und heutigem Datum (Player meldet Fortschritt an den Server, Screen lädt beim Wiedereintritt neu).
- [x] Thumbnail-Fallback im Verlauf: `_720`-Variante ist nicht für jedes Video vorhanden (neuere Videos 404); Error-Fallback auf das Original-Thumbnail wie in `VideoCard`.
- [x] Wiedergabegeschwindigkeit im Player: zyklischer Button `Geschwindigkeit: 1x/1.25x/1.5x/2x` in der Steuerleiste (Index 5, `Beenden` rückt auf Index 6), gilt für die laufende Wiedergabe; in `applyQuality` wird die Geschwindigkeit nach der Re-Preparation erneut gesetzt.
- [x] Geschwindigkeit verifiziert: Tempo ~1,5× am Zeit-Label gemessen (25 s Videoposition in ~16 s real); nach Qualitätswechsel 360p→720p blieb `Geschwindigkeit: 1.5x` aktiv und die Position lief weiter.
- [x] Kategorie-Badge auf VideoCards und Verlauf-Kacheln (Pill oben links im Thumbnail, `chapters[0].category.title`; Listen-Endpunkte discovery/search/categoryVideos/watchedHistory liefern chapters inkl. category — Live-Check bestätigt).
- [x] Sprite-Vorschau beim Spulen komplett entfernt: `SettingsStore` gelöscht, `fetchText`/VTT-Laden/Sprite-Zellen raus (`ScrubPreview.kt` → `ScrubOverlay.kt`, nur noch Zielzeit + Kapitel + Balken). Spul-Overlay live am AVD verifiziert (Halten via `input keyevent --duration 2500 21`: Overlay mit `◀/5:57:41` + `Kapitel: …`, keine Bildzelle).
- [x] Reiter `Einstellungen` entfernt; der Konto-Button in der Leiste („Anmelden"/Username) öffnet nun die umgetaufte Konto-Seite (`SettingsRoute`/`SettingsScreen` unbenannt aus Nav-Kompatibilität mit bereits geretteten App-Zuständen; SerialName bleibt `settings`).
- [x] Username im Leisten-Button und auf der Konto-Seite mit `shortName()` nach 10 Zeichen abgeschnitten (`...`); `maxLines=1` + Ellipsis als Fallback gegen UI-Umbruch.
- [x] Verlauf als Option im Konto-Bereich (Endstand nach Design-Iteration): Der Leisten-Reiter `Verlauf` ist wieder in der Reihe, erscheint aber nur angemeldet; der Username-Button oeffnet ein kleines Overlay (Scrim + Panel mit Titel `Konto`, Username, Buttons `Abmelden`/`Zurueck`). Fokus oeffnet auf `Zurueck` (sichere Aktion, versehentliches OK meldet nicht ab), Pfeile bleiben im Panel abgefangen (`onPreviewKeyEvent`), BACK schliesst das Overlay nicht die App. Logout wie zuvor (`GronkhApi.logout()` + `authStore.clearAuth()`), bei Fehler bleibt das Overlay offen mit Hinweis.
  - Live am AVD verifiziert: Leiste mit Verlauf-Reiter, Verlauf-Eintrag wiederholt `10 Videos`; Overlay Oeffnen, Fokuswechsel umlaufend (jeder Pfeil — auch links/rechts und gegen die visuelle Richtung — schaltet zwischen Abmelden und Zurueck), `Zurueck`/BACK schliessen mit Fokus auf Username.
  - Fruehere Iteration (Inline-Menue) war `a91d24a`; ersetzt durch `c0a031d`.
  - `SettingsRoute` (SerialName `settings`) bleibt als tote Route registriert: breits gerettete App-Zustaende aelterer Versionen serialisieren sie noch; beim Restaurieren wird sofort wieder `pop()` ausgefuehrt (`AppRoot`).

- [x] Reiter-Restauration auf Home (23.10.2026, Funktionstest-Befund): `NavState` merkt die beim `pop()` entfernte Route (`lastPopped`), `AppRoot` mappt sie auf `HomeFocusTab` und `HomeScreen` legt nach BACK den Fokus auf den Ursprungs-Reiter (BACK aus Videothek => Videothek-Pill usw.; aus Suche => Suche-Pill, aus dem Verlauf => Verlauf-Pill, aus der Anmeldung => Username-Pill). Rueckkehr aus Detail/Player bzw. App-Start belaesst es beim Standard-Fokus erster Button. Live am AVD verifiziert: BACK aus Videothek/Kategorien/Verlauf landet jeweils auf der richtigen Pill; Nebenbonus: der Fokus sitzt schon, waehrend der Home-Inhalt noch laedt, frueher gingen RIGHT-Tasten im "Lade"-Zustand verloren.

- [x] Darkmode hart verankert (23.10.2026, Nutzer-Meldung "einige Seiten hell auf dem TV"): `GronkhTheme` schaltete per `isSystemInDarkTheme()` auf `lightColorScheme` um - TV-Systeme, die "hell" melden, liessen damit fast alle Screens hell zeichnen (nur Player/Overlays blieben dunkel, daher der partielle Eindruck). Jetzt wird das Dark-Schema immer gesetzt. Verifiziert am AVD mit `adb shell cmd uimode night no` (System hell): Home, Videothek (Filter + geladenes Raster), Suche-Keyboard, Kategorien, Detail/Player bleiben dunkel. Die `Color.White`-Stellen in Player/ScrubOverlay/VideoCard/History sind bewusste Text-/Balken-Farben auf dunklem Grund.

- [x] Kategorien-Raster beim Kaltaufruf stabil (23.10.2026, Nutzer-Meldung "oeffnet mitten in der Liste"): Waehrend des Sammelns griff der Auto-Fokus auf die erste Karte der Teilliste; weil die Liste pro Chunk neu sortiert wird (`sortedByDescending videoCount`), wanderte die fokussierte Karte mit und das LazyGrid scrollte hinterher - am Ende stand das Raster mitten in der Liste. Jetzt komponiert das Raster erst mit der fertigen Liste (`categories` wird erst bei Prozent 100 gesetzt), der Aggregator meldet die Teilliste nach Fehlern ebenfalls als 100 (final, wird nicht weiter gesammelt) und ein `FocusRequester` auf der obersten Karte legt den Fokus gezielt (das spaete Aufbauen des Rasters triggert den Auto-Fokus nicht mehr). Live am AVD verifiziert: Kaltaufruf nach `install -r` zeigt das fertige Raster oben mit Fokus auf "Just Chatting"; Warm-Re-Entry (BACK => Kategorien-Pill, OK) oeffnet sofort mit Fokus oben.

- [x] Suche: abgeschnittene Karten/Titel unter dem offenen TV-Keyboard behoben (23.10.2026, Nutzer-Meldung "Videos zum Teil abgeschnitten, beim Runterscrollen Titel nicht lesbar"): Beim IME-basierten Suchen blieb die Tastatur offen, sobald der Fokus mit DOWN ins Ergebnis-Raster wanderte — das Fire TV-Keyboard deckt die untere Bildhaelfte ab, Titel dort unlesbar. Zwei Fixes: (1) das Manifest setzt `adjustResize` (deterministisches Fenster-Resize statt System-Drift), (2) DOWN aus dem Suchfeld schliesst das IME (`hideIme`), bevor der Fokus auf Kategorie-Kachel/erste Karte springt; UP zurueck ins Feld oeffnet die Tastatur wieder (showIme bei Fokus-Gewinn, unverandert). Am AVD verifiziert: Tippen => Live-Ergebnisse mit Kategorien-Trefferzeile, BACK schliesst nur das IME, DOWN-Kette Feld -> Kachel -> Karten mit sichtbarem Fokus, UP-Kette zurueck (Feld + IME erneut), Titel der unteren Reihen voll lesbar, BACK-B2B -> Home mit Suche-Pill. Beachte: das AVD-Gboard schluckt DOWN bei offenem IME (navigiert im Keyboard); das Fire TV-Keyboard laesst ihn durch — genau dort greift der Fix. Das IME (Gboard TV/Fire TV-Keyboard) oeffnet sich bei Fokus bzw. CENTER, BACK schliesst es, Live-Suche pro Zeichen laeuft ueber den bestehenden Debounce im `PaginatedVideoGrid`. Layout: Suchfeld oben in voller Breite, Kategorien-Treffer + Video-Raster darunter - ein zweispaltiges Layout brach die geometrische Fokus-Suche (Karten stehen neben dem Feld, gelten nicht als "unterhalb"; UP/DOWN wurde teils vom Feld geschluckt). DOWN aus dem Feld zielt via `FocusRequester` auf die erste Kategorie-Kachel (wenn Treffer) bzw. die erste sichtbare Karte, UP zurueck funktioniert natuerlich. Live am AVD verifiziert: Tippen ("gronkh" => 304 Videos; "mine" => Kategorien-Treffer + 6 Videos), BACK schliesst nur das IME, DOWN/UP pendeln Feld <-> Treffer, BACK aus der Suche landet auf der Suche-Pill. Beachte: der Suchbegriff bleibt beim erneuten Oeffnen erhalten (rememberSaveable, wie zuvor).
- [x] Suche: `Weiter`/`OK` auf dem System-Keyboard schliesst die Eingabe und fokussiert bei Videos das erste Video. Such-Videoraster im geteilten Layout von zwei auf drei Spalten verkleinert; AVD mit "mine" (6 Videos, 2 Kategorien) verifiziert, erster Video-Fokus sichtbar und Kacheln passen kompakter in den Bildschirm. Der IME-Callback bleibt fuer andere Systemfelder optional.

## Offen

- [ ] **Logout-Verhalten** (nur nach erneuter Anmeldung testbar, da der Test die Session zerstört):
  - [ ] Geschaute-Auswahl fällt beim Logout auf `Nein` zurück.
  - [ ] Die Buttons sind nach dem Logout wieder gesperrt.
  - [ ] Der Verlauf ist nach dem Logout über das Konto-Menue nicht mehr erreichbar (Button oeffnet direkt die Anmeldung).
- [ ] Fokus-Restauration nach Rückkehr aus dem Player: im Verlauf landet der Fokus auf der ersten Karte statt auf der geöffneten (Videothek gleiches Verhalten prüfen — evtl. generell lösen).
- [ ] Optional: Wiedergabegeschwindigkeit als App-Einstellung persistieren (aktuell pro Player-Start zurück auf 1x; DataStore-Anschluss dafür wieder nötig, seit `SettingsStore` gelöscht ist).
- [ ] Optional: Verhalten auf echter TV-Hardware / zweitem Emulator gegenprüfen.

## Nächster Schritt auf dem anderen Rechner

Voraussetzung: Auf diesem Rechner wurden die Commits gepusht:

```bash
git push origin main
```

Dann auf dem anderen Rechner:

```bash
git pull origin main
```

Build (macOS, JDK 25):

```bash
JAVA_HOME=/usr/local/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home \
  ./gradlew :app:assembleDebug --console=plain --no-daemon
```

Windows: siehe `AGENTS.md` (JDK 17/25, `gradlew.bat`, kein `2>&1`).

Installieren/starten:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am force-stop dev.hans.gronkhtv
adb shell am start -n dev.hans.gronkhtv/.MainActivity
```

Emulator `GTV` (falls nicht gestartet):

```bash
"$LOCALAPPDATA/Android/Sdk/emulator/emulator.exe" -avd GTV
```

Auf macOS liegt das SDK typischerweise unter `~/Library/Android/sdk`.

## Testpfad nach dem Login

1. Home → **Anmelden**; mit dem Gronkh.tv-Account einloggen.
2. Home → **Videothek**.
3. Unter „Geschaute ausschliessen“ `Teilweise` bzw. `Komplett` wählen.
4. Zähler und erste Karten mit der API/Web-App vergleichen.
5. Video öffnen → zurück: Filter, Sortierung und Rasterverhalten prüfen.
6. Logout testen: Filter muss auf `Nein` zurückfallen und die Buttons müssen wieder gesperrt sein.

## Relevante Dateien

- `app/src/main/java/dev/hans/gronkhtv/ui/videothek/VideothekScreen.kt`
  - Filterleiste, Datumseditor, Validierung, Login-Hinweis, Fokus-Bridge, Dropdown-Picker.
- `app/src/main/java/dev/hans/gronkhtv/ui/history/HistoryScreen.kt`
  - Verlauf-Reiter: `watchedHistory`-Pagination mit Dedupe, Fortsetzen-Kacheln, Anmelde-Hinweis.
- `app/src/main/java/dev/hans/gronkhtv/ui/components/PaginatedVideoGrid.kt`
  - Scroll-Reset, Fokus-Ziel für die Filterleiste.
- `app/src/main/java/dev/hans/gronkhtv/AppRoot.kt`
  - `SaveableStateHolder` für den Videothek-Zustand; `loggedIn` an die Screens; Remote-Verlauf → `ProgressStore`-Sync.
- `app/src/main/java/dev/hans/gronkhtv/data/AuthStore.kt`
  - Session/Cookies; Grundlage für die Geschaut-Filter und den Verlauf.
- `app/src/main/java/dev/hans/gronkhtv/data/api/GronkhApi.kt`
  - `videothekSearch(...)`, `tags()`, `watchedHistory(...)`, `sendWatched(...)`.

## Bekannte Randbedingungen

- Emulator `GTV`: 1920×1080 @ 320 dpi ⇒ 960×540 dp. UI-Tests immer in diesem Kontext.
- AVD mit Software-GPU starten, falls der Host-GPU-Modus abstürzt:
  `-gpu swiftshader_indirect -memory 4096`.
- Ohne Login liefert die API trotz gesetzter Watch-Flags weiterhin 782 Videos; das ist erwartet.
- Einseitige Zeiträume sind nicht wirksam; beide Grenzen (`Von` und `Bis`) müssen gesetzt sein.
- `Von > Bis` wird lokal abgefangen und nicht an den Server geschickt.
