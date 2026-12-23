# Trainingsplan als JSON

In der App eine Datei öffnen oder den kopierten JSON-Text ohne Markdown einfügen. Vollständigen Plan zur Prüfung vorlegen. Die Annahme ersetzt alle geplanten Einheiten. Die Trainingshistorie bleibt bestehen.

## Beispiel für eine Übergabe an ChatGPT

> Erstelle aus meinem aktuellen Stand einen vollständigen Plan im folgenden Format. Gib reines JSON zurück. Übernimm basePlanId aus dem letzten Export. Vergib eine neue proposalId. Behalte die IDs bestehender Einheiten bei, auch wenn sie verschoben werden. Entferne keine anderen Termine ohne Absprache. Formuliere Abschnittsnamen so, dass sie als kurze Ansage verständlich sind. Verwende keine privaten Adressen. Frage mich, wenn Angaben fehlen.

```json
{
  "schemaVersion": 1,
  "proposalId": "woche-01",
  "basePlanId": "initial",
  "config": {"goal": {"label": "Sprint", "date": "2028-07-09"}},
  "sessions": [
    {
      "id": "lauf-a",
      "date": "2028-03-04",
      "time": "10:00",
      "until": "12:00",
      "remind": 15,
      "sport": "Laufen",
      "title": "Techniktest",
      "route": "Hin und zurück",
      "steps": [
        {"name": "Gehen", "seconds": 60},
        {"name": "Laufen", "seconds": 60},
        {"name": "Gehen", "seconds": 60}
      ]
    },
    {
      "id": "kraft-b",
      "date": "2028-03-06",
      "time": "18:30",
      "sport": "Krafttraining",
      "steps": [
        {"name": "Sit-ups", "reps": 10},
        {"name": "Pause", "seconds": 45},
        {"name": "Plank", "seconds": 30}
      ]
    }
  ]
}
```

Fiktive Testdaten. Vor dem Import Datum, Planstand und Belastung anpassen.

- IDs enthalten 1 bis 80 Buchstaben aus dem ASCII-Alphabet, Ziffern, Bindestriche oder Unterstriche. Beim ersten Plan ist basePlanId gleich initial. Danach gilt die letzte bestätigte proposalId als basePlanId.
- config.goal ist optional. Weglassen behält das bisherige Ziel, null entfernt es. Ein abgelaufenes Ziel verschwindet von der Startseite.
- Nur das Datum ist für die Terminierung erforderlich. Ohne Uhrzeit ist die Einheit am ganzen Tag möglich. Lokale Angaben verwenden JJJJ-MM-TT und HH:mm. Bei festem Start mit `time` sind `until` für das Ende des Zeitfensters und `remind` als Vorlauf in Minuten optional. Ohne feste Uhrzeit erscheint die Einheit im Morgenbericht. `drink` und `food` sind positive Zeitintervalle in Minuten.
- Sportarten sind Radfahren, Laufen, Schwimmen, Krafttraining, Wechsel, Bouldern, Wandern und Sonstiges. Ein Abschnitt kann eine abweichende Sportart per sport enthalten.
- Pro Abschnitt genau ein Ziel aus seconds, meters oder reps. Pausen als eigene Zeitabschnitte eingeben. Optionale Felder low und high stehen gemeinsam für einen Zielpulsbereich. speedMps ist eine geschätzte Geschwindigkeit in Metern pro Sekunde.
- Die Route „Hin und zurück“ verwendet die aufgezeichnete Strecke und die verbleibenden Abschnitte. Ohne diese Angabe gilt „Frei“. Die Wegzeit für feste Ziele ist noch nicht implementiert.
- Zusammenfassung und Planvorschlag sind unterschiedliche Formate. Den unveränderten Export nicht als neuen Vorschlag importieren.

## Flexible Termine

Bei der Planung mit ChatGPT nur dann eine genaue Uhrzeit setzen, wenn sie vereinbart wurde. Optional beschreibt `reason` auf der obersten Ebene die Änderungen. Die folgenden Beispiele können als Einträge im Array `sessions` verwendet werden.

```json
[
  {
    "id": "rad-1", "date": "2028-03-07", "sport": "Radfahren",
    "occasion": "Heimweg von der Arbeit", "route": "Arbeitsweg",
    "period": "Nachmittags", "drink": 20,
    "steps": [{"name": "Locker fahren", "seconds": 2400}]
  },
  {
    "id": "kraft-1", "date": "2028-03-07", "sport": "Krafttraining",
    "period": "Abends", "after": "rad-1", "gapMinutes": 120,
    "steps": [{"name": "Plank", "seconds": 30}]
  }
]
```

- `period` ersetzt `time`. Möglich sind Morgens, Vormittags, Mittags, Nachmittags und Abends.
- `occasion` ist ein kurzer Hinweis wie Heimweg oder Vereinstraining. `block` ist ein gemeinsamer Anzeigename für zusammengehörige Einheiten.
- `after` verweist auf eine andere Einheiten-ID im selben Plan. Ergänze entweder `direct: true` für einen direkten Anschluss oder `gapMinutes` für 0 bis 1440 Minuten Mindestpause. Ohne beides gilt nur die Reihenfolge. Die App berechnet den frühesten Start aus dem tatsächlichen Ende, soweit bekannt. Sie fragt vor einem vorzeitigen Start nach. Für durchgängige Führung in einem Koppeltraining die Sportarten als Abschnitte einer einzigen Einheit angeben.
- Für freie Aufzeichnungen zählen derselbe Kalendertag und dieselbe Sportart. Genau eine offene Einheit passt automatisch bei 70 bis 135 Prozent der Zeitvorgabe oder 85 bis 115 Prozent der Distanz. Für Streckeneinheiten alle Bewegungsabschnitte in Metern angeben, beispielsweise 5000 für 5 km. Zeitabschnitte namens „Pause“ sind dazwischen möglich. Bei anderen Mischformen, Abweichungen oder mehreren Kandidaten entscheidet der Nutzer. Ohne Kandidaten bleibt die Aktivität „Ohne Plan“.
- Der Export enthält `status` pro Aktivität. Für Zeitziele gelten mindestens 95 Prozent oder höchstens 30 fehlende Sekunden als ausreichend. Ausgelassene Abschnitte und zu wenige Wiederholungen können zu „Teilweise absolviert“ führen. Bei nachgetragenen Einheiten fehlen gegebenenfalls Satzdetails.

## Später zu verfeinern

Für die Packliste zwischen dem normalen Radweg zur Arbeit und einer Trainingseinheit auf dem Rad unterscheiden. Bereits mitgeführte Ausrüstung ausblenden. Bei Radtraining Kleidung, Schuhe und gegebenenfalls Essen und Getränke berücksichtigen.
