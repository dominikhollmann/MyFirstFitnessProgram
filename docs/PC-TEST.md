# Android-App unter Windows testen

Die App läuft im Android-Emulator. Das Testgerät TrainingPixel hat einen eigenen Speicher. Es verwendet das Profil Pixel 7a mit Android 16 (API 36). Für GPS im Freien, das Verhalten von Headsets, Smartwatch und Besonderheiten anderer Android-Versionen bleiben Gerätetests sinnvoll.

## Start im eingerichteten Projekt

Für die bereits gebaute App im Projektverzeichnis auf **Training-PC.cmd** doppelklicken. Nach Quellcodeänderungen in PowerShell vom Projektverzeichnis aus neu bauen.

```powershell
.\tools\Start-Training.ps1 -Build
```

Der erste Start kann einige Minuten dauern. Weitere Starts ohne Codeänderungen funktionieren ohne `-Build`. Die Installation per Update behält die Daten im Emulator. Das Emulatorfenster zum Beenden schließen. Ausschließlich fiktive Testdaten verwenden.

## Automatisierte Bedienung

Codex kann den Emulator per Android Debug Bridge bedienen und die Android-Oberfläche prüfen. Es ist keine Anmeldung erforderlich. Im normalen ChatGPT-Chat besteht kein direkter Zugriff auf den PC.

```powershell
.\tools\Start-Training.ps1 -Headless -Build
.\tools\Test-Training.ps1 -Scenario Check
.\tools\Test-Training.ps1 -Scenario Discard
.\work\sdk\platform-tools\adb.exe -s emulator-5564 emu kill
```

Der Test Discard erwartet eine leere Historie und die Startseite. Er startet eine neue Aufzeichnung, bricht den ersten Verwerfversuch ab, verwirft nach erneuter Nachfrage und prüft den Verlauf. Mit einem über Drive übernommenen Plan mit Rumpftraining für heute prüft `-Scenario Previous` den Wechsel zum vorigen Abschnitt bei pausiertem Rumpftraining. Die Skripte verwenden nur den festen Emulator-Port 5564 und prüfen den Gerätenamen. Den Emulator vor einem Wechsel zwischen sichtbarer und unsichtbarer Ausführung beenden.

## Voraussetzungen bei Neueinrichtung

- Windows mit aktiver Hardwarevirtualisierung und Windows Hypervisor Platform
- Android SDK in `work/sdk` mit Build Tools 35.0.0, Plattform 36, platform-tools, cmdline-tools/latest, emulator und system-images;android-36;default;x86_64
- JDK 17 im Verzeichnis `work/jdk*` oder über JAVA_HOME
- AVD mit `avdmanager create avd -n TrainingPixel -d pixel_7a -k "system-images;android-36;default;x86_64"` anlegen. ANDROID_HOME auf work/sdk, ANDROID_USER_HOME auf work/android und ANDROID_AVD_HOME auf work/android/avd setzen, jeweils als absolute Pfade. Erforderliche SDK-Lizenzen bei der Installation prüfen.
- Lokale SDK-Dateien, Geräteabbilder und Testdaten bleiben außerhalb von Git.
