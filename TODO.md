# TODO / Übergabe — Videothek

Stand: 22.10.2026

## Aktueller Git-Stand

- Basis: `8f0510d` (Videothek-Feature)
- `cc45e3d` — Grid: Scroll-Reset bei Filterwechsel und Fokus-Ziel
- `efb7e33` — Videothek: Filter-Layout, Zustand und Login-Hinweis fixen
- Dieser Commit — TODO/Übergabe
- Arbeitsbaum sauber; Build erfolgreich.
- **Push-Status:** Die beiden Fix-Commits und dieser TODO-Commit sind lokal; `origin/main` ist noch nicht aktualisiert. Vor dem Rechnerwechsel zuerst `git push origin main` (GitHub-/Keychain-Anmeldung ggf. bestätigen).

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

## Offen

- [ ] **Login auf dem Emulator durchführen** (Home → Anmelden) und danach die Geschaut-Filter testen:
  - [ ] `Teilweise` → API-Flag `exclude_partially_watched`; Anzahl/Ergebnisse prüfen.
  - [ ] `Komplett` → API-Flag `exclude_fully_watched`; Anzahl/Ergebnisse prüfen.
  - [ ] Prüfen, dass die Buttons nach dem Login fokussierbar/aktiv sind und nach Logout wieder gesperrt werden.
  - [ ] Prüfen, dass ein gesetzter Geschaut-Filter beim Logout auf `Nein` zurückgesetzt wird.
- [ ] Nach Login prüfen, ob Filter + Sortierung beim Wechsel Videothek → Detail → Zurück weiterhin korrekt sind.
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
  - Filterleiste, Datumseditor, Validierung, Login-Hinweis, Fokus-Bridge.
- `app/src/main/java/dev/hans/gronkhtv/ui/components/PaginatedVideoGrid.kt`
  - Scroll-Reset, Fokus-Ziel für die Filterleiste.
- `app/src/main/java/dev/hans/gronkhtv/AppRoot.kt`
  - `SaveableStateHolder` für den Videothek-Zustand; `loggedIn` an den Screen.
- `app/src/main/java/dev/hans/gronkhtv/data/AuthStore.kt`
  - Session/Cookies; Grundlage für die Geschaut-Filter.
- `app/src/main/java/dev/hans/gronkhtv/data/api/GronkhApi.kt`
  - `videothekSearch(...)`, `tags()`.

## Bekannte Randbedingungen

- Emulator `GTV`: 1920×1080 @ 320 dpi ⇒ 960×540 dp. UI-Tests immer in diesem Kontext.
- AVD mit Software-GPU starten, falls der Host-GPU-Modus abstürzt:
  `-gpu swiftshader_indirect -memory 4096`.
- Ohne Login liefert die API trotz gesetzter Watch-Flags weiterhin 782 Videos; das ist erwartet.
- Einseitige Zeiträume sind nicht wirksam; beide Grenzen (`Von` und `Bis`) müssen gesetzt sein.
- `Von > Bis` wird lokal abgefangen und nicht an den Server geschickt.
