# My TrAIner · Planänderungen in Version 2

Lies zuerst die Trainingsdaten. Übernimm `basis` exakt und setze `version` auf 2. Die App akzeptiert ausschließlich dieses Austauschformat. Sende ein Objekt mit mindestens einer Änderung. Verwende keine Nullwerte, zusätzlichen Felder oder Kommentare. [Beispiele](beispiele.json) enthalten fiktive Daten. Die App prüft alle Änderungen gemeinsam.

## Übungsbibliothek

Eine Einheit, eine Übungsdefinition oder eine einzelne Aufgabe kann optional `"link": "https://…"` enthalten. Verwende nur geprüfte, direkt passende HTTPS-Links zu Anleitungen oder Videos, ohne Zugangsdaten, Port oder Tracking. Nutze maximal 2048 ASCII-Zeichen und kodierte Sonderzeichen. Bei wiederverwendbaren Übungen den Link einmal in der Bibliothek pflegen. Ein Link am Abschnitt hat dort Vorrang. Bei vollständigen Änderungen vorhandene Links beibehalten, sofern sie weiterhin passen.

Die Liste `uebungen` in den Trainingsdaten enthält Definitionen mit stabiler ID und den letzten Leistungen. Verwende vorhandene IDs. Im **Änderungspaket** ist `uebungen` ein Objekt mit optionalen Listen `neu`, `aendern` und `entfernen`.

- Für eine neue Übung eine eindeutige ID mit Buchstaben A–Z, a–z, Ziffern, Bindestrich oder Unterstrich wählen. Immer `id`, `name`, `bereich`, `beschreibung` und `zieltyp` angeben. Optional sind Textlisten für `hinweise`, `ausruestung` und `alternativen`. Die Anleitung soll Ausgangsposition, Ablauf und wichtige Hinweise enthalten.
- Die Zieltypen `dauer`, `strecke`, `wiederholungen` und `manuell` legen nur die Art der Vorgabe fest. Ein konkreter Wert gehört in den Trainingsabschnitt. Auch unter Sonstiges können eigene Übungen angelegt werden.
- Unter `aendern` die vollständige Definition unter gleicher ID senden, ohne `leistungen`. Änderungen gelten für offene Einheiten. Bei Wechsel des Zieltyps alle betroffenen offenen Einheiten im selben Paket anpassen.
- Unter `entfernen` nur IDs senden. Verweise aus offenen Einheiten vorher oder im selben Paket entfernen. Entfernte IDs bleiben für die Historie reserviert. Aufzeichnungen bewahren ihre ursprünglichen Anleitungen.

## Packlisten

Lies die Liste `packlisten` in den Trainingsdaten. Für dauerhafte Änderungen verwende im Änderungspaket das Objekt `packlisten` mit `neu`, `aendern` oder `entfernen`. Auch ohne Planänderung möglich. Vorhandene Gegenstände beibehalten, soweit nicht anders gewünscht. Unter `aendern` die vollständige Vorlage mit derselben ID angeben. Zum Entfernen IDs senden und Verweise in offenen Einheiten im selben Paket bereinigen.

- Bis zu 50 Vorlagen mit eindeutiger `id` (1–80 Zeichen aus A–Z, a–z, 0–9, Bindestrich, Unterstrich), `name` und `dinge` (0–40 verschiedene Texte zu je höchstens 100 Zeichen). Leere Listen sind zulässig.
- Optional `sport` für automatische Auswahl, zusätzlich `route` für eine spezielle Variante. Pro Kombination nur eine Vorlage. Die passende Route hat Vorrang vor der allgemeinen Sportvorlage. Verwende für Pendelfahrten ausdrücklich `"route":"Arbeitsweg"`. Für ein Radtraining auf dem Heimweg bei Bedarf die Trainingsvorlage explizit wählen.
- Ohne `sport` ist die Vorlage nur über ihre ID wählbar. Ohne Auswahl in der Einheit kombiniert die App die passenden Vorlagen aller Sportblöcke. Das optionale Feld `packlisten` **in einer Einheit** ist eine Liste von IDs und ersetzt die automatische Auswahl. Eine leere Liste unterdrückt die Vorlagen. Beim Vereinsschwimmen die Schwimmvorlage mit dem Vereinszusatz kombinieren, z. B. `"packlisten":["schwimmen","verein"]`, sofern beide existieren.
- Für einmalige Ergänzungen `"packExtras":["Banane","Ersatzschlauch"]` in der Einheit angeben. Bei Änderungen der Einheit beide optionalen Felder erhalten. Ausrüstung der Übungen sowie Trinkflasche bei `trinken` und Verpflegung bei `essen` kommen immer hinzu. Diese Intervalle lösen Ansagen aus und sind nicht für reine Packhinweise gedacht. Die App fasst gleiche Einträge pro Tag zusammen.

