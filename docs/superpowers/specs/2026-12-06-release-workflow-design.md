# Release-Workflow (GitHub Actions) — Design

Stand: 06.12.2026

## Ziel

Bei jedem neuen Tag `v*` baut GitHub Actions ein Release-APK und legt automatisch
ein GitHub-Release mit der APK als Asset an. Der Tag-Name ist die Version.

## Warum

Bisher entsteht das APK nur lokal (`gradlew :app:assembleDebug`) und wird per adb
auf Fire TV/AVD geschoben. Mit Tags soll ein verteilbares, reproduzierbar
signiertes APK entstehen.

## Nicht-Ziele

- Kein automatischer Upload auf Fire TV / kein adb im Workflow.
- Keine Play-Store-Veröffentlichung, kein AAB.
- Kein Umbau der App-Architektur, keine Aenderung an Compose/UI.

## Einschraenkungen

- GitHub-Runner sind fluechtig: ein frisch generierter Debug-Key wäre bei jedem
  Lauf anders → `adb install -r` schlaegt fehl (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`).
- Das lokal installierte APK ist mit `~/.android/debug.keystore` signiert
  (`androiddebugkey` / Passwort `android`).
- `versionCode`/`versionName` stehen heute fest auf `1` / `"1.0.0"`.

## Approaches (Signatur)

1. **Vorhandener Debug-Keystore als Secret (gewaehlt).** Base64 des lokalen
   `debug.keystore` als GitHub-Secret; Release-Build signiert damit. Gleiche
   Signatur wie die bestehende TV-Installation → Updates ohne Deinstallieren.
2. Neuer Release-Keystore als Secret. Sauber getrennt, aber einmaliges
   Deinstallieren auf allen Geraeten (App-Daten weg).
3. Unsigned/CI-Debug. Jede Release-Signatur anders → unbrauchbar fuer Updates.

## Entscheidungen

- Trigger: `push` auf Tags `v*`; zusaetzlich `workflow_dispatch` mit Tag-Eingabe
  fuer Nachbauten.
- Signing: `android.injected.signing.store.file|store.password|key.alias|key.password`
  via Gradle-Properties aus Secrets; Secrets:
  `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD` (Default `android`),
  `ANDROID_KEY_ALIAS` (Default `androiddebugkey`), `ANDROID_KEY_PASSWORD`
  (Default `android`).
- Version aus dem Tag: `v1.2.3` → `versionName=1.2.3`; `versionCode` =
  `github.run_number` (monoton). `app/build.gradle.kts` liest die Werte aus
  Gradle-Properties mit den bisherigen Werten als Fallback.
- Release: Name = Tag, Notes automatisch (`generate_release_notes`), APK als
  Asset `gronkh-tv-<tag>.apk`; `--prerelease` wenn Tag `-` enthaelt (z. B.
  `v1.3.0-beta1`).
- Jobs: `ubuntu-latest`, Temurin JDK 21, Gradle-Cache, `sdkmanager`-Lizenz +
  Plattform fuer `compileSdk` installieren, `assembleRelease`, Artefakt +
  Release-Asset hochladen.

## Dem Builder ueberlassen

- Exakte Build-Tools-/Plattform-Version fuer `sdkmanager`.
- Ob `gradle/actions/setup-gradle` oder reiner `gradlew`-Aufruf (Cache).
- Umgang mit fehlenden Secrets (Workflow soll mit klarer Meldung abbrechen).

## Verifikation

- `act`/lokaler Trockenlauf nicht zwingend: YAML-Syntax pruefen, Build lokal mit
  denselben `-P`-Properties und injiziertem Signing bauen und das APK mit
  `apksigner verify --print-certs` gegen den Debug-Key pruefen.
- Erstes echtes Release: Tag `v1.0.0` pushen, Release und APK-Download pruefen.
