# Gemeinsame Tagesliste in Compose

Die Vorschau aus [#487](https://github.com/ThonkTank/AI-Secretary/issues/487) verbindet das Kalenderblatt und die Karten mit der aktuellen Aufgabenprojektion. Der reguläre Start verwendet weiter die bisherige Ansicht. Der Vergleich braucht eine debuggable Installation des isolierten Testpakets.

```sh
adb shell am start -n de.thonktank.autosecretary.test/de.thonktank.autosecretary.MainActivity --ez de.thonktank.autosecretary.PREVIEW_COMPOSE_TODAY true
```

Der Schalter gilt nur für diese Activity. Sowohl die Produkt-App als auch der normale Start der Test-App bleiben unverändert. Die Test-App verwendet ihre eigene Datenbank.

## Datenfluss

`TodayComposeHostView` nimmt die vorhandenen Zustände und Aktionen entgegen. `TaskListStateOwner` besitzt Auswahl, Ansicht, Sortierung und Filter. `TaskListProjection` liefert die Reihenfolge. Der Wechsel zwischen „Heute“ und „Alle“ tauscht den gespeicherten Listenstand aus. Nach der ersten Katalog- und Tagesantwort wird die Position anhand des Zeilenschlüssels und des Versatzes wiederhergestellt.

`CalendarSheet` ist der erste Eintrag derselben Liste. Die Stufenzahl liefert den Mittelpunkt für `WoodGrainView`. Die gemeinsame Karte und die Grafikanbindung liegen in `src/main`, damit auch die isolierte Vergleichsaktivität dieselbe Implementierung verwendet.

## Schmale Blätter

Ein gemeinsamer Kopf enthält Titel, Fortschritt, Gefäß und Menü. Bei Standardschrift und kurzen Titeln ist das Papier 46 dp hoch. Die 48 dp hohen Bedienelemente reichen oben und unten je 1 dp über das Papier hinaus. Zusammen mit 3 dp Listenabstand bleiben 5 dp zwischen den Blättern. Lange Titel und große Schrift dürfen mehr Platz beanspruchen.

`XpVesselView` zeichnet bei normalen Aufgaben den Betrag mittig. Das Modell liefert weiterhin Füllbasis, Bereitschaft und die Angaben für TalkBack. Die Ablaufzeile zählt ihre Läufe und die abholbereiten Gefäße. Geöffnet übernimmt `FlowChainStripView` die einzelnen Läufe. Der Streifen und die übrigen Elemente verwenden dieselben Blattkoordinaten für Jahresringe und Textaussparungen.

`TaskListDrop.Order` behandelt Tagesfolge und Prioritätsgruppen für beide Ansichten. Die vorläufige Verschiebung endet bei einer aktualisierten Reihenfolge oder einem Schreibfehler. `SheetAction` und `StepActionDispatch` verbinden die Aktionsbeschriftungen mit der Ausführung. Das XP-Ziel ist nur gültig, solange seine Mitte zu sehen ist.

## Prüfung

`TodayComposeHostRobolectricTest` prüft die Ausführungsidentität, das Aufklappen, die Auswahl und doppelte Termine. `ComposeGrainBridgeRobolectricTest` prüft Ringpositionen nach Größenwechsel und beim Zuklappen.

`TaskListViewportTest` prüft beide Ansichten mit 1.200 Einträgen. Der Compose-Fall öffnet nach der Rückkehr aus dem Chat und dem Neuaufbau der Activity das Menü der gewählten Ausführung. `TodayInteractionInstrumentationTest` prüft in beiden Ansichten die Reihenfolge nach dem Ziehen und das automatische Scrollen am Rand. Die Datenbank bleibt beim ersten Ablegen kurz gesperrt, damit die vorläufige Anzeige und die gespeicherte Reihenfolge getrennt geprüft werden.

Im Szenario `list` vergleicht `TaskCardComparisonInstrumentationTest` die sichtbaren Aufgaben am Listenanfang und nach dem Scrollen. Das Artefakt `card-comparison` enthält die Aufnahmen und `visible-tasks.txt`. Der [Benchmark](../../card-benchmark/README.md) misst dieselbe Liste in beiden Startreihenfolgen. Die Produktumstellung setzt weiterhin die Sicht-, Funktions- und Leistungsprüfung auf dem physischen Pixel 8 voraus.
