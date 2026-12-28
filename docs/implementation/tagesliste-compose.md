# Gemeinsame Tagesliste in Compose

Der erste Schritt von [#487](https://github.com/ThonkTank/AI-Secretary/issues/487) verbindet das Kalenderblatt und die Karten mit der aktuellen Aufgabenprojektion. Der reguläre Start verwendet weiter die bisherige Ansicht. Der Vergleich braucht eine debuggable Installation des isolierten Testpakets.

```sh
adb shell am start -n de.thonktank.autosecretary.test/de.thonktank.autosecretary.MainActivity --ez de.thonktank.autosecretary.PREVIEW_COMPOSE_TODAY true
```

Der Schalter gilt nur für diese Activity. Sowohl die Produkt-App als auch der normale Start der Test-App bleiben unverändert. Die Test-App verwendet ihre eigene Datenbank.

## Datenfluss

`TodayComposeHostView` nimmt die vorhandenen Zustände und Aktionen entgegen. `TaskListStateOwner` besitzt Auswahl, Ansicht, Sortierung und Filter. `TaskListProjection` liefert die Reihenfolge. Der Wechsel zwischen „Heute“ und „Alle“ tauscht den gespeicherten Listenstand aus. Nach der ersten Katalog- und Tagesantwort wird die Position anhand des Zeilenschlüssels und des Versatzes wiederhergestellt.

`CalendarSheet` ist der erste Eintrag derselben Liste. Die Stufenzahl liefert den Mittelpunkt für `WoodGrainView`. Die gemeinsame Karte und die Grafikanbindung liegen in `src/main`, damit auch die isolierte Vergleichsaktivität dieselbe Implementierung verwendet.

## Prüfung

`TodayComposeHostRobolectricTest` prüft die Ausführungsidentität, das Aufklappen, die Auswahl und doppelte Termine. `ComposeGrainBridgeRobolectricTest` prüft Ringpositionen nach Größenwechsel und beim Zuklappen. Für die spätere Produktumstellung bleiben die vollständige Gesten- und Ablaufprüfung sowie der Vergleich am physischen Gerät erforderlich.
