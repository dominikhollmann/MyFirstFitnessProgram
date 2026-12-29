# Entwicklung und Prüfung

## Einstieg

JDK 17 und Android SDK mit Plattform 37.1 und Build Tools 36.0.0 installieren. Für das Signieren in CI wird zusätzlich 35.0.0 verwendet. SDK über ANDROID_HOME oder eine lokale local.properties einbinden. Mindestversion ist API 30, Zielversion API 36. Den Gradle-Wrapper des Projekts verwenden.

```powershell
.\gradlew.bat --build-cache testDebugUnitTest lintDebug lintRelease assembleDebug
```

Unter Linux und macOS den Wrapper mit `./gradlew` starten. Die [Emulator-Tests](PC-TEST.md) laufen lokal und benötigen einen separaten Android-Emulator. Die [Geräteprüfungen](STATUS.md) ergänzen sie für Sensoren, Standort und Audio.

## Orientierung im Code

Die Android-Quellen liegen unter `app/src/main/java/de/myfirstfitness/training`, JVM-Tests unter dem entsprechenden Pfad in `app/src/test`.

- **Store.kt** verwaltet die lokalen Daten mit Room. Beim Ändern der Datenbank Migration, Schema und Wiederherstellung prüfen. Die lokale Datenbank ist führend.
- **Agenda.kt** ordnet Aufzeichnungen dem Kalender zu. **StatsData.kt** aggregiert Sportblöcke und Tageschecks. Für kombinierte Einheiten Dauer und Strecke nur einmal zählen.
- **PlanBridge.kt** prüft eingehende Planänderungen und ordnet Übungsleistungen zu. **PlanData.kt** bildet Zusammenfassungen. **DriveSync.kt** verwaltet den optionalen Austausch und prüft die Planbasis. Sicherungen ausschließlich über den Android-Dateidialog verwenden.
- **TrainingSpeech.kt** steuert die Ansagetexte. Halbzeit bei Kombinationen pro Lauf- und Radblock prüfen. **HeartRate.kt** enthält die HFmax-Umrechnung.

Für Tests und Fehlermeldungen synthetische Daten verwenden. Keine Sicherungen, Schlüssel, GPS-Rohdaten oder persönliche Pläne einchecken. Nach Änderungen an KI-Quelldateien den Ablauf in [AGENTS.md](../AGENTS.md) beachten.

## Mehrjährige Historien messen

```powershell
$env:TRAINING_BENCHMARK='1'
try {
    .\gradlew.bat --build-cache testDebugUnitTest --tests '*HistoryPerformanceTest' --rerun
    Select-String -Path app/build/test-results/testDebugUnitTest/*HistoryPerformanceTest.xml -Pattern BENCH
} finally {
    Remove-Item Env:TRAINING_BENCHMARK
}
```

Der normale Test prüft fünf Jahre ohne zeitliche Grenzwerte. Der Messlauf verwendet je Jahr 365 Aktivitäten mit je zwölf Abschnitten und einem Tagescheck pro Tag. Laufen, Radfahren und Krafttraining wechseln sich ab. Pro Messpunkt gibt es einen Aufwärmdurchlauf und sieben Messungen. Die Tabelle zeigt lokale Mediane in Millisekunden auf der Windows-JVM mit JDK 17.

| Jahre | Einheiten | Kalenderindex und Tagesabrufe | Gesamtstatistik | Export vorher | Export nachher |
|---:|---:|---:|---:|---:|---:|
| 1 | 365 | 2,5 | 5,2 | 46,1 | 8,0 |
| 5 | 1.825 | 5,1 | 13,4 | 96,3 | 19,8 |
| 10 | 3.650 | 6,8 | 18,4 | 230,8 | 25,9 |

Der Export umfasst die JSON-Serialisierung. Die Übungsleistungen werden gemeinsam in einem Durchgang über die sortierte Historie gesammelt. Die Tests prüfen unter anderem die Reihenfolge der Sätze, ältere Datensätze ohne Übungs-ID und die Begrenzung auf zwölf Einträge pro Übung. Die Zeiten hängen von JVM und Rechnerlast ab. Nicht gemessen werden Room-Lesezeit, große GPS- und Pulsreihen, Netztransfer, Speicherbedarf oder Rendering auf einem Telefon.

## CI und Veröffentlichung

Auf Pull Requests prüft der Android-Workflow das Planformat, JVM-Tests, Lint und den Release-Build. Auf main vergleicht `.github/scripts/verified_tree.py` den Dateistand mit dem geprüften PR. Bei erfolgreichem Nachweis genügt der Release-Build, sonst läuft die volle Prüfung. Die Signierung erfolgt separat auf main. Details zu Versionierung und Schlüsseln stehen in der [README](../README.md#updates).

`setup-gradle` sichert das Gradle-Benutzerverzeichnis. Nur main schreibt den Cache. Mit `--build-cache` kann Gradle auch Ergebnisse einzelner Aufgaben mit identischen Eingaben übernehmen. In den Logs zeigt `FROM-CACHE` wiederverwendete Ergebnisse an. Änderungen an der Versionsnummer können einzelne Aufgaben erneut auslösen. CodeQL liest den Gradle-Cache für Abhängigkeiten und kompiliert Java/Kotlin mit `--no-build-cache`, damit die Analyse den Compilerlauf sieht.
