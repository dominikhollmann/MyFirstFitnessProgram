# My TrAIner

Native Android-App für Triathlon und Krafttraining. Ein Wettkampf ist optional. Die App hat keinen fest eingebauten Zielort und keinen voreingestellten persönlichen Trainingsplan.

## Ausprobieren

1. [Training.apk herunterladen](https://github.com/dominikhollmann/MyFirstFitnessProgram/releases/latest/download/Training.apk) und unter Android installieren. Ältere Debug-Versionen haben eine andere Signatur. Ihre Deinstallation löscht die lokalen Daten.
2. Bei Bedarf den [Trainingsplan](docs/PLAN.md) im ChatGPT-Projekt besprechen und per Google Drive übernehmen. Unter **Heute** findest du deinen Tagesplan.
3. Über **Freies Training** eine Sportart wählen. Im Kalender eine geplante Einheit antippen, um die Abschnitte anzusehen.
4. Zum Schluss **Training beenden → Speichern** wählen. Anstrengung und Beschwerden können auch später im Kalender in den Trainingsdetails ergänzt werden.

## Garmin Connect

Unter **Einstellungen → Garmin Connect** den persönlichen API-Schlüssel aus den Kontoeinstellungen der Garmin-Connect-Webseite einfügen. Startdatum prüfen (voreingestellt sind 30 Tage einschließlich heute) und **Verbinden und importieren** wählen. Der Schlüssel liegt verschlüsselt auf dem Gerät und fehlt bewusst in Sicherungen. Zum Wechseln die Verbindung trennen und erneut einrichten.

Nach der Synchronisation der Uhr mit Garmin Connect ruft My TrAIner die Aufzeichnungen beim Öffnen (höchstens alle 15 Minuten), etwa alle zwei Stunden im Hintergrund oder mit **Jetzt aktualisieren** ab. Android kann Hintergrundaufgaben verzögern. Nach dem ersten Import werden die letzten 30 Tage vor dem letzten Abgleich erneut geprüft. Bei längerem Offlinebetrieb wird die Lücke nachgeholt.

- Schwimmen, Laufen und Radfahren werden ihrer Sportart zugeordnet. **Sonstige** wird immer als **Bouldern** importiert. Garmin-Aktivitäten anderer Sportarten, mögliche Doppelaufzeichnungen und einzelne unlesbare Dateien stehen mit Grund unter **Nicht übernommen**.
- Bei Läufen und Radfahrten ergänzt die Uhr eine eindeutige Handyaufzeichnung derselben Sportart ab 70 % gemeinsamer aktiver Zeit bezogen auf beide Aufzeichnungen. Zeit, Strecke, Plan und Rückmeldung bleiben erhalten. Garmin füllt Pulslücken. Bei nahezu gleichen Zeitgrenzen übernimmt die App auch verfügbare Gesamtsummen wie Kalorien. Bei unsicherer Zuordnung führt ein Hinweis auf **Heute** zum Garmin-Abgleich. Unter **Nicht übernommen** eine überlappende Handyaufzeichnung zum Zusammenführen wählen, den Eintrag ignorieren oder separat importieren.
- Die Laufdetails enthalten je nach Uhr Schrittzahl, Schrittfrequenz und Schrittlänge. Bei unterschiedlichen Zeitgrenzen beziehen sich die ergänzten Werte nur auf die Überschneidung. Die App kennzeichnet Schätzungen. Bei reiner Uhraufzeichnung bleibt die Garmin-Aktivität eigenständig.
- Bereits importierte Garmin-IDs bleiben auch nach dem Löschen einer Aufzeichnung als verarbeitet markiert. Bei offener Planzuordnung die Rückmeldung in den Trainingsdetails ergänzen.
- Importierte Einheiten erscheinen im Kalender und in der Statistik. Bei aktiviertem Drive-Abgleich erhält die KI die Trainingszusammenfassung und ggf. zusammengefasste Zeitreihen. GPS-Koordinaten und einzelne Pulsproben bleiben lokal. Nach einer Wiederherstellung oder dem Zurücksetzen des Trainings ist der automatische Import ausgeschaltet.

## Statistik

Wähle Zeitraum, Sportart und bei Bedarf **Mit Plan** oder **Ohne Plan**. Tippe auf einen Balken, um die Summe und die Sportanteile für diesen Zeitraum zu sehen. Erneutes Antippen hebt die Auswahl auf. Die Legende öffnet die jeweilige Sportart. Die übrigen Karten beziehen sich auf den gesamten gewählten Zeitraum.

Bei Laufen und Radfahren zeigt der Tempovergleich bevorzugt flache Abschnitte mit maximal 1 % Steigung oder Gefälle und 140–150 bpm. Bei Prozentanzeige wird dieser feste Bereich umgerechnet. Dies ist ein einheitlicher Vergleichsbereich und keine Trainingsvorgabe. Fehlen solche Messwerte, zeigt die App das Durchschnittstempo aus Einheiten mit Strecke und Zeit. Beim Krafttraining zählt der beste aufgezeichnete Satz der ausgewählten Übung. Einzelne Aufzeichnungen kannst du im Kalender öffnen, bearbeiten und löschen.

## ChatGPT-Projekt öffnen

Auf Heute, Kalender und Statistik öffnet der Stern-Button dein ChatGPT-Projekt. Beim ersten Mal die Adresse der Projektübersicht aus der Browser-Adressleiste einfügen. Dafür ist keine Freigabe nötig. Android öffnet den Link je nach Geräteeinstellung in der App oder im Browser. Unter **Einstellungen → ChatGPT-Projekt** kannst du den Link ändern oder entfernen. Er bleibt auf dem Gerät und ist unabhängig vom Drive-Abgleich.

## Freie Übungen und strukturierte Vorschläge

ChatGPT und die App verwenden ausschließlich **Version 2**. Übungsbeschreibungen stehen zentral in der Bibliothek. Für kombinierte Sportarten eine Einheit mit mehreren Blöcken erstellen. Nach jedem Block läuft die Wechselzeit, bis du die nächste Sportart bestätigst. Bei einem Triathlon erst nach dem Schwimmen den Wechsel starten und die Schwimmwerte am Ende ergänzen. Bei einem einzelnen Schwimmblock genügt „Als erledigt markieren“.

Je Abschnitt kann ein Pulsbereich, Geschwindigkeitsbereich, Pace-Bereich oder eine subjektive Intensität vorgegeben werden. Für Live-Tempo ist GPS nötig. Im Wasser sind die Vorgaben nur zum Nachlesen bestimmt.

Unter **Heute → Übungsbibliothek** nach Name, Bereich oder Ausrüstung suchen. Die Übung öffnen, Ziel anpassen und hinzufügen. Für mehrere Übungen kann die Pause eingestellt werden. Ein Tipp auf eine ausgewählte Übung mit × entfernt sie. Die Bibliothek zeigt die letzten tatsächlichen Leistungen. Der direkte Start einer Sportart bleibt möglich.

Für einen Vorschlag die [Projektanweisungen](chatgpt-project/Projektanweisungen.md) und die [Formatbeschreibung](chatgpt-project/Datenformat.md) verwenden. Die [Beispiele](chatgpt-project/beispiele.json) sind synthetisch. Vor einem Test Datum und basis anpassen.

ChatGPT prüft vor dem Schreiben den Vorschlag mit Python 3 und der Standardbibliothek. Verwende für die lokale Prüfung nur temporäre Dateien außerhalb des Repositorys. Die Trainingsdaten stammen aus dem gleichnamigen Drive-Dokument. Die Prüfung verändert keine Dateien.

```sh
python chatgpt-project/validate.py aenderungen.json --daten trainingsdaten.json
python chatgpt-project/validate.py chatgpt-project/beispiele.json --nur-format
python -B -m unittest discover -s chatgpt-project
```

## Optionaler Google-Drive-Abgleich

Unter **Einstellungen → Google Drive → Google Drive verbinden** kann die App zwei private Dokumente mit dem ChatGPT-Projekt austauschen. Die Ausgabe enthält auch freie Notizen und den Knieverlauf. Geprüfte Änderungen aus dem Plandokument werden automatisch übernommen. Voraussetzung ist ein eingerichteter Android-OAuth-Client. [Google einrichten, Datenumfang und Praxistest](docs/GOOGLE-DRIVE.md).

## Laufen und Radfahren

Während der Aufzeichnung zeigt die App Intensität und Restzeit oder Reststrecke groß an. Ohne Abschnitt zählt die Gesamtzeit hoch. Die Markierung im Balken zeigt links zu wenig und rechts zu viel Intensität, auch bei einer Pace-Vorgabe. Das GPS-Tempo wird über mehrere Sekunden geglättet.

Über **⋮** wechselst du den Abschnitt oder sperrst die Bedienelemente. Zum Entsperren die Leiste unten gedrückt halten. Die Android-Benachrichtigung bleibt bedienbar. **Display anlassen** merkt sich die App lokal und hält den Bildschirm nur in dieser Ansicht wach. **Stopp** öffnet die Abschlussfrage.

Pro Abschnitt gilt höchstens ein Zielbereich. Nur die gewählte Größe steuert die Hinweise. Der zweite Messwert dient zur Orientierung.

Bei kombinierten Einheiten zählt die Halbzeit pro Lauf- oder Radblock, sofern ein Zeit- oder Streckenziel berechenbar ist. Für Kraftblöcke gibt es keine Halbzeitansage.

Nach dem Training und über den Kalender zeigen die Details den Verlauf mit Abschnittsgrenzen, Puls, Pace beim Laufen oder km/h beim Radfahren und bei ausreichenden Daten das Höhenprofil. Für die Karte mit der Strecke in der Sportfarbe unter **Einstellungen → Karte** einen eigenen MapTiler-Schlüssel einrichten.

## Puls und Sensor

Unter **Einstellungen → Puls und Sensor** die maximale Herzfrequenz in bpm eintragen (100–250). Damit lassen sich Pulsanzeigen zwischen bpm und Prozent der HFmax umschalten. Die Herzfarbe zeigt während des Trainings die Zone an. Im Planformat werden Pulsziele als Prozent der HFmax angegeben. ChatGPT kann auch die HFmax über den Planabgleich ändern.

1. Brustgurt anlegen oder die Bluetooth-LE-Pulsübertragung am Sensor aktivieren. Das Gerät muss den Heart Rate Service (0x180D) mit Heart Rate Measurement (0x2A37) anbieten.
2. Unter **Einstellungen → Puls und Sensor** die Suche starten, die Android-Berechtigung erteilen und den Sensor auswählen. Sobald ein gültiger Wert in bpm erscheint, ist die Auswahl lokal gespeichert. Beim Wechsel auf ein anderes Handy oder nach einer Änderung der Bluetooth-Adresse erneut auswählen.
3. Bei neuen Einheiten wartet die App auf den eingerichteten Pulssensor und bei Outdoor-Training mit freigegebenem GPS auf eine aktuelle Position. Erst dann beginnen Trainingszeit, Abschnitt und Aufzeichnung. **Sofort starten** überspringt das Warten und lässt die Suche weiterlaufen. **Abbrechen** beendet die Vorbereitung ohne Eintrag. Nach Signalverlust läuft die Einheit weiter und die App versucht erneut, den Sensor zu erreichen. Nach zehn Sekunden ohne Messwert meldet die App den Ausfall und später den erneuten Empfang per Sprache. Bei manueller Pause werden keine Pulswerte gespeichert.

Für Abschnitte mit Zielpuls zeigt die App den Bereich an. Nach standardmäßig 15 Sekunden durchgehend außerhalb des Bereichs folgt ein Sprachhinweis. Die Verzögerung lässt sich unter **Puls und Sensor** anpassen oder abschalten. Die Detailansicht zeigt Durchschnitt, Maximum, Messdauer und bei Zielvorgaben die Zeit darunter, darin und darüber. Längere Messlücken werden nicht aufgefüllt. Das Trainingsdaten-Dokument enthält die Zusammenfassung, keine einzelnen Pulswerte oder Bluetooth-Adressen.

## Schwimmen

Vor dem Training unter **Heute → Training ansehen** den Ablauf mit Bahnen und Pausen lesen. Beim Vereinstraining reicht der Termin. Am Becken bleibt das Handy in der Tasche. Nachher **Als erledigt markieren** wählen und mit oder ohne Zeit, Meter, Belastung, Knieangabe und Notiz speichern. Für ungeplantes Schwimmen **Einheit nachtragen** verwenden. Im Kalender lassen sich Angaben nachholen.

## Einstellungen

Das Zahnrad oben rechts öffnet die Einstellungen. Unter **Darstellung** wählst du System, Hell oder Dunkel. Die installierte Version steht am Ende der Einstellungen. Unter **Morgenbericht** lassen sich die Benachrichtigung ein- und ausschalten und zwei Uhrzeiten festlegen, eine für Montag bis Freitag und eine für das Wochenende. Beim Ausschalten bleiben beide Zeiten gespeichert. Erinnerungen an einzelne Trainings bleiben unabhängig davon aktiv. Den Bericht mit Packliste und Tagescheck öffnest du weiterhin unter **Heute**.

Unter **Darstellung** wählst du den Farbmodus. **System** folgt der Android-Einstellung. **Hell** und **Dunkel** bleiben auch nach einem Neustart aktiv.

## Kalender

Die Agenda gruppiert geplante und aufgezeichnete Einheiten nach Datum. Tippe auf den Monat für die Datumsauswahl, auf **Heute** zum Zurückspringen oder auf **+** unter dem Datum zum Nachtragen.

Erledigte Einheiten zeigen Haken und Ist-Dauer. Für offene Einheiten werden Zeiten einschließlich Pausen addiert. **ca.** kennzeichnet reine Anzeigeschätzungen mit drei Sekunden pro Wiederholung und, falls keine Geschwindigkeit vorgegeben ist, 7 min/km beim Laufen, 20 km/h beim Radfahren, 2:30 min/100 m beim Schwimmen und 4,5 km/h beim Wandern. Die Schätzung beeinflusst weder Training noch Auswertung.

## Datensicherung

Unter **Einstellungen → Datensicherung** den Datenstand als einzelne `.mtrain`-Datei über den Android-Dateidialog sichern. Sie enthält auch GPS- und Pulsmesswerte sowie persönliche Angaben. Die Datei ist unverschlüsselt. Nur an einem privaten Ort aufbewahren. Sicherungen aus Version 0.2.34 lassen sich weiterhin einlesen. Neue Sicherungen mit Pulsdaten benötigen die neue App-Version. Alte JSON-Exporte enthalten keinen vollständigen Datenstand und können nicht wiederhergestellt werden.

Offene Trainings vorher abschließen oder verwerfen. Vor dem Ersetzen Datum und Trainingsanzahl prüfen. Die Wiederherstellung ersetzt alle lokalen Trainingsdaten einschließlich Plänen, Tageschecks und Einstellungen. Eine Prüfsumme erkennt beschädigte Dateien. Nur eigene Sicherungen verwenden. Die Gerätekopplung bleibt lokal.

## Entwicklung

Benötigt werden JDK 17, Android SDK Platform 37.1 und die zu Gradle passenden Build Tools. Android ab API 30. Das Ziel-SDK ist 36. Tests auf einem physischen Android-17-Gerät sind separat erforderlich.

```powershell
.\gradlew.bat --build-cache testDebugUnitTest lintDebug assembleDebug
```

Unter Linux und macOS stattdessen `./gradlew` verwenden. Die lokale Debug-APK liegt unter `app/build/outputs/apk/debug/app-debug.apk`. Sie nutzt einen separaten Debug-Schlüssel und prüft keine Updates.

Die [Entwicklungsdokumentation](docs/DEVELOPMENT.md) beschreibt Architektur, Tests, Performance und Release-Prozess. Für Tests unter Windows gibt es ein [lokales virtuelles Pixel und automatisierte Bedienungstests](docs/PC-TEST.md).

## Updates

Die Release-App fragt beim Start die neueste öffentliche Version über die GitHub-API ab. GitHub sieht dabei die IP-Adresse. Trainingsdaten werden nicht übertragen. Ohne Internet bleibt die App nutzbar. Unter **Heute** erscheint bei verfügbarer Aktualisierung außerhalb einer Aufzeichnung ein Hinweis. Nach dem Antippen gegebenenfalls die Installation aus dieser Quelle erlauben und den Android-Dialog bestätigen. Die App prüft Dateigröße, SHA-256, Paketname, Versionsnummer und Signatur.

Der Workflow Android verwendet seine fortlaufende Laufnummer als versionCode und als letzte Stelle der Version. Diese Nummer muss bei einem Workflowwechsel weiter steigen. Pull Requests bauen eine unsignierte Prüfdatei. Nur erfolgreiche Läufe auf main veröffentlichen Training.apk als GitHub Release. Ein manueller Start auf main erzeugt eine neue Version. Der Signierjob nutzt ausschließlich die GitHub-Umgebung android-signing mit den Secrets ANDROID_KEYSTORE (Base64-PKCS12, Alias training) und ANDROID_STORE_PASSWORD. Die Umgebung auf den Branch main beschränken. Für Updates denselben Schlüssel sichern und bei Bedarf wiederherstellen.

## Repository und Datenschutz

GitHub Actions prüft Pull Requests gegen main und Pushes auf main. Nur künstliche Beispiele verwenden. Trainingsdateien, GPS-Daten, persönliche Pläne, Schlüssel, Konten und lokale SDK-Pfade gehören nicht ins Repository. Das Verzeichnis `private/` wird ignoriert. Sicherungsdateien enthalten sensible Informationen.

[Entwicklungsstand und Geräteprüfungen](docs/STATUS.md) · [Lizenz](LICENSE)
