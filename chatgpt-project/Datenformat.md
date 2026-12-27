# Änderungsformat 1

Das Beispiel ist fiktiv. Daten, IDs und Belastungen aus dem aktuellen Stand verwenden. Datumswerte im Format YYYY-MM-DD, Uhrzeiten HH:mm, Zahlen ganzzahlig. Keine Nullwerte oder unbekannten Felder.

## Lesen

basis ist der aktuelle Planstand. sessions enthält die geplanten Einheiten, activities die Aufzeichnungen. status nennt den Verarbeitungsstand. Bei Einheiten entsprechen date, title, time, until, period, occasion, after, direct, gapMinutes, remind, drink, food und steps den unten beschriebenen Feldern. Bei Abschnitten entsprechen name, seconds, reps, meters, manual, low/high, exercise, description, area, tips, equipment, alternatives, cue und rest der Aufgabe, den Zielen, dem Puls, der Übungs-ID, Beschreibung, Bereich, Hinweisen, Ausrüstung, Alternativen, Ansage und Pause. actual, actualMeters und actualReps sind gemessene bzw. bestätigte Werte.

## Schreiben

- version ist 1. basis exakt übernehmen. Mindestens eines von neu, aendern, entfernen oder ziel ist erforderlich.
- neu enthält Einheiten ohne id. Für Verweise im selben Änderungspaket eine eindeutige temporäre ref vergeben. Die App erzeugt dauerhafte IDs.
- aendern enthält die vollständige neue Fassung einer Einheit samt bestehender id. Auch beibehaltene Terminangaben und Abschnitte angeben. Unveränderte Einheiten weglassen.
- entfernen enthält nur vorhandene IDs. Vergangene, ausgefallene, laufende und erledigte Einheiten sind gesperrt.
- ziel enthält name und datum. Beispiel für eine einzelne Änderung mit fiktiven Werten:

```json
{"version":1,"basis":"plan-123","aendern":[{"id":"lauf-1","datum":"2027-01-05","titel":"Locker","sport":"Laufen","abschnitte":[{"aufgabe":"Joggen","minuten":20}]}]}
```

## Einheiten und Aufgaben

- Pflichtfelder sind datum, titel und sport. Optional zeit mit bis oder tageszeit, anlass, block, nach (ID oder ref), direkt oder pauseMinuten. erinnerung in Minuten vor einer festen Uhrzeit. trinken und essen sind Erinnerungsintervalle in Minuten. Zulässige Werte für sport und route stehen im Schema.
- abschnitte enthält Aufgaben oder Blöcke mit runden und einfachen abschnitten im Feld abschnitte. Keine verschachtelten Blöcke. Nach Expansion höchstens 300 Aufgaben pro Einheit. Nur Schwimmen darf einen leeren Ablauf haben und wird separat geplant.
- Pro Aufgabe genau ein Ziel aus sekunden, minuten, meter, wiederholungen oder manuell (true). Ruhephase als pause (true) mit Zeit. Puls als puls mit [Untergrenze, Obergrenze]. Keine Pulsvorgabe beim Schwimmen.
- Bei bekannten Übungen uebung mit der vorhandenen ID und aufgabe mit dem genauen Namen. Neue Übung mit eigenem Namen, bereich, beschreibung, optional hinweise, ausruestung, alternativen (jeweils Liste von Texten) und ansage. Die kurze Ansage ersetzt die Standardansage, also Ziel und Zählweise nennen. Technisch verschiedene Varianten unterschiedlich benennen.
- Für Koppeltraining sport pro Aufgabe angeben. Bei Wegstrecken ohne GPS manuell bestätigen. Keine GPS-Daten in die Planung aufnehmen.
