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
- Lokale Datums- und Zeitangaben verwenden JJJJ-MM-TT und HH:mm. Optional until für ein Zeitfenster und remind als Vorlauf in Minuten. drink und food sind positive Zeitintervalle in Minuten.
- Sportarten sind Radfahren, Laufen, Schwimmen, Krafttraining, Wechsel, Bouldern, Wandern und Sonstiges. Ein Abschnitt kann eine abweichende Sportart per sport enthalten.
- Pro Abschnitt genau ein Ziel aus seconds, meters oder reps. Pausen als eigene Zeitabschnitte eingeben. Optionale Felder low und high stehen gemeinsam für einen Zielpulsbereich. speedMps ist eine geschätzte Geschwindigkeit in Metern pro Sekunde.
- Die Route „Hin und zurück“ verwendet die aufgezeichnete Strecke und die verbleibenden Abschnitte. Ohne diese Angabe gilt „Frei“. Die Wegzeit für feste Ziele ist noch nicht implementiert.
- Zusammenfassung und Planvorschlag sind unterschiedliche Formate. Den unveränderten Export nicht als neuen Vorschlag importieren.
