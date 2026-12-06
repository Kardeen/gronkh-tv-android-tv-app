# Release-Workflow fuer Tags — Implementierungsplan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Bei Tag `v*` baut CI ein mit dem Debug-Key signiertes Release-APK und legt ein GitHub-Release mit APK-Asset an.

**Architecture:** Gradle liest `versionName`/`versionCode` aus Properties (Fallback: bisherige feste Werte) und bekommt eine optionale Release-Signing-Config aus Properties. Der Workflow setzt diese Properties aus Tag und Secrets, baut `assembleRelease` und veroeffentlicht das APK per `softprops/action-gh-release`.

**Tech Stack:** GitHub Actions (ubuntu-latest), Temurin JDK 21, Gradle 9.4.1, AGP 9.2.0, Kotlin 2.4.10.

**Spec:** `docs/superpowers/specs/2026-12-06-release-workflow-design.md`

## Global Constraints

- Signatur muss dem lokal installierten APK entsprechen: `~/.android/debug.keystore`, Alias `androiddebugkey`, Store-/Key-Passwort `android`.
- Version: Tag `v1.2.3` → `versionName "1.2.3"`; `versionCode` = `github.run_number`.
- Secrets: `ANDROID_KEYSTORE_BASE64` (Pflicht), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` (Defaults `android` / `androiddebugkey` / `android`).
- Lokale Builds muessen unveraendert bleiben: ohne Properties weiter `versionName "1.0.0"`, `versionCode 1`, unsignierter Release-Build.
- Kein adb, kein Store, kein AAB.

## Review Focus

1. Fehlendes `ANDROID_KEYSTORE_BASE64` → Workflow bricht mit klarer Meldung ab, kein unsignierter Release.
2. `versionCode` steigt bei jedem Release (Run-Nummer) → Update ueber bestehende Installation akzeptiert.
3. Pre-Release-Tag (`v1.1.0-beta1`) → Release wird als Pre-Release markiert.
4. Manueller Start mit Tag → baut genau den Tag-Commit, nicht den Branch-Kopf.
5. APK-Asset heisst `gronkh-tv-<tag>.apk` und ist mit dem Debug-Key verifizierbar.

---

### Task 1: Version und Signing aus Gradle-Properties

**Files:**
- Modify: `app/build.gradle.kts`

**Interfaces:**
- Consumes: nichts.
- Produces: Gradle-Properties `appVersionName`, `appVersionCode`, `releaseKeystoreFile`, `releaseKeystorePassword`, `releaseKeyAlias`, `releaseKeyPassword`; Signing-Config `release`; Ausgabe `app/build/outputs/apk/release/app-release.apk`.

- [ ] **Step 1: Properties und Signing einbauen**

Oberhalb von `android { ... }` (nach dem `plugins`-Block):

```kotlin
// Version und Signing fuer CI-Release-Builds kommen als Gradle-Properties.
// Ohne Properties bleibt es bei den bisherigen Werten und einem
// unsignierten Release-Build (lokaler Default).
val appVersionName: String = providers.gradleProperty("appVersionName").orNull ?: "1.0.0"
val appVersionCode: Int = providers.gradleProperty("appVersionCode").orNull?.toIntOrNull() ?: 1
val releaseKeystoreFile: String? = providers.gradleProperty("releaseKeystoreFile").orNull
```

In `defaultConfig` die festen Werte ersetzen:

```kotlin
versionCode = appVersionCode
versionName = appVersionName
```

Zwischen `defaultConfig` und `buildTypes`:

```kotlin
signingConfigs {
    if (releaseKeystoreFile != null) {
        create("release") {
            storeFile = file(releaseKeystoreFile)
            storePassword = providers.gradleProperty("releaseKeystorePassword").get()
            keyAlias = providers.gradleProperty("releaseKeyAlias").get()
            keyPassword = providers.gradleProperty("releaseKeyPassword").get()
        }
    }
}
```

In `buildTypes.release` als erste Zeile:

```kotlin
if (releaseKeystoreFile != null) signingConfig = signingConfigs.getByName("release")
```

- [ ] **Step 2: Release-Build lokal mit Signing verifizieren**

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-25.0.4.101-hotspot"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
.\gradlew.bat :app:assembleRelease --console=plain --no-daemon `
  -PappVersionName=9.9.9 -PappVersionCode=999 `
  -PreleaseKeystoreFile="$env:USERPROFILE\.android\debug.keystore" `
  -PreleaseKeystorePassword=android -PreleaseKeyAlias=androiddebugkey -PreleaseKeyPassword=android
