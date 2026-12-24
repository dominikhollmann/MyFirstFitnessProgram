# My TrAIner

Native Android-App für Triathlon und Krafttraining. Ein Wettkampf ist optional. Die App hat keinen fest eingebauten Zielort und keinen voreingestellten persönlichen Trainingsplan.

## Ausprobieren

1. [Training.apk herunterladen](https://github.com/dominikhollmann/MyFirstFitnessProgram/releases/latest/download/Training.apk) und unter Android installieren. Ältere Debug-Versionen haben eine andere Signatur. Ihre Deinstallation löscht die lokalen Daten. Der JSON-Export für ChatGPT ist keine wiederherstellbare Datensicherung.
2. Unter **Heute → Plan und Datenaustausch** einen Beispielplan für den heutigen Tag ansehen oder einen eigenen [Plan importieren](docs/PLAN.md). Der Vorschlag wird erst nach Bestätigung aktiv.
3. Über **Freies Training** und die Wahl einer Sportart direkt starten. Im Kalender eine geplante Einheit antippen, um die Abschnitte anzusehen.
4. Zum Schluss **Training beenden → Speichern** wählen. Anstrengung und Beschwerden können auch später im Verlauf ergänzt werden.

## Persönlicher Coach

Unter **Coach** lassen sich Training und Wochenplanung im Chat besprechen. Der Coach benötigt einen eigenen privaten Dienst. Die [Einrichtung und Kostenkontrolle](docs/COACH.md) beschreiben den optionalen Zugang. Ohne Verbindung funktionieren die lokalen Trainingsfunktionen und der bisherige Planaustausch weiter.

## Darstellung

Auf Heute, Kalender und Statistik öffnet **HELL** oder **DUNKEL** oben rechts die Auswahl. **System** folgt der Android-Einstellung. **Hell** und **Dunkel** bleiben auch nach einem Neustart aktiv.

Der Kalender zeigt die Woche von Montag bis Sonntag. Die Gesamtdauer erscheint, wenn alle Abschnitte eine Zeitvorgabe haben. **Plan anpassen** öffnet den Coach. **Heute → Plan und Datenaustausch** öffnet den manuellen Import.

## Entwicklung

Benötigt werden JDK 17, Android SDK Platform 36 und Build Tools 35.0.0. Android ab API 30. Das Ziel-SDK ist 36. Tests auf einem physischen Android-17-Gerät sind separat erforderlich.

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
```

Unter Linux und macOS stattdessen `./gradlew` verwenden. Die lokale Debug-APK liegt unter `app/build/outputs/apk/debug/app-debug.apk`. Sie nutzt einen separaten Debug-Schlüssel und prüft keine Updates.

Für Tests unter Windows gibt es ein [lokales virtuelles Pixel und automatisierte Bedienungstests](docs/PC-TEST.md).

## Updates

Die Release-App fragt beim Start die neueste öffentliche Version über die GitHub-API ab. GitHub sieht dabei die IP-Adresse. Trainingsdaten werden nicht übertragen. Ohne Internet bleibt die App nutzbar. Unter **Heute** erscheint bei verfügbarer Aktualisierung außerhalb einer Aufzeichnung ein Hinweis. Nach dem Antippen gegebenenfalls die Installation aus dieser Quelle erlauben und den Android-Dialog bestätigen. Die App prüft Dateigröße, SHA-256, Paketname, Versionsnummer und Signatur.

Der Workflow Android verwendet seine fortlaufende Laufnummer als versionCode und als letzte Stelle der Version. Diese Nummer muss bei einem Workflowwechsel weiter steigen. Pull Requests bauen eine unsignierte Prüfdatei. Nur erfolgreiche Läufe auf main veröffentlichen Training.apk als GitHub Release. Ein manueller Start auf main erzeugt eine neue Version. Der Signierjob nutzt ausschließlich die GitHub-Umgebung android-signing mit den Secrets ANDROID_KEYSTORE (Base64-PKCS12, Alias training) und ANDROID_STORE_PASSWORD. Die Umgebung auf den Branch main beschränken. Für Updates denselben Schlüssel sichern und bei Bedarf wiederherstellen.

## Repository und Datenschutz

GitHub Actions prüft Pull Requests gegen main und Pushes auf main. Nur künstliche Beispiele verwenden. Trainingsdateien, GPS-Daten, persönliche Pläne, Schlüssel, Konten und lokale SDK-Pfade gehören nicht ins Repository. Das Verzeichnis `private/` wird ignoriert. Datenexporte können sensible Informationen enthalten. Vor Weitergabe prüfen.

[Entwicklungsstand und Geräteprüfungen](docs/STATUS.md) · [Lizenz](LICENSE)
