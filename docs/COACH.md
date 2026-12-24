# Persönlicher Coach

Die Nutzung ist optional. Chat und Sonntagsplanung teilen sich 3 US-Dollar pro Kalendermonat (Europe/Berlin). Das gilt für die hier eingetragenen Standardpreise für Text, ohne Steuern, Hosting und fremde Anfragen an das OpenAI-Konto. Die Schätzung wird bei vollständigen Antworten mit dem gemeldeten Verbrauch abgeglichen. Der OpenAI-Account wird separat abgerechnet.

## Einmalige Einrichtung unter Windows

1. Einen eigenen [OpenAI-API-Projektschlüssel](https://platform.openai.com/api-keys) mit Guthaben und Zugriff auf GPT-5.4 und GPT-5.4 mini anlegen. Ein ChatGPT-Abo ist nicht erforderlich. Den Schlüssel ausschließlich im verdeckten lokalen Wrangler-Dialog eingeben. Keine Schlüssel in App, Git, Chat oder Shell-Befehle kopieren.
2. Ein eigenes Cloudflare-Konto im Workers-Free-Tarif mit workers.dev-Subdomain verwenden. Keine automatische Tarifumstellung erforderlich. Im Projektordner PowerShell 7 mit Node 24 öffnen und die folgenden Befehle nacheinander ausführen. Die Installation entfällt, wenn Wrangler bereits unter work/cloudflare vorhanden ist.

```powershell
npm.cmd install --prefix work/cloudflare --no-audit --no-fund wrangler@4.177.0
.\work\cloudflare\node_modules\.bin\wrangler.cmd login
.\tools\Connect-Coach.ps1
```

3. Das Skript veröffentlicht den Worker my-trainer-coach im angemeldeten Konto. Nur in einem Konto nutzen, in dem dieser Name für den Coach vorgesehen ist. Die ausgegebene HTTPS-Adresse notieren. Der einmalige Einrichtungscode liegt nach erfolgreichem Abschluss in der Zwischenablage. Code vertraulich übertragen, danach die Zwischenablage leeren.
4. In My TrAIner unter **Coach → Sportprofil & Einstellungen** den lokalen Profilentwurf laden, prüfen und speichern oder die sechs Felder selbst ausfüllen. Die optionale JSON-Datei enthält die Felder Ziele, Leistungsstand, Beschwerden, Verfügbarkeit, Ausrüstung und Vorlieben als Text. Sie gehört ausschließlich auf eigene Geräte.
5. Unter **Coach** die HTTPS-Adresse ohne Pfad und den Einrichtungscode eingeben. Mit **Verbinden** die Datenübermittlung aktivieren und bei Bedarf Benachrichtigungen zulassen. Einmal **Woche umplanen** testen, die Kostenanzeige und Vorschau prüfen. Bei Fragen antworten. Erst die Bestätigung ändert den aktiven Plan.

## Betrieb und Datenschutz

- Die Aktivierung ist auf ein Gerät ausgelegt. Für einen Wechsel `./tools/Connect-Coach.ps1 -NewDeviceOnly` ausführen. Sobald sich das neue Gerät koppelt, ist der frühere Zugang ungültig. Trennen auf dem Telefon entfernt den lokalen Zugang. Bei Geräteverlust sofort den Worker deaktivieren oder den OpenAI-Schlüssel widerrufen.
- Der Worker verarbeitet den Inhalt vorübergehend. Dauerhaft bleiben der Hash des Gerätezugangs, verbrauchte Code-Hashes sowie Anfragen-IDs, Abrechnungsmonate und Beträge im Durable Object. Keine Request-Bodies protokollieren. [OpenAI-Datenkontrollen](https://developers.openai.com/api/docs/guides/your-data) beachten. Die App sendet `store: false`. Freitext wird einschließlich Notizen übermittelt und kann Ortsangaben enthalten.
- Die App übermittelt ausgewählte Felder für Plan und Tageschecks seit 28 Tagen, bis zu 42 Tage zukünftigen Plan, maximal 60 aktuelle Aktivitäten mit bis zu 30 Abschnitten, ältere Summen je Sport und bis zu acht Gesprächsrunden. Lange Texte werden für den Kontext gekürzt. GPS-Punktetabellen werden nie abgefragt. Für die komplette Historie bleibt der manuelle Export verfügbar.
- Sonntag 19 Uhr ist die Voreinstellung in Gerätezeit. Android kann die Ausführung verschieben. Offline wartet der Auftrag auf Netz. Nach Ablauf der Zielwoche wird kein veralteter Plan nachgeholt. Verlorene Antworten werden nicht automatisch neu gekauft. Ein explizites erneutes Senden ist eine neue Anfrage.
- Vor der Generierung zählt der Dienst die Eingabe, reserviert zusätzlich einen Puffer für das Antwortschema und den gesamten möglichen Ausgabetext. Bei unbekannter Nutzung bleibt der Betrag bis zum Monatsende gebunden. Ohne sichere Preiszuordnung oder bei Ausfall der Budgetdatenbank startet keine Generierung. Preise vor Einsatz und bei Modellwechsel anhand der [Preisliste](https://developers.openai.com/api/docs/pricing) prüfen. Die lokale Anzeige ist keine Rechnung.
- Nur den bestehenden Worker mit unverändertem Durable-Object-Namen aktualisieren. Eine zweite Instanz hätte einen eigenen Kostenstand. Für reine Updates `.\work\cloudflare\node_modules\.bin\wrangler.cmd deploy --config coach/wrangler.toml` verwenden. Bei Ausfall bleiben die Trainingsfunktionen offline verfügbar.

## Prüfung ohne echte API-Anfragen

```powershell
node --experimental-sqlite --test coach/test/*.test.mjs
.\work\cloudflare\node_modules\.bin\wrangler.cmd deploy --config coach/wrangler.toml --dry-run
.\gradlew.bat testDebugUnitTest lintDebug lintRelease assembleRelease
```
