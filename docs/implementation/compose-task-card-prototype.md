# Vergleichsprototyp der normalen Aufgabenkarte

Der Prototyp vergleicht die normale Aufgabenkarte aus `TodayOverviewView.TaskRow` mit
`TaskCardPrototype`. Er ist ein Experiment für die nächste Architekturentscheidung. Die
produktive Today-Oberfläche verwendet weiterhin ihren bestehenden Renderer.

## Grenzen und gemeinsame Verträge

Die gemeinsam verwendete Karte und ihre Grafikbrücken liegen seit [Schnitt 2A](today-compose-migration-2a.md)
im main-Source-Set. Vergleichs-Activity und Session bleiben im experimentellen `app/src/cardPrototype`.
Im echten Dashboard ist die Compose-Vorschau nur in der isolierten debuggable Test-App mit
explizitem Intent-Extra erreichbar; der normale Produktstart bleibt nativ. Daraus folgt kein
Nachweis, welche gemeinsamen Klassen R8 aus dem signierten APK entfernt.
Der Benchmark verwendet eine eigene Paket-ID `de.thonktank.autosecretary.benchmark`,
Release-Optimierung, Resource Shrinking, Debug-Signatur und ein nicht debuggbares,
profilierbares Target. Nur in diesem separaten Paket ist die Vergleichs-Activity exportiert.

`TaskCardComparisonActivity` wählt einen Renderer. Ein Wechsel erhält dieselbe
`CardPrototypeSession`, dieselbe In-Memory-Room-Datenbank und denselben `TodayViewModel`.
Der bisherige `TodayActionSink` ist die einzige Eingangsgrenze der Karte; die Session zeichnet
die Eingaben auf und leitet sie unverändert weiter. Datenspeicherung, Validierung,
Wiederholungsergebnisse, XP und Reorder verwenden die vorhandenen Fachoperationen.

Der vorhandene `TodayDialogHost`, `StepEditorComposeHostView`, `TaskEditorViewModel` und
`TaskManagementViewModel` bedienen auch das Experiment. Eine Activity-Neuerstellung erhält
Entwurf und Session. Nach endgültigem Verlassen wird die Session freigegeben. Ein neuer
Prozess beginnt absichtlich mit einer frischen Testdatenbasis; das ist kein Ersatz für die
produktiven Wiederherstellungs- und Upgrade-Tests.

Die Session besitzt separate Präferenzen und Editor-Dateien. Ihre Timer verwenden den echten
`TimerManager` und `RoomTimerSessionStore`, aber einen an die Session gebundenen
Vordergrund-Scheduler. Dieser beansprucht keine exakten Android-Alarme. Der bestehende
Capability-Hinweis kann deshalb erscheinen. Hintergrundalarme, Benachrichtigungsnavigation
und Prozesswiederherstellung werden weiter durch die produktiven Timer-Tests geprüft.

## Kartenumfang

| Bedienpfad | Umsetzung |
| --- | --- |
| Karte öffnen und schließen | Bestehende Aufgaben-Auswahl im Today-Zustandsbesitzer |
| Titel, Fortschritt, Aufgabe-Menü, XP-Gefäß | Gemeinsame Projektion und bestehende Ressourcen |
| Checkbox, Wiederholungen, Sätze und Dauer | Vorhandene `StepExecutionUiAction` und Today-Aktionen |
| Satz korrigieren, Timer starten/pausieren/fortsetzen/zurücksetzen | Vorhandener Wiederholungs- und Timerzustand |
| Schritt bearbeiten, hinzufügen, bestätigt entfernen | Bestehender Editor und transaktionale Schreibpfade |
| Wischen und Umsortieren | Begin/Preview/Drop/Cancel, Randscrollen und Accessibility-Aktionen |
| XP-Fluganimation | Bestehende `RewardAnchorRegistry` und `RewardAnimator` |
| Jahresringe und Papier | Bestehende Geometrie, Cache, native Gefäße und Taupunkte |

