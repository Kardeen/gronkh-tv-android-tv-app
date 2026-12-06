# In-App-Update + README — Implementierungsplan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Die App findet neue GitHub-Releases, zeigt in der Home-Leiste ein Update-Icon und installiert das neue APK nach Bestaetigung aus der App heraus.

**Architecture:** Reine Logik (Versionsvergleich, Notizen-Kuerzung, Digest/Asset-Auswahl) liegt testbar in `UpdateApi`; IO in `UpdateApi.latestRelease`, `UpdateDownloader`, `UpdateInstaller` (PackageInstaller-Session + Manifest-Receiver). Ein `UpdateController` haelt den verfuegbaren Stand fuer die Compose-UI, `HomeScreen` zeigt Icon + Overlay.

**Tech Stack:** Kotlin 2.4, Compose/TV Material, OkHttp 5, kotlinx.serialization, DataStore, PackageInstaller, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-06-in-app-update-design.md`

## Global Constraints

- UI-Texte deutsch; Kommentare im Stil der bestehenden Dateien (Doku-Kommentare, Umlaute in UI-Strings erlaubt, in Kommentaren ae/oe/ue).
- `minSdk 23`, `compileSdk 37`; keine neuen Runtime-Abhaengigkeiten ausser JUnit 4 (nur `testImplementation`).
- GitHub-Repo: `Kardeen/gronkh-tv-android-tv-app`; API `https://api.github.com`, kein Token.
- Versionsvergleich nur ueber das numerische Semver-Tripel aus `tag_name` gegen `versionName`; nur strikt groesser ist ein Update.
- Pruefung hoechstens alle 6 h (`6 * 60 * 60 * 1000L`); Fehler sind still und aktualisieren `lastCheckMs` nicht.
- Vor Installation: Paketname, Dateigroesse, optionaler `digest`, Signer-Certificate — alle Pruefungen muessen bestehen.
- Overlays sind exklusiv; Pfeile werden im Panel abgefangen; Fokus kehrt zum Ausloeser zurueck.
- Kein `2>&1` in der PowerShell-Pipeline; Gradle-Aufrufe mit `--console=plain --no-daemon`.

## Review Focus

1. Installierte lokale Debug-Version `1.0.0` vs. Release-Tag `v1.0.0` → **kein** Icon, keine Dauer-Nerverei.
2. Release ohne APK-Asset oder ohne `digest` → kein Crash, kein Installationsversuch ohne Signaturpruefung.
3. APK mit fremdem Signer (z. B. anderer Debug-Key) → klare Meldung, kein Installations-Loop, Cache-Datei geloescht.
4. Abbruch im System-Installer → Overlay meldet „Abgebrochen", nicht „installiert"; kein Zustand, der nur per Neustart verschwindet.
5. GitHub offline / HTTP 403 (Rate-Limit) / kaputtes JSON → kein Icon, kein Dialog, kein Crash; naechster Start versucht erneut.

---

### Task 1: Reine Update-Logik mit Tests

