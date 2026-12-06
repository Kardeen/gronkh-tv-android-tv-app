# AGENTS.md — gronkh-tv-android

Anleitung für KI-Agenten (und Menschen) zu Projektstruktur, Build und lokalem Test.

## Was ist das?

Eine inoffizielle **Android-TV-App** für Gronkh.tv (VOD-Archiv). Bedienung komplett per
D-Pad-Fernbedienung (keine Touch-Features), gebaut mit **Kotlin + Jetpack Compose for TV**,
Playback mit **Media3/ExoPlayer (HLS)**.

## Projektstruktur

```
app/src/main/java/dev/hans/gronkhtv/
├── MainActivity.kt              # Einstiegspfad, setBackground in mutableStateOf (Nav-Reaktivität)
├── AppRoot.kt                   # Root-Composable, Crossfade-Übergänge zwischen Screens
├── nav/Nav.kt                   # NavState/NavScreen: Enum-basierte Navigation ohne Nav-Host
├── data/
│   ├── api/GronkhApi.kt         # Alle HTTP-Calls zur gronkh.tv-v3-API (OkHttp + kotlinx.serialization)
│   ├── model/Models.kt          # @Serializable Datenklassen (Video, Category, PagedVideos, …)
│   ├── ProgressStore.kt         # Wiedergabepositionen (DataStore Preferences) für "Fortsetzen"
│   └── SettingsStore.kt         # App-Einstellungen (DataStore Preferences), z. B. Spul-Vorschau an/aus
├── util/Format.kt               # Formatierungs-Helfer (Zeiten, Zahlen)
└── ui/
    ├── home/HomeScreen.kt       # Fortsetzen-Zeile + Neueste Videos
    ├── browse/BrowseScreen.kt   # Sortier-Chips + paginierte Videoliste
    ├── search/SearchScreen.kt   # Systemtastatur-Feld (IME) + Live-Ergebnisse
    ├── categories/              # Kategorienliste + Videos einer Kategorie
    ├── detail/DetailScreen.kt   # Detailseite eines Videos
    ├── player/PlayerScreen.kt   # ExoPlayer-Player, Qualitätswahl, Chapters, Controls
    └── components/              # VideoCard, PaginatedVideoGrid, gemeinsame Widgets
```

## Genaue Regeln / Besonderheiten

