# Training planen

Unter **Heute** findest du deinen Tagesplan und die Übungsbibliothek. Der Kalender zeigt alle Termine und Aufzeichnungen. Freies Training und die Bibliothek funktionieren offline.

1. Unter **Einstellungen → Google Drive** den [Abgleich einrichten](GOOGLE-DRIVE.md).
2. Im ChatGPT-Projekt die [Projektanweisungen](../chatgpt-project/Projektanweisungen.md) hinterlegen und Ziele, Einschränkungen, verfügbare Zeit und Ausrüstung besprechen.
3. Änderungen im Chat abstimmen. ChatGPT prüft das [Änderungsformat 2](../chatgpt-project/Datenformat.md) gegen den aktuellen Planstand und schreibt das Ergebnis in das Plandokument.
4. Zur App zurückkehren oder unter **Einstellungen → Google Drive** auf **Jetzt abgleichen** tippen. Die App prüft den Vorschlag erneut und übernimmt gültige Änderungen automatisch. Bei Fehlern bleibt der bisherige Plan erhalten.

Die letzte Änderung und die Möglichkeit zur Wiederherstellung findest du ebenfalls in den Drive-Einstellungen. Bereits aufgezeichnete Einheiten bleiben geschützt.

## Technische Quellen

Für den eingerichteten Drive-Workflow liest ChatGPT zuerst `My TrAIner/KI-System/version.json` und prüft die dort angegebenen Dateien anhand von Größe und SHA-256. So können bestehende Chats mit „Quellen aktualisieren“ die aktuelle Fassung von `Datenformat.md`, `schema.json` und `validate.py` verwenden. Bei einer Abweichung keine Änderungen schreiben. Die Android-App benötigt nur die beiden Trainingsdokumente.

Für Pulsziele Prozent der HFmax angeben. Der Export enthält aktuelle Aktivitäten ab heute minus 28 Tagen, ältere Wochenwerte und höchstens zwölf zuletzt erfasste Leistungen pro Übung. Persönliche Notizen und Knieverlauf können enthalten sein. GPS-Koordinaten und einzelne Pulsproben bleiben lokal.