& "$env:LOCALAPPDATA\Android\Sdk\build-tools\36.1.0\apksigner.bat" verify --print-certs app\build\outputs\apk\release\app-release.apk
```

Erwartet: `BUILD SUCCESSFUL` und `Signer #1 certificate DN: CN=Android Debug, O=Android, C=US`.

- [ ] **Step 3: Ohne Properties weiterhin baubar**

```powershell
.\gradlew.bat :app:assembleDebug --console=plain --no-daemon
```

Erwartet: `BUILD SUCCESSFUL` (Debug unveraendert).

- [ ] **Step 4: Commit**

```bash
git add app/build.gradle.kts
git commit -m "Build: Version und Release-Signing aus Properties"
```

---

### Task 2: Workflow-Datei

**Files:**
- Create: `.github/workflows/release.yml`

**Interfaces:**
- Consumes: Properties aus Task 1, Secrets aus Global Constraints.
- Produces: GitHub-Release mit Asset `gronkh-tv-<tag>.apk`.

- [ ] **Step 1: Workflow anlegen**

```yaml
name: Release

on:
  push:
    tags:
      - 'v*'
  workflow_dispatch:
    inputs:
      tag:
        description: 'Release-Tag (z. B. v1.0.0)'
        required: true
        type: string

permissions:
  contents: write

jobs:
  release:
    runs-on: ubuntu-latest
    steps:
      - name: Checkout
        uses: actions/checkout@v4
        with:
          fetch-depth: 0
          ref: ${{ github.event_name == 'workflow_dispatch' && inputs.tag || github.ref }}

      - name: JDK 21
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '21'

      - name: Gradle-Cache
        uses: gradle/actions/setup-gradle@v4

      - name: Android SDK
        uses: android-actions/setup-android@v3

      - name: Version aus Tag
        id: version
        shell: bash
        run: |
          set -euo pipefail
          if [[ "${{ github.event_name }}" == "workflow_dispatch" ]]; then
            TAG="${{ inputs.tag }}"
          else
            TAG="${GITHUB_REF_NAME}"
          fi
          VERSION="${TAG#v}"
          echo "tag=$TAG" >> "$GITHUB_OUTPUT"
          echo "version=$VERSION" >> "$GITHUB_OUTPUT"
          if [[ "$VERSION" == *-* ]]; then
            echo "prerelease=true" >> "$GITHUB_OUTPUT"
          else
            echo "prerelease=false" >> "$GITHUB_OUTPUT"
          fi

      - name: Keystore bereitstellen
        shell: bash
        env:
          KEYSTORE_BASE64: ${{ secrets.ANDROID_KEYSTORE_BASE64 }}
        run: |
          set -euo pipefail
          if [[ -z "${KEYSTORE_BASE64:-}" ]]; then
            echo "::error::Secret ANDROID_KEYSTORE_BASE64 fehlt (Base64 des debug.keystore)."
            exit 1
          fi
          printf '%s' "$KEYSTORE_BASE64" | base64 -d > "$RUNNER_TEMP/release.keystore"

      - name: Release bauen
        shell: bash
        env:
          STORE_PASSWORD: ${{ secrets.ANDROID_KEYSTORE_PASSWORD || 'android' }}
          KEY_ALIAS: ${{ secrets.ANDROID_KEY_ALIAS || 'androiddebugkey' }}
          KEY_PASSWORD: ${{ secrets.ANDROID_KEY_PASSWORD || 'android' }}
        run: |
          set -euo pipefail
          chmod +x gradlew
          ./gradlew :app:assembleRelease --no-daemon \
            -PappVersionName="${{ steps.version.outputs.version }}" \
            -PappVersionCode="${{ github.run_number }}" \
            -PreleaseKeystoreFile="$RUNNER_TEMP/release.keystore" \
            -PreleaseKeystorePassword="$STORE_PASSWORD" \
            -PreleaseKeyAlias="$KEY_ALIAS" \
            -PreleaseKeyPassword="$KEY_PASSWORD"

      - name: APK benennen
        shell: bash
        run: |
          cp app/build/outputs/apk/release/app-release.apk \
             "gronkh-tv-${{ steps.version.outputs.tag }}.apk"

      - name: Release anlegen
        uses: softprops/action-gh-release@v2
        with:
          tag_name: ${{ steps.version.outputs.tag }}
          name: ${{ steps.version.outputs.tag }}
          files: gronkh-tv-${{ steps.version.outputs.tag }}.apk
          generate_release_notes: true
          prerelease: ${{ steps.version.outputs.prerelease == 'true' }}
```

