# Today / Alle – Migrationsschnitt 2A

Teil von #487. Dieser Schnitt führt die gemeinsame Compose-Liste und die normale
Aufgabenkarte zusammen. Er erteilt keine Freigabe zur produktiven Umstellung.

## Implementierte Grenze

- `TodayListRows` übernimmt die Zeilen der gemeinsamen `TaskListProjection`
  einschließlich Ausführung und Mehrfachkennzeichen. Es ergänzt nur die Darstellungsidentität.
  Der Sortieroverride kommt getrennt aus dem Managementzustand (`TaskListStateOwner.priorityFor`). Schlüssel: TodayItemTarget, katalogeigener cardKey und
  Kalenderinhalt mit Duplikatordinal (die heutige Kalenderprojektion besitzt keine Provider-ID).
- `TodayComposeHostView` nimmt die bestehenden atomaren TodayScreenState-, Catalog-
  und Palette-Snapshots sowie die bestehenden ActionSinks entgegen. Es ist kein neuer
  ViewModel, Reducer oder Speicherpfad.
- Eine `LazyColumn` enthält normale Ausführungen, Vorlagen und Kalender sowie die
  Compose-Listencontrols mit dem vorhandenen gemeinsamen Filterdialog sowie den einzeln lazy gebundenen History-Zeilen. Stabile Keys und ContentTypes;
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
  den neuen Pfad im echten DashboardRenderer. Die letzte Scope-Fallback-Bedingung
  (Standalone-Fokus) entfällt im Kandidaten; die Preview-Grenze selbst bleibt bis
  zur Paritäts-/Eignungsabnahme und zum Rückbau in 2C. Kein zweiter Persistenzweg.

Testzugang nach Installation des isolierten Instrumentation-APK:

```sh
adb shell am start -n de.thonktank.autosecretary.test/de.thonktank.autosecretary.MainActivity \
  --ez de.thonktank.autosecretary.PREVIEW_COMPOSE_TODAY true
```

Der normale Start ohne Extra und die Produktions-App verwenden weiterhin den
bisherigen Pfad. Keine persistierte Renderer-Einstellung und keine öffentliche Featureflag.

## Prüfungen und Folgegrenze

