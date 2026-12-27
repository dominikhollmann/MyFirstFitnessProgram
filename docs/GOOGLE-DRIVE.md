# Google Drive für My TrAIner

Die lokale Datenbank bleibt der vollständige Trainingsstand. Der optionale Austausch benötigt die Google-Play-Dienste. Eine in ChatGPT eingerichtete Drive-Verbindung gilt jeweils nur für ChatGPT. Die Android-App hat eine eigene Anmeldung.

## Einmalig für die signierte GitHub-Version

1. In der [Google Cloud Console](https://console.cloud.google.com/projectcreate) ein eigenes Projekt für My TrAIner anlegen oder das zugehörige Projekt auswählen. In demselben Projekt die [Docs API](https://console.cloud.google.com/apis/library/docs.googleapis.com) und die [Drive API](https://console.cloud.google.com/apis/library/drive.googleapis.com) aktivieren.
2. Unter [Google Auth Platform](https://console.cloud.google.com/auth/overview) die App mit Name und eigener Kontaktadresse einrichten. Für ein privates Konto „Extern“ und zunächst „Test“ verwenden. Das eigene Google-Konto bei der Zielgruppe als Testnutzer hinzufügen. Bei Testzugängen kann Google eine erneute Anmeldung verlangen.
3. Unter Datenzugriff nur `https://www.googleapis.com/auth/drive.file` für die App hinzufügen. Dieser Umfang ist auf die von der App genutzten Dateien begrenzt. Die App erstellt zwei eigene Google-Dokumente, prüft Besitz, Papierkorb und Freigabe und speichert die IDs lokal. Sie sucht nicht nach gleichnamigen Dateien.
4. Unter [Clients](https://console.cloud.google.com/auth/clients) einen OAuth-Client vom Typ Android anlegen. Paketname `de.myfirstfitness.training`, SHA-1 der signierten GitHub-APK `6E:14:3F:00:A7:3B:39:21:40:2A:0D:EC:25:57:40:40:D3:43:8F:3A`. Für Debug-Builds ist ein separater Eintrag mit dem jeweiligen Debug-Zertifikat erforderlich. Kein Geheimnis in die App, ins Repository oder in einen Chat kopieren.
5. [Google-Anleitung zur Android-Autorisierung](https://developer.android.com/identity/authorization) und [Google Docs-Berechtigungen](https://developers.google.com/workspace/docs/api/auth).

## Auf dem Handy

Unter **Plan → Google Drive verbinden** das gewünschte Konto bestätigen. Erst dann beginnt die Übertragung. Die App erstellt in „Meine Ablage“ die beiden Dokumente **My TrAIner · Trainingsdaten** und **My TrAIner · Trainingsplan**. Beide im Tab Plan öffnen und ihre Links im privaten ChatGPT-Projekt hinterlegen. Beide Dokumente privat belassen. Keine Freigabe per Link. Für ChatGPT die Drive-Verbindung desselben Kontos verwenden. Zugriffsmöglichkeiten des ChatGPT-Plugins können sich von denen der Android-App unterscheiden.

**Trainingsdaten** ist die Ausgabe der App. Enthalten sind Profil, Ziele, laufender Plan, vier Wochen Aktivitäten und Tageschecks, Notizen, Knieverlauf, Pulsstatistiken, ältere Summen und Übungsfortschritte. GPS-Punkte, einzelne Pulsmessungen, frühere Chatnachrichten und Zugangsdaten sind ausgeschlossen. Freitext kann selbst persönliche Angaben enthalten. Manuelle Änderungen an diesem Dokument werden beim Abgleich überschrieben.

**Trainingsplan** ist die Eingabe. Nur das erste Dokumentregister verwenden. ChatGPT ersetzt den Inhalt nach Absprache durch ein einzelnes Änderungsobjekt. Der letzte Befehl darf stehen bleiben. Erfolgreich verarbeitete Inhalte werden nicht erneut angewendet. Vor der nächsten Änderung die aktualisierte basis abwarten. IDs und Dateinamen nicht verwechseln.

Beim Öffnen der App, bei Rückkehr in den Vordergrund, nach Änderungen und mit **Jetzt abgleichen** wird ein Abgleich angefordert. Android kann ihn bei Energiesparbetrieb verzögern. Ohne Netz wartet die App auf Verbindung. Im Training bleibt die aktive Einheit unverändert. Ungültige Vorschläge bleiben im Dokument, der Grund erscheint im Planbereich und beim erfolgreichen Schreiben der Trainingsdaten in status.

Unter **Plan** lässt sich die letzte automatisch angewandte Änderung zurücknehmen, solange keine inzwischen geschützte Einheit betroffen ist. Die App setzt auch die Änderungen an der Übungsbibliothek zurück. Bestehende Aufzeichnungen bleiben erhalten. Bei **Abgleich ausschalten** bleiben die Dateien in Drive und die Verbindung zu ChatGPT bestehen. Die App verwendet wieder den bisherigen Coach, dessen Wochenrückblick bei eingerichteter Zeit API-Kosten verursachen kann. Nach einer lokalen Wiederherstellung ist der Abgleich aus. Sicherungen separat über den Android-Dateidialog verwalten.

## Praxistest ohne Abo

Mit einem Testbestand und dem tatsächlichen ChatGPT-Free-Konto prüfen. Nur die beiden von der App erzeugten Dokumente verwenden. In einem neuen Chat den aktuellen Wert von basis und die letzte Einheit abrufen. Eine zukünftige Testeinheit mit Titel „Abgleich testen“ und 15 Sekunden freier Übung vereinbaren. Im Chat speichern lassen und in die App zurückkehren. Die Einheit muss genau einmal erscheinen. Den Abgleich wiederholen, danach den vorherigen Plan wiederherstellen und erneut abgleichen. Der Testeintrag darf nicht zurückkehren. Abschließend einen absichtlich veralteten Planstand senden und die Ablehnung in beiden Oberflächen prüfen. Die lokale Vorschau bleibt verfügbar, wenn im Free-Konto Schreibaktionen fehlen.
