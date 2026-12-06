# In-App-Update + README — Design

Stand: 06.12.2026

## Ziel

1. **README.md** im Repo-Wurzelverzeichnis: was die App ist, wie man sie installiert,
   baut und wie Releases/Updates funktionieren.
2. **In-App-Update**: Die App erkennt eine neue GitHub-Release-Version, zeigt in der
   oberen Leiste der Home-Seite ein kleines Update-Icon (letztes Element, nach dem
   Konto-Button). Ein Klick oeffnet ein Overlay mit Versionsnummer, Release-Notizen
   („was ist neu") und den Buttons **Installieren** / **Abbrechen**. Installieren laedt
   das APK, prueft es und oeffnet den System-Installer. Kein adb mehr fuer Updates.

## Warum

Bisher kommt jede neue Version per `adb install -r` auf Fire TV / AVD. Das setzt einen
Rechner mit adb im selben Netz voraus. GitHub-Releases sind schon automatisiert
(Tag `v*` → Release mit signierter APK), es fehlt nur der Weg vom Release in die App.

## Nicht-Ziele

- Kein Silent-/Hintergrund-Update, kein Device-Owner, kein Root.
- Keine Play-Store-Integration (`AppUpdateManager` faellt weg, App kommt nicht aus Play).
- Kein Beta-/Pre-Release-Kanal: `/releases/latest` liefert keine Pre-Releases.
- Kein eigenes Update-Backend, keine Signierung ausserhalb des bestehenden
  Debug-Keystores, kein AAB.
- Keine Aenderung an Playback, Navigation oder bestehenden Screens ausser der Home-Leiste.

## Anti-Ziele (waeren ein Fehlschlag, obwohl technisch lauffaehig)

- Update-Wege, die ohne Nachfrage Code installieren.
- Ein Update-Pfad, der bei Signatur-/Versionskonflikt still scheitert.
- Ein Icon, das dauerhaft da ist und bei „kein Update" ins Leere fuehrt.
- UI, die den D-Pad-Fokus verliert oder Pfeiltasten unter das Overlay durchlaesst.

## Randbedingungen (aus dem Projekt / von Android)

- `minSdk 23`, `compileSdk 37`; Kotlin 2.4, Compose (TV Material), OkHttp 5,
  kotlinx.serialization, DataStore sind vorhanden. Kein DI-Framework, kein BuildConfig
  (BuildConfig ist deaktiviert).
- Releases sind mit demselben `~/.android/debug.keystore` signiert wie die lokale
  Installation (Secret im CI). Nur deshalb akzeptiert Android das Update ueberhaupt.
- `versionName` = Tag ohne `v` (z. B. `1.0.1`), `versionCode` = CI-Run + 100.
- Android verlangt fuer Selbst-Installation: `REQUEST_INSTALL_PACKAGES`, einmalig
  „Unbekannte Quellen / Install unknown apps" fuer die App, und pro Update eine
  Bestaetigung im System-Installer. Das ist nicht umgehbar (ausser Device-Owner/Root).
- Home-Leiste ist eine `Row` aus `Button`s; der Konto-Button ist heute letzter Eintrag.
  Das Konto-Overlay faengt Pfeile ab (`onPreviewKeyEvent`), damit der Fokus nicht unter
  den Scrim rutscht — dasselbe Muster nutzt das Update-Overlay.
- Kein Test-Setup im Repo (`app/src/test` fehlt). Fuer reine Logik (Versionsvergleich,
  Notizen-Kuerzung, Digest-Parsing, Asset-Auswahl) wird JUnit 4 als
  `testImplementation` ergaenzt.

## Ansaetze (Installationsweg)

1. **`PackageInstaller`-Session (gewaehlt).** APK in eine Session schreiben,
   `commit()` mit Broadcast-Callback. Liefert echtes Ergebnis (OK / abgebrochen /
   Fehlercode), kein FileProvider, einheitlich von API 23 bis 36.
   Preis: Permission + Receiver + Ergebnis-Handling.
2. `Intent.ACTION_VIEW` + FileProvider (verworfen). Weniger Code, aber kein Ergebnis,
   deprecated `ACTION_INSTALL_PACKAGE` fuer aeltere FireOS-Staende, teilweise kein
   Handler auf TV-Firmware.
3. Externer Updater wie Obtainium (verworfen): erfuellt „aus der App heraus" nicht.

## Entscheidungen

- **Quelle:** `GET https://api.github.com/repos/Kardeen/gronkh-tv-android-tv-app/releases/latest`
  ohne Token. Genutzt: `tag_name`, `name`, `body`, `html_url`, `assets[]`
  (`name`, `size`, `browser_download_url`, `digest`).
- **Asset:** erstes Asset mit Endung `.apk`.
- **Versionsvergleich:** numerisches Semver-Tripel aus `tag_name` gegen
  `PackageManager.getPackageInfo(...).versionName`. Nur strikt groesseres Tripel ist ein
  Update; Suffixe (`-beta1`) werden ignoriert, unparsebare Tags gelten als „kein Update".
  `versionCode` wird nicht verglichen (steht nicht im Release).
- **Pruefungstakt:** beim Start der Home-Seite, hoechstens alle 6 Stunden
  (`lastCheckMs` in DataStore). Fehler (offline, Rate-Limit, kaputtes JSON) sind still:
  kein Icon, kein Fehlerdialog, kein Update von `lastCheckMs` → naechster Start probiert
  erneut.
- **Icon:** nur sichtbar, wenn ein Update vorliegt; letztes Element der oberen Leiste,
  kleines Vektor-Icon (`res/drawable/ic_update.xml`), `contentDescription`
  „Update verfuegbar". Kein Badge, keine Animation.
- **Overlay:** Scrim + zentriertes Panel wie das Konto-Overlay. Inhalt: Titel
  „Update verfuegbar", „Version X (installiert: Y)", gekuerzte Release-Notizen,
  Fortschritt/Status, Buttons **Installieren** und **Abbrechen**. Pfeile werden im Panel
  abgefangen, BACK schliesst, Fokus kehrt aufs Icon zurueck.
- **Notizen:** `body` wird zu Klartext reduziert (Markdown-Zeichen entfernen,
  „Full Changelog"-Zeile weg), auf max. 12 Zeilen / 900 Zeichen gekuerzt.
- **Download:** nach `cacheDir/updates/`, Dateiname `gronkh-<tag>.apk`, alter Inhalt wird
  vorher geloescht. Fortschritt aus `Content-Length`, wenn vorhanden.
- **Verifikation vor Installation** (alle drei muessen bestehen):
  1. Datei nicht leer und `PackageManager.getPackageArchiveInfo` liefert unser Paket
     `dev.hans.gronkhtv`;
  2. SHA-256 der Datei == `digest` aus der Release-Antwort (nur wenn vorhanden);
  3. Signer-Zertifikat des APK == Signer der laufenden App.
  Sonst Abbruch mit klarer Meldung, Datei loeschen.
- **Installation:** `PackageInstaller`-Session, `USER_ACTION_REQUIRED`,
  PendingIntent-Broadcast an einen im Manifest registrierten Receiver. Bei
  `STATUS_PENDING_USER_ACTION` startet der Receiver den enthaltenen Intent
  (System-Installer). Ergebnis wird in einem App-weiten Zustandsobjekt abgelegt und im
  Overlay angezeigt: „Installiert" (App wird ersetzt), „Abgebrochen", oder Fehlertext.
- **Berechtigung:** `REQUEST_INSTALL_PACKAGES`. Fehlt die Freigabe
  (`canRequestPackageInstalls()`, API 26+), zeigt das Overlay den Hinweis und einen
  Button „Einstellungen oeffnen" (`ACTION_MANAGE_UNKNOWN_APP_SOURCES` mit Paket-URI);
  ist der Intent nicht aufloesbar (aeltere FireOS), bleibt nur der Text-Hinweis.
- **Kein Neustart-Handling:** Nach erfolgreicher Installation beendet das System den
  Prozess; beim naechsten Start laeuft die neue Version. Kein Auto-Restart, kein
  „Neu starten"-Button.
- **README:** deutsch, Abschnitte: Was ist das, Features, Voraussetzungen, Installation
  (Release-APK per Downloader-App oder adb), In-App-Update (einmalig Unbekannte Quellen),
  Bauen, Releases/Signatur, Rechtliches (inoffiziell, keine Verbindung zu Gronkh).

## Bausteine (Ort und Aufgabe)

- `data/update/UpdateApi.kt` — GitHub-Antworttypen, `latestRelease()`, Asset-Auswahl,
  Semver-Vergleich, Markdown-Reduktion. Reine Funktionen gut testbar.
- `data/update/UpdateStore.kt` — DataStore `update_state` (`lastCheckMs`,
  `lastSeenTag`), installierte Version lesen.
- `data/update/UpdateDownloader.kt` — Download mit Fortschritt in die Cache-Datei,
  SHA-256 + Signaturpruefung, Aufraeumen.
- `data/update/UpdateInstaller.kt` — Berechtigungscheck, Session schreiben, `commit`,
  Settings-Intent, Ergebnis-Flow (`StateFlow`/Compose-State).
- `data/update/UpdateInstallReceiver.kt` — Manifest-Receiver, uebersetzt
  `EXTRA_STATUS` in den Ergebnis-Flow, startet bei Bedarf den Installer-Intent.
- `ui/update/UpdateOverlay.kt` — Panel mit allen Zustaenden (idle, downloading,
  verifying, installing, cancelled, failed) und Fokus-Abfang.
- `ui/home/HomeScreen.kt` — Icon in der Leiste, Oeffnen/Schliessen des Overlays,
  Startpruefung mit 6h-Drosselung; Fehler still.
- `AppRoot.kt` — erzeugt den Update-Zustand (`remember { UpdateController(context) }`)
  und reicht ihn an `HomeScreen` (analog `authStore`, `progressStore`).
- `AndroidManifest.xml` — Permission + Receiver (`exported=false`).
- `res/drawable/ic_update.xml` — simples Vektor-Icon.
- `README.md` — neu.
- `app/build.gradle.kts` — `testImplementation` JUnit 4 (nur fuer reine Logik).

## Dem Builder ueberlassen

- Genaue Compose-Struktur des Overlays (Groessen, Abstaende, Fortschrittsdarstellung)
  im Stil des Konto-Overlays.
- Ob der Check in `HomeScreen` oder im Controller gestartet wird (Empfehlung:
  Controller, aufgerufen aus `HomeScreen`s `LaunchedEffect`).
- Wie der Installer-Intent im Receiver gestartet wird (Activity- vs.
  Service-Kontext; `FLAG_ACTIVITY_NEW_TASK` ist Pflicht).
- Konkrete Fehlertexte (deutsch, knapp).
- Ob zusaetzlich ein „Release-Seite oeffnen"-Button sinnvoll ist (optional, nicht
  erforderlich).

## Klaerungen aus dem Builder-Check (entschieden)

1. **Ergebnis-Kanal zwischen Receiver und UI:** Ein Singleton-`object UpdateInstallState`
   in `data/update/` haelt den letzten Install-Status (`MutableStateFlow<InstallResult?>`).
   Der Manifest-Receiver schreibt hinein, `UpdateController`/Overlay lesen daraus. Kein
   statischer Controller, kein Context-Leak. (Meine Entscheidung.)
2. **Abbrechen/BACK:** Vor `commit()` bricht „Abbrechen" (und BACK) den laufenden Download
   bzw. die Pruefung ab, loescht die Cache-Datei und schliesst das Overlay ohne
   Fehlermeldung. Nach `commit()` gehoert die Oberflaeche dem System-Installer; unser
   BACK greift dort nicht. Kommt die App ohne Installation zurueck, zeigt das Overlay
   „Abgebrochen". (Meine Entscheidung.)
3. **Overlays sind exklusiv:** Update- und Konto-Overlay koennen nicht gleichzeitig offen
   sein. Oeffnen des einen schliesst das andere; es ist immer nur ein `BackHandler` aktiv.
   Fokus kehrt beim Schliessen auf den jeweiligen Ausloeser zurueck (Konto-Button bzw.
   Update-Icon). (Meine Entscheidung.)
4. **HTTP:** `UpdateApi` bekommt einen eigenen, kleinen `OkHttpClient` ohne CookieJar und
   ohne den HTML-Retry aus `GronkhApi` (GitHub liefert JSON-Fehler, keine HTML-Seiten).
   Timeouts 15/30 s, Header `Accept: application/vnd.github+json` und `User-Agent`.
   (Meine Entscheidung.)

## Verifikation

1. Reine Logik: JUnit-Tests fuer Versionsvergleich (kleiner/gleich/groesser, Suffix,
   kaputter Tag), Notizen-Kuerzung, Digest-Parsing, Asset-Auswahl.
2. Build: `:app:assembleDebug` und `:app:assembleRelease` mit Signing-Properties.
3. AVD `GTV`: installierte App (alte Version), Release `v1.0.1` im Repo → Icon
   erscheint, Overlay zeigt Notizen, Download laeuft, System-Installer fragt, nach
   Bestaetigung ist die neue Version installiert. Vorher einmalig „Unbekannte Quellen"
   fuer die App erlauben.
4. Negativfall: Freigabe entziehen → Overlay zeigt Hinweis + Einstellungen-Button.
5. Abbruch im System-Installer → Overlay meldet „Abgebrochen", keine Endlosschleife.
6. Offline-Start → kein Icon, kein Crash.
7. Kein Update (installierte Version == latest) → kein Icon.