TodayListRowsTest prüft unterschiedliche Ausführungen/Platzierungen derselben Aufgabe,
Scope/Sortierung (beide Sortierungen desselben Katalogs), Kalenderidentität und alle 1.200 Platzierungen. TodayComposeHostRobolectricTest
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
bleiben Teil der weiteren 2B-Parität. [Vollgate 81038d3d](https://github.com/ThonkTank/AI-Secretary/actions/runs/49474739715) grün.

Menü-/Swipe-Schnitt 2B: [Android-Rotnachweis e4a0fb4c](https://github.com/ThonkTank/AI-Secretary/actions/runs/49483238607/job/152331723182)
für fehlendes „Auf morgen“ im Compose-Menü. `NormalTaskActions` ersetzt beide
normalen Swipe-Regeln durch eine Label-/Action-Ableitung; beide Renderer und
deren Accessibility nutzen diese. Das Menü löst die aktuelle Zeile über
`TaskListProjection.rows` anhand des exakten Item-Keys und des aktuellen Scopes
auf, einschließlich All-Override und Filter; ohne Treffer keine normalen
Swipe-Einträge. Keine Bindung an einen gemounteten normalen View, kein
zusätzlicher Zustand. Der native Header-Lookup bleibt nur für Sonderkarten
bis zu deren Migration in #487/2B und dem Rückbau in #489. Bestätigung,
Acknowledge-Reihenfolge und TodayAction-Eingang bleiben bestehen. Die
Scope-/Identitätsprobe im Host und die bestehende A/B-Menüprobe sind die
Prüfwege; tatsächliche zurückgestellte Room-Ausführung und Restore des
Menürequests bleiben gesondert zu prüfen. Der isolierte A/B-Vergleich übergibt
bei beiden Dialogaufrufen explizit den ungefilterten Heute-Scope (leerer Katalog,
kein Alle-Override), passend zu seiner direkt gebundenen Dashboard-Projektion.
[Gate 5ee53041](https://github.com/ThonkTank/AI-Secretary/actions/runs/49501784148):
Host grün, Android und Soak brechen beim echten App-Start mit fehlendem
`com.android.tools.r8.RecordTag` ab (MainActivity:145, Dialoghost).
Der im Menüumbau neu eingeführte Java-Record `NormalTaskActions.Choice`
ist eine plausible Ursache. Die reine Label-/Action-Paarung verwendet nun
eine gewöhnliche unveränderliche Klasse mit denselben Accessoren; keine
Änderung der Ableitung, der Menü-/Gesture-Assertions oder der Build-Konfiguration.
[Vollgate cac5cc4f, Versuch 2](https://github.com/ThonkTank/AI-Secretary/actions/runs/49512680797/attempts/2)
bestätigt App-Start und Menüparität im Emulator. Nur der vor Tests an HTTP 429
gescheiterte Soak wurde wiederholt; kein physischer Nachweis.

Restore-Grenze: [Host-Rotnachweis f398987b](https://github.com/ThonkTank/AI-Secretary/actions/runs/49533258360/job/152503008006)
zeigt, dass das wiederhergestellte Menü vor dem ersten Read eingefroren wird.
Der Host wartet nun auf das Ende des initialen Today-Reads und bei aktivem
Filter auch des initialen Katalog-Reads. Beide Zustände gehören den bestehenden
Read-Ownern; Auswahl-/Schreibpublikationen beenden nicht den Today-Read.
Katalog-Publikation und Fehler beenden das initiale Warten, Filteränderungen
und Requests nicht. Kein zusätzlicher persistierter Zustand, kein Polling.
Bei abgeschlossenem Read ohne Treffer bleiben nur die bisherigen Grundaktionen;
Fehler werden über die bestehenden Requests angezeigt. MainActivity nutzt für
beide Dialog-Aufrufstellen denselben atomaren Katalog-Snapshot. Die Hostprobe
mit frisch konstruierten Ownern prüft beide Read-Reihenfolgen sowie fehlende
Treffer und Read-Fehler ohne zusätzliche Fortschritts-/Reward-Writes.
[Vollgate 6e11061f](https://github.com/ThonkTank/AI-Secretary/actions/runs/49545732407) grün; physischer Prozesskill steht aus.

TASK-Schnitt: [Host-Rotnachweis 024bf64f](https://github.com/ThonkTank/AI-Secretary/actions/runs/49556463992/job/152584382420) an der Scope-Unterstützung. TASK-Zeilen behalten den echten Item-Key in derselben LazyColumn; der vorhandene Gefäß-Tap löst bei Bedingungsaufgaben REQUEST_CLOSE mit Task-ID aus. Beide Renderer verwenden dieselbe Ausschlussregel für Header-Swipes; der Dialog benötigt für TASK keinen nativen Header. Add-Step und langer Gefäß-Tap bleiben auf Occurrence-Ziele begrenzt. Hostprobe für Heute/Alle, tatsächliche Header-Swipes ohne Aktion, Auswahl, Gefäß und Menü. [Vollgate 46735800](https://github.com/ThonkTank/AI-Secretary/actions/runs/49568811595) grün; echte Geräteparität ausstehend.

FLOW: [Rotnachweis 23546106](https://github.com/ThonkTank/AI-Secretary/actions/runs/49580639104/job/152670902985) an supports. Gemeinsame Karten-Choice trägt TodayAction oder StepExecutionUiAction; nur StepActionDispatch führt den vorhandenen Delay-Dialog und die projektierten Aktionen aus. Native und Compose Header sowie Menü leiten dieselben Choices ab; kein synthetischer oder gemounteter Menüheader mehr. Flow-Karte nutzt das vorhandene Kettengrafik-Interop mit Run-/Step-Ankern; geschlossen öffnet das Gefäß, expanded zeigt Ketten. Kein neuer Fachzustand. [Gate 22e21536](https://github.com/ThonkTank/AI-Secretary/actions/runs/49607172974): Host kompiliert nicht, weil DashboardCharacterizationTest noch den entfernten Renderer-Accessor taskHeader aufruft; Android scheitert vor Tests an HTTP 429 (protobuf-java 4.28.3), Soak grün. Die Hostprobe prüft nun nach dem Filterwechsel tatsächlich die Abwesenheit sichtbarer Menücontrols und der zuvor gebundenen Detailkarte; die vorherige Menüaktion mit exaktem Item-Key und die Projektionsassertions bleiben erhalten. Kein Wiederaufbau des Accessors. [Vollgate 0708c04d](https://github.com/ThonkTank/AI-Secretary/actions/runs/49620922030) grün einschließlich Host, API37 und Gesten-Soak. Restore-Flow-Geräteprobe, unabhängige fachliche Gegenprüfung und visuelle Abnahme offen. [Standalone-Rotnachweis 405ef050](https://github.com/ThonkTank/AI-Secretary/actions/runs/49631761055/job/152854663722): 911 Tests, ein Fehler an der Supports-Assertion. Der Fokus hat nun eine eigene stabile Listenidentität nur bei leeren openTasks und otherTasks und fehlender projizierter Ausführung. Inline-Fokus verwendet weiterhin den exakten Zeilen-Key; Filter und fremder Scope erzeugen keine Ersatzkarte. Standalone-Kopf liest FocusTaskUiModel direkt, ohne synthetische Timeline-Zeile oder Headergesten. Gemeinsame Compose-Karte, Schritt-/Menübausteine und Reward-Grafiken, ursprüngliche Harvest-/Dew-/Rest-/Defer-/Add-Step-Ziele bleiben erhalten. LazyColumn und Ankerschlüssel führen den Fokus zwischen Hidden und History; initiale Ankerauflösung wartet wie das Menü auf die bestehenden Today-/gefilterten Katalog-Reads. Kein weiterer Zustandsbesitzer. Der letzte Supports-Ausschluss ist im Kandidaten entfernt; Preview-Grenze bleibt bis 2C. Hostproben für tatsächliche Darstellung, Filter, Aktionen und verzögerte Ankerwiederherstellung; [Vollgate ec698f98](https://github.com/ThonkTank/AI-Secretary/actions/runs/49644846466) grün einschließlich Host, API37 und Gesten-Soak. Physische Parität offen.

Task-Level-Reorder: Die bestehende native Produktreise `draggingTaskSheetsPersistsTheActiveSortOrder` wird mit demselben Fixture, echten Touch-Eingaben und gesperrtem Room-Schreibzugriff auch am isolierten Compose-Einstieg ausgeführt. Die neue Gegenprobe prüft die sofort sichtbare Ablage vor dem DB-Write, die anschließende autoritative Reihenfolge anhand der Item-Keys und deren Erhalt nach Activity-Recreation in Heute und Alle. Die native Lift-/Lücken-/Pending-Assertions bleiben erhalten. [Rotnachweis 0fe11ff9](https://github.com/ThonkTank/AI-Secretary/actions/runs/49655952562/job/152941377612) scheitert beim sofortigen Drop vor dem DB-Write; keine Setup-/Infrastrukturursache. Gruppengrenze, No-op-/Slotwechsel und Pending-Reconciliation sind aus TaskRowDrag in TaskListDrop.Order verschoben. Native Übersicht und Compose benutzen dieselben Originalzeilen und Drop-Regeln. Compose erfasst den Longpress ausschließlich an den Titel-/Template-Flächen, hält Pointer/Hit-Test im Listenviewport, bindet den vorhandenen EdgeAutoScroller und publiziert Pending vor genau einem Fachbefehl. Die vorhandene Fehlerweiterleitung erreicht nun auch den Compose-Host. Gruppen-/Zwischenread-/Reconciliation-Gegenprobe im bestehenden Projektionshosttest. [Vollgate b7db925e](https://github.com/ThonkTank/AI-Secretary/actions/runs/49667622036) grün einschließlich Host, API37 und Gesten-Soak. Die bestehende Randscroll-Reise prüft nun auch den isolierten Compose-Einstieg mit 48 Aufgaben, gehaltenem Pointer über das Startfenster hinaus, unveränderter Reihenfolge während der Geste und autoritativer Reihenfolge nach Drop und Recreation. Die native Lift-/Lückenprüfung bleibt erhalten. [Rotnachweis 2cede32e](https://github.com/ThonkTank/AI-Secretary/actions/runs/49677348028): API37 96/97 und Soak 14/15 bestehen, beide scheitern an der Sichtbarkeit des entfernten Ankers. Das Soak-Artefakt enthält weiterlaufende positive Edge-Frame-Anforderungen; daraus folgen noch weder konsumierter Scrollweg noch tatsächliche Sichtbarkeit. Die globale UIAutomator-Idleness während der laufenden Animation ist als Messgrenze ausgeschlossen: Die bestehende Reise wartet signalgetrieben auf tatsächlich sichtbare LazyList-Keys, nicht auf Frame-Anforderungen, und zusätzlich auf die außerhalb des Quellfensters gezeichnete Lift-Karte. Der echte Finger, entfernte Ziel-Key, Room-Reihenfolge und Recreation bleiben unverändert. Nur die gehaltene Karte wird bei Beginn als unabhängiger sichtbarer Bitmap-Ausschnitt eingefroren; vorhandene Software-Replay-Funktion aus der Exit-Animation gemeinsam genutzt. Der Listenviewport zeichnet den Lift statt des virtualisierten Items, keine zweite Kartenkomposition oder Reward-Registrierung. Ende/Abbruch gibt das Bild frei. Keine neue Lane. Nach Basisabgleich mit #548/#549 stoppten API37 und Soak am entfernten statischen `TodayQueue.hidden` ([Gate cd203daa](https://github.com/ThonkTank/AI-Secretary/actions/runs/49695999695)); beide Hidden-/Restore-Key-Assertions verwenden jetzt die Instanzmethode derselben Queue. Keine Änderung der Testbedingungen. Das [kombinierte Vollgate d79b3a6e](https://github.com/ThonkTank/AI-Secretary/actions/runs/49721879757) und das [Vollgate 5c391265](https://github.com/ThonkTank/AI-Secretary/actions/runs/49730220403) mit Abbruch-/Reject-Gegenproben für beide Sinks sind grün. Reject am Host ist noch kein durchgängiger Room-Schreibfehlernachweis. Die Gruppenmitte verwendet nun die unverschobenen Grenzen der aktiven Zielgruppe, einschließlich fehlender Zeilen; die Quelllücke umfasst auch nicht gemountete Platzierungen. Nur während der Geste bleiben gemessene Höhen der aktiven Quell-/Zielgruppe erhalten, sonst gilt der native 80-dp-Schätzwert. Kein zweiter Positionsindex oder Fachvertrag. Die Geometrieprobe prüft unterschiedlich hohe, oben und unten abgeschnittene Gruppen, vollständige Quelllücke und den exakten ReorderPriority-Befehl. Physische Pixel-/Schattenparität und echte Mehrfachgruppen-Gesten am Gerät bleiben offen.

History-Schnitt: `CompletedTodayView` wurde im Compose-Pfad durch einen lokal aufklappbaren
Header und einzelne LazyColumn-Zeilen mit Occurrence-ID ersetzt. Der native Container
baute auch bei eingeklappter History alle Zeilen bei jedem Bind erneut; die Compose-Liste
bindet nur sichtbare Zeilen und nutzt denselben Key-Pfad für Scrollanker. Titel, Ende-für-heute,
XP, Undo-Verfügbarkeit, Accessibility-Text und `TodayAction.undoOccurrence` bleiben aus der
bestehenden Projektion abgeleitet. Kein zweiter Fachzustand; die Disclosure bleibt flüchtig im
vorhandenen scopebezogenen Saveable-Zustand. Die Host-Gegenprobe prüft 100 History-Einträge,
Einklappen, Virtualisierung, gesperrtes Undo, identische Titel, exakte Occurrence-ID und
Entfernung erst nach autoritativem Read. Der native Vergleichspfad bleibt bis 2C.
Neue CI, visuelle Typografie-/Unterstreichungsparität und Geräteabnahme stehen aus.

Filter-Controls: Der Listenheader gehört zur Compose-Liste; die Statuskorrektur
bei Heute-Anwahl und der vorhandene Filterdialog bleiben gemeinsame Aufrufgrenzen,
ohne zweiten Filterzustand. Zwei tatsächliche Android-Rotbefunde: [Role.Tab](https://github.com/ThonkTank/AI-Secretary/actions/runs/49852586644/job/153615795755)
exponiert die aktive Auswahl ohne Klickaktion; [Role.Button mit selected](https://github.com/ThonkTank/AI-Secretary/actions/runs/49889619668/job/153746966850)
exponiert beide Klickaktionen, aber keinen ausgewählten Scope. Entsprechend der
[Bauanleitung in #487](https://github.com/ThonkTank/AI-Secretary/issues/487) nutzt
der Scope-Button jetzt `toggleable(value = active, role = Role.Button)` statt
`clickable + selected`, passend zum checkable/checked-Vertrag der nativen
`AccessibilityRoles.toggleButton`. Das Callback wählt wie bisher den Scope an,
auch beim bereits aktiven Heute; kein optimistischer Boolean oder zweiter Klick.
Hostprobe: ToggleableState On/Off, Beschriftung, Rolle, genau eine Klickaktion,
Statuskorrektur auch ohne Navigation, unveränderte Suche/Sortierwahl.
Die vorhandenen Preview- und Reorder-Reisen prüfen beide beschrifteten
ID-Knoten mit Checkable, Checked und Klickbarkeit vor/nach realem Tap sowie
die tatsächlich exponierte ACTION_CLICK; der native Vergleich behält Selected
und prüft zusätzlich Checked. Die gemeinsame Fehlerdiagnose liest die wirklichen
Android-Knoten inkl. Zustand und Aktionsliste. Alle Fachassertions bleiben;
Grün- und physischer Pixelnachweis offen. Falls die gezielte Toggle-Gegenprobe
erneut fehlschlägt, keine weitere Rollenvariation ohne neue Node-Evidenz.

Listenweite Exit-Grenze: [Host-Rotnachweis 3f319913](https://github.com/ThonkTank/AI-Secretary/actions/runs/49925205937/job/153874264803)
nach echter Header-Geste, genau einem Write und unverändertem Read an der erwarteten
Exit-Identität. Der bestehende Removal-Owner gehört jetzt dem Today-Scope oberhalb der
LazyColumn; seine Schlüssel stammen aus der autoritativen Order vor Pending-Drag.
Normale Swipe-Flächen registrieren nur gemountete Entries; Standalone und TASK ohne
Header-Swipes erzeugen keinen Task-Entry. Vergleichsactivity übergibt denselben Owner
oberhalb der Karte; die Step-Owner behalten ihren lokalen Parent-Vertrag.
Task-Placement verwendet sichtbare LazyList-Offsets und gemeinsamen Anchor vor/nach
dem Modellwegfall statt Positionen in getrennten Item-Parents. Scroll oder Reorder
unterdrücken die dekorative Nachbarverschiebung; Controls und expliziter Reject
invalidieren den alten Owner. Keine neue Fachprojektion, kein persistierter Zustand.
Bestehende Pixel-/Zeitverträge bleiben; Hostprobe für tatsächlichen Wegfall/Nachbarbewegung
bleibt unverändert, zusätzliche Scope-/Reject-Gegenprobe und Viewport-Offset-Gegenfälle.
Grün-, Geräte-, Scroll-/Lifecycle-, Nicht-Wegfall- und physische Parität noch offen.

Noch offen: Schnitt 2B (unabhängige Sonderkarten-/Menü-/Restore-Paritätsprüfung, vollständiger
Task-Level-Reorder und Pending-Drop-Reconciliation, Filterdialog-/Toolbar-Parität, Abnahme der listenweiten Exit-Animation und
vollständige Scroll-/Lifecycle-/Reward-Abnahme) sowie 2C (Altpfad/Experiment entfernen,
visuelle und physische Pixel-8/API-37-Performanceabnahme). Der Übergang
verwendet vorerst den vorhandenen Host-/Step-Reorder-Adapter; er beweist noch keine
vollständige Gestenparität. Die PRs #490 und #484 werden nicht mit dieser Änderung
vermengt. Bei Integration die verschobenen Prototyp-Dateien mit den Testtreiberkorrekturen
aus #490 abgleichen; kein Merge vor aktuellen erforderlichen grünen Checks.