Beispiel mit fiktiver Basis. Vor dem Schreiben immer die aktuelle Basis und die vollständige bestehende Vorlage aus den Trainingsdaten verwenden.

```json
{"version":2,"basis":"beispiel","packlisten":{"aendern":[{"id":"schwimmen","name":"Schwimmen","sport":"Schwimmen","dinge":["Badehose","Schwimmbrille","Handtuch","Pullbuoy"]}]}}
```

## Einheiten

- `neu` enthält Einheiten ohne ID. Mit `ref` optional innerhalb des Pakets auf sie verweisen. Die App vergibt dauerhafte IDs. `aendern` enthält vollständige Einheiten mit vorhandener `id`, ohne `status` und ohne `ref`. `entfernen` enthält IDs. Unveränderte Einheiten weglassen. Vergangene, ausgefallene, laufende und erledigte Einheiten sind gesperrt. Optional `ziel` mit `name` und `datum` setzen.
- Pflichtfelder sind `datum` (YYYY-MM-DD), `titel` und `bloecke`. Optional sind `zeit` (HH:mm), `bis`, alternativ `tageszeit`, außerdem `anlass`, `route`, `erinnerung` vor einem festen Termin sowie Intervalle `trinken` und `essen` in Minuten. Für getrennte Einheiten stehen `block` als Gruppenname, `nach` (ID oder ref) und `direkt` oder `pauseMinuten` zur Verfügung.
- Für eine gemeinsame Aufzeichnung 1 bis 16 geordnete Sportblöcke in `bloecke` angeben. Jeder hat `sport` und `abschnitte`. Wiederholte Sportarten sind möglich. Die App erzeugt manuell bestätigte Wechsel selbst. Nur eine Gesamtbewertung abfragen.
- Schwimmen ist ausschließlich als erster oder einziger Block erlaubt. Vereinstraining darf ohne Abschnitte bleiben. Schwimmvorgaben dienen zum Nachlesen. Keine Live-Aufzeichnung im Wasser. Zeit und Strecke können freiwillig am Ende eingetragen werden.
- Jeder Abschnitt hat entweder `uebung` mit ID oder `aufgabe` für eine freie Aufgabe. Optional ersetzt `ansage` die Standardansage, daher die konkrete Vorgabe mitsprechen. Eine reine Pause wird als `{"pause":30}` in Sekunden geschrieben. Für Wiederholungen `{"runden":3,"abschnitte":[...]}` ohne weitere Verschachtelung verwenden. Maximal 300 Abschnitte einschließlich Wechsel nach Auflösung.

## Umfang und Intensität

Genau einen Umfang wählen, etwa `{"typ":"meter","wert":400}` im Feld `umfang` oder kurz `"meter":400`. Weitere Einheiten sind `sekunden`, `minuten`, `wiederholungen` und `manuell` mit true. Werte sind ganze Zahlen.

Optional genau eine `intensitaet` ergänzen. Keine parallelen Zielbereiche angeben.

| typ | Vorgabe |
|---|---|
| hfmax | von und bis als ganze Prozent der maximalen Herzfrequenz (1–100, aufsteigend) |
| geschwindigkeit | von und bis in km/h, Dezimalpunkt möglich |
| pace_km | von und bis in MM:SS pro Kilometer, schnellere Zeit zuerst |
| pace_100m | wie oben pro 100 m beim Schwimmen |
| subjektiv | wert aus Sehr locker, Locker, Moderat, Anstrengend, Sehr anstrengend |