Ablaufketten, Kalenderzeilen, Vorlagen ohne Ausführung und die Migration der gesamten Liste
liegen außerhalb dieses Experiments.

`ComposeGrainBridge` registriert tatsächliche Textzeilen und sichtbare Anker in lokalen
Kartenkoordinaten. Abgeschnittene und entfernte Inhalte verlassen diese Registrierung.
Geometrie wird erst mit den endgültigen Abmessungen an den bestehenden Renderer übergeben.
Masken-, Farb- oder Timertext-Änderungen sollen keine neue Jahresringgeometrie aufbauen.

Eine akzeptierte Wischgeste sichert den sichtbaren Kartenausschnitt, solange die eingebetteten
Android-Grafiken noch am Bildschirm hängen. Erst das tatsächliche Entfernen aus der vorhandenen
Projektion startet den 145-ms-Exit; verbleibende Zeilen rücken über 160 ms nach. Die Animation
behält ausschließlich Pixel und keinen zweiten bedienbaren Komponentenbaum. Ein gezielter
Pixeltest prüft, dass auch die nativen Grafikanteile nach dem Entfernen erhalten bleiben.

## Vergleich starten

```bash
./gradlew :app:installCardBenchmark
adb shell am start -n de.thonktank.autosecretary.benchmark/de.thonktank.autosecretary.TaskCardComparisonActivity \
  --es renderer native --es scenario training
```

`renderer` akzeptiert `native` oder `compose`; `scenario` akzeptiert `training`, `routine`
oder `stress`. `--ez expanded false` startet geschlossen. Der Renderer-Button wechselt bei
laufender Activity ohne Zurücksetzen der Daten. Die Test-Buttons führen die echte
Auf-/Zuklapp-Aktion bzw. die erste projizierte Schrittaktion aus. „Timerprobe“ startet den
ersten offenen Dauerschritt und setzt dessen Timer beim nächsten Tippen zurück. Der warme
Messlauf bestätigt dabei zuerst den echten Timer-Capability-Hinweis und setzt den Timer
zurück, damit der spätere Schrittvergleich keinen erstmaligen Berechtigungsdialog misst.

Training enthält alle vier Mengenarten, Notizen und ein bereits gebuchtes Satzergebnis.
Routine enthält einen erledigten Schritt. Stress enthält 24 Schritte, längere Texte und
40 Satzplätze. IDs und Ausgangsdaten sind pro Szenario reproduzierbar.

## Nachweise und Entscheidung

Die neuen Hosttests prüfen die Grafikbrücke und die isolierte Session. Native
Instrumentation prüft Rendererwechsel, echte Transaktionen, Entwürfe, Abbrechen,
Neuerstellung, Scrollposition, Menüs und Gesten. Frühere Vergleichsnachweise stammen aus
API-26/35/37-Läufen. Für den aktuellen Stand gelten das reguläre PR-Gate (einschließlich der
animierten nativen API-37-Suite) und die separate physische Pixel-8-Abnahme aus #487.

`TaskCardComparisonInstrumentationTest` schreibt für drei Szenarien und zwei
Klappzustände gepaarte PNGs in `card-comparison` unter dem Android-Test-Ausgabeverzeichnis.
Die CI veröffentlicht sie als Artefakte. Es werden keine bestehenden Referenzbilder
automatisch ersetzt und keine visuellen Toleranzen herabgesetzt.

Ein offener visueller Punkt aus den ersten Bildpaaren ist die kräftigere Textrasterung auf
API 26. Die angeforderten Schriftfamilien und Gewichte stimmen überein; auf API 35 liegen die
verglichenen Schriftpixel bereits sehr nahe beieinander. Native Texte mit Halo verwenden
ausdrücklich Software-Layer, während Compose den Hardwarepfad verwendet. Der damalige
[AOSP-Hardware-Renderer](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-8.0.0_r1/libs/hwui/GammaFontRenderer.cpp)
wendet eine Gammakorrektur auf Glyphenmasken an; dies ist eine mögliche Erklärung, noch kein
Nachweis der konkreten Emulatorursache. Ein eigener Pixelvergleich prüft halbtransparente
Flächen und Text mit bzw. ohne Halo ohne, mit einfachem und mit verschachteltem
Removal-Recording. So wird ein versehentlicher Mehrfachauftrag separat geprüft. Die sichtbare
API-26-Abweichung bleibt Bestandteil der ausstehenden visuellen Migrationsabnahme.