**Files:**
- Create: `app/src/main/java/dev/hans/gronkhtv/data/update/UpdateApi.kt`
- Create: `app/src/test/java/dev/hans/gronkhtv/data/update/UpdateApiTest.kt`
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts` (nur `dependencies`)

**Interfaces:**
- Produces:
  - `data class GhAsset(val name: String, val size: Long, val browserDownloadUrl: String, val digest: String?)`
  - `data class AvailableUpdate(val tag: String, val version: String, val changelog: String, val apkUrl: String, val apkSize: Long, val sha256: String?, val releaseUrl: String)`
  - `fun isNewer(remoteTag: String, installedVersion: String): Boolean`
  - `fun parseVersion(version: String): List<Int>?`
  - `fun trimChangelog(body: String, maxLines: Int = 12, maxChars: Int = 900): String`
  - `fun parseDigest(digest: String?): String?`
  - `fun pickApk(assets: List<GhAsset>): GhAsset?`

- [ ] **Step 1: JUnit-Abhaengigkeit ergaenzen**

In `gradle/libs.versions.toml` unter `[versions]`: `junit = "4.13.2"`, unter `[libraries]`:
`junit = { group = "junit", name = "junit", version.ref = "junit" }`.
In `app/build.gradle.kts` in `dependencies { ... }`: `testImplementation(libs.junit)`.

- [ ] **Step 2: Failing Tests schreiben**

`UpdateApiTest.kt` (JUnit 4, `org.junit.Assert.*`):

```kotlin
@Test fun `patch update ist neuer`() { assertTrue(UpdateApi.isNewer("v1.0.1", "1.0.0")) }
@Test fun `gleiche version ist kein update`() { assertFalse(UpdateApi.isNewer("v1.0.0", "1.0.0")) }
@Test fun `aeltere version ist kein update`() { assertFalse(UpdateApi.isNewer("v0.9.9", "1.0.0")) }
@Test fun `suffix zaehlt nicht als update`() { assertFalse(UpdateApi.isNewer("v1.0.0-beta1", "1.0.0")) }
@Test fun `kaputter tag ist kein update`() { assertFalse(UpdateApi.isNewer("kaputt", "1.0.0")) }
@Test fun `version wird geparst`() { assertEquals(listOf(12, 3, 4), UpdateApi.parseVersion("v12.3.4")) }
@Test fun `changelog verliert full changelog und markdown`() {
    val out = UpdateApi.trimChangelog("## What's Changed\n* Fix **A** by @x\n\n**Full Changelog**: https://x")
    assertFalse(out.contains("Full Changelog")); assertFalse(out.contains("**")); assertTrue(out.contains("Fix A"))
}
@Test fun `changelog respektiert limits`() {
    val out = UpdateApi.trimChangelog((1..40).joinToString("\n") { "Zeile $it" }, maxLines = 5, maxChars = 200)
    assertEquals(5, out.lines().size)
}
@Test fun `digest wird normalisiert`() {
    assertEquals("abc123", UpdateApi.parseDigest("sha256:ABC123")); assertNull(UpdateApi.parseDigest(null)); assertNull(UpdateApi.parseDigest("nonsense"))
}
@Test fun `apk wird aus assets gewaehlt`() {
    val apk = GhAsset("a.apk", 1, "u", null)
    assertEquals(apk, UpdateApi.pickApk(listOf(GhAsset("a.zip", 1, "u", null), apk))); assertNull(UpdateApi.pickApk(emptyList()))
}
```

- [ ] **Step 3: Tests laufen lassen (muss fehlschlagen)**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "dev.hans.gronkhtv.data.update.UpdateApiTest" --console=plain --no-daemon`
Expected: FAIL (UpdateApi/GhAsset nicht definiert).

- [ ] **Step 4: `UpdateApi` implementieren**

Nur die reinen Funktionen + Datenklassen (kein HTTP in diesem Task). Vergleich: Tripel rechts mit Nullen auffuellen, lexikografisch vergleichen; `parseVersion` entfernt fuehrendes `v`, schneidet bei `-` ab, parst 1–3 numerische Teile, `null` bei allem anderen. `trimChangelog`: Zeilen ohne `**Full Changelog**`, `#`-Header weg, `*`/`-`-Bullets zu `• `, `*_`` ` entfernen, dann auf `maxLines`/`maxChars` kuerzen und `…` anhaengen, wenn gekuerzt wurde.

- [ ] **Step 5: Tests gruen laufen lassen**

Run: derselbe Befehl wie Step 3. Expected: PASS, 10 Tests.