- **Sprache:** UI-Texte und Kommentare sind konsequent **Deutsch**, ohne Umlaute in Code (ä→ae) wo nötig.
- **Kommentare nicht neu erfinden**: Stil der vorhandenen Kommentare beibehalten (Doku-Kommentare mit Erklärungen zu API-Quirks).
- **API-Quirks nicht entfernen** — sie sind getestete Workarounds:
  - `POST`-Requests mit `Referer` werden vom Backend mit **HTTP 419** blockiert → nie Referer senden.
  - `/videos/search`: leeres `query` (auch null/„") ⇒ HTTP 422 → Feld komplett weglassen, wenn leer; mehr als 100 Zeichen ebenfalls 422.
  - `/videos/search` sortiert über `order` + `dir`, nicht über `sort` (wird ignoriert). Gültige `order`-Werte: `relevancy`, `title`, `episode`, `views`, `duration`, `uploaded` (= Datum); alles andere ⇒ HTTP 422 „The selected order is invalid.".
  - `/categories/search`: `slug`, `videos_count`, `chapters_count` stecken unter `meta` (nicht mehr top-level), Cover unter `urls.cover` bzw. `game.cover.url`; `urls.boxarts` gibt es nicht mehr. `categorySearch()` bildet das auf das flache `Category`-Modell ab.
  - Antworten sind gelegentlich HTML-Fehlerseiten statt JSON ⇒ `httpCall()` macht 3 Retry-Versuche. Retry-Logik beibehalten.
  - **Playback-URLs:** `urls.playlist` ist direkt die master-M3U8 (keine Manifest-Kette).
- **Player:** `MimeTypes.APPLICATION_M3U8` explizit setzen (media3 1.11.1: `"application/x-mpegURL"`).
- **Fokus-Management (D-Pad)**: Screens müssen immer ein fokussierbares Element haben;
  im Player ist der Root nur `focusable()` wenn Controls/Chapter-Overlay sichtbar sind
  (sonst springt Fokus „ins Leere" und CENTER kann versehentlich „Beenden" klicken).
- **Qualitätswechsel im Player** über komplette Re-Preparation (`setMediaItem → seekTo → prepare`),
  NICHT im laufenden Stream wechseln (Mid-Stream-Wechsel kann Decoder/Surface einfrieren,
  Frame wird dann gezoomt/gequetscht gerendert).
- **Texteingabe über die System-Tastatur (IME):** Fernbedienungen haben keine Buchstaben →
  die Felder (Suche, Anmelden) nutzen das TV-IME (Gboard TV bzw. Fire TV-Keyboard) über das
  geteilte `SystemField` (`ui/components/SystemField.kt`); es öffnet sich bei Fokus/CENTER,
  BACK schließt es. Das 42-dp-On-Screen-Keyboard bleibt nur als Login-Fallback (Schalter).
  UP/DOWN darf vom Feld nicht geschluckt werden (sonst kein Weg in die Ergebnisse) —
  das Suchlayout hält Feld oben und Ergebnisse unterhalb, damit die Fokus-Suche pendelt.
  DOWN aus dem Feld schließt das IME (sonst bleibt die Tastatur offen und überdeckt die
  Ergebnisse — Fire TV: Titel unten unlesbar); das Fenster nutzt `adjustResize`.

## Bauen

Java 17 wird vorausgesetzt (JDK 25 auch OK — `%JAVA_HOME%` hier ist Temurin 25; Gradle läuft mit
Toolchain über `JAVA_HOME`):

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-25.0.4.101-hotspot"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
.\gradlew.bat :app:assembleDebug --console=plain --no-daemon
```

APK liegt danach in `app\build\outputs\apk\debug\app-debug.apk`.

### rtk (Token-Sparer, optional)

`rtk` ist via winget installiert (`rtk 1.1.0`, `<10 ms` Overhead) und per OpenCode-Plugin
(`~\.config\opencode\plugins\rtk.ts`) aktiv: Shell-Kommandos werden im Hook zu `rtk <cmd>`
umgeschrieben, die Ausgabe kommt kompakt in den Kontext. `git status`, `git diff`, `rg`, `ls`,
`curl`, `gradlew.bat …` greifen automatisch.

- `.\gradlew.bat …` (Punkt-Prefix) wird **nicht** umgeschrieben — für den kompakten Build-Table
  explizit `rtk gradlew :app:assembleDebug --console=plain --no-daemon` aufrufen (gleiches
  Ergebnis-APK, weiterhin ohne `2>&1`).
- Filter verdächtig? `rtk bypass <cmd>` zeigt die Rohausgabe (derselbe Befehl, weiter getrackt).
- `rtk gain --history` = gesparte Tokens; nativ genutzte Tools (`read`/`grep`/`glob`) laufen
  nicht durch rtk.

> **Wichtig (Windows/Tooling):** Kein `2>&1` beim Gradle-Aufruf über die Shellpipeline — killt
> in der verwendeten Ausführungsumgebung das Tool. Auffallende Build-Warnungen
> (`android.builtInKotlin=false … deprecated`) sind harmloses Rauschen.

## Emulator-Test (Android TV AVD)

Installiert ist ein AVD mit Namen **`GTV`** (Google TV Systemimage, läuft als `emulator-5554`).
Start, wenn er noch nicht läuft:

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -avd GTV
```

Emulator-Display: 1920×1080 @ 320 dpi ⇒ 960×540 dp exakt 16:9 — Screens daher bei 960×540 prüfen.

### Installieren & Starten

```powershell
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb install -r app\build\outputs\apk\debug\app-debug.apk
& $adb shell am force-stop dev.hans.gronkhtv      # kalter Neustart der App
& $adb shell am start -n dev.hans.gronkhtv/.MainActivity
```

### D-Pad-Fernbedienung simulieren

```powershell
# Keycodes: 19/20=UP/DOWN, 21/22=LEFT/RIGHT, 4=BACK, 23=CENTER/OK
# Media-Keys: 126=PLAY, 127=PAUSE, 89=REW, 90=FFWD
& $adb shell input keyevent 22      # einzeln …
& $adb shell input keyevent 22 22 22 23   # mehrere in Sequenz
```

Beim Player-Test-Loop: nach `am start` Home-Navigation simulieren (DOWN → CENTER auf
„Fortsetzen"-Karte → ENTER in Play) oder direkt Deeplink-Verhalten prüfen.

### Screenshots / Logcat für Verifikation

**Screenshots niemals mit ` adb shell screencap … > out.png`** machen (PowerShell verfälscht
Binärdaten — Datei ist dann kaputt). Immer so:

```powershell
& $adb shell screencap -p /sdcard/shot.png
& $adb pull /sdcard/shot.png shot.png
```

Logcat gezielt ausfiltern (App loggt Player-Diagnostik mit `PLAYERDIAG`/`TRACK`-Tags bzw.
`log.d/gronkhtv`):

```powershell
& $adb logcat -d | Select-String -Pattern "TRACK|PLAYERDIAG"
```

Wichtige Player-Diagnostik-Antworten im Logcat:
- `MediaCodecInfo: NoSupport [sizeAndRate.cover, 1920x1080@60.0]` — Emulator-Soft-Decoder kann
  1080p60 nicht; ABR bleibt deshalb auf dem AVD bei 360p30 (Erwartung, kein Bug).
- `TRACK video=… fps=… kbps=…` — tatsächlich gewählter Track nach Qualitätswechsel.

### Bekannte Emulator-Einschränkungen

- **Videoqualität:** Soft-Dekoder (`c2.android.avc.decoder`, `c2.goldfish.h264.decoder`) max.
  640×360@30 (1080p60 ⇒ NoSupport). Auf echter TV-Hardware wird stattdessen 1080p60 gewählt.
- Qualitätsauswahl zeigt auf dem AVD trotzdem 720p/1080p60 an (SDK-Capability-Check meldet
  fälschlich „supported"); ExoPlayer rendert aber selbst elegant herunter — kein Crash dank
  Re-Preparation + Decode-Fallback (`onPlayerError` ⇒ Qualität zurück auf Auto, Position bleibt).
  Auf dem Emulator ist das Bild folgerichtig unscharf — kein App-Bug.

## Fehlerbild-Recherche: Ablauf-Empfehlung

1. Repro-Schritt mit exakten `keyevent`-Sequenzen nachbauen (spontane Maus-Gesten vermeiden).
2. Logcat um den Play-Lauf herum lesen (Modul-Tags greifen).
3. Screenshot vor/nach vergleichen (im 960×540-DPR-Kontext).
4. Erst dann Code ändern — Änderungen immer klein halten und direkt verifizieren.

## Release (GitHub Actions)

`.github/workflows/release.yml` baut bei einem **Tag `v*`** (oder manuell via `workflow_dispatch`)
ein signiertes Release-APK und legt automatisch ein GitHub-Release mit Asset
`gronkh-tv-<tag>.apk` an.

```powershell
git tag -a v1.0.1 -m "Release v1.0.1"
git push origin v1.0.1
```

- **Version:** Tag `v1.2.3` → `versionName 1.2.3`; `versionCode` = GitHub-Run-Nummer + 100
  (monoton, liegt über der lokal installierten `1`). Tags mit `-` (z. B. `v1.3.0-beta1`)
  werden Pre-Release.
- **Signing:** derselbe `~/.android/debug.keystore` wie lokal, als Secret
  `ANDROID_KEYSTORE_BASE64` (Base64, eine Zeile). Optional:
  `ANDROID_KEYSTORE_PASSWORD` / `ANDROID_KEY_ALIAS` / `ANDROID_KEY_PASSWORD`
  (Defaults `android` / `androiddebugkey` / `android`) — dadurch ist das CI-APK
  signaturgleich zur Fire-TV-Installation, `adb install -r` funktioniert ohne Deinstallieren.
- **Ohne** die Gradle-Properties `appVersionName`/`appVersionCode`/`releaseKeystoreFile`
  bleiben lokale Builds unverändert (`1.0.0`/`1`, unsigniertes Release).
- Keystore/Passwörter **nie** ins Repo oder in den Chat schreiben.
- `android-actions/setup-android` muss **v4+** mit `packages: 'platform-tools'` sein —
  v3 verlangt das von Google entfernte Paket `tools` und bricht im CI ab.
- Alle Actions sind auf **Commit-SHA** gepinnt (Tags sind beweglich); `.github/dependabot.yml`
  aktualisiert sie wöchentlich per PR.

## Git / Commits

Repo: `origin = https://github.com/Kardeen/gronkh-tv-android-tv-app.git`, Branch `main`.
Commits in kurzer, prägnanter Form (deutsch oder englisch, technische Begriffe in Englisch ok).
