# Trainings-App

Die lokale Datenbank bleibt führend. Nach ausdrücklicher Aktivierung in der App ist der automatische Austausch über Google Drive mit zwei eigenen Google-Dokumenten erlaubt. Trainingsdaten enthalten Sportprofil, Ziele, Plan, Übungsfortschritte, Trainingszusammenfassungen, Bewertungen, freie Notizen, Tageschecks und Knieverlauf. Keine GPS-Rohdaten, einzelnen Pulsproben, Zugangsdaten, vollständigen Sicherungen oder Chatverläufe übertragen. Offlinebetrieb erhalten.

ChatGPT schreibt Änderungen in das Plandokument. Technisch gültige Änderungen zur aktuellen Basis ohne weitere Bestätigung automatisch übernehmen. Laufende Trainings, Historie und zurückgenommene Änderungen schützen. Bei Fehlern den letzten gültigen Plan behalten. Lokale manuelle Vorschläge und der bisherige private Coach erfordern weiterhin Bestätigung. Den bisherigen Coach bis zur erfolgreichen Prüfung mit ChatGPT Free erhalten.

Für Sicherungen und Wiederherstellungen den Android-Dateidialog verwenden. Die Wahl des Speicherorts bleibt beim Nutzer. Die vollständige Datensicherung ist ausschließlich für Wiederherstellungen vorgesehen.

## KI-Dateien nach einer Veröffentlichung

Wenn sich `chatgpt-project/Datenformat.md`, `schema.json` oder `validate.py` geändert haben, aktualisiert Codex nach erfolgreichem Release die gleichnamigen Dateien im privaten Google-Drive-Ordner `My TrAIner/KI-System`. Dies ist ein Entwicklungsschritt über den Drive-Connector. Der Zugriff der Android-App bleibt auf die beiden bisherigen Dokumente beschränkt.

- Die lokalen Datei-IDs in `private/ki-system.json` verwenden. Bei fehlender Zuordnung die privaten Dateien eindeutig über Ordner und Namen identifizieren. Keine privaten IDs ins öffentliche Repository übernehmen. Vor dem Schreiben Elternordner und Freigaben prüfen. Keine Dateien löschen oder doppelt anlegen.
- Die drei unveränderten UTF-8-Dateien mit LF aus dem veröffentlichten Git-Commit bereitstellen. Validator mit synthetischen Daten testen. Bei unerwarteten Änderungen in Drive erst Abweichungen klären. Über dieselben IDs aktualisieren, Markdown als text/markdown, Python und JSON als text/plain mit unveränderten Dateinamen. Vollständigen Inhalt nachlesen und vergleichen.
- Erst nach erfolgreicher Prüfung `version.json` unter der bisherigen ID aktualisieren. Enthält `release`, `commit`, `format` und `files` mit `id`, `url`, `bytes` und `sha256` je Dateiname. Manifest erneut lesen und prüfen. Bei Unterbrechung den unvollständigen Stand melden. Keine Trainingsdaten, Plandokumente oder ChatGPT-Projektquellen für diese Aktualisierung ändern.