- [ ] **Step 6: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts app/src/main/java/dev/hans/gronkhtv/data/update/UpdateApi.kt app/src/test/java/dev/hans/gronkhtv/data/update/UpdateApiTest.kt
git commit -m "Update: Versionsvergleich und Release-Logik mit Tests"
```

---

### Task 2: GitHub-Abfrage und 6h-Drosselung

**Files:**
- Modify: `app/src/main/java/dev/hans/gronkhtv/data/update/UpdateApi.kt`
- Create: `app/src/main/java/dev/hans/gronkhtv/data/update/UpdateStore.kt`
- Modify: `app/src/test/java/dev/hans/gronkhtv/data/update/UpdateApiTest.kt`
- Test: `app/src/test/java/dev/hans/gronkhtv/data/update/UpdateStoreTest.kt`

**Interfaces:**
- Consumes: `AvailableUpdate`, `GhAsset`, `isNewer`, `pickApk`, `parseDigest`, `trimChangelog` aus Task 1.
- Produces:
  - `suspend fun UpdateApi.latestRelease(installedVersion: String): AvailableUpdate?`
  - `class UpdateStore(context: Context)` mit `suspend fun lastCheckMs(): Long`, `suspend fun markChecked(millis: Long)`, und `companion object { fun shouldCheck(lastCheckMs: Long, nowMs: Long, intervalMs: Long = SIX_HOURS): Boolean; const val SIX_HOURS: Long }`

- [ ] **Step 1: Failing Test fuer die Drosselung**

`UpdateStoreTest.kt`:

```kotlin
@Test fun `erster start prueft`() { assertTrue(UpdateStore.shouldCheck(0L, 1_000L)) }
@Test fun `innerhalb von 6h kein check`() { assertFalse(UpdateStore.shouldCheck(1_000L, 1_000L + 3_600_000L)) }
@Test fun `nach 6h wieder check`() { assertTrue(UpdateStore.shouldCheck(1_000L, 1_000L + UpdateStore.SIX_HOURS)) }
```

- [ ] **Step 2: Test fehlschlagen lassen**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "dev.hans.gronkhtv.data.update.UpdateStoreTest" --console=plain --no-daemon`
Expected: FAIL (`UpdateStore` nicht definiert).

- [ ] **Step 3: `UpdateStore` implementieren**

Eigener DataStore `preferencesDataStore(name = "update_state")`, Key `longPreferencesKey("last_check_ms")`; `shouldCheck` = `lastCheckMs <= 0 || nowMs - lastCheckMs >= intervalMs`.

- [ ] **Step 4: Test gruen laufen lassen**

Run wie Step 2. Expected: PASS.

- [ ] **Step 5: `latestRelease` implementieren**

Eigener `OkHttpClient` (Timeouts 15/30 s, Header `Accept: application/vnd.github+json`, `User-Agent: GronkhTVApp`), URL `https://api.github.com/repos/Kardeen/gronkh-tv-android-tv-app/releases/latest`, `withContext(Dispatchers.IO)`, `runCatching` → `null` bei Fehler/HTTP != 200/kein APK/`!isNewer`. JSON-Typen mit `@SerialName` (`tag_name`, `html_url`, `browser_download_url`) und `ignoreUnknownKeys = true`.

- [ ] **Step 6: Build**

Run: `.\gradlew.bat :app:assembleDebug --console=plain --no-daemon`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/dev/hans/gronkhtv/data/update/UpdateApi.kt app/src/main/java/dev/hans/gronkhtv/data/update/UpdateStore.kt app/src/test/java/dev/hans/gronkhtv/data/update/
git commit -m "Update: GitHub-Release abfragen, 6h-Drosselung"
```

---

### Task 3: Download mit Fortschritt und Verifikation

**Files:**
- Create: `app/src/main/java/dev/hans/gronkhtv/data/update/UpdateDownloader.kt`
- Test: `app/src/test/java/dev/hans/gronkhtv/data/update/UpdateDownloaderTest.kt`

**Interfaces:**
- Consumes: `AvailableUpdate` aus Task 1.
- Produces:
  - `class UpdateDownloader(context: Context)` mit `suspend fun download(update: AvailableUpdate, onProgress: (Int) -> Unit): File`, `fun clearCache()`
  - `class UpdateException(message: String) : Exception(message)`
  - `object UpdateHashing { fun sha256Hex(bytes: ByteArray): String }`

- [ ] **Step 1: Failing Test fuer den Hash**

`UpdateDownloaderTest.kt`: `assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", UpdateHashing.sha256Hex("abc".toByteArray()))`.

