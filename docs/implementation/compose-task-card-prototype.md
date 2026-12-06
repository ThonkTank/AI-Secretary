# Vergleichsprototyp der normalen Aufgabenkarte

Der Prototyp vergleicht die normale Aufgabenkarte aus `TodayOverviewView.TaskRow` mit
`TaskCardPrototype`. Er ist ein Experiment für die nächste Architekturentscheidung. Die
produktive Today-Oberfläche verwendet weiterhin ihren bestehenden Renderer.

## Grenzen und gemeinsame Verträge

`app/src/cardPrototype` wird ausschließlich in `debug`, `instrumentation` und `cardBenchmark`
eingebunden. Der normale Release enthält weder die Vergleichs-Activity noch die neue Karte.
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
Neuerstellung, Scrollposition, Menüs und Gesten. Die bestehenden API-26/35/37-Matrizen
führen diese Prüfungen zusätzlich mit aktivierten Animationen aus.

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