Das separate [Benchmark-Modul](../../card-benchmark/README.md) misst Kaltstart,
Frame-Zeiten und Speicher im gleichen optimierten Target. Zwei Läufe mit umgekehrter
Rendererreihenfolge trennen Reihenfolgeeffekte von der Darstellungsänderung. APK-Hashes,
Quellstand, Gerätebedingungen, Rohdaten und Traces gehören zum Ergebnis. Der Auswerter
erteilt keine automatische Migrationsfreigabe.

Der vollständige erste Frame wartet auf die tatsächliche Übernahme der aktuellen Konturdaten
in die sichtbaren `WoodGrainView`-Instanzen. Dafür besitzt der bestehende Renderer ausschließlich
ein lesendes Bereitschaftssignal; seine Berechnung und Cachelogik bleiben gleich. Ein Timeout
erzeugt keinen erfolgreichen Ready-Marker. Warme Zustandswechsel behalten ihren normalen
Renderzeitpunkt.

**Entscheidung:** Die produktive Ablösung bleibt offen, bis visuelle und funktionale
Gleichwertigkeit sowie Messungen auf einem repräsentativen physischen Gerät vorliegen.
Emulatorwerte sind explorative Vergleichsdaten und tragen keine Aussage über die
Performance auf dem Zielgerät. Eine später freigegebene Migration muss die ersetzte
Legacy-Kartenimplementierung im selben abgeschlossenen Schritt entfernen.

## Routine: Untersuchung der zusätzlichen Kosten