- [ ] **Step 2: Test fehlschlagen lassen**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "dev.hans.gronkhtv.data.update.UpdateDownloaderTest" --console=plain --no-daemon`
Expected: FAIL.

- [ ] **Step 3: Downloader implementieren**

Ziel `File(context.cacheDir, "updates")`; vorher `deleteRecursively()`. Stream von `apkUrl` (eigener Client aus Task 2 wiederverwenden), `Content-Length` fuer Prozent, Puffer 64 KiB. Danach: Datei > 0; `packageManager.getPackageArchiveInfo(path, flags)` mit Paketname `dev.hans.gronkhtv`; bei gesetztem `sha256` Datei-Hash vergleichen; Signer-SHA-256 des APK gegen Signer der laufenden App (API 28+: `GET_SIGNING_CERTIFICATES`, sonst `GET_SIGNATURES`). Jeder Fehlschlag: Cache-Datei loeschen, `UpdateException` mit deutscher Meldung.

- [ ] **Step 4: Test gruen + Build**

Run: Testbefehl aus Step 2, dann `.\gradlew.bat :app:assembleDebug --console=plain --no-daemon`.
Expected: PASS / BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/dev/hans/gronkhtv/data/update/UpdateDownloader.kt app/src/test/java/dev/hans/gronkhtv/data/update/UpdateDownloaderTest.kt
git commit -m "Update: Download mit Hash- und Signaturpruefung"
```

---

### Task 4: Installation ueber PackageInstaller

**Files:**
- Create: `app/src/main/java/dev/hans/gronkhtv/data/update/UpdateInstaller.kt`
- Modify: `app/src/main/AndroidManifest.xml`

**Interfaces:**
- Consumes: APK-Datei aus Task 3.
- Produces:
  - `sealed interface InstallResult { data object Success; data object Cancelled; data class Failed(val reason: String) }`
  - `object UpdateInstallState { val result: MutableStateFlow<InstallResult?>; fun post(value: InstallResult?) }`
  - `class UpdateInstaller(context: Context)` mit `fun canInstall(): Boolean`, `fun openInstallSettings(): Boolean`, `fun install(apk: File)`
  - `class UpdateInstallReceiver : BroadcastReceiver`
  - `fun resultFor(status: Int): InstallResult` (reine Abbildung der PackageInstaller-Statuscodes)

- [ ] **Step 1: Manifest ergaenzen**

`<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />` und im `<application>`:
`<receiver android:name=".data.update.UpdateInstallReceiver" android:exported="false" />`.

- [ ] **Step 2: Failing Test fuer das Status-Mapping**

`app/src/test/java/dev/hans/gronkhtv/data/update/InstallResultTest.kt`: `resultFor(PackageInstaller.STATUS_SUCCESS)` == `Success`;
`resultFor(PackageInstaller.STATUS_FAILURE_ABORTED)` == `Cancelled`;
`resultFor(PackageInstaller.STATUS_FAILURE_INCOMPATIBLE)` ist `Failed`.

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "dev.hans.gronkhtv.data.update.InstallResultTest" --console=plain --no-daemon`
Expected: FAIL (`resultFor` nicht definiert).

- [ ] **Step 3: Installer + Receiver implementieren**

`canInstall()`: `Build.VERSION.SDK_INT < 26 || packageManager.canRequestPackageInstalls()`.
`openInstallSettings()`: `ACTION_MANAGE_UNKNOWN_APP_SOURCES` mit `Uri.parse("package:$packageName")`, `startActivity` in `runCatching`; `false` wenn nicht aufloesbar.
`install()`: `createSession`, Datei hineinkopieren, `commit(PendingIntent.getBroadcast(context, 0, Intent(context, UpdateInstallReceiver::class.java), FLAG_UPDATE_CURRENT or FLAG_MUTABLE))`.
`resultFor(status)`: `STATUS_SUCCESS` → `Success`, `STATUS_FAILURE_ABORTED` → `Cancelled`, alle anderen `STATUS_FAILURE_*` → `Failed("Installation fehlgeschlagen (Code $status)")`, Rest → `Failed("Unbekannter Status $status")`.
Receiver: Status aus `PackageInstaller.EXTRA_STATUS`; bei `STATUS_PENDING_USER_ACTION` den Intent (`PackageInstaller.EXTRA_INTENT`) mit `FLAG_ACTIVITY_NEW_TASK` starten, sonst `UpdateInstallState.post(resultFor(status))`.

- [ ] **Step 4: Test gruen + Build**

Run: Testbefehl aus Step 2, dann `.\gradlew.bat :app:assembleDebug --console=plain --no-daemon`.
Expected: PASS / BUILD SUCCESSFUL (Receiver im Manifest, keine Compile-Fehler).

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/dev/hans/gronkhtv/data/update/UpdateInstaller.kt app/src/main/AndroidManifest.xml
git commit -m "Update: Installation ueber PackageInstaller-Session"
```

