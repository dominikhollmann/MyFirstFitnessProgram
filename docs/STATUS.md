# Stand der Entwicklung

Erste technische Version. Die öffentliche Dokumentation verwendet nur allgemeine Angaben. Ein erfolgreicher JVM-Test belegt keine Hardwarekompatibilität.

## Enthalten

- Kotlin, Compose, Room, Gradle-Wrapper, GitHub Actions mit JVM-Tests, Lint und Debug-APK
- Heute, Kalender, einfache Siebentagesstatistik, Filter und Zuordnung im Verlauf
- Freier und geplanter Start, Zeit- und Distanzabschnitte, Wiederholungen, Pausen, Übungswechsel, ausgewählte Übungshinweise und manuelle Nachträge
- Lokale GPS-Punktaufzeichnung, Audiofokus und Ansagen, Wendehinweis für geplante Hin- und Rückwege
- Tagescheck, Packhinweise und Benachrichtigungen, Planvorschau und Dateiübertragung

## Noch offen

- Geräteprüfung für GPS, Entsperren, Akku, Sprachsynthese mit Musik, Bluetooth und Erinnerungszeit. Benachrichtigungen sind zeitlich nicht garantiert.
- Live-Sensoren, Health Connect und Uhren-App einschließlich Offline-Schwimmen und zuverlässiger Übernahme bei verspäteter Synchronisation
- Vollständige Routenzeitberechnung, Wechselanalyse, Schwimmausdruck, Übungsanimationen, Erweiterung des Dashboards und langfristige Zielverfolgung
- Dauerhafte Synchronisation, Rollback-Tests, automatischer Abgleich mit der Cloud und einmalige Migration alter Daten
- Belastungstests für lange Historien und große Exporte, Bedienung mit vergrößerter Schrift und Screenreader

## Prüfliste am Gerät

1. Ohne Netzwerk einen Plan ansehen, ablehnen und erneut importieren. App schließen und Stand prüfen.
2. Standort ablehnen, freie Einheit starten, pausieren und speichern. Danach mit GPS im Freien prüfen. Mit gesperrtem Display die Pausenfunktion und die Rückkehr zur App testen.
3. Mit verbundenem Headset und laufender Musik einen Phasenwechsel abwarten. Die Musik soll pausieren und weiterlaufen. Bei zuvor pausierter Musik darf die App keine Wiedergabe starten.
4. Einen Satz vorzeitig bestätigen, Wiederholungen korrigieren, pausieren und fortsetzen. Die Korrektur darf die verstrichene Pausenzeit nicht ändern.
5. Nach einer Laufeinheit die Knieabfrage am nächsten Morgen prüfen. Fehlende Aufzeichnungen gesondert testen. Den Export mit und ohne GPS-Einwilligung vergleichen.
6. Die App nach einem Prozessabbruch erneut öffnen und das zuletzt gespeicherte Training fortsetzen. Bei Datenbankänderungen Migration mit Testkopie prüfen.
