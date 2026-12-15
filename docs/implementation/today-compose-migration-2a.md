# Today / Alle – Migrationsschnitt 2A

Teil von #487. Dieser Schnitt führt die gemeinsame Compose-Liste und die normale
Aufgabenkarte zusammen. Er erteilt keine Freigabe zur produktiven Umstellung.

## Implementierte Grenze

- `TodayListRows` verwendet weiterhin `TaskListProjection.rows` und
  `TaskListStateOwner.priorityFor`. Es ergänzt ausschließlich die Darstellungsidentität
  und die Ausführungsdetails. Schlüssel: TodayItemTarget, katalogeigener cardKey und
  Kalenderinhalt mit Duplikatordinal (die heutige Kalenderprojektion besitzt keine Provider-ID).
- `TodayComposeHostView` nimmt die bestehenden atomaren TodayScreenState-, Catalog-
  und Palette-Snapshots sowie die bestehenden ActionSinks entgegen. Es ist kein neuer
  ViewModel, Reducer oder Speicherpfad.
- Eine `LazyColumn` enthält normale Ausführungen, Vorlagen und Kalender sowie die
  vorerst unveränderten Filter-/History-Views. Stabile Keys und ContentTypes;
  separate speicherbare Scrollanker pro Scope. Reine Timerpublikationen verwenden
  dieselbe gemerkte Listenprojektion. `Snapshot.restBlocks(stepId)` sperrt wie im
  nativen Renderer Repetitionseingabe und Advance unabhängig vom angezeigten Timer;
  `forStep` bleibt ausschließlich die Anzeigeauswahl. Auch das Vergleichscontrol
  verwendet diese Sperre. Die vorhandene Step-Reorder-Geste erhält einen
  ScrollHost-Adapter zur LazyList; Task-Level-Drag bleibt Teil von 2B.
- Sieben wiederverwendbare Kotlin-Dateien aus cardPrototype wurden nach main
  verschoben, nicht kopiert. Der Benchmark nutzt dieselbe Karte und dieselben
  Grafikbrücken; seine ComparisonActivity und Session bleiben isoliert.
  Die alten Funktionsnamen/Testtags bleiben während dieses Vergleichs absichtlich stabil.
- Die normale App behält den nativen Renderer. Ausschließlich ein expliziter Intent
  auf der isolierten, debuggable App-ID `de.thonktank.autosecretary.test` aktiviert
  den neuen Pfad im echten DashboardRenderer. Ein nicht unterstützter Scope
  (FLOW_TASK_SHEET/TASK, Flow-Ketten oder nicht zuordenbare
  Standalone-Focus-Karte) fällt vollständig auf die alte Darstellung zurück.
  Es wird keine Sonderkarte verschluckt und kein zweiter Persistenzweg eingeführt.

Testzugang nach Installation des isolierten Instrumentation-APK:

```sh
adb shell am start -n de.thonktank.autosecretary.test/de.thonktank.autosecretary.MainActivity \
  --ez de.thonktank.autosecretary.PREVIEW_COMPOSE_TODAY true
```

Der normale Start ohne Extra und die Produktions-App verwenden weiterhin den
bisherigen Pfad. Keine persistierte Renderer-Einstellung und keine öffentliche Featureflag.

## Prüfungen und Folgegrenze

TodayListRowsTest prüft unterschiedliche Ausführungen/Platzierungen derselben Aufgabe,
Scope/Sortierung, Kalenderidentität und alle 1.200 Platzierungen. TodayComposeHostRobolectricTest
prüft die tatsächlich lazy gerenderte 1.200er-Liste, getrennte Scrollanker,
Disposal/Wiederbetreten sowie eine Karte, die erst nach autoritativer Auswahl aufklappt.
Der Hosttest prüft außerdem aktive REST hinter einem DURATION-Timer (laufend/pausiert,
kompakt/expandiert) sowie Freigabe bei beendeter oder fremder REST.
Die bisherigen nativen Produkt- und Prototypprüfungen bleiben unverändert bestehen.

Basis 2A: reguläres Gate und Explorationsbenchmark an [573e8909](https://github.com/ThonkTank/AI-Secretary/commit/573e8909e790f5be6e4fd85517ad40c79ceea6aa) grün (keine physische Abnahme).
Erster 2B-Schnitt: versteckte Heute-Zeilen bleiben in derselben LazyColumn, nach
den normalen Zeilen und vor der History. Nur die Anzeige der Gruppe ist lokaler
Saveable-UI-Zustand; die Wiederherstellung verwendet TodayAction.restoreTask mit
unveränderter Identität und wartet auf die autoritative Projektion. In Alle gibt
es keine versteckte Gruppe. Keine Reward-/Auswahl-/Reorder-Aktion für verborgene
Zeilen. Der vorherige Fallback allein wegen vorhandener versteckter Zeilen entfällt;
die übrigen Fallback-Bedingungen bleiben bis zur jeweiligen Parität bestehen.
Hostgegenprobe: Gruppe, Restore-Identität, autoritative Publikation, Scopewechsel.
Das Vollgate inklusive Host, Android und Soak am [c9f8deb4](https://github.com/ThonkTank/AI-Secretary/actions/runs/49466782605) ist grün; die Vektor-Gruppenprobe nutzt ausschließlich im Test den nativen Grafikmodus.
`TaskListViewportTest.isolatedComposePreviewRestoresHiddenExecutionWithoutSwitchingRenderer`
prüft zusätzlich den echten isolierten App-Einstieg: Hide-Setup über den bestehenden
TodayAction-Eingang, sichtbare Nachbarzeile, dieselbe Ausführung in Alle,
Rückkehr zur Gruppe und Einblenden über die echte Oberfläche mit persistierter
Identität. Kein Nachweis der Hide-Geste oder eines mittleren Scrollankers; diese
bleiben Teil der weiteren 2B-Parität. Neues Gate noch ausstehend.

Noch offen: Schnitt 2B (Flow-/TASK-Zeilen, vollständiger
Task-Level-Reorder und Pending-Drop-Reconciliation, gemeinsame Menü-/Swipe-Aktionen
statt SwipeHeader-Referenz, History-/Filtermigration, listenweite Exit-Animation und
vollständige Scroll-/Lifecycle-/Reward-Abnahme) sowie 2C (Altpfad/Experiment entfernen,
visuelle und physische Pixel-8/API-37-Performanceabnahme). Der Übergang
verwendet vorerst den vorhandenen Host-/Step-Reorder-Adapter; er beweist noch keine
vollständige Gestenparität. Die PRs #490 und #484 werden nicht mit dieser Änderung
vermengt. Bei Integration die verschobenen Prototyp-Dateien mit den Testtreiberkorrekturen
aus #490 abgleichen; kein Merge vor aktuellen erforderlichen grünen Checks.
