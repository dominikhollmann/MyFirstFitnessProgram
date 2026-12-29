# Stand der Entwicklung

Die Android-App ist im Alltag nutzbar. Die lokale Datenbank bleibt auch ohne Netz verfügbar. Für die Bedienung siehe [README](../README.md), für Tests und Messwerte [Entwicklung](DEVELOPMENT.md).

## Enthalten

- Heute mit Tagescheck und Packliste, Kalender als Agenda, Trainingsdetails mit Diagrammen, optionaler Karte und Statistik nach Zeitraum und Sportart
- Freies und geplantes Training, Kombiblöcke mit bestätigtem Wechsel, Übungsbibliothek, Satzkorrektur, Nachträge und Schwimmen ohne Liveaufzeichnung
- GPS, Bluetooth-Puls, HFmax-Anzeige, Sprachansagen, Abschnittswechsel und Halbzeit für Lauf- und Radblöcke
- Optionaler ChatGPT-Planabgleich über Google Drive, Garmin-Import mit Zusammenführung und lokale Datensicherung
- Automatisierte JVM-Tests einschließlich mehrjähriger Historien, lokale Emulator-Tests, GitHub Actions mit Lint, CodeQL und signierten Releases

## Noch offen

- Geräteprüfung für GPS, Entsperren, Akku, Sprachsynthese mit Musik, Bluetooth und Erinnerungszeit. Benachrichtigungen sind zeitlich nicht garantiert.
- Zuverlässige Übernahme bei verspäteter Synchronisation
- Vollständige Routenzeitberechnung, Wechselanalyse, Erweiterung des Dashboards und langfristige Zielverfolgung
- Große Sicherungen und mehrjährige GPS- und Pulsaufzeichnungen auf einem Telefon testen

## Prüfliste am Gerät

1. Offline sichern, Trainingsdaten ändern und die Wiederherstellung zunächst abbrechen. Danach bestätigen und nach Neustart den alten Stand prüfen. Beschädigte Dateien müssen ohne Datenverlust abgelehnt werden.
2. Standort ablehnen, freie Einheit starten, pausieren und speichern. Danach mit GPS im Freien prüfen. Mit gesperrtem Display die Pausenfunktion und die Rückkehr zur App testen.
3. Mit verbundenem Headset und laufender Musik einen Phasenwechsel abwarten. Die Musik soll pausieren und weiterlaufen. Bei zuvor pausierter Musik darf die App keine Wiedergabe starten.
4. Einen Satz vorzeitig bestätigen, Wiederholungen korrigieren, pausieren und fortsetzen. Die Korrektur darf die verstrichene Pausenzeit nicht ändern.
5. Nach einer Laufeinheit die Knieabfrage am nächsten Morgen prüfen. Fehlende Aufzeichnungen gesondert testen. GPS-Strecke vor und nach Wiederherstellung vergleichen.
6. Die App nach einem Prozessabbruch erneut öffnen und das zuletzt gespeicherte Training fortsetzen. Bei Datenbankänderungen Migration mit Testkopie prüfen.