- [ ] **Step 2: YAML parsen**

```powershell
python -c "import yaml,io; d=yaml.safe_load(io.open(r'.github/workflows/release.yml',encoding='utf-8')); print(sorted(d['jobs']['release']['steps'][0].keys()))"
```

Erwartet: `['name', 'uses', 'with']`.

- [ ] **Step 3: Lokal dieselben Property-Aufrufe pruefen**

Den `assembleRelease`-Aufruf aus Task 1 Step 2 mit `appVersionName=1.0.0` wiederholen.

Erwartet: `BUILD SUCCESSFUL`.

- [ ] **Step 4: Commit**

```bash
git add .github/workflows/release.yml
git commit -m "CI: Release-Workflow fuer Tags v*"
```

---

### Task 3: Secrets und erstes Release

**Files:**
- Create: temporaer `%TEMP%\gronkh-debug-keystore.b64` (nicht im Repo).

**Interfaces:**
- Consumes: Workflow aus Task 2.
- Produces: Release `v1.0.0` mit Asset `gronkh-tv-v1.0.0.apk`.

- [ ] **Step 1: Keystore als Base64 ablegen**

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\.android\debug.keystore")) |
  Set-Content -NoNewline "$env:TEMP\gronkh-debug-keystore.b64"
(Get-Content "$env:TEMP\gronkh-debug-keystore.b64").Length
```

Erwartet: ca. 3500 Zeichen. Inhalt **nicht** in den Chat oder ins Repo schreiben.

- [ ] **Step 2: Secret im Repo anlegen (menschlicher Schritt)**

GitHub → Settings → Secrets and variables → Actions → New repository secret:
`ANDROID_KEYSTORE_BASE64` = Inhalt der Datei. Die drei weiteren Secrets sind optional (Defaults greifen).

- [ ] **Step 3: Tag setzen und pushen**

```bash
git tag v1.0.0
git push origin v1.0.0
```

- [ ] **Step 4: Run und Release verifizieren**

```powershell
Start-Sleep -Seconds 60
$rel = Invoke-RestMethod "https://api.github.com/repos/Kardeen/gronkh-tv-android-tv-app/releases/latest" -Headers @{ 'User-Agent'='oc' }
$rel.tag_name
$rel.assets | ForEach-Object { "$($_.name) $($_.size)" }
```

Erwartet: `v1.0.0` und Asset `gronkh-tv-v1.0.0.apk`. Falls der Run noch laeuft, URL aus der Fehlermeldung pruefen (`actions/runs`).

- [ ] **Step 5: APK pruefen**

```powershell
Invoke-WebRequest $rel.assets[0].browser_download_url -OutFile "$env:TEMP\release.apk"
& "$env:LOCALAPPDATA\Android\Sdk\build-tools\36.1.0\apksigner.bat" verify --print-certs "$env:TEMP\release.apk"
& "$env:LOCALAPPDATA\Android\Sdk\build-tools\36.1.0\aapt.exe" dump badging "$env:TEMP\release.apk" | Select-String "versionName|versionCode"
```

Erwartet: `CN=Android Debug`, `versionName='1.0.0'`, `versionCode='<run-number>'`.

- [ ] **Step 6: Ergebnis in TODO.md notieren und committen**

```bash
git add TODO.md
git commit -m "TODO: Release-Workflow dokumentieren"
git push origin main
```
