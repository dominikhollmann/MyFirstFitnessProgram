# My TrAIner

Native Android-App für Triathlon und Krafttraining. Ein Wettkampf ist optional. Die App hat keinen fest eingebauten Zielort und keinen voreingestellten persönlichen Trainingsplan.

## Ausprobieren

1. [Training.apk herunterladen](https://github.com/dominikhollmann/MyFirstFitnessProgram/releases/latest/download/Training.apk) und unter Android installieren. Ältere Debug-Versionen haben eine andere Signatur. Ihre Deinstallation löscht die lokalen Daten.
2. Bei Bedarf unter **Coach** einen [Trainingsplan](docs/PLAN.md) vorschlagen lassen. Der Vorschlag wird erst nach Bestätigung aktiv.
3. Über **Freies Training** eine Sportart wählen. Im Kalender eine geplante Einheit antippen, um die Abschnitte anzusehen.
4. Zum Schluss **Training beenden → Speichern** wählen. Anstrengung und Beschwerden können auch später im Verlauf ergänzt werden.

## Persönlicher Coach

Unter **Coach** lassen sich Training und Wochenplanung im Chat besprechen. Der Coach benötigt einen eigenen privaten Dienst. Die [Einrichtung und Kostenkontrolle](docs/COACH.md) beschreiben den optionalen Zugang. Ohne Verbindung funktionieren die lokalen Trainingsfunktionen weiter.

## Bluetooth-Pulssensor

1. Pulsübertragung am Sensor aktivieren. Eine Testverbindung in nRF Connect vorher trennen. Die Kopplung mit Mi Fitness kann bestehen bleiben.
2. Unter **Heute → Pulssensor & Uhr** die Suche starten, die Android-Berechtigung erteilen und den Sensor auswählen. Sobald ein gültiger Wert in bpm erscheint, ist die Auswahl lokal gespeichert. Beim Wechsel auf ein anderes Handy oder nach einer Änderung der Bluetooth-Adresse erneut auswählen.
3. Bei neuen Einheiten wartet die App auf den eingerichteten Pulssensor und bei Outdoor-Training mit freigegebenem GPS auf eine aktuelle Position. Erst dann beginnen Trainingszeit, Abschnitt und Aufzeichnung. **Sofort starten** überspringt das Warten und lässt die Suche weiterlaufen. **Abbrechen** beendet die Vorbereitung ohne Eintrag. Nach Signalverlust läuft die Einheit weiter und die App versucht erneut, den Sensor zu erreichen. Bei manueller Pause werden keine Pulswerte gespeichert.

Für Abschnitte mit Zielpuls zeigt die App den Bereich an. Nach standardmäßig 15 Sekunden durchgehend außerhalb des Bereichs folgt ein Sprachhinweis. Die Verzögerung lässt sich unter **Pulssensor** anpassen oder abschalten. Der Verlauf zeigt Durchschnitt, Maximum, Messdauer und bei Zielvorgaben die Zeit darunter, darin und darüber. Längere Messlücken werden nicht aufgefüllt. Der Coach erhält die Zusammenfassung, keine einzelnen Pulswerte oder Bluetooth-Adressen.

## Trainingshinweise auf der Uhr

Unter **Heute → Pulssensor & Uhr** sind die Hinweise standardmäßig eingeschaltet. My TrAIner in Mi Fitness für App-Benachrichtigungen zulassen und **Testbenachrichtigung senden** wählen. Die Bestätigung am Handy zeigt den Versand an Android. Den Empfang auf der Uhr separat prüfen.

Der Kanal **Trainingshinweise für die Uhr** ist am Handy standardmäßig lautlos. Bei Start, Abschnittswechsel, Pause, Fortsetzung, Pulswarnung, Wendepunkt und Abschluss ersetzt eine neue Meldung die bisherige. Die laufende Anzeige und die Sprachansagen sind unabhängig davon. Die Uhr benötigt für diesen Weg das verbundene Handy.

## Darstellung

Auf Heute, Kalender und Statistik öffnet **HELL** oder **DUNKEL** oben rechts die Auswahl. **System** folgt der Android-Einstellung. **Hell** und **Dunkel** bleiben auch nach einem Neustart aktiv.

Der Kalender zeigt die Woche von Montag bis Sonntag. Die Gesamtdauer erscheint, wenn alle Abschnitte eine Zeitvorgabe haben. **Plan anpassen** öffnet den Coach.

## Datensicherung

Unter **Heute → Datensicherung** den Datenstand als einzelne `.mtrain`-Datei über den Android-Dateidialog sichern. Sie enthält auch GPS- und Pulsmesswerte, persönliche Angaben und Coach-Nachrichten. Die Datei ist unverschlüsselt. Nur an einem privaten Ort aufbewahren. Sicherungen aus Version 0.2.34 lassen sich weiterhin einlesen. Neue Sicherungen mit Pulsdaten benötigen die neue App-Version. Alte JSON-Exporte enthalten keinen vollständigen Datenstand und können nicht wiederhergestellt werden.

Offene Trainings vorher abschließen oder verwerfen. Vor dem Ersetzen Datum und Trainingsanzahl prüfen. Die Wiederherstellung ersetzt alle lokalen Trainingsdaten einschließlich Plänen, Tageschecks und Einstellungen. Eine Prüfsumme erkennt beschädigte Dateien. Nur eigene Sicherungen verwenden. Die Gerätekopplung bleibt lokal und der Budgetstand liegt beim Coach-Dienst. Auf einem neuen Gerät den Coach erneut verbinden.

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

GitHub Actions prüft Pull Requests gegen main und Pushes auf main. Nur künstliche Beispiele verwenden. Trainingsdateien, GPS-Daten, persönliche Pläne, Schlüssel, Konten und lokale SDK-Pfade gehören nicht ins Repository. Das Verzeichnis `private/` wird ignoriert. Sicherungsdateien enthalten sensible Informationen.

[Entwicklungsstand und Geräteprüfungen](docs/STATUS.md) · [Lizenz](LICENSE)