Die historische Messung am Quellstand `c33c0952890ddbe428a41b7930bff10bb04c9f6c`
([Lauf 47697293825](https://github.com/ThonkTank/AI-Secretary/actions/runs/47697293825))
zeigte für Routine 22,73 ms nativ gegenüber 28,07 ms mit Compose beim Median der
Frame-P95-Werte. Der anonyme RSS-Spitzenwert lag im Median um 6,76 MiB höher. Die Richtung
dieser beiden Unterschiede blieb in beiden Reihenfolgeblöcken erhalten. Dies sind
Emulatorbeobachtungen; `frameDurationCpuMs` misst die verstrichene Zeit vom Beginn des
UI-Frames bis zum Ende des RenderThread-Frames, nicht die tatsächliche CPU-Belegung.

Für die Zuordnung wurden alle 20 Routine-Warmtraces ausgewertet: fünf Wiederholungen pro
Renderer und Reihenfolgeblock. Die Rohdaten wurden unverändert aus Artefakt `16008919384`
extrahiert und über Größe und SHA-256 geprüft. Das kleinere Tracepaket `16011296296`
aus [Lauf 47705674786](https://github.com/ThonkTank/AI-Secretary/actions/runs/47705674786)
hat SHA-256 `681677fd8d1e99e78eae7d62dc3688f85fde5658bb67a738387e56b392fd5144`.

Die Analyse verwendet `perfetto==0.59.1`, den nativen Processor `v59.1` und den
Frame-Zuordnungsvertrag von AndroidX `benchmark-macro 1.5.0`. Alle 6.571 ursprünglichen
Frame-Samples wurden einschließlich ihrer gepaarten CPU-/Overrun-Werte nanosekundengenau
wiedergefunden. Dazu wird auch der binäre Frame-ID-Lookup von AndroidX unverändert
nachgebildet; die Zuordnung benötigt keinen nachträglichen Ausschluss zusätzlicher Samples.
In keinem der 20 Traces wurden nichtnullige Perfetto-Fehlerstatistiken
gefunden. Die Auswertung trennt tatsächlich geplante CPU-Zeit (`Running`), Wartezeiten
und die Wandzeit benannter Abschnitte.

### Historischer Befund

Die folgende Tabelle zeigt tatsächliche CPU-Millisekunden über den gesamten etwa
12,5–12,7 Sekunden langen warmen Bedienablauf, jeweils als Median der fünf Wiederholungen.
Es sind keine Zeiten pro Frame.

| Thread | Native-first: nativ / Compose | Compose-first: nativ / Compose |
| --- | ---: | ---: |
| Main | 345,72 / 472,73 | 342,33 / 508,55 |
| RenderThread | 4.747,11 / 4.763,32 | 4.583,87 / 4.896,80 |
| Grain-Worker zusammen | 46,41 / 88,76 | 45,21 / 90,72 |
| HeapTaskDaemon | 32,11 / 70,31 | 37,65 / 72,70 |

Zusätzliche Arbeit in der Compose-Variante ist damit belegt. Ihre Ursache ist aus diesen
Traces allein nicht auf eine bestimmte Quellstelle zurückzuführen. Insbesondere belegt die
höhere Grain-Worker-Zeit noch keine doppelten Konturberechnungen.

Bei den 336 Frames auf oder oberhalb des ursprünglichen P95 der jeweiligen Wiederholung
liegt die typische tatsächliche UI-CPU-Zeit unter 0,6 ms; ein großer Teil ihrer Wandzeit
liegt in `postAndWait` und der anschließenden Renderverarbeitung. Der Median der
Recomposition-Zeit in diesen Frames ist null. GL-Abschnitte enthalten dabei Emulatorarbeit
und Synchronisation; ihre Wandzeit beweist weder ausschließliches Warten noch Kosten einer
physischen GPU. Verschachtelte Abschnitte und parallel laufende Threads werden nicht zu
einem vermeintlichen Gesamtaufwand addiert. Frame-Beobachtungen werden zuerst je Wiederholung
zusammengefasst; einzelne Frames gelten nicht als unabhängige Messwiederholungen.

### Gezielte Diagnose

Vier konstante Trace-Namen machen die verdächtigen Pfade sichtbar. Sie enthalten keine
Aufgabentexte oder IDs und verändern weder Bedienablauf noch Berechnungen. Der Activity-Trace
bleibt experimentell; die gemeinsam verwendeten Grafik-/Removal-Traces liegen mit ihren
Quellen in main. APK-Inhalt und R8-Entfernung sind damit nicht nachgewiesen.

| Trace-Abschnitt | Erfasste Arbeit und Grenze |
| --- | --- |
| `card.harness.render` | Synchroner Activity-Aufruf. Native Bindings laufen darin; spätere Compose-Komposition gehört nicht dazu. Kein direkter Vergleich der gesamten Rendererzeit. |
| `card.grain.resolve` | Auflösung von Koordinaten und Textmasken, auch bei früher Rückgabe oder später unverändert verworfener Geometrie. |
| `card.grain.bind` | UI-seitiger Bind und Anforderung an den Grafikrenderer; die anschließende Worker-Berechnung liegt außerhalb. |
| `card.removal.record` | Recording einschließlich verschachtelter Kindrecordings. Die Zeit wird durch Intervallvereinigung bestimmt, nicht durch Addition aller Dauern. |

Die zusätzlichen Trace-Aufrufe haben selbst einen Aufwand. Ein instrumentierter Diagnoselauf
ist deshalb gesondert auszuweisen; sein Vergleich mit dem historischen Lauf belegt keine
Performanceverbesserung. Eine Änderung am Renderer folgt erst aus einem belastbaren Befund,
nicht allein aus der höheren Gesamtsumme oder einer vermuteten Cache-Möglichkeit.

Der zugehörige [Untersuchungs-PR #478](https://github.com/ThonkTank/AI-Secretary/pull/478)
hält den Auswertungsstand, die Messidentitäten und die Sicherung der relevanten Rohdaten fest.
