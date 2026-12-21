# Architekturkarte

## Einstieg nach Aufgabe

- Ändern: [Featurepfade](#featurepfade) · [Schreibgrenzen](#änderungsrechte-und-hintergrundarbeit) · [Zustandsbesitzer](#zustandsbesitz-der-oberflächen).
- Umbauen: [Soll](#sollarchitektur) · [Offene Umbauten](https://github.com/ThonkTank/AI-Secretary/issues/485).
- Verträge: [Produkt](../produktziele.md) · [Tests](teststrategie.md) · [Release](../releasing.md) · [ADR/Historie](README.md).

## Pflege dieser Karte

Diese Karte nennt Zuständigkeiten und Einstiege. Bei Änderungen innerhalb derselben Grenze
bleiben Ablaufdetails beim Code und seinen Verhaltenstests. Neue Produktzusagen gehören in die
[Produktziele](../produktziele.md) oder den betroffenen Fachvertrag, Prüf- und Releasepflichten
in [Teststrategie](teststrategie.md) und [Releasevertrag](../releasing.md).
Die Karte ändert sich, wenn ein Besitzer, eine Grenze oder ein Einstieg wechselt.
Einmalige Vergleiche, Versuchsaufbauten und Befundberichte gehören in den PR.

## Sollarchitektur

**Beschlossenes Ziel, nicht Beschreibung der laufenden App.** Gültiges Verhalten, bestehende Daten, Offlinebetrieb und Upgradegrenze bleiben erhalten. Die folgenden Grenzen übernehmen die Entscheidung aus [#485](https://github.com/ThonkTank/AI-Secretary/issues/485); offene Fachfragen werden nicht vorweggenommen. Der Ist-Einstieg beginnt bei [Modulgrenzen](#modulgrenzen).

**Gemeinsamer Fluss:** App, Widget, Worker, Alarm und bestätigter Assistent übergeben typisierte fachliche Aufträge mit stabiler Ziel-/Auftragsidentität an den zuständigen Use Case und seine Transaktion. Lokale Daten sind maßgeblich; datierte unveränderliche Lese-Snapshots speisen verbraucherspezifische Projektionen. Tagesvorbereitung ist ein expliziter Schreibauftrag vor dem aktuellen Read; beliebige datierte Reads bleiben lesend. Quittungen/Invalidierung dürfen keine alte Projektion als neuen Stand bestätigen. Kurzlebige Gesten und Entwürfe sind keine zweite persistente Wahrheit. Prozessweite Plattformbesitzer für laufende Arbeit, Screens besitzen ihre Sitzung und Controls; externe Systeme sind Adapter, kein globaler Store/Event-Bus.

| Bereich | Zielgrenze, entfallender Aufwand und Arbeit |
| --- | --- |
| Modul/Datenkern | Ein Composition Root, Android-freie Fachregeln/Ports in core-domain, Room und Android-Adapter in app, Projektionen in today-core, lokale JNI-Inferenz in assistant-runtime. Definition, Platzierung, Ausführung, eingefrorener Graph, Ergebnis und Buchung bleiben getrennte Identitäten. Nur belegte doppelte Übersetzungen/Owner abbauen; kein Room-/Sprachwechsel, kein generisches CRUD oder Big-Bang-Schema. [#489](https://github.com/ThonkTank/AI-Secretary/issues/489) |
| Planung/Reward/Graph | Domain besitzt Rhythmus/Tagesgrenze, Fortschritt, Herkunft, wirksamen Besitzer, Teilernte und Gegenbuchung; Graph besitzt eingefrorenen Lauf, Warte-/Ressourcenidentität und eigene Sammelgrenze. Keine zweite Engine oder Neuberechnung der Historie. Teilernte-Transfer/Altfallsemantik bleiben offen in [#529](https://github.com/ThonkTank/AI-Secretary/issues/529) (Abnehmer [#528](https://github.com/ThonkTank/AI-Secretary/issues/528), [#519](https://github.com/ThonkTank/AI-Secretary/issues/519), [#504](https://github.com/ThonkTank/AI-Secretary/issues/504), [#495](https://github.com/ThonkTank/AI-Secretary/issues/495), [#531](https://github.com/ThonkTank/AI-Secretary/issues/531)). |
| Heute/Alle/Shell | Eine Compose-Lazy-Liste mit stabilen typisierten Zeilen, gemeinsamem Karten-/Aktionsvertrag aus aktueller Scope-Projektion. Listeneigentümer allein Scope/Filter/Sortierung/Selection, Shell nur Zielbereich/Systemhost; ein Rohkatalog mit direkten unveränderlichen Ableitungen, lokale Verwaltungsexpansion/Sortier-Wochentage. Preview-/Fallback, native Scroll-/Bindepfade, View-Lookups und redundante Scope-/Managementspiegelung nach Parität entfernen; Legacy-Reads und geteilte Filter erhalten. [#487](https://github.com/ThonkTank/AI-Secretary/issues/487) → [#488](https://github.com/ThonkTank/AI-Secretary/issues/488) → [#489](https://github.com/ThonkTank/AI-Secretary/issues/489) |
| Editor/Optionen/Host | Getrennte Aufgaben-, Graph- und direkte Schrittentwürfe mit typisierten Aktionen, Sitzungs-ID/Erstellbeleg und Konfliktprüfung beim Commit. Gemeinsame Felder/Validierung je Vertrag, gemeinsame Host-/Dialogprimitiven statt universeller Editor-State-Machine; Optionen besitzen Systemanfragen, kein Activity-Host als persistenter Besitzer. Unterstützte alte Formularformate lesbar; Restore schreibt nicht ungefragt. [#488](https://github.com/ThonkTank/AI-Secretary/issues/488) (typisierter Graphvertrag #484 bereits integriert). |
| Plattform/Widget/Kalender/Timer | Android-Alarm/Worker/RemoteViews bleiben. Je Timer-/Flow-Termin eine persistente Autorität, idempotente Reconciliation ([#523](https://github.com/ThonkTank/AI-Secretary/issues/523)), gemeinsame Kalender-Gültigkeit ([#514](https://github.com/ThonkTank/AI-Secretary/issues/514), [#515](https://github.com/ThonkTank/AI-Secretary/issues/515)). Doppelte Termin-/Aktionsprädikate an der Fachgrenze konsolidieren; Widget-Format-/Größenprojektion bleibt, kein zweiter Fachspeicher oder Renderer. Mengen/Erstellen öffnen die App gemäß [#497](https://github.com/ThonkTank/AI-Secretary/issues/497); kein Preview-Verhalten als Ist. |
| Assistent | Prozessweiter Gesprächsdienst besitzt Turn-Zulassung und beobachtbare Projektion; Screen bindet Verlauf, Eingabe, Auswahlkontext. Persistierte Frage/Antwort/Vorschlag und Bestätigungsquittung bleiben autoritativ; bestätigte Änderung in derselben Fachtransaktion. Keine zweite Historie, keine Modellaktion ohne Zustimmung oder Cloudpflicht; begrenzte Kontextreads. Integriert mit [#548](https://github.com/ThonkTank/AI-Secretary/pull/548) für [#532](https://github.com/ThonkTank/AI-Secretary/issues/532); aktueller Pfad unter Featurepfade. |
| Updates/Sicherheit | Prozessweiter Besitz laufender Updateoperation und Angebotsidentität statt pro Options-Host; keine parallelen Cache-Writer oder zweite Updatequelle. GitHub-Release/Trustpolicy, typisierte Fehler, OS-Installer und frühe geschützte Recovery erhalten; keine Änderung an Fingerprint, Paket oder Signatur, keine Wiederholung mit veraltetem Angebot. [#526](https://github.com/ThonkTank/AI-Secretary/issues/526), [#524](https://github.com/ThonkTank/AI-Secretary/issues/524) |
| Tests/Betrieb/Doku | Bestehende risikobasierte Prüf- und Releaseverträge unverändert; identische Nachweise nur nach gültiger Bindung wiederverwenden. Exklusive Altpfadtests, Preview-/Benchmarkmodul, ungenutzte Abhängigkeiten und überholte Plankopien erst nach belegtem Ersatz entfernen. Architekturkarte für Ist/Soll, Issues für nächsten Schnitt, ADR/Commit/CI für Historie. [#489](https://github.com/ThonkTank/AI-Secretary/issues/489) |

Der produktive Listenumbau und Rückbau gehen vor neuen kollidierenden Initiativen. Reihenfolge, offene Abnahmen und Referenzfälle bleiben in der [Roadmap #485](https://github.com/ThonkTank/AI-Secretary/issues/485); keine zweite Roadmap hier.

**Integrierter Stand:** Die folgenden Abschnitte beschreiben die produktive Architektur.

## Modulgrenzen

| Modul | Verantwortlich für | Abhängigkeiten im Projekt |
| --- | --- | --- |
| [core-domain](../../core-domain/build.gradle.kts) | Aufgabendefinitionen, Zeitplanung, Ausführungen, Ergebnisse, XP-Buchungen und Ablaufgraphen. Use Cases legen Transaktionsgrenzen fest und verwenden Repository-Ports. | Keine |
| [today-core](../../today-core/build.gradle.kts) | Projektionen, Aktionen und Zustandsübergänge für den Tagesblick sowie die gemeinsame Katalogauswahl und Verwaltungszeilen. | core-domain |
| [assistant-runtime](../../assistant-runtime/src/main/cpp/CMakeLists.txt) | Lokale Inferenz mit JNI und einer festgeschriebenen llama.cpp-Version. Der App-Build stellt die geprüften Modellgewichte bereit. | Keine |
| [app](../../app/build.gradle.kts) | Room, Android-Einstiege, Kalender, Timer, Widget, Updater, Gesprächsspeicher sowie Views und Compose. `AppContainer` verdrahtet die Module und Plattformdienste. | core-domain, today-core, assistant-runtime |

Eine Aufgabe besitzt ihre Definition und ihren Zeitplan. Bei Fälligkeit entstehen konkrete Vorkommen mit eigenen Schritten und Ergebnissen. Ein gestarteter Ablauf erhält einen Snapshot seines Graphen. Änderungen an Vorlagen müssen vorhandene Ausführungen, Buchungen und Laufidentitäten erhalten.

## Änderungsrechte und Hintergrundarbeit

| Vorgang | Besitzer und Grenze | Nachweis am Einstieg |
| --- | --- | --- |
| Heute einen Schritt umsortieren | Die laufende Ausführung besitzt ihre Reihenfolge. Die nächste Ausführung liest die Schrittvorlagen. | [Today-Aktionen](../implementation/today-placement-actions.md) |
| Ablauf bearbeiten, während er läuft | Der Editor bearbeitet die Definition. Der gestartete Lauf besitzt Graph, Wartezustand und Ressourcenzuordnungen als Snapshot. Bei „letzten Wert merken“ stammt der nächste Vorschlag aus der letzten Auswahl bei der Ausführung. | [Graph- und Speicherszenarien](../../app/src/test/java/de/thonktank/autosecretary/GraphFlowRuntimePersistenceTest.java) |
| Wartezeit im Hintergrund erreicht | `FlowWakeScheduler` plant den frühesten gespeicherten Termin. `FlowWakeWorker` aktiviert fällige Schritte über dieselbe Fachoperation wie die Tagesvorbereitung und plant den nächsten Termin. | [Fälligkeit und Wiederanlauf](../../app/src/test/java/de/thonktank/autosecretary/FlowDeadlineIntegrationTest.java) |
| Ausführung abschließen und Timer fortsetzen | App, Widget und automatische Vortagsabrechnung melden ihre Ausführungs-IDs an den `TransactionRunner`. Room bucht Fortschritt und XP und entfernt ungültige Timer im selben Commit. `TimerManager` prüft die gespeicherte Zuordnung beim Kaltstart und bei Eingang eines Alarms. | [Timerzustände](../../app/src/test/java/de/thonktank/autosecretary/TimerSessionTest.java) und [Widget-Schreibpfad](../../app/src/test/java/de/thonktank/autosecretary/TaskWritePathTest.java) |
| Assistentenvorschlag bestätigen | Der Gesprächsspeicher und der Aufgaben-Use-Case schreiben Vorschlagsstatus und Fachdaten in derselben Transaktion. Eine Modellantwort allein verändert keine Aufgabe. | [Bestätigung mit Room](../../app/src/test/java/de/thonktank/autosecretary/AgentTaskIntegrationRobolectricTest.java) |

### Timer wiederherstellen

Bei App-Start und nach einem Neustart liest Room alle Timer samt Gültigkeit ihrer
Ausführung in einer Abfrage. `TimerSessionTransitions` entfernt verwaiste Sitzungen
und aktualisiert Fristen in einer gemeinsamen Transaktion. Erst nach dem Commit
ersetzt `TimerManager` den sichtbaren Bestand und gleicht Alarme und Meldungen ab.
Bei einem Schreibfehler bleibt der vorherige Stand für den nächsten Versuch erhalten.
Einzelalarme verwenden dieselbe Gültigkeitsprüfung und prüfen zusätzlich ihre Zielzeit.
Eine unbekannte Boot-ID hält die Sitzung zur erneuten Prüfung offen. Ein abgelehnter
Alarm lässt den Countdown im Vordergrund weiterlaufen.
[Abfrage, Rollback und Wiederholung](../../app/src/test/java/de/thonktank/autosecretary/TaskWritePathTest.java)

## Wahl der Oberfläche

Die gemeinsame Aufgabenliste verwendet Android-Views, Verwaltung und Editoren Compose,
das Widget RemoteViews. Die [Listenmigration #487](https://github.com/ThonkTank/AI-Secretary/issues/487)
besitzt Vergleich und physische Abnahme; eine Vorschau ist kein produktiver Ersatz.
`TaskListStateOwner` besitzt Umfang, Filter, Sortierung und Auswahl über Art und ID der Ausführung.
Die Darstellung besitzt Scrollpositionen und Gesten. Ein Wechsel der UI-Technik braucht
Verhaltensparität gemäß [Teststrategie](teststrategie.md).

## Today-Datenfluss

Fachliche Aufträge aus App, Widget und bestätigtem Assistenten laufen durch die
[Use-Case-Verdrahtung](../../app/src/main/java/de/thonktank/autosecretary/ApplicationUseCaseComposition.java).
Die Domäne bestimmt die Transaktion; Room speichert Ausführungen, Buchungen und zugehörige
Timeränderungen atomar. Plattformalarme werden erst nach dem Commit abgeglichen.
Buchungsherkunft und wirksamer Besitzer sind getrennte Identitäten.
[Rewardvertrag](adr-010-reward-ledger-und-gegenbuchungen.md) und
[Schrittregeln](adr-025-mengenbasierte-schritt-rewards.md) bestimmen das Verhalten.

`CurrentDayPreparation` besitzt Vortagsabrechnung, Materialisierung, Komboverfall und
Flow-Aktivierung. Vortagsabrechnung und Materialisierung teilen die Schreibtransaktion;
ein Tageswechsel wird ausdrücklich geprüft. Datierte Reads über `LoadDashboard` bleiben
lesend. `ScheduleProjector` besitzt die gespeicherte Abschlussprojektion; historische Werte
lassen sich nach Löschungen nicht einfach aus den verbleibenden Ausführungen rekonstruieren.

Room-Änderungsmeldungen führen über `PresentationInvalidationSource` zu den betroffenen
Lesern. `LatestReadPipeline` trennt nicht abbrechbare Vorbereitung von ersetzbaren Reads.
Heute und Widget besitzen ihre unterschiedlichen Projektionen und Gültigkeitsregeln:
Eine Schreibbestätigung allein bestätigt keinen neuen sichtbaren Stand. Das Widget liest
die Tagesfolge, Heute zusätzlich Details und Historie. Kalendergültigkeit gehört dem
`CalendarRepository`: Tag, Zone, Richtlinie und Berechtigung müssen passen; Fehler und
unbeobachtete Ergebnisse gelten nur für die laufende Minute.

Für laufende Abläufe gelten der eingefrorene Graph und seine eigenen Schritt-, Warte- und
Ressourcenidentitäten. Vorlagenänderungen ersetzen diese nicht. `GraphFlowRuntime` besitzt
Übergänge und Sammlung; die Vorschau reserviert keine Ressourcen. Der Start prüft den
aktuellen Bestand erneut in seiner Transaktion.

Die offenen Entscheidungen zu [Teilernte/Altbeständen #529](https://github.com/ThonkTank/AI-Secretary/issues/529),
[Verpflichtungen #504](https://github.com/ThonkTank/AI-Secretary/issues/504),
[Transferpaarung #519](https://github.com/ThonkTank/AI-Secretary/issues/519) und
[Bedingungsabschluss #531](https://github.com/ThonkTank/AI-Secretary/issues/531)
bleiben offen. Bestehende Gegenfälle sind kein beschlossenes Soll.

## Aufgabenentwurf und Planungsfortschritt

`TaskEditorViewModel` besitzt die Sitzung; `TaskEditorStateReducer` Entwurf und logische
Navigation. `TaskDraftSnapshot` bestimmt semantische Änderungen, der Sitzungsadapter
Wiederherstellung. `SaveTaskConfiguration` vergleicht Ausgangsstand, Entwurf und aktuelle
Aufgabe in der Schreibtransaktion. `TaskDefinitions` schreibt nur die betroffenen Bereiche.
Die Quittung gehört zum selben Commit; Wiederholung darf spätere Änderungen nicht überschreiben.

Ein neuer Titel bewahrt zwischenzeitlich ergänzte Schritte und den Planungsfortschritt.
Verbrauchte Termine bleiben verbraucht: Restzahl null bezeichnet einen erschöpften Plan;
erst ein ausdrücklich neues positives Kontingent verlängert ihn. Bei widersprüchlichen
Änderungen desselben Werts wählt der Nutzer zwischen aktuellem und eigenem Wert. Für Schritte
gilt die geordnete Vorlagenliste. Eine erneute Bestätigung prüft den aktuellen Stand erneut.

`TaskSheet` bündelt bestehende Aufgaben; Neuanlage und Assistentenvorschau nutzen den Wizard.
Die [Produktregeln des Aufgabenblatts](../produktziele.md#aufgabenblatt) besitzen Wochenvorschau,
Rückblick und Undo. `LoadTaskCatalog` liefert gemeinsame Definitionen für Verwaltung, Editor
und bestätigte Assistentenänderungen. Vorlagen und gespeicherte Ausführungen bleiben getrennt;
direkte Änderungen in Heute folgen dem [Speichervertrag](adr-040-schritte-direkt-bearbeiten.md).

## Dialogzustand in Heute

[TodayStepDialogs](../../app/src/main/java/de/thonktank/autosecretary/presentation/today/TodayStepDialogs.java)
besitzt genau einen typisierten Entwurf; `TodayDialogHost` bindet ihn an die Oberfläche.
Lade- und Speicherergebnisse gelten nur für die aktive Sitzung. Beim Verlassen von Heute
verfällt ein ausstehender Ladevorgang, ein offener Entwurf bleibt für die Rückkehr erhalten.

Wiederherstellung schreibt nichts. Ein wiederhergestellter Erstellungsauftrag wird zuerst
mit seiner dauerhaften Quittung abgeglichen. Alte Notizentwürfe bleiben reine Notizentwürfe;
bestehende gespeicherte Formate bleiben lesbar. Die gemeinsamen Feldaktionen ändern nicht
den unterschiedlichen Speicherumfang von Aufgabenentwurf und direkter Schrittbearbeitung.
[Notizvertrag](adr-039-schrittnotizen-ohne-trainingsassistent.md) ·
[Schrittvertrag](adr-040-schritte-direkt-bearbeiten.md)

## Featurepfade

Die Tests sind Einstiege, keine zweite vollständige Testauswahl.
[Prüfbefehle und Ressourcenregeln](teststrategie.md) gelten auch für gezielte Läufe.

| Änderung | Besitzer im Code | Einstiegstest |
| --- | --- | --- |
| Aufgabenfelder, Zeitplan, Konflikte speichern | [TaskDefinitions](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/TaskDefinitions.java) | [TaskEditorSaveBoundaryRobolectricTest](../../app/src/test/java/de/thonktank/autosecretary/TaskEditorSaveBoundaryRobolectricTest.java) |
| Aufgabenblatt, Wochenvorschau und Rückblick | [TaskSheet](../../app/src/main/kotlin/de/thonktank/autosecretary/presentation/editor/TaskSheet.kt), [TaskWeek](../../app/src/main/kotlin/de/thonktank/autosecretary/editor/TaskWeek.kt), [LoadTaskHistory](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/LoadTaskHistory.java) | [TaskEditorSheetTest](../../app/src/test/kotlin/de/thonktank/autosecretary/TaskEditorSheetTest.kt) |
| Katalog, Filter und Platzierungen | [LoadTaskCatalog](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/LoadTaskCatalog.java) | [TaskManagementFeatureRobolectricTest](../../app/src/test/java/de/thonktank/autosecretary/TaskManagementFeatureRobolectricTest.java) |
| Tag planen, Übertrag und Vortagsabschluss | [MaterializeDueOccurrences](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/MaterializeDueOccurrences.java) | [UseCaseRobolectricTest](../../app/src/test/java/de/thonktank/autosecretary/UseCaseRobolectricTest.java) |
| Erfassen, Ernten und Undo | [OccurrenceCompletionService](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/OccurrenceCompletionService.java) | [CompletionRoomTest](../../app/src/test/java/de/thonktank/autosecretary/CompletionRoomTest.java) |
| XP, Kombo und Gegenbuchung | [RewardAccounting](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/RewardAccounting.java) | [XpComboRobolectricTest](../../app/src/test/java/de/thonktank/autosecretary/XpComboRobolectricTest.java) |
| Komboverfall | [ApplyComboDecay](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/ApplyComboDecay.java) | [ComboDecayRoomTest](../../app/src/test/java/de/thonktank/autosecretary/ComboDecayRoomTest.java) |
| Schritte übertragen | [TransferTaskSteps](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/steps/TransferTaskSteps.java) | [TaskManagementFeatureRobolectricTest](../../app/src/test/java/de/thonktank/autosecretary/TaskManagementFeatureRobolectricTest.java) |
| Heute/Alle und Auswahl | [TaskListStateOwner](../../app/src/main/java/de/thonktank/autosecretary/presentation/tasklist/TaskListStateOwner.java) | [DashboardCharacterizationTest](../../app/src/test/java/de/thonktank/autosecretary/DashboardCharacterizationTest.java) |
| Listen- und Kartenprojektion | [TaskListProjection](../../today-core/src/main/java/de/thonktank/autosecretary/presentation/tasklist/TaskListProjection.java), [DashboardProjection](../../today-core/src/main/java/de/thonktank/autosecretary/presentation/today/DashboardProjection.java) | [DashboardProjectionTest](../../today-core/src/test/java/de/thonktank/autosecretary/DashboardProjectionTest.java) |
| Schritttitel, Zeilenlayout und Bildvertrag | [FocusStepRowView](../../app/src/main/java/de/thonktank/autosecretary/ui/today/FocusStepRowView.java) | [FocusTaskViewTest](../../app/src/test/java/de/thonktank/autosecretary/FocusTaskViewTest.java) |
| Heute-Aktionen und direkte Schrittänderung | [TodayViewModel](../../app/src/main/java/de/thonktank/autosecretary/presentation/today/TodayViewModel.java) | [TodayActionIntegrationRobolectricTest](../../app/src/test/java/de/thonktank/autosecretary/TodayActionIntegrationRobolectricTest.java) |
| Dialoge und Wiederherstellung | [TodayStepDialogs](../../app/src/main/java/de/thonktank/autosecretary/presentation/today/TodayStepDialogs.java) | [PresentationStateRobolectricTest](../../app/src/test/java/de/thonktank/autosecretary/PresentationStateRobolectricTest.java) |
| Schrittvorlagen und gespeicherter Fortschritt | [EditStep](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/EditStep.java) | [StepExecutionReadTest](../../app/src/test/java/de/thonktank/autosecretary/StepExecutionReadTest.java) |
| Ablaufgraph bearbeiten und speichern | [SaveFlowGraph](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/SaveFlowGraph.java) | [FlowGraphEditorPersistenceTest](../../app/src/test/java/de/thonktank/autosecretary/FlowGraphEditorPersistenceTest.java) |
| Ablaufformular und Editorwiederherstellung | [FlowEditorViewModel](../../app/src/main/kotlin/de/thonktank/autosecretary/FlowEditorViewModel.kt) | [FlowEditorPersistenceViewModelTest](../../app/src/test/kotlin/de/thonktank/autosecretary/FlowEditorPersistenceViewModelTest.kt) |
| Lauf starten, fortsetzen und sammeln | [GraphFlowRuntime](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/GraphFlowRuntime.java) | [GraphFlowRuntimePersistenceTest](../../app/src/test/java/de/thonktank/autosecretary/GraphFlowRuntimePersistenceTest.java) |
| Laufpersistenz und Konflikte | [RoomFlowGraphRunRepository](../../app/src/main/java/de/thonktank/autosecretary/data/local/RoomFlowGraphRunRepository.java) | [GraphPersistenceContractTest](../../app/src/test/java/de/thonktank/autosecretary/data/local/GraphPersistenceContractTest.java) |
| Ablaufmonitor und Wartetermin | [FlowRunsViewModel](../../app/src/main/java/de/thonktank/autosecretary/FlowRunsViewModel.java) | [GraphFlowRunWaitInstrumentationTest](../../app/src/androidTest/kotlin/de/thonktank/autosecretary/GraphFlowRunWaitInstrumentationTest.kt) |
| Widget-Projektion und Aktualisierung | [WidgetUpdateCoordinator](../../app/src/main/java/de/thonktank/autosecretary/WidgetUpdateCoordinator.java) | [WidgetObservableUpdateTest](../../app/src/test/kotlin/de/thonktank/autosecretary/WidgetObservableUpdateTest.kt) |
| Widget-Aktionen und Timertransaktion | [TaskActionHandler](../../app/src/main/java/de/thonktank/autosecretary/TaskActionHandler.java) | [TaskWritePathTest](../../app/src/test/java/de/thonktank/autosecretary/TaskWritePathTest.java) |
| Kalender und Wiederanlauf | [CalendarRepository](../../app/src/main/java/de/thonktank/autosecretary/CalendarRepository.java) | [CalendarIntegrationRobolectricTest](../../app/src/test/java/de/thonktank/autosecretary/CalendarIntegrationRobolectricTest.java) |
| Optionen und Systemanfragen | [OptionsViewModel](../../app/src/main/java/de/thonktank/autosecretary/presentation/options/OptionsViewModel.java) | [OptionsActivityRecreationRobolectricTest](../../app/src/test/java/de/thonktank/autosecretary/presentation/options/OptionsActivityRecreationRobolectricTest.java) |
| Timer und Alarme | [TimerManager](../../app/src/main/java/de/thonktank/autosecretary/timer/TimerManager.java) | [TimerSessionTest](../../app/src/test/java/de/thonktank/autosecretary/TimerSessionTest.java) |
| Assistentenbestätigung | [ApplyAgentTaskChangeSet](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/ApplyAgentTaskChangeSet.java) | [AgentTaskIntegrationRobolectricTest](../../app/src/test/java/de/thonktank/autosecretary/AgentTaskIntegrationRobolectricTest.java) |
| Gespräch und Antworten | [SecretaryConversation](../../app/src/main/java/de/thonktank/autosecretary/presentation/secretary/SecretaryConversation.java) | [SecretaryViewModelRobolectricTest](../../app/src/test/java/de/thonktank/autosecretary/presentation/secretary/SecretaryViewModelRobolectricTest.java) |
| Signierte Installation mit Modell | [BundledAssistant](../../app/src/main/java/de/thonktank/autosecretary/agent/BundledAssistant.java) | [SignedAssistantProbe](../../app/src/androidTest/java/de/thonktank/autosecretary/SignedAssistantProbe.java) |

Weitere Einstiege: [Assistent](../assistant.md),
[Today-Gesten und Persistenz](../implementation/today-placement-actions.md),
[Bildvergleiche](teststrategie.md#bildabweichungen-prüfen-und-einzeln-übernehmen),
[Release und Updates](../releasing.md).

Der Ablaufeditor trägt den beim Öffnen transaktional gelesenen semantischen Ausgangsstand
bis zum Speichern und durch die Prozesswiederherstellung mit. `SaveFlowGraph` prüft ihn
innerhalb der Schreibtransaktion; eine bereits gespeicherte Anfrage wird zuerst quittiert.
Gemeinsame Kapazitäten werden nur auf konkurrierende Änderungen geprüft, wenn der Entwurf
sie selbst bearbeitet. Laufnotizen, Mengenvorgaben und gemerkte Wartezeiten bleiben bei ihren
bestehenden Besitzern. Der Sitzungs-Checkpoint speichert den Ausgangsstand einmal für alle
Undo-Stände. Alte Sitzungen ohne Ausgangsstand bleiben lesbar; unquittierte Änderungen an
bestehenden Definitionen benötigen ein erneutes Öffnen.

## Zustandsbesitz der Oberflächen

| Zustand | Owner |
| --- | --- |
| Today-Fokus, Tagesfolge und Historie | `TodayUiModel` als Projektion |
| Laufender Today-Reorder | `TodayCoordinator`; bestätigte Positionsänderungen werden transaktional gespeichert |
| Wiederholungsentwurf, Timer, Rewards und Hostanfragen in Heute | `TodayScreenState` im `TodayViewModel` |
| Erstellungs-, Notiz- oder Schrittentwurf in Heute | `TodayStepDialogs` besitzt die Sitzung und veröffentlicht den Entwurf im `TodayScreenState` |
| Navigation auf oberster Ebene und veröffentlichter Shell-Zustand | `AppShellViewModel` |
| Gemeinsame Palette für die Shell, den Ablaufeditor und den Ablaufmonitor | `AppAppearance` berechnet die Palette aus Anzeigeeinstellungen und Uhr. Die Shell, `FlowSetupActivity` und `FlowRunsActivity` beziehen sie aus dieser Quelle. |
| Listenansicht „Heute“ oder „Alle“, Filter, Sortierung und ausgewählte Ausführung | [TaskListStateOwner](../../app/src/main/java/de/thonktank/autosecretary/presentation/tasklist/TaskListStateOwner.java) |
| Verwaltungsmodus, aufgeklappte Katalogkarten und Bestätigungsanfragen | `TaskManagementViewModel` |
| Laufende Graphschritte im Monitor, Lese- und Schreibstatus sowie Fehler | `FlowRunsViewModel` veröffentlicht `FlowRunsScreenState`. `FlowRunsActivity` empfängt Room-Änderungsmeldungen über `PresentationInvalidationSource.flowRunChanges` und löst den erneuten Lesevorgang über `LoadFlowRuns` aus. Ein Uhrtick aktualisiert die Zeit im Screen State. |
| Geänderter Wartetermin eines Laufzweigs | Der Dialog übergibt die Wahl an das ViewModel. `GraphFlowRuntime.adjustWait` schreibt über `FlowGraphRunRepository` im Room-Transaktionskontext. Anschließend plant `FlowWakeScheduler` den nächsten Wecktermin. |
| Verwaltungsdropdown, Swap-Auswahl und aktiver Drag im Katalog | `TaskManagementComposeScreen` |
| Aufgabenentwurf, Wizardnavigation, Feedback und Prompt | `EditorUiState` im `TaskEditorViewModel` |
| Blattform, Clip, Transformation und lokale Anker | `LeafSurface` |

Der [Compose-Aufgabeneditor](adr-022-compose-presentation.md) erhält den veröffentlichten
Editorzustand über seinen Host. [ADR-026](adr-026-today-und-shell-state-owner.md) beschreibt
die Zuständigkeiten von Today und App-Shell. Für Änderungen gelten die
[Wahl der Oberfläche](#wahl-der-oberfläche) und die [Teststrategie](teststrategie.md).

## Persistenz

- Die aktuelle Schemaversion steht in
  [DatabaseContract](../../app/src/main/java/de/thonktank/autosecretary/DatabaseContract.java).
  Die persönliche Upgradebasis steht in den [Produktzielen](../produktziele.md#bestehende-installation).
- [AppDatabase](../../app/src/main/java/de/thonktank/autosecretary/AppDatabase.java) deklariert
  Entities und DAOs. Die [Ports der Domain](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/repository)
  und [ApplicationUseCaseComposition](../../app/src/main/java/de/thonktank/autosecretary/ApplicationUseCaseComposition.java)
  zeigen die Fachgrenzen und die konkrete Verdrahtung von Use Cases, Room- und SQL-Adaptern.
- Die [Transaktionsgrenze](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/transaction/TransactionRunner.java)
  ist ein eigener Port. Mehrere zusammengehörige Schreibschritte teilen sich diese Grenze.
  Schritt-Reorder ändert beispielsweise nur die betroffenen Positionen innerhalb einer Transaktion.

## Prüfungen und Nachweise

Die [Teststrategie](teststrategie.md) beschreibt Fach-, Room-, Golden- und Gerätetests. Die [Release-Anleitung](../releasing.md) führt durch den signierten Update-Nachweis und die Veröffentlichung.
