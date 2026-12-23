# MyFirstFitnessProgram

Native Android-App für Triathlon und Krafttraining. Ein Wettkampf ist optional. Die App hat keinen fest eingebauten Zielort und keinen voreingestellten persönlichen Trainingsplan.

## Ausprobieren

1. Im Reiter **Actions** einen erfolgreichen Android-Lauf öffnen. Das Artefakt **Training-debug** herunterladen und entpacken. Dies ist eine Entwicklungsversion mit lokal gespeicherten Daten. Eine Neuinstallation kann lokale Daten entfernen.
2. Unter **Heute → Plan und Datenaustausch** einen Beispielplan für den heutigen Tag ansehen oder einen eigenen [Plan importieren](docs/PLAN.md). Der Vorschlag wird erst nach Bestätigung aktiv.
3. Über **Freies Training** und die Wahl einer Sportart direkt starten. Im Kalender eine geplante Einheit antippen, um die Abschnitte anzusehen.
4. Zum Schluss **Training beenden → Speichern** wählen. Anstrengung und Beschwerden können auch später im Verlauf ergänzt werden.

## Entwicklung

Benötigt werden JDK 17, Android SDK Platform 36 und Build Tools 35.0.0. Android ab API 30. Das Ziel-SDK ist 36. Tests auf einem physischen Android-17-Gerät sind separat erforderlich.

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
```

Unter Linux und macOS stattdessen `./gradlew` verwenden. Die APK liegt danach unter `app/build/outputs/apk/debug/app-debug.apk`. Für reproduzierbare lokale Updates denselben Debug-Schlüssel aufbewahren. GitHub-Runner können bei unterschiedlichen Builds verschiedene Debug-Schlüssel verwenden.

## Repository und Datenschutz

GitHub Actions prüft Pull Requests gegen main und Pushes auf main. Nur künstliche Beispiele verwenden. Trainingsdateien, GPS-Daten, persönliche Pläne, Schlüssel, Konten und lokale SDK-Pfade gehören nicht ins Repository. Das Verzeichnis `private/` wird ignoriert. Datenexporte können sensible Informationen enthalten. Vor Weitergabe prüfen.

[Entwicklungsstand und Geräteprüfungen](docs/STATUS.md) · [Lizenz](LICENSE)