---

### Task 5: Controller, Icon und Overlay

**Files:**
- Create: `app/src/main/java/dev/hans/gronkhtv/data/update/UpdateController.kt`
- Create: `app/src/main/java/dev/hans/gronkhtv/ui/update/UpdateOverlay.kt`
- Create: `app/src/main/res/drawable/ic_update.xml`
- Modify: `app/src/main/java/dev/hans/gronkhtv/ui/home/HomeScreen.kt`
- Modify: `app/src/main/java/dev/hans/gronkhtv/AppRoot.kt`

**Interfaces:**
- Consumes: `latestRelease`, `UpdateStore`, `UpdateDownloader`, `UpdateInstaller`, `UpdateInstallState`, `InstallResult`.
- Produces:
  - `class UpdateController(context: Context)` mit `var available: AvailableUpdate?`, `var checking: Boolean`, `val installedVersion: String`, `suspend fun checkForUpdate(force: Boolean = false)`
  - `@Composable fun UpdateOverlay(update: AvailableUpdate, installedVersion: String, onClose: () -> Unit)`
  - `HomeScreen(..., updateController: UpdateController)`

- [ ] **Step 1: Controller**

`available`/`checking` als `mutableStateOf`; `installedVersion` einmalig aus `PackageManager`. `checkForUpdate`: wenn `!force && !UpdateStore.shouldCheck(lastCheckMs, now)` → return; Netzabfrage; nur bei Erfolg `markChecked(now)`; `available` setzen.

- [ ] **Step 2: Icon + HomeScreen-Verdrahtung**

`ic_update.xml` als simples Vector-Drawable (Pfeil nach unten in Kreis, `tint` ueber `Icon`). In der Leisten-`Row` nach dem Konto-Button: `if (updateController.available != null) { IconButton(onClick = { accountMenuOpen = false; updateOverlayOpen = true }, modifier = Modifier.focusRequester(updateIconFocus).onFocusChanged { ... }) { Icon(painterResource(R.drawable.ic_update), contentDescription = "Update verfuegbar") } }`. `LaunchedEffect(Unit) { updateController.checkForUpdate() }`. `BackHandler(enabled = updateOverlayOpen) { updateOverlayOpen = false }`; beim Schliessen Fokus aufs Icon (falls noch sichtbar) sonst Konto-Button. Beim Oeffnen des Konto-Overlays `updateOverlayOpen = false` und umgekehrt.

- [ ] **Step 3: Overlay-Composable**

Scrim + Panel im Stil des Konto-Overlays. Zustaende: `idle`, `downloading(percent)`, `verifying`, `installing`, `error(message)`, `installed`, `cancelled`. Buttons „Installieren" und „Abbrechen"; Pfeile toggeln zwischen beiden (`onPreviewKeyEvent`, wie Konto-Overlay). „Installieren" startet Coroutine: `download` → `install` (bzw. bei fehlender Freigabe Hinweis + „Einstellungen oeffnen"). „Abbrechen" bricht Job ab, `clearCache()`, `onClose()`. Ergebnis aus `UpdateInstallState.result` via `collectAsState()` anzeigen und nach Erfolg/`Cancelled` den passenden Text setzen.

- [ ] **Step 4: AppRoot**

`val updateController = remember { UpdateController(context) }`, an `HomeScreen(updateController = updateController, ...)`.

- [ ] **Step 5: Build**

