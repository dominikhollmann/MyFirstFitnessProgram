# My TrAIner

Native Android-App für Triathlon und Krafttraining. Ein Wettkampf ist optional. Die App hat keinen fest eingebauten Zielort und keinen voreingestellten persönlichen Trainingsplan.

## Ausprobieren

1. [Training.apk herunterladen](https://github.com/dominikhollmann/MyFirstFitnessProgram/releases/latest/download/Training.apk) und unter Android installieren. Ältere Debug-Versionen haben eine andere Signatur. Ihre Deinstallation löscht die lokalen Daten.
2. Bei Bedarf unter **Plan → Coach öffnen** einen [Trainingsplan](docs/PLAN.md) vorschlagen lassen. Der Vorschlag wird erst nach Bestätigung aktiv.
3. Über **Freies Training** eine Sportart wählen. Im Kalender eine geplante Einheit antippen, um die Abschnitte anzusehen.
4. Zum Schluss **Training beenden → Speichern** wählen. Anstrengung und Beschwerden können auch später im Verlauf ergänzt werden.

## Persönlicher Coach

Unter **Plan → Coach öffnen** lassen sich Training und Wochenplanung im Chat besprechen. Der Coach benötigt einen eigenen privaten Dienst. Die [Einrichtung und Kostenkontrolle](docs/COACH.md) beschreiben den optionalen Zugang. Ohne Verbindung funktionieren die lokalen Trainingsfunktionen weiter.

## Freie Übungen und strukturierte Vorschläge

ChatGPT und die manuelle Vorschau verwenden ausschließlich **Version 2**. Übungsbeschreibungen stehen zentral in der Bibliothek. Für kombinierte Sportarten eine Einheit mit mehreren Blöcken erstellen. Nach jedem Block läuft die Wechselzeit, bis du die nächste Sportart bestätigst. Bei einem Triathlon erst nach dem Schwimmen den Wechsel starten und die Schwimmwerte am Ende ergänzen. Bei einem einzelnen Schwimmblock genügt „Als erledigt markieren“.

Je Abschnitt kann ein Pulsbereich, Geschwindigkeitsbereich, Pace-Bereich oder eine subjektive Intensität vorgegeben werden. Für Live-Tempo ist GPS nötig. Im Wasser sind die Vorgaben nur zum Nachlesen bestimmt.

Unter **Freies Training → Übungsbibliothek** nach Name, Bereich oder Ausrüstung suchen. Die Übung öffnen, Ziel anpassen und hinzufügen. Für mehrere Übungen kann die Pause eingestellt werden. Ein Tipp auf eine ausgewählte Übung mit × entfernt sie. Die Bibliothek zeigt die letzten tatsächlichen Leistungen. Der direkte Start einer Sportart bleibt möglich.

**Plan → ChatGPT-Vorschlag prüfen** zeigt den aktuellen Planstand und auf Wunsch die IDs. Für einen Vorschlag die [Projektanweisungen](chatgpt-project/Projektanweisungen.md) und die [Formatbeschreibung](chatgpt-project/Datenformat.md) verwenden. Die [Beispiele](chatgpt-project/beispiele.json) sind synthetisch. Vor einem Test Datum und basis anpassen. Nur das JSON einfügen, die Vorschau prüfen und bestätigen. Eine Datensicherung ist kein Planvorschlag.

ChatGPT prüft vor dem Schreiben den Vorschlag mit Python 3 und der Standardbibliothek. Verwende für die lokale Prüfung nur temporäre Dateien außerhalb des Repositorys. Die Trainingsdaten stammen aus dem gleichnamigen Drive-Dokument. Die Prüfung verändert keine Dateien.

```sh
python chatgpt-project/validate.py aenderungen.json --daten trainingsdaten.json
python chatgpt-project/validate.py chatgpt-project/beispiele.json --nur-format
python -B -m unittest discover -s chatgpt-project
```

## Optionaler Google-Drive-Abgleich

Unter **Plan → Google Drive verbinden** kann die App zwei private Dokumente mit dem ChatGPT-Projekt austauschen. Die Ausgabe enthält auch freie Notizen und den Knieverlauf. Geprüfte Änderungen aus dem Plandokument werden automatisch übernommen. Bei aktivem Drive-Abgleich pausiert der bisherige automatische API-Wochenrückblick. Voraussetzung ist ein eingerichteter Android-OAuth-Client. [Google einrichten, Datenumfang und Praxistest](docs/GOOGLE-DRIVE.md).

## Bluetooth-Pulssensor

1. Brustgurt anlegen oder die Bluetooth-LE-Pulsübertragung am Sensor aktivieren. Das Gerät muss den Heart Rate Service (0x180D) mit Heart Rate Measurement (0x2A37) anbieten.
2. Unter **Einstellungen → Pulssensor** die Suche starten, die Android-Berechtigung erteilen und den Sensor auswählen. Sobald ein gültiger Wert in bpm erscheint, ist die Auswahl lokal gespeichert. Beim Wechsel auf ein anderes Handy oder nach einer Änderung der Bluetooth-Adresse erneut auswählen.
3. Bei neuen Einheiten wartet die App auf den eingerichteten Pulssensor und bei Outdoor-Training mit freigegebenem GPS auf eine aktuelle Position. Erst dann beginnen Trainingszeit, Abschnitt und Aufzeichnung. **Sofort starten** überspringt das Warten und lässt die Suche weiterlaufen. **Abbrechen** beendet die Vorbereitung ohne Eintrag. Nach Signalverlust läuft die Einheit weiter und die App versucht erneut, den Sensor zu erreichen. Nach zehn Sekunden ohne Messwert meldet die App den Ausfall und später den erneuten Empfang per Sprache. Bei manueller Pause werden keine Pulswerte gespeichert.

Für Abschnitte mit Zielpuls zeigt die App den Bereich an. Nach standardmäßig 15 Sekunden durchgehend außerhalb des Bereichs folgt ein Sprachhinweis. Die Verzögerung lässt sich unter **Pulssensor** anpassen oder abschalten. Der Verlauf zeigt Durchschnitt, Maximum, Messdauer und bei Zielvorgaben die Zeit darunter, darin und darüber. Längere Messlücken werden nicht aufgefüllt. Der Coach erhält die Zusammenfassung, keine einzelnen Pulswerte oder Bluetooth-Adressen.

## Schwimmen

Vor dem Training unter **Heute → Training ansehen** den Ablauf mit Bahnen und Pausen lesen. Beim Vereinstraining reicht der Termin. Am Becken bleibt das Handy in der Tasche. Nachher **Als erledigt markieren** wählen und mit oder ohne Zeit, Meter, Belastung, Knieangabe und Notiz speichern. Für ungeplantes Schwimmen **Einheit nachtragen** verwenden. Im Verlauf lassen sich Angaben nachholen.

## Einstellungen

Das Zahnrad oben rechts öffnet die Einstellungen. Unter **Morgenbericht** lassen sich die Benachrichtigung ein- und ausschalten und zwei Uhrzeiten festlegen, eine für Montag bis Freitag und eine für das Wochenende. Beim Ausschalten bleiben beide Zeiten gespeichert. Erinnerungen an einzelne Trainings bleiben unabhängig davon aktiv. Den Bericht mit Packliste und Tagescheck öffnest du weiterhin unter **Heute**.

Unter **Darstellung** wählst du den Farbmodus. **System** folgt der Android-Einstellung. **Hell** und **Dunkel** bleiben auch nach einem Neustart aktiv.

## Kalender

Die Agenda gruppiert geplante und aufgezeichnete Einheiten nach Datum. Tippe auf den Monat für die Datumsauswahl, auf **Heute** zum Zurückspringen oder auf **+** unter dem Datum zum Nachtragen. Das Stiftsymbol öffnet den Coach.

Erledigte Einheiten zeigen Haken und Ist-Dauer. Für offene Einheiten werden Zeiten einschließlich Pausen addiert. **ca.** kennzeichnet reine Anzeigeschätzungen mit drei Sekunden pro Wiederholung und, falls keine Geschwindigkeit vorgegeben ist, 7 min/km beim Laufen, 20 km/h beim Radfahren, 2:30 min/100 m beim Schwimmen und 4,5 km/h beim Wandern. Die Schätzung beeinflusst weder Training noch Auswertung.

## Datensicherung

Unter **Einstellungen → Datensicherung** den Datenstand als einzelne `.mtrain`-Datei über den Android-Dateidialog sichern. Sie enthält auch GPS- und Pulsmesswerte, persönliche Angaben und Coach-Nachrichten. Die Datei ist unverschlüsselt. Nur an einem privaten Ort aufbewahren. Sicherungen aus Version 0.2.34 lassen sich weiterhin einlesen. Neue Sicherungen mit Pulsdaten benötigen die neue App-Version. Alte JSON-Exporte enthalten keinen vollständigen Datenstand und können nicht wiederhergestellt werden.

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
