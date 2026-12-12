# HEXENWERK – M300 Edition 0.1.0

Android-Quellcode-Entwurf auf Basis von FM1 Droid 0.3.0 (criapix, MIT; Original-Lizenz in LICENSE). Kein fertiges APK in diesem Archiv. Die JNI-Namen, die Rust-Audio-Engine und das originale FM1-Panel bleiben erhalten. Die separate App-ID `org.hexenwerk.fm1` erlaubt eine parallele Installation neben FM1 Droid. Firmware und Presets werden nicht automatisch aus der Original-App übernommen.

## APK bauen – empfohlen: GitHub Actions

1. ZIP vollständig entpacken. In GitHub ein eigenes leeres Repository erstellen (privat oder öffentlich, nach Wunsch).
2. Mit Git für Windows im entpackten Ordner ein Terminal öffnen. Die folgenden Befehle verwenden; `DEIN-NAME` und `DEIN-REPO` ersetzen. Die Dateien in `.github` müssen enthalten sein.

```powershell
git init -b main
git add .
git commit -m "HEXENWERK 0.1"
git remote add origin https://github.com/DEIN-NAME/DEIN-REPO.git
git push -u origin main
```

3. Auf GitHub im Repository „Actions“ → „HEXENWERK APK“ öffnen. Der Push startet den Build, alternativ „Run workflow“. Das Workflow lädt das fehlende Emulator-Submodul aus dem exakten Upstream-Stand nach, richtet Java 17, Android SDK/NDK und Rust ein und versucht Unit-Tests und Debug-Build.
4. Nur bei erfolgreichem Build: Unter „Artifacts“ `HEXENWERK-0.1.0-APK` herunterladen und entpacken. Die Datei `HEXENWERK-0.1.0.apk` auf den M300 kopieren und öffnen. Android kann eine Freigabe zur Installation aus dieser Quelle verlangen. Keine Original-App deinstallieren.

Der Workflow verwendet den normalen temporären Debug-Signaturschlüssel des Runners. Für Updates, die bestehende Daten behalten, wird später ein dauerhaft identischer Signaturschlüssel benötigt; ein späterer CI-Build kann sonst nicht über die vorhandene App installiert werden. Vor einer Deinstallation Firmware/Presets sichern. Der Workflow ist hier nicht ausgeführt worden.

## Alternativ lokal unter Windows

Android Studio / SDK 36, NDK 30.0.16248370, Java 17, Rust, Git, cargo-ndk und C++ Build Tools installieren (siehe Original `docs/NOTES.md`). Android SDK in `local.properties` angeben bzw. ANDROID_HOME setzen. Dann im Projektordner:

```powershell
powershell -ExecutionPolicy Bypass -File tools/restore-emulator.ps1
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk --locked
. .\tools\vsenv.ps1
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`. Das Emulator-Submodul fehlt im ursprünglichen GitHub-ZIP; das Skript holt die beim Originalprojekt festgelegte Revision nach. Internetzugang ist beim Build notwendig.

## Bedienung (vorgeschlagenes Standardprofil)

| Gamepad | Steuerungsmodus | Klaviaturmodus |
|---|---|---|
| Y / B / A / X | FM1-Matrix-ID 6 / 7 / 8 / 9 | C / D / E / F |
| L1 / R1 | FX / SCL | G / A |
| L2 / R2 | vorheriger / nächster Encoder | Oktave runter / hoch |
| D-Pad links / rechts | Encoder auswählen | H / Cis (höhere Lage) |
| D-Pad oben / unten | Encoder + / − | C / D (höhere Lage) |
| Stick links vertikal / horizontal | gewählter Encoder / nächster | ebenso |
| Stick rechts vertikal / horizontal | dritter / vierter Encoder | ebenso |
| Start | FM1 PLAY-Taste (je nach Firmware) | ebenso |
| Select | zwischen Steuerung und Klaviatur umschalten | ebenso |
| L3 / R3 | Firmware / Mapping öffnen | ebenso |

Die sieben Encoder werden zyklisch adressiert. Standard: KNOB 1 bis KNOB 4. Stick hoch/rechts erhöht, runter/links verringert. Die Geschwindigkeit hängt von der Auslenkung ab. Gamepad-Learn und direktes Mapping sind für Y/B/A/X/L1/R1/Start verfügbar, werden gespeichert und gelten im Steuerungsmodus. Die übrigen Funktionen sind fest belegt. Menü- und Firmware-Navigation erfolgt in dieser Version per Touch. Je nach Controller können die Android-Button-Codes von der Beschriftung abweichen; Mapping erlaubt Korrektur der sieben Tasten.

## Firmwares

„Firmware“ → Installiert / Entdecken / Updates. Entdecken lädt den bereits im Original verwendeten FM1-Emu-Katalog und installiert nach Auswahl ein `.fwsc`-Paket. Native.probe validiert das Format wie in FM1 Droid. Manuelle `.fwsc`-Importe aus dem vorhandenen Firmware-Pack bleiben möglich. Der Update-Tab vergleicht ausschließlich Versionsangaben von Kataloginstallationen (kein semantischer Versionsvergleich; eine abweichende Katalogversion ist nicht zwingend neuer). Alte Installationen werden nicht automatisch überschrieben oder entfernt; Presets werden nicht zwischen Paket-IDs migriert. Der Katalog ist nicht offline verfügbar, lokal installierte Firmware schon. Nicht jede Firmware verwendet PLAY gleich, daher keine pauschale Play/Pause-LED.

## Teststand

Die reine Kotlin-StickRepeat-Logik wurde lokal kompiliert und mit Deadzone, Geschwindigkeit, Vorzeichen und Neutralstellung getestet. Die neuen Android-Komponenten, der APK-Build, die Firmware-Netzwerkfunktion und das Gamepad am M300 sind noch nicht getestet. In der Erstellungsumgebung fehlen Android SDK/NDK und Rust sowie Netzwerkzugriff für GitHub. Kein Versprechen einer erfolgreichen Kompilierung oder Lauffähigkeit bis zum echten Build und Gerätetest.

Empfohlener erster Gerätetest: parallel installieren, eine bekannte Firmware laden, Controller verbinden, Y/B/A/X und Stickrichtungen testen, Select und Start prüfen, Controller bei gehaltener Note trennen und sicherstellen, dass nichts hängen bleibt. Anschließend Mapping speichern, App neu öffnen, Online-Katalog und Downloads testen. Gleichzeitige Eingaben über Touch/MIDI/Gamepad sind nicht gesondert getestet.