## Herzfrequenz

Die Trainingsdaten enthalten oben `hfMax` in bpm oder null. Nur nach Absprache festlegen oder ändern, auch als eigenständige Änderung wie `{"version":2,"basis":"beispiel","hfMax":180}`. Erlaubt sind ganze Zahlen von 100 bis 250. Bei fehlendem Wert nachfragen. Keine HFmax aus beobachteten Spitzen ableiten.

Für neue Pulsziele ausschließlich `"intensitaet":{"typ":"hfmax","von":65,"bis":75}` verwenden. Die HFmax muss bereits hinterlegt sein oder mit derselben Änderung gesetzt werden. Die App rechnet die Grenzen für offene Einheiten auf ganze bpm um. Keine alten `puls`-Vorgaben in bpm senden. Frühere absolute Ziele bleiben in der App gültig und sind in der Planansicht des Exports nur bei passender HFmax als gerundete Prozentwerte verfügbar. Die lokale Anzeigeeinheit wählt der Nutzer selbst. Messwerte wie `avgBpm` und `maxBpm` bleiben in bpm. `lowPct` und `highPct` in absolvierten Abschnitten sind Prozentziele.

## Rückblick

`sessions` enthält Einheiten mit Status. In `activities` stehen gemeinsame Bewertungen, Notizen und Gesamtwerte. `bloecke` enthält aufgezeichnete Teilzeiten, Strecken und verfügbare Pulszusammenfassungen inklusive Wechsel. `steps` enthält tatsächliche Werte in `actual` (Sekunden), `actualMeters`, `actualReps` sowie ggf. `heartRate`. Blockindex und Sportart zusammen auswerten. Gesamtwerte enthalten nachgetragene Schwimmwerte bereits. Fehlende Messungen niemals als Null interpretieren.

### Ausdauer und Verlauf

Die folgenden Angaben dienen nur der Auswertung. Sie gehören nicht ins Änderungspaket. Die Detailansicht reicht von heute bis einschließlich vor 28 Tagen.