Run: `.\gradlew.bat :app:assembleDebug --console=plain --no-daemon`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Visuelle Pruefung mit erzwungenem Update (temporaer, nicht committen)**

In `UpdateController.checkForUpdate` einmalig einen festen `AvailableUpdate(...)` setzen (beliebige `apkUrl`), APK bauen, auf `emulator-5554` installieren, Icon/Overlay/Fokus per `keyevent` pruefen (DOWN/RIGHT bis Icon, CENTER, Pfeile im Panel, BACK). Danach die Aenderung zuruecknehmen (`git checkout -- <datei>`).

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/dev/hans/gronkhtv/data/update/UpdateController.kt app/src/main/java/dev/hans/gronkhtv/ui/update/UpdateOverlay.kt app/src/main/res/drawable/ic_update.xml app/src/main/java/dev/hans/gronkhtv/ui/home/HomeScreen.kt app/src/main/java/dev/hans/gronkhtv/AppRoot.kt
git commit -m "Update: Icon in der Leiste und Installations-Overlay"
```

---

### Task 6: README

**Files:**
- Create: `README.md`

**Interfaces:** keine.

- [ ] **Step 1: README schreiben**

Deutsch. Abschnitte: Was ist das (inoffizielle Android-TV-App fuer gronkh.tv, D-Pad, Kotlin/Compose/Media3); Features (Fortsetzen, Videothek mit Filtern, Suche mit System-Tastatur, Kategorien, Verlauf, Qualitaetswahl, In-App-Update); Voraussetzungen (Android TV / Fire TV, ab Android 6); Installation (Release-APK von der Releases-Seite per Downloader-App oder `adb install -r`); Updates (Icon in der Leiste, einmalig „Unbekannte Quellen" erlauben); Bauen (JDK 17+, `.\gradlew.bat :app:assembleDebug --console=plain --no-daemon`, APK-Pfad); Releases (Tag `v*` → GitHub Actions, Signatur mit Debug-Key, deshalb Installationen nur untereinander update-faehig); Rechtliches (inoffiziell, keine Verbindung zu Gronkh/Twitch, nur oeffentlich verfuegbare Inhalte).

- [ ] **Step 2: Commit**

```bash
git add README.md
git commit -m "README: Projekt, Installation und Updates dokumentieren"
```

---

### Task 7: Ende-zu-Ende auf dem AVD (nach Freigabe eines echten Releases)

**Files:** keine (nur Verifikation; `TODO.md`/`AGENTS.md` danach aktualisieren).

**Interfaces:** keine.

- [ ] **Step 1: Alte Version installieren**

`$env:JAVA_HOME` setzen, `.\gradlew.bat :app:assembleDebug --console=plain --no-daemon`, dann
`adb -s emulator-5554 install -r app\build\outputs\apk\debug\app-debug.apk`.

- [ ] **Step 2: Echtes Release erzeugen (nur nach ausdruecklicher Freigabe des Nutzers)**

`git tag -a v1.0.1 -m "Release v1.0.1"` + `git push origin v1.0.1`; warten bis der Run gruen ist (`gh run list`).

- [ ] **Step 3: Update-Flow pruefen**

App starten, warten bis das Icon erscheint (6h-Drossel greift nicht beim ersten Start), Icon per D-Pad oeffnen, Notizen sichten, „Installieren" → Fortschritt → System-Installer → bestaetigen. Erwartet: neue Version laeuft, `aapt dump badging` der installierten App zeigt `versionName='1.0.1'`.

- [ ] **Step 4: Negativfaelle**

Freigabe „Unbekannte Quellen" entziehen → Hinweis + „Einstellungen oeffnen"; Abbruch im System-Installer → „Abgebrochen"; Flugmodus an, App neu starten → kein Icon, kein Crash; installierte Version == latest → kein Icon.

- [ ] **Step 5: Doku nachziehen + Commit**

`TODO.md` (Erledigt-Abschnitt, Commit-Kette) und `AGENTS.md` (Update-Flow, Signatur-Hinweis) ergaenzen:
`git add TODO.md AGENTS.md && git commit -m "Docs: In-App-Update dokumentieren"`.