- `activities[].endurance` enthält pro aufgezeichnetem Lauf-, Rad- oder Wanderblock eine Auswertung. Alle Zeiten beziehen sich auf aktive Sekunden seit Blockbeginn. Manuelle Nachträge und Schwimmen erhalten keine künstlichen Messreihen.
- `recordingSource` kennzeichnet „Garmin“ oder „Smartphone + Garmin“. Eine zusammengeführte Aufzeichnung zählt einmal. Dauer, Strecke und Plan stammen dann vom Handy. Garmin ergänzt unter anderem Pulslücken. `calories` sind Kilokalorien, sofern für die Einheit verfügbar.
- Bei Läufen sind `stepCount` (Schritte beider Füße), `avgCadenceSpm` (Schritte pro Minute) und `avgStepLengthCm` (Zentimeter je Schritt) optional. `stepCountEstimated` und `stepLengthEstimated` kennzeichnen Schätzungen. Bei `runningOverlapOnly` gelten die Laufmetriken nur für gemeinsam aufgezeichnete Zeiträume. Dann keine Gesamtschrittzahl oder Schrittlänge aus der gesamten Handystrecke ableiten.
- `endurance[].runningSeries` enthält bei verfügbaren Messungen 30-Sekunden-Fenster mit `startS` und den Mittelwerten `cadenceSpm` und/oder `stepLengthCm`. Über die Startsekunde mit `series` verbinden. Lücken sind unbekannte Werte. Die letzte Zeitspanne kann kürzer sein.
- `series` enthält bis zu 30 Sekunden lange Fenster in der Reihenfolge von `seriesColumns`. Fehlende Fenster und `null` bedeuten unbekannt. Die Spalten sind Start, Dauer, mittlerer Puls (mindestens drei Messungen), erfasste Meter, km/h, Aufstieg und Abstieg in Metern, vorzeichenbehaftete mittlere Steigung in Prozent und durch Bewegung abgedeckte Sekunden. Bei Lücken ist die Strecke ggf. unvollständig. Vergleiche Tempo und Puls möglichst bei ähnlicher Steigung. Höhenwerte sind geglättete Schätzungen. Bei kurzen Strecken oder unzureichender Abdeckung fehlt die Steigung.
- Die Geschwindigkeit in `series` und die Zuordnung in `speedSeconds` verwenden die geglättete Bewegung innerhalb eines Abschnitts (zentriertes Fenster bis 60 Sekunden, bei kurzen Abschnitten kürzer). Die Geschwindigkeit fehlt bei weniger als 80 % Zeitabdeckung. Pace in Sekunden pro Kilometer ergibt sich aus 3600 geteilt durch km/h. Die erfassten Meter und Kilometerzeiten bleiben unabhängig von der Glättung.
- `ascentM`, `descentM` und `elevationCoveredM` gelten für den ganzen Block mit auswertbarer Höhe. Bei mehreren Blöcken die Höhenmeter einmal pro Block summieren. `heightSource` benennt die Quelle (`gps`, `barometer` oder `mixed`). Kleine Richtungswechsel im Höhenprofil zählen erst ab 5 m bei GPS bzw. 2 m bei Luftdruck. Deshalb die Summen direkt verwenden und nicht aus den Fenstern addieren. Lücken, Wetter und GPS-Drift können die Schätzung beeinflussen.
- `splits` enthält je Kilometer die aktive Zeit in Sekunden und ggf. den Durchschnittspuls. Der letzte Eintrag kann kürzer sein, siehe `meters`. Bei größeren Lücken fehlen Zwischenzeiten. `steps[].speedSeconds` enthält geschätzte Sekunden unterhalb, innerhalb und oberhalb der Zielgeschwindigkeit in dieser Reihenfolge. Eine höhere Geschwindigkeit bedeutet eine kürzere Pace. Grundlage ist die gemessene Bewegung, die Live-Anzeige kann abweichen.
- `recovery` vergleicht den mittleren Puls der letzten zehn Sekunden am Abschnittsende (`atSecond`, `baselineBpm`) mit den entsprechenden Fenstern 60 bzw. 120 Sekunden später. Positive `drop60Bpm` oder `drop120Bpm` bedeuten einen Rückgang. Ohne nutzbares Abschnittsende dient das höchste Zehnsekundenmittel als Ausgangspunkt (`reference` ist dann `peak` statt `stepEnd`). Nur bei tatsächlich nachlassender Belastung als Erholung deuten, den folgenden Abschnitt und das Tempo beachten. Nach Aufzeichnungsende gibt es keine Messung.
- `older` gruppiert ältere Aktivitäten nach Wochenbeginn (Montag) und Sportart. Für die Woche am Übergang die jüngeren Aktivitäten ergänzen. `kneeHistory` führt Knieangaben am Trainingstag und spätere Rückmeldung (`nextKnee`) beim ursprünglichen Training zusammen. Diese Angaben überschneiden sich mit `activities`. `olderDailySymptoms` enthält allgemeine Beschwerden aus älteren Tageschecks, die auch andere Ursachen haben können.
- `enduranceTruncated` zeigt an, dass Details wegen des Dokumentlimits entfallen sind. Die jüngsten Aufzeichnungen haben Vorrang. GPS-Koordinaten, absolute Höhen und einzelne Pulsmessungen bleiben lokal.

## Abschlussprüfung

Im selben Verzeichnis wie `validate.py` muss `schema.json` liegen. Mit `python validate.py aenderungen.json --daten trainingsdaten.json` den fertigen Vorschlag prüfen. Nur Exitcode 0 mit erfolgreichem Planabgleich erlaubt das Schreiben. `--nur-format` dient ausschließlich zum Testen einzelner Beispiele.

Geprüft werden der exportierte Stand, offene Einheiten, Übungsreferenzen, Zieltypen, Zeiten und Reihenfolge. Die App hat bei der Übernahme den letzten Stand und prüft zusätzlich lokal bekannte Einschränkungen wie laufende Trainings, archivierte IDs und Größenlimits. Die technische Prüfung beurteilt nicht die sportliche Eignung des Plans.
