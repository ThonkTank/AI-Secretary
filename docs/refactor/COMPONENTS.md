# Bestand und Komponenten

## 1 · Vollinventur am d7a467dfc9394588d803bec8a0e316f922e6f4c5

Git Trees, Baum `4a7ef63c47cb1d111dbcbf8951ad20e06a0ff030`. G enthält alle Dateien der rekursiven Abfrage. Für B die Wurzel separat lesen, die zehn genannten Verzeichnisse jeweils per Baum-SHA rekursiv abrufen, Pfade um den Verzeichnisnamen ergänzen und die zehn Einzeldateien übernehmen. Alle zwölf Antworten ungekürzt. Regeln umfassen alle Nachfahren, Beispiele grenzen sie nicht ein.

| Bereich | Pfadregel und Beispiele | Dateien |
| --- | --- | ---: |
| Android-App | `app/` einschließlich acht Quellgruppen, Room-Exporte 36–39, WebP, vier TTF, Schrift- und Assistentenlizenzen, 80 Golden- und zehn Referenz-PNG, 13 binäre `flow-session-v1/*.head` | 794 |
| Fachlogik | `core-domain/` einschließlich testFixtures | 220 |
| Tagesansicht und Listen | `today-core/` einschließlich testFixtures | 42 |
| Assistent | `assistant-runtime/` mit Modellbeschreibung, JNI und CMake | 5 |
| Messung | `card-benchmark/` | 4 |
| Infrastruktur | `.github/` 4, `scripts/` 50, `gradle/` 3 samt Wrapper-JAR und generierter gradle-daemon-jvm.properties, `release/` 3 samt Upgrade-Basis und Smoke-Szenario | 60 |
| Dokumentation | `docs/` ohne `docs/refactor/`, einschließlich HTML und zwölf PNG | 69 |
| Arbeitsunterlagen | `docs/refactor/` | 8 |
| Wurzel | `.gitignore`, `.java-version`, `AGENTS.md`, `CHANGELOG.md`, `README.md`, `build.gradle.kts`, `gradle.properties`, `gradlew`, `gradlew.bat`, `settings.gradle.kts` | 10 |
| Gesamt | 25.966.457 Bytes | 1.212 |

G und B je 1.212 eindeutige Pfade. G − B und B − G leer, keine Doppelzuordnung. Modus, Blob-SHA und Größe identisch. 267 Verzeichnisse, 1.201 × 100644, 11 × 100755, keine Symlinks oder Submodule. GGUF-Modell und llama.cpp-Quellen werden beim Build eingebunden (`app/build.gradle.kts`, `assistant-runtime/src/main/cpp/CMakeLists.txt`).

Seit 320ac00d gleiche Pfade und Modi. Nur sieben Arbeitsdateien geändert (alle außer IMPLEMENTATION.md), jetzt insgesamt 18.244 Bytes unter docs/refactor. Alle 1.204 übrigen Blobs unverändert. Messungen unten bleiben auf ihre jeweilige Basis bezogen.

## Quellumfang am c3438959

Dateigrößen laut Git Trees, nur .java und .kt unter /src/{main,test,androidTest}/. main 623 Dateien mit 2.546.044 Bytes, test 203 mit 2.255.613, androidTest 37 mit 369.603. Keine Laufzeitwerte.

## T Aufgabenliste (Pilot geprüft)

T1 · today-core/src/main/java/de/thonktank/autosecretary/presentation/tasklist/TaskListProjection.java (1–127). Eingänge aus TodayUiModel und TaskExecutions, Abnehmer u. a. TodayOverviewView und TaskListDrop.

- A. Cache und Kalenderzusammenführung plausibel. Z. 33 zählt per zusätzlichem Durchlauf über Schlüssel. Ohne belegten Engpass beibehalten.
- B. Architekturkarte, Featurepfade und #633 erklären die typisierte Projektion. #666 betrifft die isolierte Vorschau und den Vergleich.
- C. DashboardProjectionTest 85–137 schützt u. a. Reihenfolge und Cache. TaskListProjectionTest unter app/src/test prüft Filter und Vorlagen ohne Android-Import. Zuordnung zu today-core und Abdeckung von taskCount bei ALL prüfen. Statische Sichtung, keine Testausführung.

T2 · app/src/main/java/de/thonktank/autosecretary/presentation/tasklist/TaskListStateOwner.java. Tagesmodell, Auswahl, Filter und gespeicherter Zustand → TodayUiModel an TodayCoordinator, Filter und Sortierung an TaskManagementViewModel, Sicherung in SavedStateHandle. Q2, V1/V3, Y4.
- A. Z. 62–76 normalisiert ACTIVE beim Wechsel auf aktive Aufgaben wiederholt. TaskListFilter.withStatus kopiert den Filter. Einmalige Normalisierung prüfen, kein gemessener Engpass.
- B. #642 und Architekturkarte erklären die geteilte Nutzung durch TodayViewModel und TaskManagementViewModel. Legacy-Wochentag vor Überschreiben des alten Checkpoints lesen.
- C. PresentationStateRobolectricTest 1368–1524 und 1601–1634 prüft unter anderem verzögertes Laden, Wiederherstellung und Auswahl. Statische Prüfung.

Ketten über K-Y1, K-V1–K-V3, K-Q1 und K-L1–K-L3 erfasst. Kettenprüfung in Phase 3 nach den Blättern.

## Ausgangsmessung am 320ac00d

Git Trees rekursiv ab 4083e2091416e78314c5dd778bed427b7ac8478b, truncated=false. Je Pfad mit type=blob einmal zählen und size summieren. Gegenüber c3438959 kamen ausschließlich acht Arbeitsdateien unter docs/refactor hinzu. Damit 77 Dateien unter docs einschließlich Arbeitsunterlagen.

| Auswahl | Dateien | Bytes |
| --- | ---: | ---: |
| Alle | 1.212 | 25.962.647 |
| .java und .kt über alle Quellgruppen | 884 | 5.323.025 |
| docs einschließlich Bilder | 77 | 4.871.898 |
| davon docs/refactor | 8 | 14.434 |
| .md im gesamten Baum | 67 | 361.010 |

Die Auswahlen überlappen. main, test und androidTest wie oben. In den fünf Modul-Builddateien vier gerichtete Produktionsabhängigkeiten per implementation oder api auf project. app nutzt assistant-runtime, core-domain und today-core. today-core exportiert core-domain. Separat zwei Test-Fixture-Kanten und das Messziel card-benchmark → app. Keine Aussage über Kopplung einzelner Klassen.

[CI-Stichprobe #666](https://github.com/ThonkTank/AI-Secretary/actions/runs/52226745155) am PR-Head 995b52ad, Full mit Soak. Vom Start release_scope bis Ende pull-request-gate 2.180 Sekunden. Parallel quality-host 261 und quality-android 2.129 Sekunden, darin APK-Bau samt Prüfung 839 Sekunden. Aus Job-Zeitstempeln, keine reine Compilerzeit. Bei Abschluss dasselbe Profil vergleichen. Der Dokumentationslauf #668 ist kein Leistungsnachweis.

### Vier statische Änderungsszenarien

Verglichen werden fachliche Stationen und betroffene Verträge. Die genannten Dateien sind Prüfpunkte, keine gemessenen Diffgrößen. Keine Ausführung oder Laufzeitprognose.

- **Kartenlayout.** TaskListProjection.Execution → TodayOverviewView.TaskRow (Titelstil Z. 390, Bindung und Wiederverwendung) → bei Auswahl inline FocusCardView. Für reine Titelgestaltung liegt der Eingriff im Renderer. Bindung, Identität und Abstand über DashboardCharacterizationTest 272–315 und FocusTaskViewTest 53 prüfen. Isolierte Compose-Vorschau getrennt halten.
- **Persistentes Aufgabenfeld.** Bestehenden Titel als Vergleich verwenden. TaskEditorStateReducer → TaskEditorDraft und TaskDraftSnapshot (Wiederherstellung und Vergleich) → TaskEditorViewModel → SaveTaskConfiguration und TaskDefinitions (nur Änderungen schreiben) → RoomCatalogRepository und CatalogDao, Tabelle tasks. TaskEntityMapper und TaskEntity für den Rückweg prüfen. TaskEditorSaveBoundaryRobolectricTest 134–169 schützt parallele Änderungen. Eine neue Spalte berührt zusätzlich die Migration ab Schema 36 über den aktuellen Stand 39.
- **Sortierung.** TaskListControls → MainActivity → TaskListStateOwner speichert optionalen Vorrang. TaskListScope wählt bei fehlendem Wert Priorität nur für ALL. TaskListProjection 99–126 erhält die Ausführungsfolge oder sortiert nach Priorität, catalogOrder und ID → TodayOverviewView. Dauerhafte Reihenfolge separat über TaskManagementViewModel, TaskDefinitions, RoomCatalogRepository und CatalogDao. Prüfen über DashboardProjectionTest 75–137 und TaskListProjectionTest 41.
- **Filter.** Dialog → TaskListStateOwner und TaskListSavedControls → TaskManagementViewModel → TaskManagementUiState 44–55 → TaskListCatalog (Status, Rhythmus, Text, Slot) → TaskListProjection blendet nicht passende Ausführungen und bei aktivem Filter Termine aus. Wochentag bleibt lokal im Verwaltungsmodus SORT. Prüfen über TaskManagementUiStateTest 62–250 und TaskListProjectionTest 23–39.

Gemeinsame Katalogbasis für Sortierung und Filter. LoadTaskCatalog 31–60 lädt in einer Transaktion über RoomCatalogRepository und RoomStepTemplateRepository drei Mengen aus tasks, task_schedule_entries und task_steps (CatalogDao 78/106, StepTemplateDao 21). Gruppierung je TaskId. Anzeigeänderung und dauerhaftes Schreiben getrennt prüfen. Kein dynamischer Nachweis der Abfragezahl bei Interaktion.


## 1a · Aktueller Inventarnachtrag auf main 08e1abc61ea069397ff75bbf401fdcb38a883162

Seit der historischen Vollinventur wurde die eigenständige Android-/Room-Prüfung app/src/test/java/de/thonktank/autosecretary/DatabaseReopenRoomTest.java ergänzt. Der aktuelle Baum enthält damit 1.213 Blobs; die übrigen 1.212 historischen Pfade bleiben unverändert. Die Datei ist als eigenes Phase-6-Blatt **S6b** zugeordnet und wird mit **S6** (CurrentUpgradeSmokeRoomTest.java) verglichen, nicht in dessen breiteren Migrationsvertrag eingegliedert.

- **S6b (1):** app/src/test/java/de/thonktank/autosecretary/DatabaseReopenRoomTest.java. Diagnosefreigabe, Room-Schreibvorgang, Schließen/Wiederöffnen, Migration-Recovery-Meldung, geerbte Satzpause, Timer-Reconcile, Sperre, Reset und erneute Materialisierung → isolierter Wiederöffnungsnachweis.
- **Abgrenzung:** S6 deckt Room-/Use-Case-Startup-Smoke über Schema 36–39, Folgetag, Migrationen, Historie, Undo, Rollback, Agent-Stale-Fall und Legacy-Timer ab. S6b deckt den engen normalen Wiederöffnungsweg mit Diagnose-Schutz und einer laufenden Satzpause ab. Beide bleiben getrennte Prüfstellen.

## 2 · Blattzuordnung ab ef146914a90baf32ff0a307b56dd246068c8c38a

Nur die Pfade am Anfang eines Blatts weisen Besitz zu. Ketten (K) und Nachbarn sind Querverweise. Klammern {a,b} bezeichnen Alternativen. Java-Klassen ohne Endung stehen für die gleichnamige .java-Datei. J steht für `java/de/thonktank/autosecretary` unter der angegebenen Quellgruppe.

### Y · today-core/ (42)

Relativ zu today-core/src gilt P = main/J/presentation, D = P/today, U = test/J, F = testFixtures/J. T1 oben besitzt TaskListProjection (1), T2 oben besitzt TaskListStateOwner in app (1, außerhalb der 42).

- Y1 (2) `P/tasklist/TaskList{Catalog,Filter}` filtert TaskCatalog nach Status, Text, Rhythmus und Slot → Platzierungen mit Schritttreffern, Zählern und Schlüsseln für Y2 und T1.
- Y2 (4) `P/management/TaskManagement{PresentationState,UiState,Row}`, `U/presentation/management/TaskManagementUiStateTest`. TaskManagementViewModel, Y1, Modus, Wochentag und aufgeklappte Karten → Auswahl für T1 sowie Zeilen und Verschiebeziele für TaskManagementComposeScreen.
- Y3 (5) `D/{DashboardProjection,CompletedTaskUiModel,FocusTaskUiModel,TimelineTaskUiModel}`, `U/DashboardProjectionTest`. DashboardPresenter liefert Dashboard, Datum und Beschriftungen → TodayQueue, Y5–Y7 → offene, ausgeblendete und abgeschlossene Aufgaben für Y4 und CompletedTodayView.
- Y4 (4) `D/{CalendarEventSnapshot,TaskExecutions,TaskListScope,TodayUiModel}`. Y3, Kalender aus TodayViewModel und Auswahl aus T2 → Ausführungen, Mehrfachkennzeichen, Fokus und Sortiervorgabe für T1 und Y9.
- Y5 (4) `D/{DashboardSteps,FocusStepUiModel,RepetitionProgressUiModel,StepExecutionUiAction}`. Y3, Ausführungs- oder Flow-Schritte, Zurückstellungen und Kombos → Menge, Fortschritt, Belohnung und Aktion für Y8 und StepActionDispatch.
- Y6 (5) `D/{FlowChainUiModel,FlowCountdown,FlowWaitUiModel,RewardTextFormatter,XpVesselUiModel}`. Y3, Läufe, Kombos und Uhrzeit → Kettenmodus, Wartezeiten, Restzeit und Füllstand für FlowChainStripView und XpVesselView.
- Y7 (5) `D/{TaskActionTarget,TodayAction,TodayActionSink,TodayItemTarget}`, `U/TodayActionTest`. Karten-, Dialog-, Schritt-, Flow- und Timeraktionen mit Zielidentität → typisierte Eingaben an TodayViewModel und Y9.
- Y8 (5) `D/{TodayFocusProjector,FocusStepListUiModel,FocusStepRowMode,FocusStepRowUiModel}`, `U/TodayFocusProjectorTest`. Y4, Y5 und Auswahl oder Vorschau aus Y9 → kompakte bzw. aufgeklappte Zeilen und Aktion für FocusStepListLayout und FocusStepRowView.
- Y9 (5) `D/{TodayCoordinator,TodayFeatureState,TodayReducer}`, `U/Today{Coordinator,Reducer}Test`. Y7, Neuladen und Schreibergebnis → Auswahl, Vorschau, Bestätigung oder Fehler an Y8 und TodayViewModel, beim Ablegen zusätzlich ReorderWrite.
- Y10 (2) `today-core/build.gradle.kts`, `F/FocusTaskFixtures`. Java 17, core-domain und JUnit → Bibliothek mit exportiertem core-domain und Fokus-Testdaten für Modul- und App-Tests.

**K-Y1 Listen und Verwaltung.** LoadTaskCatalog → TaskManagementViewModel.publishCatalog → Y2/Y1 → TaskManagementComposeScreen 63 mit TaskManagementRow.project. Im Dashboard führt DashboardRenderer 113,344 über TodayOverviewView 114 zu T1. DashboardPresenter.loadOverview → LoadDashboard → Y3/Y5/Y6 → TodayViewModel 581–587 ergänzt Kalender und aktualisiert Flow-Fristen → T2/Y4 → Y9/Y8 und T1 → TodayOverviewView 114,164–176. Auswahl über Y7 und TodayViewModel.updateList zurück an T2, Verschieben der ganzen Karte an MoveTodayItem.drop 34–37,59–62 → RoomTodayPlacementRepository 84–88 → TodayPlacementDao 103 → today_placements → Neuladen wie K-Y2.

**K-Y2 Ausführen.** Y5 → Y8 → FocusStepRowView 350 → StepActionDispatch 15–49 → Y7 → TodayViewModel.reduce 187–199 verzweigt zu Schritt, Wiederholung oder Flow. TodayViewModel 375–380,423–447,493–511 → U14 StepExecutionService 64–71,106–107,194 und StepCompletion 40 → RoomExecutionStepRepository 120–138 → occurrence_steps.done bzw. repetition_results. Y6 → FlowChainStripView 120–145 → CollectFlow → U21 GraphFlowRuntime.collect 132–143 → RoomFlowGraphRunRepository 114–133 → FlowRunDao 140 → step_flow_runs, Abschluss und Freigabe weiterer Läufe. Rückweg über DashboardInvalidationRouting, TodayContentReader und Tageskarten, ggf. Pausenhinweis und RewardReceipt → RewardEffectQueue (TodayViewModel 509–511,555).

**K-Y3 Verschieben.** FocusStepListLayout 315–383 → Y7 → Y9 → TodayViewModel 520–539 → MoveTodayStep → RoomExecutionStepRepository 144–146 → ExecutionStepDao 96–97 schreibt occurrence_steps.position → Ergebnis mit Befehls-ID an Y9 → Y8. Auswahl und Vorschau bleiben lokal.

### N · assistant-runtime/ (5)

- N1 (1) `model.properties` liefert Quelle, Revision, Name, Länge und SHA-256 für App-Build und `scripts/assistant/{model_contract,prepare_model}.py` → GGUF-Asset und BuildConfig → BundledModel. Nachbarn test_assistant_model.py und BundledModelTest.
- N2 (3) `build.gradle.kts`, `src/main/AndroidManifest.xml`, `src/main/cpp/CMakeLists.txt` bündeln N3 mit fixiertem llama.cpp oder vorhandene Bibliotheken aus assistantRuntimeDirectory → Android-Library mit libautosecretary_assistant.so → APK. check-assistant-apk.py prüft vier ABIs und N1.
- N3 (1) `src/main/cpp/inference.cpp` erhält über NativeInference.reply Modellpfad, Prompt, Grammatik und Abbruchflag → serialisierte CPU-Inferenz, Präfixcache und optionaler Lesefortschritt → UTF-8-Antwort oder Ausnahme an BundledAssistant/FormInterpreter. Nachbarn BundledAssistantInstrumentationTest und SignedAssistantProbe.

**K-N Bereitstellung und Anfrage.** N1 + N2 → APK → BundledModel.file im noBackupFilesDir und System.loadLibrary → N3. SecretaryConversation 123–213 → agent_messages → review/FormInterpreter bzw. answer → N3 (direkte Tagesübersicht ohne JNI) → RoomAgentConversationStore/AgentDao → agent_messages und ggf. agent_proposals → StateFlow. Erst nach Bestätigung → ApplyAgentTaskChangeSet (SecretaryConversation 262–296).

### B · card-benchmark/ (4)

- B1 (3) `README.md`, `build.gradle.kts`, `src/main/AndroidManifest.xml` bestimmen Messvertrag, Variante und Zielsichtbarkeit → selbstinstrumentierende Test-APK für :app. Nachbarn settings.gradle.kts, App-Build, app/src/cardBenchmark/, Workflow card-benchmark.yml und B2.
- B2 (1) `src/main/java/de/thonktank/autosecretary/cardbenchmark/TaskCardBenchmark.kt` erhält Szenario, Rendererfolge und Emulatorfreigabe → je fünf Messungen von Startzeit bzw. Frames/RSS, Traces und Teststatus. Nachbarn B1, app/src/cardPrototype/ und scripts/benchmark/.

**K-B Kartenvergleich.** run_task_card.py → connectedCheck (B1/B2) → TaskCardComparisonActivity 377–415 → CardPrototypeSession 97–144 mit isolierter Room-DB im RAM und lokalem Timer → reportFullyDrawn beim Kaltstart bzw. Klappen, Scrollen und Schrittausführung mit geändertem Projektionsfingerabdruck (B2 37–124, 138–212) → AndroidX-JSON/Perfetto → compare_task_card.py → comparison.{json,md}. test_compare_task_card.py prüft die Auswertung.

### M · core-domain/src/main/J/domain/model/ (78)

Leerzeichen trennen Namen, * steht für beliebige Fortsetzungen im selben Ordner.

- M1 (7) `Task TaskId TaskKind TaskTitle TaskCatalog TaskOrdering TaskPriority`. Stammdaten, Vorlagen und Plätze → Katalog und Rangänderungen für LoadTaskCatalog, TaskDefinitions und DefinitionOrder.
- M2 (3) `TaskDefinition* TaskEditConflict`. Basis, Entwurf und aktueller Stand → Zusammenführung oder Konflikt mit Lösungsvarianten in SaveTaskConfiguration und TaskDefinitions.
- M3 (4) `TaskCalendar TaskBoundKind MissedOccurrenceMode Recurrence`. Rhythmus, Grenze und ausgelassene Termine → nächster Termin und Restzahl für DueDatePlanner und MaterializeDueOccurrences.
- M4 (5) `TaskSchedule* ScheduleEntryId TaskSlot TimeOfDay`. Zeitmaske, Plätze und Verschiebung → Platzierungen und Reihenfolge für MoveScheduleEntry und DefinitionOrder.
- M5 (8) `TaskStep* StepActivationKind StepAmount* StepPrescription RestTimerPolicy`. Text, Aktivierung, Menge und Pause → geprüfte Vorlage für TaskTemplates und StepSnapshotFactory.
- M6 (4) `EditableStep StepEdit* StepNote`. Ausführung, Vorlage und Eingabe → Änderungsplan oder reine Notiz für EditStep und EditStepNote.
- M7 (4) `AgentTask*`. Katalogstand mit Fingerabdruck und Operationen → Änderungssatz und Ergebnis mit IDs, Veraltung oder Ablehnung in ApplyAgentTaskChangeSet.
- M8 (5) `Occurrence OccurrenceKind OccurrenceState OpenWork SettlementCandidate`. Datum, Platz und offene Arbeit → Ausführungszustand und Abrechnungskandidaten für OccurrencePlanner und CompletionStateMachine.
- M9 (4) `OccurrenceStep CarryForwardReason RepetitionProgress SetResult`. Vorgabe, Herkunft und Satzeingabe oder Korrektur → Fortschritt und Abschlussstatus für OccurrenceRollover und StepExecutionService.
- M10 (8) `FlowGraphDefinition FlowGraphEdit* FlowTileGraph FlowDefinitionException FlowDelayPolicy CapacityResource FlowStepDemand`. Kacheln, Kanten, Wartezeiten und Bedarf → Graph oder Eingabefehler für SaveFlowGraph und FlowCapacityEdit.
- M11 (5) `FlowCandidate FlowStart FlowRunSummary FlowTaskSheet*`. Fälligkeit, Startdaten, Läufe und Platz → Startangebot, Aktionen und Abholung für FlowCandidatePlan und LoadGraphFlowSheets.
- M12 (4) `FlowGraphRun* FlowRunTransition FlowResourceState`. Eingefrorener Graph, Zeit und Belegung → Zustand, verfügbare Schritte und Änderungen für FlowGraphExecution und GraphFlowRuntime.
- M13 (6) `Combo*`. Verpflichtung, Konto, Regel und Zeitraum → Punktestand, Stufe und Tagesnachweis für ApplyComboDecay und RewardAccounting.
- M14 (7) `Reward* XpProgress`. Leistung, Fälligkeit, Combo und Salden → XP-Aufteilung, Buchungen, Quittung und Stufenfortschritt für RewardCalculator und RewardAccounting.
- M15 (4) `Dashboard* TodayPlacement`. Aufgaben, Ausführungen, Salden, Ablaufblätter und Plätze → geordnete Karten und Verlauf über LoadDashboard und TodayQueue.

### U · core-domain/src/main/J/domain/ (87)

Ohne Präfix usecase/, R/ steht für repository/.

- U1 (7) `CatalogUseCases DatedCommands FlowUseCases IdGenerator TodayExecution TodayUseCases UuidGenerator`. ApplicationUseCaseComposition, Uhr und Besitzer → Aufrufgruppen, datierte Transaktionen über TransactionRunner und IDs.
- U2 (6) `LoadTaskCatalog LoadTaskHistory R/CatalogReader R/StepTemplateReader R/TaskCatalogQuery R/TaskReader`. Aufgaben und Tag → Katalog mit Vorlagen und Plätzen, Statistik für eine oder vier volle Wochen. U3/U4, RoomCatalogRepository, RoomStepTemplateRepository und RoomRewardRepository.taskHistory.
- U3 (6) `SaveTaskConfiguration TaskDefinitions TaskTemplates R/DefinitionCatalog R/StepTemplateRepository R/TaskWriteReceipts`. Entwurf, Basis, Auftrag oder Sortierziel → Aufgabe, Vorlagen, Kalender, Reihenfolge, Löschung und ggf. Beleg. U2/U4/U7/U19, DefinitionOrder und RoomTaskWriteReceipts.
- U4 (2) `LoadAgentTaskCatalog ApplyAgentTaskChangeSet`. IDs, Vorschlag mit Fingerabdruck → Snapshots, gespeicherte IDs oder Ablehnung. U2/U3 und K-N.
- U5 (2) `R/ScheduleCatalog R/ScheduleExecutions`. Eintrag, Zielslot und Anker → verschobene Plätze und offene Ränge oder Ablehnung. MoveScheduleEntry, RoomCatalogRepository und RoomOccurrenceRepository.
- U6 (2) `R/StepRewardTransfer R/StepTransferRepository`. Schritt und Ziel oder Tauschpartner → Vorlagenplätze, offene Schritte, Konto- und Buchungszuordnung. TransferTaskSteps, RoomStepTransferRepository und RoomRewardRepository.
- U7 (5) `AddTodayStep EditStep EditStepNote RemoveTodayStep R/StepEditRepository`. Vorkommen, Entwurf oder Notiz → geänderte Vorlage und Ausführung oder Ablehnung. U3/U9/U14 und RoomStepEditRepository.
- U8 (5) `DueDatePlanner MaterializeDueOccurrences R/PlanningCatalog R/OccurrenceReader R/OccurrenceRepository`. Tag, Kalender, Plätze und Bestand → Fälligkeiten, Planfortschritt, Archivierung und bereinigte Plätze. U9/U10/U13/U16, RoomCatalogRepository und RoomOccurrenceRepository.
- U9 (3) `OccurrencePlanner OccurrenceRollover StepSnapshotFactory`. Fälligkeiten, Restarbeit und geschützte Einträge → verpasste/neue Vorkommen, übertragene Schritte und Combo-Pflichten. U7/U8/U14/U22.
- U10 (2) `FlowCandidatePlan R/FlowOfferRepository`. Fällige Startschritte und Quellschlüssel → Kandidaten und Blattplätze. U8/U21–U23 und RoomFlowOfferRepository.
- U11 (2) `LoadDashboard DashboardSelection`. Tag, Vorkommen, Konten und Platzierungen → Karten, Rückstand, Verlauf mit Undo und Flow-Blätter. U2/U8/U12/U13/U17/U23.
- U12 (3) `LoadTodayQueue AgendaSelection R/TodayQueueReader`. Aufgaben, Flow-Aktionen, Platzierungen und Wiedervorlagen → Auswahl, Agenda oder Fokus. U11/U13/U23, TodayQueue und RoomTodayQueueReader.
- U13 (3) `MoveTodayItem MoveTodayStep R/TodayPlacementRepository`. Schlüssel, Anker oder Aktion → Reihenfolge, Sichtbarkeit, Wiedervorlage oder Ablehnung. U12/U14, TodayMove und RoomTodayPlacementRepository.
- U14 (4) `StepExecutionService StepCompletion R/ExecutionStepReader R/ExecutionStepRepository`. Schritt, Satzwert, Korrektur oder Undo → Fortschritt, offene Reihenfolge, Beleg, ggf. Satzpause und Flow-Fortschritt. U15–U17/U21, RoomExecutionStepRepository und RoomSetRest.
- U15 (3) `OccurrenceCompletionService UndoQueueConflict R/CompletionCatalog`. Abschluss, Einsammeln, Tagesende oder Undo → Zustandswechsel, Wiedervorlage, Beleg oder Konflikt. U8/U13/U14/U16/U17/U21.
- U16 (4) `CompletionBatch CompletionSnapshot CompletionStateMachine SettlePreviousPartialOccurrences`. Teilergebnisse, Schritte und Salden → Kandidaten und gebündelte Änderungen an Schritten, Vorkommen und Aufgaben. U8/U14/U15/U17 und TransactionRunner.trackOccurrences.
- U17 (5) `RewardAccounting RewardCalculator ComboObligationResolver R/RewardReader R/RewardRepository`. Leistung, Ernte, Korrektur oder Storno → XP, Combo, aufgelöste/wiedereröffnete Pflichten und Beleg. U14–U16/U18/U21 und RoomRewardRepository.
- U18 (3) `ApplyComboDecay R/ComboDecayRepository R/ComboPolicySource`. Tag, Regeln und Pflichten → Abzüge, Combo-Stand und Änderungsflag. U8/U17, CurrentDayPreparation und RoomRewardRepository.
- U19 (5) `LoadFlowGraph SaveFlowGraph FlowCapacityEdit R/FlowGraphDefinitionRepository R/CapacityCatalog`. ID oder Entwurf und Auftragsschlüssel → Editorstand bzw. Vorlagen, Graph, Ressourcen und Beleg. U2/U3/U20/U21, RoomFlowGraphDefinitionRepository und RoomCapacityCatalog.
- U20 (3) `FlowGraphExecution FlowCapacity R/CapacityReader`. Definition/Lauf, Zeit, Kapazität und Aktion → Laufzustand, Reservierungen, Wartezeiten und Anspruch. U19/U21–U23 und RoomCapacityCatalog.
- U21 (5) `GraphFlowRuntime ActivateReadyFlows StartFlowCandidate StartFlowCandidateResult FlowProgression`. Kandidat, Lauf-/Schritt-ID, Warte- oder Weckzeit → Startstatus, Übergänge, Beleg und nächste Fälligkeit. U10/U14/U17/U19/U20/U22 und CurrentDayPreparation.
- U22 (2) `FlowOccurrences R/FlowGraphRunRepository`. Lauf, Aktionen und Angebote → Ausführungsnummern, Platz, Vorkommen und Schritte. U8–U10/U14/U21 und RoomFlowGraphRunRepository.
- U23 (5) `FlowAgenda LoadFlowRuns LoadGraphFlowSheets R/FlowRunReader R/FlowSheetReader`. Tag, Kandidaten, Läufe, Kapazität und Salden → Laufübersicht, Blätter mit Vorschau, Agenda-Aktionen und nächste Wartefrist. U11/U12/U17/U20, RoomFlowOfferRepository und RoomFlowGraphRunRepository.

**K-U1 Katalog.** U2 → Editor U3 mit M2 oder Agent U4 mit M7 → TaskDefinitions.apply → M1/M5/M4 → Room → U2. U5 und U6 gleichen zusätzlich offene Ausführungen bzw. Konten ab. M6 schreibt über U7.

**K-U2 Tageswechsel.** CurrentDayPreparation.prepareDay → U8 executePrepared mit U16 → U15/U17 vor materialize → U9 (M8/M9/M13) oder U10 (M11) → Room → U18 mit recordDecay → U21 → rescheduleWake → readCurrent mit Datumsprüfung. LoadDashboard.execute(day) liest separat.

**K-U3 Heute.** U11/U12 mit U23 → Bearbeitung U7 oder Verschiebung U13 → Room → erneutes Lesen U11/U12. Schritt U14 → ggf. RoomSetRest, U21 oder U15 → U16/U17 → RewardRepository.settle (M13/M14) → Beleg und aktualisierte Karten M15. U14 prüft das Schritt-Undo (StepExecutionService 206–214), U15 das Vorkommens-Undo zusätzlich mit UndoQueueConflict (OccurrenceCompletionService 273–309). Beide prüfen die Wiederöffnung über U21 und stornieren die jeweilige aktive Buchung über U17, sofern vorhanden. Nur beim Schritt ist die Buchung zwingend. U21 sperrt beide für FLOW_STEP (GraphFlowRuntime 234–239).

**K-U4 Ablauf.** U19 (M10) → U8/U10 → U23 → U21 start/complete → U20/U22 (M12) → U14 StepCompletion → U21 advance mit U17 und neuen Angeboten U22 → Room → U23/U11/U12. adjustWait, collect und activateReady steigen bei U21 ein. Interne FLOW_STEP-Ausführungen erscheinen nicht als eigene Karten.

### D · core-domain/ übrige Pfade (55)

Unter core-domain/src gilt M = main/J, T = test/J, F = testFixtures/J und d = domain.

- D1 (1) `core-domain/build.gradle.kts`. Java 17, JUnit 4 und Fixtures → Bibliothek und Tests für app, API für today-core.
- D2 (7) `M/{Clock,MomentSource,ZoneIdProvider,SystemClock,SystemMomentSource,SystemZoneIdProvider}`, `F/testing/MidnightClock`. Systemzeit und Zone → lokaler Tag, Uhrzeit bzw. EpochMillis für U1/U21 und Tageswechseltests.
- D3 (1) `M/d/transaction/TransactionRunner`. Operation und IDs → atomarer Rückgabewert und Erfassung betroffener Ausführungen für RoomTransactionRunner und Timer.
- D4 (3) `M/ScheduleCalculator`, `T/ScheduleCalculatorTest`, `T/d/usecase/DuePlanningTest`. Kalender, Anker und Grenzen → Fälligkeiten und zulässige Schritte für U3/U8/U9 und E12.
- D5 (5) `M/d/schedule/{DefinitionOrder,MoveScheduleEntry,ScheduleMoveRequest,ScheduleMoveResult}`, `T/d/schedule/MoveScheduleEntryTest`. Definition oder Ziel → Einträge und Ränge offener Ausführungen oder Ablehnung über U3/U5.
- D6 (2) `T/DomainModelTest`, `T/d/usecase/LoadTaskCatalogTest`. Titel, Schritte, Slots und Katalogdaten → geprüfte Modellgrenzen und Sortierung bei M4/U2.
- D7 (2) `M/d/schedule/ScheduleProjector`, `T/CompletionArchitectureTest`. Offene Ausführungen und letzte Ernte → Archivstatus und Historie bei unverändertem Planungstermin in U16. Test prüft auch Zustandswechsel und Belohnungen.
- D8 (8) `M/d/steps/{OpenStepOrder,StepMoveRequest,StepSwapRequest,StepTransferPlan,StepTransferResult,TemplatePlacement,TransferTaskSteps}`, `T/d/steps/TransferTaskStepsTest`. Verschieben/Tauschen und offene Reihenfolgen → Vorlagen, Ausführungsschritte, Konten und Buchungszuordnungen oder Ablehnung über U6.
- D9 (1) `M/d/steps/StepPositionCompaction`. Sortierte Positionen → zu verdichtende Indizes, bei Mehrdeutigkeit keine Änderungen. StepPositionMigration 37→38, RoomStepTemplateRepository und RoomExecutionStepRepository.
- D10 (5) `M/d/today/{DayResumptions,TaskResumption,TodayMove,TodayQueue}`, `T/d/today/TodayQueueTest`. Tagesdaten, ausgeblendete Einträge, Rückkehr und Anker → vollständige und sichtbare Reihenfolge, Platzierungen und ggf. Wiedervorlage für U11–U13.
- D11 (1) `M/d/today/TodayAgenda`. Sichtbare Aufgaben, Flow-Angebote und Schritte → Tagesliste oder Fokus mit Folgetitel und nächster Frist über U11/U12/U23.
- D12 (4) `M/d/today/{TodayStepMoveResult,TodayStepOrder,TodayStepPositionUpdate}`, `T/d/today/TodayStepOrderTest`. Ausführung, offene Schritte und Ziel → Status, Reihenfolge und Positionsänderungen bei festen erledigten Plätzen für U13/U14.
- D13 (2) `M/d/today/{AdvanceTodayStepResult,StepExecutionResult}`. Planwert übernehmen bzw. Satz erfassen/korrigieren → Status, offene IDs bzw. Schritt, Pausenstart und Beleg aus U14.
- D14 (5) `T/RestTimerPolicyTest`, `T/d/model/{RepetitionProgressTest,StepEditPlanTest,StepPrescriptionTest}`, `F/testing/StepTestFixtures`. Vorgaben, Altwerte und Ergebnisse → geprüfte Übernahme, Fortschritt, Korrektur und Pausenregeln an M5/M6/M9.
- D15 (4) `T/{ComboRulesTest,RewardBreakdownTest,RewardLedgerTest}`, `F/testing/ReferenceLedger`. Punkte, Buchungen und Stornos → geprüfte Schwellen, Rundung, Salden und Teilernte für M13/M14.
- D16 (2) `T/{FlowTaskKindTest,FlowTileGraphTest}`. Kopien, Kacheln und Kanten → geprüfte Aufgabenart, Startpunkte und Verzweigungen bei M1/M10.
- D17 (2) `T/FlowGraphExecutionTest`, `T/d/usecase/FlowOccurrenceIdentityTest`. Graph, Lauf, Zeit und Kapazitäten → geprüfte Freigaben, Wartezeiten, Zahlung und Schrittidentität bei U20/M12/U9.

**K-D1 Reihenfolgen.** Plan ändern → U3/D5 → RoomCatalogRepository und bei Bewegung RoomOccurrenceRepository → gespeicherte Ränge → erneute Katalog-/Tagesauswahl. Vorlagentausch → D8 → RoomStepTransferRepository und RoomRewardRepository. Nur heutigen Schritt bewegen → U13/D12 → K-Y3. Ganze Karte bewegen → U12/D10 → MoveTodayItem.apply → RoomTodayPlacementRepository → D10 → AgendaSelection/D11 → LoadDashboard.agenda bzw. focus.

**K-D2 Fortschritt.** DatedCommands/D2–D3 → U14 → D13. Abschluss → CompletionBatch.finish → scheduleInputs/D7 → updateCompletion. RoomTransactionRunner bereinigt betroffene Timer in der DB und informiert TimerManager nach Commit.

### A · app/src/{main,test}/J/update/ (38)

T/ steht für test, sonst main.

- A1 (7) `application/Update{Configuration,Executor,ExecutorFactory}`, `infrastructure/{DisabledUpdateRepository,SerialUpdateExecutor}`, `T/UpdateArchitectureBoundaryTest`, `T/application/UpdateConfigurationTest`. BuildConfig und Auftrag → Produktionskanal oder netzfreie Antwort, serielle Ausführung. AppContainer, OptionsViewModel und A3.
- A2 (4) `application/Update{Clock,Preferences}`, `infrastructure/SharedUpdatePreferences`, `T/infrastructure/SharedUpdatePreferencesRobolectricTest`. Zeit und Version → Prüftermin und versionsbezogener Aufschub in forest_updates, je 24 Stunden. OptionsViewModel und A7.
- A3 (3) `application/UpdateRepository`, `infrastructure/GitHubUpdateRepository`, `T/infrastructure/GitHubUpdateRepositoryTest`. Kanal und Installation → aktuell oder Angebot. Annahme → Cache bereinigen, .partial laden, SHA-256 und Paket prüfen, atomar in .apk umbenennen oder bei Fehler aufräumen. A1, A4–A8 und OptionsViewModel.
- A4 (5) `domain/{ReleaseMetadata,UpdateCheckResult,UpdateInfo}`, `infrastructure/ReleaseMetadataJsonParser`, `T/domain/UpdateDomainTest`. Schema-1-JSON und APK-URL → Metadaten, Angebot oder Fehler. A3, A5, A6 und OptionsRequestSavedStateAdapter.
- A5 (6) `domain/UpdateTrustPolicy`, `infrastructure/{BackoffSleeper,HttpConnectionFactory,HttpTransport,UrlConnectionHttpTransport}`, `T/infrastructure/UrlConnectionHttpTransportTest`. URL und Größenlimits → Bytes oder Teildatei und Fortschritt, begrenzte Wiederholungen und Prüfung jedes Weiterleitungsziels. A3, A7 und GitHub.
- A6 (4) `domain/{PackageEvidence,UpdateRules}`, `infrastructure/{AndroidPackageEvidenceReader,PackageEvidenceReader}`. PackageManager, Archiv, Tag, Commit und Metadaten → Freigabe oder typisierter Fehler nach Paket-, Versions- und Signaturabgleich. A3, A4 und A7.
- A7 (4) `application/UpdateErrorReporter`, `domain/UpdateFailure`, `presentation/Update{Dialogs,UiState}`. Ergebnis, Fortschritt oder Fehler → Anzeigestatus, Protokollierung und Dialogrückrufe. OptionsViewModel, OptionsView, OptionsRequestHost, AndroidUpdateDialogs, A2, A3 und A8.
- A8 (5) `application/VerifiedUpdate`, `infrastructure/UpdateInstaller`, `presentation/UpdatePlatform`, `T/application/VerifiedUpdateTest`, `T/infrastructure/UpdateInstallerRobolectricTest`. APK und Berechtigungsstatus → FileProvider-URI, Installer-, Einstellungs- oder Release-Intent. A3, A7, AndroidUpdatePlatform, OptionsRequestHost, OptionsRequestSavedStateAdapter, Manifest und xml/update_file_paths.xml.

**K-A Update.** MainActivity 191 → automatische Prüfung A1/A2 oder OptionsView 192–193 → manuelle Aktion. OptionsViewModel 206–270 → A3 mit A4–A6 (GitHubUpdateRepository 78–171, auch forest-offline-) → A7. Verschieben → A2, Annehmen → A3 → A8. OptionsRequestHost 32–80 → ggf. Einstellungen → MainActivity 102–104 → Berechtigung erneut prüfen → bei Freigabe Installationsanfrage neu einreihen (OptionsViewModel 279–287). Installerstart quittiert die Übergabe. Automatische Prüffehler bleiben ohne Fehlerdialog (OptionsViewModel 319–325). Rückweg über OptionsScreenState und MainActivity 383–387, Wiederherstellung über OptionsRequestSavedStateAdapter 40–57. Persistenz über SharedPreferences und Cache, kein Room-Zugriff.

### W · app/src/{main,test}/J/widget/ (9)

T/ steht für test, sonst main.

- W1 (3) `WidgetContentReader T/WidgetContentReaderTest T/WidgetCalendarRecoveryTest`. Datum, Aktualisierungssignal und Uhrzeit → bei Bedarf Tag vorbereiten, Fokus samt Frist neu lesen und über W2 zwischenspeichern, je Ladezyklus Kalender mit Palette und Zeitpunkt an W3 geben. DayRefresh, CurrentDayPreparation, LoadDashboard.focus und CalendarRepository.
- W2 (4) `WidgetDashboardMapper Widget{Dashboard,Task,Step}UiModel`. TodayAgenda.Focus und Texte → Leerzustand oder Aufgabe mit IDs, Schritten, Aktionsbeschriftung, App-Pflicht für Flows und Folgetitel. W1, W3, StepTextFormatter und WidgetDashboardMapperTest im Stammpaket.
- W3 (2) `WidgetPresenter WidgetUiModel`. DayRefresh, Modus, W1/W2 und Größe → gemeinsamer CycleData mit nächstem Termin, je Größe Leerzustand oder Fokus mit Fortschritt, Schritten, Termin, Folgetitel und Aktionsziel. WidgetUpdateCoordinator, WidgetSizeClassifier, DayPalette, WidgetRemoteViewsFactory und WidgetPresenterTest im Stammpaket.

**K-W Aktualisieren und antippen.** TaskWidgetProvider bzw. PresentationInvalidationSource.widgetChanges → WidgetUpdateCoordinator → W3 prepare/load → W1 → ggf. CurrentDayPreparation.prepareDate mit Schreibvorgängen und Weckplanung → LoadDashboard.focus über U12 und Room → W2 → mit Kalender zurück an W3 present → WidgetRemoteViewsFactory → AppWidgetManager. Tippen öffnet MainActivity für App, Editor oder Abschlussbestätigung. Erledigen und Schrittwechsel → TaskActionReceiver → TaskActionHandler → TodayUseCases → Room und Tagesvorbereitung → relevante DB-Änderung zurück zur Widget-Beobachtung. LATER hat in der Factory keinen Auslöser.

### Z · app/src/main/J/timer/ (14)

- Z1 (3) `TimerSession TimerClock AndroidTimerClock`. Sitzung, Bootzähler, Laufzeit und Uhrzeit → Restzeit, Pausensperre und Neustartzustand für Z2–Z4 und RoomSetRest.
- Z2 (2) `TimerSessionStarter TimerSessionTransitions`. Schritt, Art, Sekunden bzw. Befehl, ID und Zielzeit → Sitzung anlegen/ersetzen, ändern, löschen, veralteten Befehl ignorieren oder Wiederherstellung vertagen. Z1, Z3, Z4 und RoomSetRest.
- Z3 (2) `TimerSessionStore RoomTimerSessionStore`. Schritt, Besitzer, ID oder Sitzung ↔ Room-Transaktion, timer_sessions und Schrittgültigkeit. Z2, AppDatabase, TimerSessionDao, TimerSessionEntity, RoomSetRest und RoomTransactionRunner.
- Z4 (1) `TimerManager`. Bedienung, Sekundentakt, Commit, Alarm oder Wiederanlauf → Z2, Cache, Alarm-/Meldeaufträge und Snapshot mit Sperren und Berechtigungen. Z1, Z5, Z6, TodayViewModel, MainActivity, RoomTransactionRunner und AppContainer.
- Z5 (4) `TimerScheduler AndroidTimerScheduler TimerAlarmReceiver TimerBootReceiver`. Sitzung → exakter oder ungenauer Weckalarm bzw. Storno. Alarm mit ID und Zielzeit → finishIfDue, Boot/App-Update → reconcile. Z4, Z6, Manifest, DiagnosticBootstrap und AutoSecretaryApplication.
- Z6 (2) `TimerPlatform TimerNotificationPublisher`. Auftrag und Sitzung → Z5, Berechtigungsstatus, Meldung für Dauer/Satzpause oder Storno, Tipp → MainActivity. Z4, AppLogger und Ressourcen.

**K-Z1 Dauer.** FocusStepRowView oder StepRowPrototype → TodayAction → TodayViewModel → Z4 → Z2/Z1 → Z3 → nach Commit Z4 → Alarmplanung der jeweiligen Umgebung und Snapshot → jeweilige Darstellung → bei Abschluss ObserveTimer → Z4/Z2/Z3. K-B nutzt für beide Renderer eine eigene Room-DB und PrototypeTimerScheduler (CardPrototypeSession 97–107, 153–156).

**K-Z2 Satzpause.** RoomSetRest → Z2/Z3 in der Satztransaktion → RoomTransactionRunner prüft liveSessionIds und löscht ungültige Sitzungen → nach Commit Z4 executionCommitted → entfernte Alarme/Meldungen räumen, neue IDs erneut prüfen → Snapshot mit Pausensperre.

**K-Z3 Wiederanlauf.** Z5 oder Z4-Takt → finishIfDue, Boot/Update oder MainActivity → reconcile → Z2/Z1/Z3 → Z4 → Alarm erneuern, Abschluss melden oder Wiederherstellung vertagen → Snapshot. MainActivity.onResume (183–192) ruft TimerManager.refreshCapabilities (272–289) auf, der ausstehende Wiederherstellungen und fehlgeschlagene Alarmplanungen erneut versucht.

### C · app/src/main/J/ Kalender und Protokollierung (7)

- C1 (3) `calendar/Calendar{DayWindow,Policy,PolicyProvider}`. Datum, Zone und Auswahl → lokaler Tagesbeginn bis zum nächsten exklusiv, ALL_VISIBLE oder GOOGLE_ONLY. UiPreferences.calendarPolicy → AppContainer → CalendarRepository.currentDay/query.
- C2 (2) `calendar/Calendar{DataSource,Result}`. loadToday, veröffentlichtes Ergebnis oder Beobachter → unveränderliche CalendarEventSnapshot-Liste oder PermissionMissing, ProviderUnavailable bzw. Error, Gültigkeitsantwort oder kündbares Abo. CalendarRepository, CalendarInvalidationSource, TodayContentReader, OptionsViewModel und W1.
- C3 (2) `infrastructure/{AppLogger,AndroidAppLogger}`. Tag, Text und ggf. Ausnahme → Android Log.i/e. AutoSecretaryApplication → AppContainer, CalendarRepository, UiPreferences, TodayViewModel und WidgetUpdateCoordinator.

**K-C Kalenderzugriff.** OptionsView → OptionsViewModel → MainActivity (Berechtigung/App-Einstellungen) → geänderter Status → CalendarInvalidationSource.materializeExternalChange. Provideränderung → CalendarRepository.invalidate leert Cache und meldet über C2 an dieselbe Quelle. PresentationInvalidationSource bündelt auch Richtlinienänderungen → erneutes Lesen. CalendarRepository prüft Tag, Zone, Richtlinie und Recht → Cache oder lesender Zugriff auf CalendarContract.Instances mit C1 → C2 → Heute (withCalendar), Optionen (CalendarUiState), Widget (nextCalendar je Ladezyklus, Anzeige nur mit Fokus bei TALL/LARGE). Abgefangene Ausnahmen in CalendarRepository.query → C3 → Android-Log und C2-Status zurück. Ein null-Cursor ergibt ProviderUnavailable ohne Log. Kein Room-Schreibzugriff im Kalenderpfad.

### R · Aufgaben, Ausführungen und Konten (51)

Für R, G und S relativ zu app/src gilt L = main/J/data/local, U = test/J, K = kotlin/de/thonktank/autosecretary. U mit Zahl bezeichnet weiter das Fachblatt.

- R1 (9) `L/{CatalogDao,RoomCatalogRepository,TaskEntity,TaskScheduleEntity,TaskEntityMapper,StoredPrescription,RoomTaskWriteReceipts,TaskWriteReceiptEntity} U/TaskEntityMappingTest`. Definition, Kalender, Reihenfolge, Request-ID → Aufgaben, Zeitfenster und Schreibbeleg. U3/U4, R2–R5, R12.
- R2 (3) `L/{RoomStepTemplateRepository,StepTemplateDao,TaskStepEntity}`. Aufgaben-ID und Änderungen → sortierte Vorlagen, verdichtete Positionen. TaskTemplates, R1, R4–R6, R10.
- R3 (4) `L/{OccurrenceDao,OccurrenceEntity,RoomOccurrenceRepository,ComboObligationEntity}`. Tag, Aufgabe, Slot, Status → Ausführungen, Rang, Planungsstand und Combo-Pflichten. U5/U8/U15, R1, R4, R7–R9.
- R4 (6) `L/{ExecutionStepDao,OccurrenceStepEntity,RepetitionResultEntity,RoomExecutionStepRepository} U/{TodayStepOrderRoomTest,StepExecutionReadTest}`. Ausführungs-ID, Fortschritt, Position → offene Schritte, Satzfolge, Reihenfolge und Flow-Angebote. U13/U14, R3, R7, R8, R11.
- R5 (4) `L/{RoomStepEditRepository,StepEditDao,StepDetailsUpdate} U/data/local/PersistedStepNotesTest`. Schritt-ID, Änderungsplan → editierbares Ziel oder reine Notiz, aktualisierte Vorlage und betroffene Ausführungs- oder Flow-Schritte. U7, R2, R4.
- R6 (2) `L/{RoomStepTransferRepository,StepTransferDao}`. Quelle, Ziel, Position → Vorlagenzuordnung und offene Ausführungsreihenfolge. U6, R2, R4, R8.
- R7 (7) `L/{RoomTodayPlacementRepository,RoomTodayQueueReader,TaskResumptionEntity,TodayHiddenItemEntity,TodayPlacementDao,TodayPlacementEntity} U/TodayPlacementRoomTest`. Tag, Ziel, Aktion → Anzeigeplätze, verborgene Einträge, Wiederaufnahme und offene IDs. U11–U13, R3, R4, Flow-Blätter.
- R8 (6) `L/{RewardDao,RoomRewardRepository,RewardBookingEntity,StatsEntity,ComboEntity} U/CompletionRoomTest`. Abrechnung, Storno, Besitzer → Buchungen, Salden, XP, Konten und Verlauf. U2/U17, R3, R4, R6, R9.
- R9 (3) `L/{ComboDecayEventEntity,RoomDecayPeriods} U/ComboDecayRoomTest`. Pflichtzeiträume und Tagesbelege → ungeprüfte Tage, Verfallsbelege auch bei null Punkten. U18, R3, R8.
- R10 (4) `L/{CapacityDao,CapacityResourceEntity,RoomCapacityCatalog,StepResourceLeaseEntity}`. Ressourcenänderungen, Erwerbs- und Freigabeschritt → Kapazitäten und Bindungen. U19, FlowDefinitionDao, RoomFlowGraphDefinitionRepository, R2.
- R11 (2) `L/RoomSetRest U/TaskWritePathTest`. Schritt, Pausenvorgabe → Eingabesperre oder gespeicherter Pausentimer. R4, R8, Z2, RoomTransactionRunner. Test umfasst auch Editor, Agent, Widget und Wiederherstellung.
- R12 (1) `L/RoomIdQueries`. IDs, reservierte Parameter, DAO-Abfrage → Teilabfragen bis 999 Bindungen, bei großen Lesemengen deduplizierte IDs und ggf. nachsortierte Ergebnisse. R1–R4, R7–R10, Flow, Timer.

**K-R1 Speichern.** Editor oder Agent → SaveTaskConfiguration bzw. ApplyAgentTaskChangeSet → TaskDefinitions → R1/R2 tasks, task_schedule_entries, task_steps und task_write_receipts → IDs für Neuanlagen, bei Editor-Update leerer Beleg ohne Rückgabewert. Wiederholungen nutzen den Beleg. Tagesvorbereitung beim Editor und bei bestätigter Review mit Revision ≥ 0 (K-H3). Separat getCatalogChanges → TaskManagementViewModel → LoadTaskCatalog → Aufgabenliste.

**K-R2 Tag vorbereiten.** CurrentDayPreparation → MaterializeDueOccurrences mit vorheriger Teilabrechnung → R1/R3/R4/R7 occurrences, occurrence_steps, combo_obligations, Planungsfortschritt, bereinigte Plätze und ggf. über U10/G2 Flow-Kandidaten → gesondert ApplyComboDecay R9/R8 combo_decay_events, ggf. Buchung und Konto → Flow-Aktivierung und Weckplanung → Tagesansicht.

**K-R3 Verschieben.** MoveTodayItem → LoadTodayQueue und Flow-Blätter → R7 today_placements, today_hidden_items oder task_resumptions → Annahmestatus → LoadDashboard → Tagesansicht. MoveTodayStep ändert separat R4 occurrence_steps.position.

**K-R4 Satz und Abschluss.** U14/U15 → R3/R4/R8 repetition_results, Schritt- und Ausführungsstatus, reward_bookings, combo_progress, stats, ggf. R1 Aufgabenstatus und über R11 und Z2/Z3 timer_sessions → bei Timeränderungen nach Commit Z4 → Ergebnis und RewardReceipt → aktualisierte Karten. Undo nutzt die Originalbuchung für die Gegenbuchung.

**K-R5 Schritt ändern.** EditStep bzw. EditStepNote → R5 Zielauflösung → task_steps (bei reiner Notiz optional), je nach Änderung auch occurrence_steps oder flow_run_steps → EditStep.save meldet Aufschub auf künftige Ausführungen, EditStepNote.save hat keinen Rückgabewert. TodayStepDialogs schließt und meldet ggf. Aufschub. Details separat neu lesen. TransferTaskSteps → R6/R8 Vorlagen, offene Schritte, Konto und wirksame Buchungszuordnung → StepTransferResult → ggf. Hinweis oder Fehler über stepError. Katalog separat über getCatalogChanges.

**K-R6 Rückweg.** R1/R3/R4/R7/R8 und Graphdaten → LoadDashboard.execute → Dashboard mit Karten, XP und Historie. Über LoadTodayQueue verzweigt der Rückweg. agenda → TodayAgenda → CurrentDayPreparation.readCurrent → AssistantDay.from für SecretaryConversation. focus → TodayAgenda.Focus → W1/W2.

### G · Ablaufdefinition und Laufzustand (24)

- G1 (8) `L/{RoomFlowGraphDefinitionRepository,FlowDefinitionDao,FlowDefinitionEdgeEntity,FlowStepWaitEntity,FlowEditorSaveEntity,FlowEntityMapper} U/{FlowEditorDraftTest,FlowGraphEditorPersistenceTest}`. Entwurf, Vorlagen, Definition und Auftragsschlüssel → Wartezeiten, Kanten, Ressourcenbindungen, Speicherbeleg und TaskId. U19, R2/R10, G2/G3. Mapper auch für Angebote und Kapazitäten.
- G2 (4) `L/{RoomFlowOfferRepository,FlowOfferDao,FlowCandidateEntity,FlowTaskSheetPlacementEntity}`. Quellen, Tag, Wurzel-IDs → offene Starts, einmalige Blattplatzierung, fällige Kandidaten, Bedarf und sichtbare Laufzeilen. U10/U21/U23, G1/G3.
- G3 (8) `L/{RoomFlowGraphRunRepository,FlowRunDao,FlowRunMapper,GraphRunEntity,GraphRunStepEntity,GraphRunEdgeEntity,GraphRunResourceEntity} U/data/local/GraphPersistenceContractTest`. Kandidat, Lauf, Zustandswechsel, IDs und Zeit → eingefrorener Graph, geprüfte Änderungen, Belegung, nächste Frist, Lauf oder Anzeigeauszug. U21–U23, R12, G2/G4.
- G4 (1) `L/FlowExecutionAllocator`. Bedarf je Lauf, Zähler, Historie, belegte Schlüssel und Platzierung → freie Sequenzen, Sortierung und fortgeschriebener Zähler. G3, U22, Occurrence.
- G5 (1) `U/FlowWaitPersistenceFixture`. Steuerbare Zeit, parallele oder einfache Läufe, AdjustFlowWait → persistierte Fristen, UI-Ketten, Aktionsliste und XP. TodayAction, FlowChainUiModel, ApplicationUseCaseComposition, G1–G3.
- G6 (1) `U/GraphFlowRuntimePersistenceTest`. Room-Komposition, Befehle, Konkurrenz und Fehler → Zusicherungen zu Projektionen, Abfrageumfang, Rollback, Kapazität und einmaliger Vergütung. G1–G4, Dashboard, R3/R4/R8 und Timer.
- G7 (1) `L/OrphanFlowRecovery`. DB-Öffnung → Anzahl archivierter Zeilen je Quellschema und Tabelle im Log. DatabaseFactory.onOpen, MigrationRecoveryEntity.

**K-G1 Editor.** FlowEditorDraft.edit → SaveFlowGraph prüft Auftragsschlüssel, schreibt Aufgabe, Vorlagen und Kapazitäten (R1/R2/R10), bei Neuanlage auch Termine (TaskDefinitions 141–149). G1 setzt FLOW nur bei fehlender Vorgängerdefinition und aktualisiert flow_step_waits, step_transitions, step_resource_leases und flow_editor_saves in derselben Transaktion → TaskId bzw. bei Wiederholung gespeicherte ID → UseCaseFlowEditorGateway gibt die ID als String an FlowEditorViewModel → FlowEditorState.savedTaskId → FlowSetupActivity liefert RESULT_OK mit TASK_ID, stößt Weckplanung an und verwirft beim Beenden die Sitzung. Alle drei Aufrufer starten ohne Ergebnisauswertung. Reine Änderungen an Wartezeiten, Kanten oder Bindungen erreichen Heute und Widget (PresentationInvalidationSource 215–232). LoadFlowGraph liest beim Öffnen.

**K-G2 Planung.** MaterializeDueOccurrences → FlowCandidatePlan prüft über G2 Quellen in flow_candidates und step_flow_runs. Je Aufgabe, Wurzel und Slot bleibt ein offener Kandidat. Nur nach erfolgreichem Einfügen ggf. flow_task_sheet_placements ergänzen. Kalenderfortschritt auch bei Konflikt. LoadDashboard → LoadGraphFlowSheets prüft fällige Starts, aktuelle Wurzeln und Kapazität ohne Reservierung. Dashboard kombiniert G3.visibleRuns, offene Angebote und Prämienvorschau. Agenda und Fokus nutzen G2.flowRows, offene IDs und ausgewählte Details. Nur Fokus gibt die nächste Wartefrist zurück. Reines Warten bleibt unabhängig vom Startdatum als Lauf ohne eigene Aktion sichtbar.

**K-G3 Start und Abschluss.** GraphFlowRuntime prüft Kandidat, G1-Wurzel, Dauer und Kapazität → G3 schreibt step_flow_runs, flow_run_steps, flow_run_edges, flow_run_resources, G2 entfernt Kandidat → FlowOccurrences/G4 → occurrences und Schritte. start/complete führen den angebotenen Schritt aus und stoßen weitere Aktivierung an (67–99, 120–128). U20 sammelt bei durchgängig DONE automatisch (FlowGraphExecution 103–133). U21 schreibt den Übergang in G3, merkt ggf. die Dauer in G1, bucht ggf. die Ernte und schließt das Vorkommen vor dem Angebotsabgleich (GraphFlowRuntime 120–128, 209–222). Nach Schlusswartezeit eigenes collect mit internem Vorkommen ohne Schritt (FlowOccurrences 116–126). Timerabgleich siehe K-S2. Beleg und erneute Anzeige siehe B.

**K-G4 Warten.** Dialog → GraphFlowRuntime.adjustWait → bei geänderter Frist G3 aktualisieren und im selben Befehl global aktivieren. Auch FlowWakeWorker und Vordergrund → CurrentDayPreparation → activateReady. U20/U21 prüfen Kapazität, G3 speichert Schritte und Bindungen, FlowOccurrences gleicht Angebote ab. Nach Freigaben ggf. weitere Runde, keine Ernte. F2 → MIN → O7 ersetzt oder storniert die Weckplanung. G3.visibleRuns → LoadFlowRuns bzw. LoadGraphFlowSheets → Monitor bzw. Dashboard → O6. G5 versorgt FlowChainStripViewTest, G6 prüft die Laufzeit.

### S · Datenbank, Einstellungen und Änderungssignale (36)

P = main/J/data/preferences, O = main/K/data/observable, Q = test/K/data/observable. E liegt außerhalb von src unter app/schemas/de.thonktank.autosecretary.AppDatabase.

- S1 (4) `main/J/{AppDatabase,DatabaseContract} L/{DatabaseFactory,MigrationRecoveryEntity}`. Kontext und Datei → Room 39, 14 DAOs und Archivbericht. AppContainer, DiagnosticBootstrap, G7, S2–S5.
- S2 (1) `L/RewardLedgerMigration`. 36 → 37, optionale Zuordnung wird effectiveOccurrenceId, Kopie beidseitig und Fremdschlüssel geprüft. R8, S6–S8.
- S3 (1) `L/StepPositionMigration`. 37 → 38, eindeutige Lücken bei normalen Vorlagen und geeigneten offenen Ausführungen schließen. StepPositionCompaction, S6, S8–S9.
- S4 (1) `L/TimerBootMigration`. 38 → 39, bootCount zunächst NULL. Z1/Z3, S6, S9–S11.
- S5 (1) `L/RoomTransactionRunner`. Verschachtelte Schreiboperationen und betroffene Timer → Ergebnis oder Rollback, nach Commit Timerabgleich. ApplicationUseCaseComposition, R11, Z4, S11.
- S6 (1) `U/CurrentUpgradeSmokeRoomTest`. JSON für 36–38 bzw. direkt von Room angelegte 39 und upgrade.scenarios → Produktionsöffnung, Folgetag, Wiederöffnung, Historie, Undo, Rollback und Timerprüfungen. S1–S4, S7–S10.
- S7 (1) `E/36.json`. Generierter Ausgangsstand mit reward_assignments → Testaufbau. S2, S6.
- S8 (1) `E/37.json`. Generierter Stand mit effectiveOccurrenceId → Testaufbau. S2/S3, S6.
- S9 (1) `E/38.json`. Generierter Stand mit gleicher Tabellenstruktur und Identität wie 37 → Testaufbau. S3/S4, S6.
- S10 (1) `E/39.json`. Generierter Stand mit timer_sessions.bootCount → Zielversion für room_schema.py und current_upgrade_smoke.py. S1/S4, indirekt S6. CI16 liest S7–S10, AA13 führt den aktuellen Export aus.
- S11 (2) `L/TimerSession{Dao,Entity}`. Sitzung, Schritt oder Eigentümer → gespeicherte Fristen und Gültigkeit gegen Ausführungszustand. Z3, S4/S5.
- S12 (4) `L/Agent{Dao,MessageEntity,ProposalEntity} U/AgentPersistenceRobolectricTest`. Nachricht, optionaler Vorschlag und erwarteter Entwurf → sequenzierte Historie und bedingter Statuswechsel. RoomAgentConversationStore, SecretaryConversation, S5.
- S13 (5) `P/{DisplayPreferences,FocusStepLimit,UiPreferences,UiThemeMode} U/FocusStepLimitPreferencesTest`. Anzeige, Pause, Combo, Kalender → forest_ui, Standardwerte und Abonnements. OptionsViewModel, ComboPolicySource, S15.
- S14 (2) `O/DatabaseInvalidationSource.kt Q/DatabaseInvalidationSourceTest.kt`. Room-Tracker → initiale Menge und Änderungen aus 22 Tabellen. PresentationInvalidationSource, S1/S5.
- S15 (4) `O/{Calendar,Clock,Preference}InvalidationSource.kt Q/EnvironmentInvalidationSourcesTest.kt`. Kalender, Berechtigung, Uhr, Vordergrund und Einstellungen → Impulse und Momentaufnahmen mit Abmeldung. S13, PresentationInvalidationSource.
- S16 (3) `U/{ExecutionDatabase,RoomRepositoryFixture,AssistantRoomFixture}`. Test-DB, Uhr, IDs → isolierte Anwendungsfälle, Testdaten und unabhängige Abfragen. Ausführungs- und Assistententests, S1/S5.
- S17 (2) `U/{RoomTrace,RoomTraceTest}`. Room-QueryCallback → gefilterte SQL-Aufrufe, Bindungen und Abfragepläne. Repository- und Abfragetests, R1, G2.

**K-S1 Start und Upgrade.** AppContainer 99–125 → S1 und ApplicationUseCaseComposition. Beim ersten Zugriff je nach Ausgangsversion S2–S4, onOpen → G7 meldet Archivgruppen aus migration_recovery ohne Rückschreiben. Unabhängige Verbraucher K-W, K-Z3 und Heute → TodayContentReader 40–57 → DashboardPresenter 22–26 → K-R2 → K-R6 → TodayViewModel 581–587 mit Kalender, Fristen und Liste → MainActivity 159, 284–308. Lesefehler → TodayRequest.ERROR (603–608). S6 prüft Wiederöffnung, Folgetag und Rollback nach S2.

**K-S2 Schritt und Pause.** TodayExecution verdrahtet U14 → DatedCommands 26–27 → TransactionRunner 29–33 → S5 erfasst Sitzungen. Beim Neusatz R11.blocks vor Fortschritt und XP, ggf. R11.startAfterRecordedSet danach → Z2/Z3 → S11. S5 prüft Kandidaten vor äußerem Commit. Nach Commit Z4 räumt alte Alarme und Meldungen, prüft neue IDs erneut → Listener → TodayViewModel. Unabhängig S14 → F7 → F8 → Q1 → Tagesinhalt, Beleg → Q2.

**K-S3 Chat.** H2 → H3 → S12 speichert die Frage separat. S5 prüft vor der Antwort die letzte ID. Neuer Vorschlag oder Ersetzung und Antwort sind atomar. Bei Bestätigung über U4 → K-R1 schreiben Fachdaten und Beleg im selben S5-Commit wie Übergang aus PENDING und Systemnachricht. Konflikte siehe K-H3. H2 hängt Nachrichten direkt an und liest den ersten offenen Vorschlag nach → SecretaryScreenState. Seiten siehe K-H1. S14 erfasst Fachänderungen, keine Chat-Tabellen.

**K-S4 Einstellungen.** OptionsViewModel → S13 schreibt forest_ui → S15 vergleicht Thema, Schrittlimit und Pausendauer → PresentationInvalidationSource → Optionen, Heute (Fokuslimit), Shell (Palette) und Widget. Kalenderpolitik ist ein separater Strom. UiPreferences.current() liefert Kombo-Regeln direkt an die Fachlogik. Auch die Pausenvorgabe wird beim Satzabschluss gelesen (AppContainer 106–107 → ApplicationUseCaseComposition 128–132 → RoomSetRest 34–40).

### H · Lokaler Assistent (42)

Für H, V und F relativ zu app/src gelten J und K wie oben. Ein abschließender Schrägstrich umfasst alle Nachfahren.

- H1 (5) `main/J/presentation/secretary/{SecretaryScreenBinding,SecretaryViewModel} main/K/presentation/secretary/SecretaryComposeHostView.kt androidTest/K/SecretaryHistoryInstrumentationTest.kt test/K/SecretaryHostActionsRobolectricTest.kt`. Eingabe, Fokus, Scrollen und Zustand → Aktionen, sichtbarer Verlauf und Aufgabenöffnung. MainActivity, TodayUiModel, H2/H8.
- H2 (3) `main/J/presentation/secretary/{SecretaryConversation,SecretaryScreenState} test/J/presentation/secretary/`. Senden, Wiederholen, Abbruch, Entscheidung → exklusive Verarbeitung, Seiten, Fortschritt, Ergebnis im StateFlow. AppContainer, H1, H3–H5, H8/H9, CatalogUseCases.
- H3 (2) `main/J/agent/{AgentConversationStore,RoomAgentConversationStore}`. Nachrichten, Entwürfe und Entscheidungen ↔ chronologische Seiten und Vorschlagsstatus. H2, S12/S5.
- H4 (8) `main/J/agent/{AgentInference,BundledAssistant,BundledModel,NativeInference} main/assets/assistant/ test/J/agent/BundledModelTest androidTest/J/agent/`. Anfrage, Modell und Lizenzen → geprüfte lokale Modellkopie, Antwort oder Vorschau und Fortschritt. H2, H5–H7, assistant-runtime.
- H5 (3) `main/J/agent/{AssistantDay,AssistantPrompt} test/J/agent/AssistantPromptTest`. Verlauf, Agenda, Fokus und Katalogauszug → direkte Tagesauskunft oder Modellprompt und Antworttext. H2/H4/H6, CurrentDayPreparation.
- H6 (2) `main/J/agent/{AssistantTaskLookup,RoomAssistantTaskLookup}`. Suchtext, IDs oder Titel → Kandidaten, Definitionen und Duplikate. R1, U4, H5/H7.
- H7 (5) `main/J/agent/FormPrompt main/K/agent/{FormEvidence,FormInterpreter,FormValues}.kt test/K/agent/`. Freitext, frühere Vorschau und Modellfelder → Aufgaben- und Schrittentwürfe mit Rückfragen. H4/H6/H8, TaskEditorDraft.
- H8 (4) `main/K/agent/{AssistantReview,ReviewCodec,ReviewEdit}.kt main/K/presentation/secretary/ReviewPanel.kt`. Auswahl und Korrekturen → versionierte Vorschau, gespeicherter Inhalt oder Änderungssatz. H1/H2/H7, TaskEditorValidator.
- H9 (4) `main/J/agent/AgentJsonCodec test/J/agent/AgentJsonCodecRobolectricTest test/resources/agent/0.2.226/`. Älteres Vorschlagsformat ↔ validierter Änderungssatz mit Fingerabdruck. H2/H3, AgentTaskChangeSet.
- H10 (6) `assistantTest/ androidTest/J/SignedAssistantProbe androidTest/K/agent/ test/K/AssistantParityTest.kt test/resources/agent/qwen35-parity.jsonl`. Geräteanfragen und aufgezeichnete Antworten → Vorschauzeit, Alltagsergebnisse und Vergleich mit manuellen Editorbuchungen in Room. H1/H4/H7/H8, Editor.

**K-H1 Verlauf.** Erstes ViewModel bei ruhendem Gespräch → H2 → H3 → S12 (höchstens 41 nach Sequenz absteigend) → chronologisch bis zu 40 in den StateFlow. Danach erstes PENDING nach Zeit und ID separat als review oder pendingProposal → H1. Nachladen vor ältester Sequenz ohne Vorschlagszugriff. Das letzte onCleared kürzt auf die jüngsten 40 und verwirft verspätete Ergebnisse beim Nachladen. Der Erstabruf läuft weiter (SecretaryConversation 63–80, 90–119, 379–386).

**K-H2 Senden.** H1 → H2 speichert und zeigt die Frage (Retry nutzt ihre ID) → bis zu 20 Nachrichten → H4. Direkte Tagesfrage ohne Modell, freie Auskunft nach H7 über H6 und Modell. Beide lesen in H5 über readCurrent mit K-R2/K-R6. Vorschau über H7/H6 → H8 ohne Tagesabruf. H3 prüft letzte ID, speichert Antwort mit ggf. neuem oder ersetztem Vorschlag (K-S3) → H2 hängt Antwort an, liest ersten offenen Vorschlag → StateFlow → H1.

**K-H3 Entscheidung.** H1 → H8/H2 → H3. Korrektur ersetzt nur PENDING bei gleicher Revision und bisherigem Inhalt. Beim Bestätigen führt ein geänderter Duplikatbefund nur zur nächsten Revision. Bei regulärem STALE/REJECTED aus U4 bleibt die Review offen, bei H9 werden Status und Systemnachricht gespeichert. Fängt U4 eine Ausnahme aus der verschachtelten Transaktion als REJECTED ab, rollt S5 auch bei H9 die gesamte Entscheidung zurück (ApplyAgentTaskChangeSet 32–40, 57–73, RoomTransactionRunner 75–92, K-S3/K-R1). Verwerfen prüft bei Reviews ebenfalls die Revision und schreibt REJECTED samt Systemnachricht. Nach Commit nur bei Bestätigung mit Nachricht und Revision ≥ 0 → K-R2. H2 hängt die Nachricht an und liest nach jeder ausgeführten Aktion den ersten offenen Vorschlag → StateFlow → H1.

### V · Verwaltung und gemeinsame Listen (41)

Hier M = main/J/presentation/management, C = main/K/presentation/management, T = main/J/presentation/tasklist, A = androidTest.

- V1 (4) `M/TaskManagement{Action,ActionSink,ScreenState,ViewModel}`. Katalog und Aktionen → StateFlow mit Inhalt, Ladeflag und Anfragen, Editorziele oder Schreibaufträge. MainActivity, T2, Y2, V2/V3.
- V2 (3) `M/TaskManagement{Request,RequestHost,RequestSavedStateAdapter}`. Gesicherte Anfrage → Hinweis, Fehler mit Rücknahme der Verschiebevorschau oder Löschdialog → Quittung bzw. bestätigte ID an V1.
- V3 (3) `M/TaskManagementSavedStateAdapter T/TaskListSavedControls test/J/presentation/management/TaskManagementSavedStateAdapterTest`. Filter und Sortiervorrang für T2, Modus, Wochentag und offene Karten für V1 ↔ Bundles einschließlich Altwerte.
- V4 (2) `main/J/ui/today/TaskListControls test/J/presentation/tasklist/TaskListProjectionTest`. Listenwahl, Filterdialog und Priorität → T2, Verwaltung oder V1. Test prüft Y1/T1 mit künftigen Vorlagen.
- V5 (1) `T/TaskListDrop`. T1-Zeilen und Ziel → Gruppenvorschau und Prioritäts- oder Tagesaktion. TaskRowDrag, TodayTaskDrag, V1, TodayViewModel.
- V6 (3) `C/TaskManagement{ComposeHostView,ComposeScreen,RunningFlows}.kt`. DashboardRenderer mit Y2, Palette und Tagesläufen → LazyColumn, Rückrufe an V1 und Laufübersicht über OptionsAction.
- V7 (3) `C/TaskManagementCompose{Controls,Primitives,Rows}.kt`. Zeilen und Filter → Suche, Auswahl, Karten, Menüs und barrierefreie Aktionen für V6/V8.
- V8 (4) `C/TaskManagementCompose{Dispatcher,Drag}.kt test/K/presentation/management/TaskManagementCompose{Dispatcher,Drag}Test.kt`. Zeigergeste oder Bedienhilfe und Zeilenschlüssel → Randscrollen, Ziel und Verschiebeauftrag an V6.
- V9 (1) `test/J/TaskManagementFeatureRobolectricTest`. Platzwechsel und Schritttransfers → Prüfung offener Ränge, Historie, Belohnungen und Rollback bei D5/D8 mit Room.
- V10 (3) `debug/K/TaskManagementComposeHarnessActivity.kt debug/K/presentation/management/TaskManagementComposeFixture.kt A/K/TaskManagementComposeInstrumentationTest.kt`. Testkatalog und Gesten → Zustandswechsel, Wiederherstellung und aufgezeichnete Aktionen für V6–V8.
- V11 (11) `test/K/TaskManagementComposeGoldenRobolectricTest.kt test/resources/golden/all-tasks/`. V10-Szenarien → Bildvergleich von V6/V7 mit zehn Referenzen.
- V12 (3) `A/J/{TaskCatalogScaleTest,TaskListViewportTest} A/K/ComposeCatalogViewport.kt`. Großer Room-Katalog → Prüfung dreier SELECTs sowie Filter, Scrollposition und Rückkehr in beiden Tageslisten.

**K-V1 Lesen.** PresentationInvalidationSource → V1 → LoadTaskCatalog → R1/R2 tasks, task_steps, task_schedule_entries → publishCatalog → Y2/Y1 → MainActivity → DashboardRenderer → V6 oder T1. H1 → MainActivity.openChatTask → T2 mit Y1 → ggf. Filterwechsel. Filter über T2 und V3, Wochentag lokal in SORT.

**K-V2 Ordnen und löschen.** V4/V5 oder bestätigte V2-ID → V1 → TaskDefinitions → R1 CatalogDao → tasks → K-V1. Beim Löschen zuvor über S5 trackTasks Timer erfassen. DELETE kaskadiert laut S10 u. a. auf task_steps, task_schedule_entries, occurrences, occurrence_steps, reward_bookings über effectiveOccurrenceId oder occurrenceStepId und timer_sessions über stepId. Die ursprüngliche occurrenceId allein reicht nicht (V9 286–377). Nach Commit ggf. Z4 executionCommitted (RoomTransactionRunner 57–59, 87–110, TimerManager 189–195). Änderungen an tasks erreichen auch Heute, Widget und Laufübersicht (PresentationInvalidationSource 215–231). Tagesreihenfolge separat über K-L2/K-R3.

**K-V3 Verschieben.** V7/V8 → V6 → V1 → D5 über R1/R3 → task_schedule_entries und offene occurrences. D8 über R6/R8 → task_steps, ggf. occurrence_steps, combo_progress und reward_bookings.effectiveOccurrenceId. Plan- oder Vorlagenänderung → K-V1, reine Rangkorrektur → Heute und Widget. Fehler oder DEFINITION_ONLY_FOR_FUTURE → V2, kein INFO bei STEPS_SWAPPED (K-R5 B).

### F · App-Start, Navigation, Optionen und Widget-Anbindung (57)

- F1 (4) `main/J/{AutoSecretaryApplication,AppContainer,AppExecutors,ApplicationUseCaseComposition}`. Prozessstart → Room, Anwendungsfälle, Dienste und Widget-Abgleich. F2/F3/F7/F14, Timer, Assistent.
- F2 (1) `main/J/CurrentDayPreparation`. Tagesanfrage → Abrechnung, Fälligkeiten, Combo-Verfall, Ablaufaktivierung, Weckplanung und stabiles Datum bzw. Agenda. Dashboard, Assistent, F14.
- F3 (1) `main/J/MainActivity`. Lifecycle, Intents und Bildschirmzustände → Rendering, Dialoge, Berechtigungsrückgaben. F4/F5/F11, Heute, Verwaltung, Editor, Assistent.
- F4 (6) `main/J/{FooterNavigationView,NavigationDestination} main/J/presentation/shell/ main/K/presentation/shell/`. Tab, gespeichertes Ziel, Zeit und Thema → Navigation, Palette, Editorziel. F3/F5/F7/F8.
- F5 (3) `main/J/presentation/navigation/`. Ziel mit Aufgaben- oder Schritt-ID oder Neuanlage → Editoraktion bzw. Erstellungswahl. F3/F4, Editor, FlowSetupActivity.
- F6 (3) `main/J/presentation/{HostRequest,PendingRequests,SavedRequests}`. Auftrag, Quittung oder Wiederherstellung → Warteschlange mit Bündelung beim Einreihen und gespeicherte IDs. F11, Q3, Editor, Verwaltung.
- F7 (5) `main/K/presentation/observable/{PresentationInvalidationSource,DashboardInvalidationRouting,OptionsInvalidationRouting}.kt test/K/presentation/observable/{PresentationInvalidationSourceTest,DashboardInvalidationRoutingTest}.kt`. Room, Kalender, Einstellungen, Uhr oder Widget-Host → zielabhängige Ereignisse. S14/S15, F4/F8/F10/F14, Katalog, Abläufe.
- F8 (4) `main/K/presentation/observable/{DayRefresh,LatestReadPipeline}.kt test/K/presentation/observable/{DayRefreshTest,LatestReadPipelineTest}.kt`. Ereignisse → gebündelter Lesebedarf, abgeschlossene Vorbereitung, jüngstes Ergebnis oder Fehler. F2/F7, Heute, F14.
- F9 (4) `main/J/OptionsView main/J/presentation/options/{OptionsAction,OptionsActionSink} test/J/OptionsViewTest`. Zustand und Eingaben → sichtbare Werte und Aktionen. DashboardRenderer, F10.
- F10 (3) `main/J/presentation/options/{OptionsViewModel,OptionsScreenState} test/J/presentation/options/OptionsViewModelTest`. Aktionen, Resume und Leseergebnisse → Einstellungen, Updateprüfung und Download, Zustand und Aufträge. F7–F9, F11–F13, UpdateRepository.
- F11 (4) `main/J/presentation/options/{OptionsRequest,OptionsRequestHost,OptionsRequestSavedStateAdapter} test/J/presentation/options/OptionsActivityRecreationRobolectricTest`. Gespeicherter Auftrag → Systemdialog, Ablaufansicht oder Installation mit Rückmeldung. F3/F6/F10/F12.
- F12 (3) `main/J/{AndroidUpdateDialogs,AndroidUpdatePlatform} test/J/AndroidUpdateDialogsRobolectricTest`. Update, Fehler oder APK → Dialogentscheidung, Einstellungen, Installer oder Releases. F11, UpdateInstaller.
- F13 (5) `main/J/{CalendarPermissionStatus,CalendarRepository,CalendarUiState} test/J/{CalendarIntegrationRobolectricTest,RecordingCalendarProvider}`. Recht, Tag, Zone und Richtlinie → zwischengespeicherte Termine oder Fehlerstatus. CalendarContract, F7/F10, Heute, Widget.
- F14 (3) `main/J/{TaskWidgetProvider,WidgetUpdateCoordinator} test/K/WidgetObservableUpdateTest.kt`. Installation, Größenwechsel oder Invalidierung → gemeinsamer Ladezyklus, Aktualisierung je Widget und Broadcast-Abschluss. F7/F8, W3, F15.
- F15 (5) `main/J/{WidgetForestCache,WidgetRemoteViewsFactory,WidgetSizeClassifier} test/J/{WidgetRemoteViewsFactoryTest,WidgetSizeClassifierTest}`. Maße und Modell → Layout, Bitmaps und PendingIntents. F3/F14, TaskActionReceiver.
- F16 (2) `test/J/{WidgetDashboardMapperTest,WidgetPresenterTest}`. Fokus, Kalender und Größe → geprüfte Reihenfolge, Termine und Aktionswahl. W2/W3, F14/F15.
- F17 (1) `test/J/TimerSessionTest`. Fristen und Zustandswechsel → geprüfte Restzeit und Abschlussbeobachtung. Direkt Z1, indirekt Z2–Z4.

**K-F1 Tageswechsel.** Uhr/Room → F7/F8 → TodayContentReader.prepare → DashboardPresenter.prepareDate → F2/K-R2 samt O7 → TodayContentReader.read → DashboardPresenter.loadOverview → LoadDashboard.execute(Tag) → Projektion und Kalender → TodayViewModel → O6 sowie T2/Y9 → F3.

**K-F2 Widget.** Offenen einfachen Schritt abhaken → F15 → Q10 → TodayUseCases.steps → U14 StepCompletion → in derselben Transaktion R4 setDone, R8 Schrittbuchung und ggf. ungültige Timer entfernen (K-R4). Nach Commit Timerabgleich, Q10 → K-R2. Bei aktiver Beobachtung zusätzlich occurrence_steps → S14 → F7 → F14/F8 → W3/W1 mit K-R2 → LoadDashboard.focus (U12, R7, R1/R4) → W2 → W3 mit Kalender → F15 → AppWidgetManager. Abschlussbestätigung führt über F3 zu TodayAction.RequestClose.

**K-F3 Optionen.** Thema → F9/F10 → S13/S15 → F7 → F4, F10, Heute (Fokuslimit) und aktive F14. Kalenderwahl → F9/F10 → F11 → F3 → bei geändertem Status über F10 und S15 zu F7 → Optionen, Heute und aktives Widget lesen über F13 (Cache oder CalendarContract.Instances, K-C). Kein eigener Room-Schreibzugriff. Vordergrundimpuls separat.

### E · Aufgaben- und Schritteditor (95)

E, I, O relativ zu app/src mit J und K wie oben.

- E1 (4) `main/J/{TaskEditorCoordinator,TaskEditorScreenState} main/K/presentation/editor/TaskEditorComposeHostView.kt test/K/TaskEditorHostActionsRobolectricTest.kt`. Zustand → Vollbild, Zurück und Eingaben mit Öffnungsgeneration. F3, E2/E9.
- E2 (4) `main/J/TaskEditorViewModel test/J/TaskEditor{DefaultSlotTest,FeatureRobolectricTest,SaveBoundaryRobolectricTest}`. Öffnen und Befehle → Laden, Speichern, Löschen, StateFlow. E1/E3/E7/E8, Katalog, F2.
- E3 (3) `main/J/{TaskEditorRequest,TaskEditorRequestSavedStateAdapter,presentation/editor/TaskEditorRequestHost}`. Fehler oder FLOW → gespeicherte Anforderung, Dialog oder FlowSetupActivity, Quittung. E2, F3.
- E4 (4) `main/J/{EditorUiState,TaskEditorFeedback,TaskEditorNavigation} test/J/TaskEditorStateModelRobolectricTest`. Entwurf, Seite und Rückmeldungen ↔ Gesamtzustand und Bundle. E5/E7/E8.
- E5 (4) `main/J/TaskDraftSnapshot main/K/TaskEditorDraft.kt test/K/{TaskDraftSnapshot,TaskEditorDraftCopy}RobolectricTest.kt`. Rohwerte ↔ Ausgangsstand, Änderungsvergleich, TaskDefinition. E4/E6/E10.
- E6 (5) `main/J/{EditorStepSavedStateCodec,EditorStepState,StepEditorValidator,editor/EditorStepChange} test/J/EditorStepChangeTest`. Schrittänderung → geprüfter Schritt, Bundle oder Definition. E5/E7/E13.
- E7 (7) `main/J/{TaskEditorAction,TaskEditorValidator} main/K/editor/TaskEditor{Edits,StateReducer}.kt test/J/TaskEditorStateReducerTest test/K/{TaskEditorActionJourneyTest,editor/TaskEditorActionValidationTest}.kt`. Aktion → validierter Zustand, Undo oder Effekt. E2/E4/E6/E12.
- E8 (6) `main/K/{EditorCheckpointWriter,EditorSessionCodec,TaskEditorSessionStore}.kt test/J/TaskEditorTestFixtures test/K/TaskEditor{HostRestoration,SessionStore}Test.kt`. Zustand ↔ revisionsgesicherte Datei, Referenz im SavedStateHandle. E2/E4.
- E9 (5) `main/K/presentation/editor/TaskEditorCompose{Inputs,Pages,Primitives,Screen,Steps}.kt`. Zustand → geführte Eingabe, gemeinsame Felder, Rückfragen und Aktionen. E1/E7/E10–E13.
- E10 (4) `main/J/TaskEditorConflict main/K/presentation/editor/TaskEditorConflictScreen.kt main/res/values/editor_conflict.xml test/J/TaskEditorWriteOwnershipTest`. Schreibkonflikt → Feldwahl und erneutes Speichern. E2/E7/E11.
- E11 (2) `main/J/presentation/TaskEditorTextFormatter test/J/presentation/TaskEditorTextFormatterRobolectricTest`. Werte → Zusammenfassung, Schritt- und Konflikttexte. E9/E10/E12.
- E12 (6) `main/K/{editor/TaskWeek,presentation/editor/SheetHistory,presentation/editor/SheetRows,presentation/editor/SheetWeek,presentation/editor/TaskSheet}.kt test/K/TaskEditorSheetTest.kt`. Bestehende Aufgabe, Kalender und Historie → Wochenansicht, Verschieben, Stapelerfassung. E2/E7/E9.
- E13 (2) `main/K/presentation/editor/StepEditorComposeHostView.kt test/K/StepEditorHostRobolectricTest.kt`. Tagesentwurf → Schritt- oder Notizdialog und Rückrufe. TodayViewModel, E6/E9.
- E14 (1) `main/J/EditorFlowLayout`. Kindmaße → Zeilenumbruch der OptionsView für Fokusgrenzen, Auslöser und Ablaufaktionen. F9.
- E15 (3) `debug/K/TaskEditorComposeHarnessActivity.kt androidTest/K/TaskEditorCompose{InstrumentationTest,TestFixtures}.kt`. Beispieldaten und Gesten → Geräteprüfungen. E1/E9/E10/E12.
- E16 (27) `test/J/TaskEditor{AdaptiveGoldenScenario,GoldenCatalogTest,GoldenScenario} test/K/TaskEditorComposeGoldenRobolectricTest.kt test/resources/{golden/task-editor,reference/task-editor}/`. Szenarien → Bildvergleich mit 13 Goldens, Namensabgleich mit zehn Referenzen. E9.
- E17 (8) `test/K/StepQuickEditorGoldenRobolectricTest.kt test/resources/golden/step-editor/`. Dialogvarianten → sieben Bildvergleiche. E13.

**K-E1 Öffnen.** Ziel → F3/TaskEditorNavigator → E2 (E8 schon bei loading) → LoadTaskCatalog.find → R1/R2. Bei normaler Aufgabe danach LoadTaskHistory → R8 RewardDao.taskHistory liest combo_obligations, occurrences und occurrence_steps → abgeschlossene Wochen → E2 → E1/E12. Bestehender FLOW oder Katalogfehler beim Erstöffnen → E3. Neuanlage über F3-Auswahl lokal (Aufgabe) oder direkt I1 (Ablauf, MainActivity 342–352).

**K-E2 Speichern.** E7 → E2 prüft, E8 sichert → SaveTaskConfiguration.createOnce(Anlageauftrag) oder updateOnce(Sitzung, Basis) → TaskDefinitions, bei Änderung TaskDefinitionMerge → K-R1. Konflikt ohne Beleg → E10 → neue Basis und erneut E7. Sonstiger Schreibfehler → Entwurf mit Fehler. Nach Erfolg F2/K-R2, auch bei dessen Fehler schließt nur die aktuelle Generation über StateFlow → E1. Wiederherstellung mit Beleg verwirft die Datei ohne erneutes prepare.

**K-E3 Löschen.** TaskSheet 71–73 → E9 Bestätigung → E7/E2 → TaskDefinitions.delete → Timer und Kaskaden wie K-V2. Nur bei gleicher Öffnung schließt E2 nach normaler Rückkehr (auch bei 0 Treffern, CatalogDao 98) über E1 43–48, bei Ausnahme bleibt der Entwurf mit storageError ohne Rückfrage (TaskEditorViewModel 317–338, 360–366, TaskSheet 195–196). Änderungen an tasks erreichen über S14/F7 Dashboard, Katalog, Widgets und über flowRunChanges auch O3 (PresentationInvalidationSource 215–231, FlowRunsActivity 33).

**K-E4 Tagesdialog.** Q2 264–267 → Q7 72–87 → AddTodayStep.loadIfAvailable oder EditStep.open → L8/E13 → Q2/Q7. Bearbeiten → K-R5, nur EditStep.save kann einen Aufschub melden. Anlegen → U7 AddTodayStep.executeOnce → R2/R4/R1 (task_steps, occurrence_steps, task_write_receipts). false führt direkt zu error_step_add, nur Ausnahme oder Wiederherstellung zur Prüfung mit wasApplied. Nach gescheiterter Belegprüfung prüft Wiederholen nur erneut (TodayStepDialogs 170–194). Bei Erfolg setDraft(null). Entwurf und ggf. INFO → Q2 → MainActivity 284–297 → TodayDialogHost 50–81. Änderungen über S14/F7 an K-Q1 und Widgets, task_steps auch Katalog, flow_run_steps auch O3. Beleg allein ohne Meldung (DatabaseInvalidationSource 14–37, PresentationInvalidationSource 215–231).

### I · Ablaufeditor (44)

- I1 (2) `main/K/FlowSetupActivity.kt androidTest/K/FlowProductEditorInstrumentationTest.kt`. Optionale Task-ID → Editor, Ergebnis, Weckplanung. F3, F11, TaskEditorRequestHost, I4/I7.
- I2 (2) `main/J/{FlowEditorDraft,FlowEditorCapacities}`. Setup und Änderungen → ggf. leerer Entwurf, edit() validiert für FlowGraphEdit. I7/I10, G1.
- I3 (3) `main/K/{FlowEditorForm.kt,presentation/editor/FlowStepArrangement.kt} test/K/FlowEditorFormTest.kt`. Rohwerte und Platzierungswahl → vorgemerkte Formularänderung. I4/I6/I7.
- I4 (2) `main/K/presentation/editor/{FlowTileEditorScreen,FlowTileBoard}.kt`. Zustand und Palette → Seiten, Dialoge, Kacheln und Bedienaktionen. I1, I3, I5–I7.
- I5 (3) `main/K/presentation/editor/{FlowTileLayout,FlowTileArrows}.kt test/K/presentation/editor/FlowTileLayoutTest.kt`. Graph → Spalten, Zeilen und Pfeile. I4/I6.
- I6 (2) `main/K/presentation/editor/FlowTileInteraction.kt test/K/presentation/editor/FlowTileInteractionTest.kt`. Graph, Ziel und Geste → Vorschlag und Scrollgeschwindigkeit. I3–I5.
- I7 (3) `main/K/FlowEditorViewModel.kt test/K/{FlowEditorViewModelTest,FlowEditorPersistenceViewModelTest}.kt`. Aktionen → StateFlow, Undo, Fehler oder gespeicherte ID. I1–I4, I8/I10.
- I8 (3) `main/K/FlowEditorSessionStore.kt test/K/{FlowEditorHostRestorationTest,FlowEditorSessionStoreTest}.kt`. Sitzungs-ID und Revisionen ↔ private Dateien head und *.draft. I7/I9, EditorCheckpointWriter.
- I9 (14) `main/K/FlowSessionCodec.kt test/resources/flow-session-v1/`. Entwurf und Formular ↔ versionierte Daten. I8, EditorSessionCodec.
- I10 (2) `main/J/{FlowEditorGateway,UseCaseFlowEditorGateway}`. ID bzw. Entwurf und Schlüssel → Entwurf bzw. Task-ID. I2/I7, U19 und darüber G1.
- I11 (6) `test/K/FlowTileEditorRenderTest.kt test/resources/golden/flow-tiles/`. Referenzentwürfe → Bildvergleich. I4/I5, GoldenAssertions.
- I12 (2) `debug/K/FlowTileEditorHarnessActivity.kt androidTest/K/FlowTileEditorInstrumentationTest.kt`. Geräteinteraktionen → Graph- und Wiederherstellungsprüfung. I4–I8.

**K-I1 Öffnen.** F3 direkt oder F10 → F11 (neu) oder K-E1 → E3 (bestehend) → I1 → I7 merkt loading und loadId über I8/I9 zur asynchronen Sicherung vor → I10 → LoadFlowGraph liest in einer Room-Transaktion bei Neuanlage nur Kapazitäten, sonst zuvor Aufgabe, Vorlagen, Wartezeiten, Kanten und Bindungen → I2 → I7 → I4. Wiederanlauf zuerst über I8, Abbruch → I1 → F3/K-F1.

**K-I2 Bearbeiten.** I4 hält die Vorschau lokal. Loslassen → I7.arrange mit Vorschaugraph, Dialogwahl I3/I6 → stageStepPosition zunächst nur Formular, submitForm bei Erfolg wie arrange → eine Revision mit Undo → StateFlow → I1/I4 und asynchron I8/I9. Abbruch der Geste verwirft die Vorschau, Formularfehler bleiben im Sitzungskopf. Wiederherstellung → I7 samt Formular und Historie, erst ein offener Speicherauftrag mit Gateway führt weiter in K-I3 (FlowTileBoard 59–80, FlowEditorViewModel 77–92, 145–152, 205–219, 232–241, 356–374, FlowEditorSessionStore 113–125, FlowSetupActivity 38, 56–58).

**K-I3 Speichern.** „Fertig“ → I7 → I8/I9 Checkpoint mit Schlüssel → I10 → K-G1 → I7 → I1. Alle drei Aufrufer verwenden startActivity. Bei IllegalArgumentException Auftrag freigeben, bei FlowGraphEditProblem betroffenen Dialog öffnen, bei sonstiger Exception bleibt nur Wiederholen (I7 319–342, I4 59–74). Änderungen an tasks, task_steps oder task_schedule_entries → F7 → K-V1. Reine capacity_resources-Änderung → S14/F7 → Heute, Widgets und Laufübersicht, ohne K-V1. Beleg allein ohne Meldung (DatabaseInvalidationSource 14–37, PresentationInvalidationSource 215–231).

### O · Laufübersicht und Wecken (50)

- O1 (2) `main/K/FlowWaitInput.kt test/K/FlowWaitInputTest.kt`. Dezimalwert, Einheit, Rückfrage ↔ FlowDelayPolicy. I3/I7.
- O2 (2) `main/J/FlowDurationDialog test/J/FlowDurationDialogTest`. Vorgabe → bestätigte ganzzahlige Dauer in Millisekunden oder Abbruch. StepActionDispatch, O3/O5.
- O3 (8) `main/J/FlowRuns{Activity,Action,ScreenState,ViewModel} test/K/FlowRuns{CurrentReadRobolectricTest,ViewModelTest}.kt androidTest/K/{FlowMonitorLiveInstrumentationTest,GraphFlowRunWaitInstrumentationTest}.kt`. Öffnen, Invalidierung, Wartezeitänderung → vorbereiteter Lesezugriff, Schreibauftrag, Status oder Fehler. O2/O4/O6/O7, U21/U23.
- O4 (18) `main/K/presentation/flowruns/ debug/K/{FlowRunsComposeHarnessActivity.kt,presentation/flowruns/} androidTest/K/FlowRunsComposeInstrumentationTest.kt test/K/{FlowRunsComposeGoldenRobolectricTest,FlowRunsPresentationContractTest,presentation/flowruns/FlowRunsTimeTest}.kt test/resources/golden/flow-runs/`. Zustand und Palette → Laufkarten, Restzeit, Rückruf mit Lauf- und Warte-ID, Fehlerquittung und Zurück. O3/O5, mobile UI.
- O5 (10) `main/J/ui/today/FlowChainStripView main/res/values/flow_chain_strings.xml debug/J/FlowChainFixtures test/J/{FlowChainProjectionTest,ui/today/FlowChainStripViewTest,GraphFlowSheetGoldenRobolectricTest} test/resources/golden/graph-flow-sheet/`. FlowChainUiModel → Gefäße, Belohnungsanker, Einsammeln, Warteauswahl oder Monitor. Fokuskarte, TodayViewModel, O2–O4.
- O6 (4) `main/J/presentation/today/FlowDeadlineScheduler test/J/FlowDeadline{IntegrationTest,SchedulerTest} androidTest/J/ui/today/FlowDeadlineProductScenario`. Fristen und Vordergrundstatus → gleichzeitig fällige Wartezeiten gemeinsam aktualisieren, bei Wiederaufnahme erneut prüfen. TodayViewModel, Uhrinvalidierung, O3.
- O7 (3) `main/J/FlowWake{Scheduler,Worker} test/J/FlowWakeSchedulerTest`. Früheste gespeicherte Frist → eindeutigen WorkManager-Auftrag ersetzen oder löschen. U21, F2, O3.
- O8 (3) `test/J/{LaundryFlowFixture,StepFlowMaterializationRobolectricTest,StepFlowRuntimeRobolectricTest}`. Fällige Wäscheaufgaben und Schrittaktionen → Room-Nachweise zu Kandidaten, Kapazitäten, Folgeangeboten und Sortierung. U8/U21, Dashboard, Widget.

**K-O1 Aktionen.** StepActionDispatch → TodayViewModel → K-G3 → Room-Invalidierung → Heute und Widget. Einsammeln über O5 → collect → Buchung und RewardReceipt zurück an Heute.

**K-O2 Wartezeit.** O3 oder O5 → O2 → adjustWait → G3 Repository.update → FlowRunDao-Übergänge → Aktivierung → Room-Invalidierung. O3 plant zusätzlich O7 neu und lädt erneut.

**K-O3 Frist.** O6 → Monitor-Aktualisierung oder materializeForeground. O7 → Worker. Beide erreichen F2 activateReadyFlows → fällige Läufe und Ressourcen prüfen, Angebote abgleichen → nächste Frist aus MIN(readyAtEpochMillis) planen. LoadFlowRuns → visibleRuns und Schritt- und Ressourcenstatus → FlowRunMapper.Display → O3 → O4. Reine Uhrimpulse ändern im Monitor nur die Anzeigezeit.

### Q · Tageszustand und Aktionen (53)

Q, L, X relativ zu app/src mit J und K wie oben.

- Q1 (5) `main/J/presentation/{DashboardPresenter,DashboardTexts,today/TodayContentReader} test/J/TestClockSignals test/K/presentation/today/TodayContentReaderTest.kt`. Tageswechsel, DB- und Kalenderänderungen → vorbereiteter Tag, Übersicht und Termine. F8, U11, Q2.
- Q2 (3) `main/J/presentation/today/{TodayViewModel,TodayScreenState} test/J/TodayActionIntegrationRobolectricTest`. Aktionen, Ladeergebnisse, Timer → Befehle und StateFlow. TodayCoordinator, T2, Q1, Q3–Q9.
- Q3 (3) `main/J/presentation/today/{TodayRequest,TodayRequestSavedStateAdapter} test/J/presentation/today/TodayRequestSavedStateAdapterTest`. Menü, Rückfrage, Fehler → wiederherstellbare Anfrage mit Ziel und ID. Q2, TodayDialogHost.
- Q4 (5) `main/J/DashboardRenderer main/K/presentation/legacy/ test/J/{DashboardCharacterizationTest,DashboardFixtures}`. Zustand und Signale → lebenszyklusgebundene Beobachter und aktive Ansicht. F3, TodayOverviewView, Q5 und O3 (Binder).
- Q5 (6) `main/K/presentation/today/{CalendarSheet,TodayComposeHostView,TodayComposeScreen}.kt test/J/{TodayActionRecorder,TodayScreenStateFixtures} test/K/TodayComposeHostRobolectricTest.kt`. Liste und Termine → Zeilen, Auswahl und Aktionen. Q2/Q4/Q6, Verwaltung.
- Q6 (2) `main/K/presentation/today/TodayTaskDrag.kt test/K/presentation/today/TaskDragGroupBoundsTest.kt`. Zeigerposition und Gruppengrenzen → vorläufige Reihenfolge, Drop oder Abbruch. Q5, V5.
- Q7 (8) `main/J/StepCadenceMode main/J/presentation/today/{StepCreateDraft,StepDialogDraft,StepEditDraft,StepNoteDraft,TodayStepDialogs} test/J/{AddTodayStepRobolectricTest,StepQuickEditRobolectricTest}`. Schritt anlegen, ändern oder kommentieren → Entwurf, Speicherung oder Fehlermeldung. E6, Q2, U7.
- Q8 (5) `main/J/{RepetitionInputReducer,RepetitionInputState} test/J/{RepetitionInputReducerTest,TodayStepExecutionTest,GymRoutineAcceptanceRobolectricTest}`. Aktiver Schritt und Eingabe → Satz oder Korrektur. Q2, U14.
- Q9 (6) `main/J/{RewardAnchorKey,RewardAnchorRegistry,RewardAnimator,RewardEffect,RewardEffectQueue} test/J/RewardEffectQueueTest`. XP-Beleg → Animation und Bestätigung. Q2, F3.
- Q10 (4) `main/J/{TaskActionHandler,TaskActionReceiver,ReminderReceiver} test/J/TaskActionHandlerTest`. Widget-Intent → geprüfter Befehl und Tagesvorbereitung. ReminderReceiver ist unregistriert und leer. F15, TodayUseCases.
- Q11 (2) `test/J/{AgendaReference,UseCaseRobolectricTest}`. Katalog und Tagesdaten → Vergleich von Agenda, Planung und Room-Abfragen. Q1.
- Q12 (3) `test/J/{DashboardRewardProjectionTest,ScheduleAwareComboDecayTest,XpComboRobolectricTest}`. Fälligkeit, Abschluss und Widerruf → Buchungs-, Combo- und Anzeigeprüfungen. U17, Q1/Q9.
- Q13 (1) `test/J/AgentTaskIntegrationRobolectricTest`. Bestätigte Sammeländerung → Katalog-, Quittungs- und Rollbackprüfung. U4.

**K-Q1 Lesen.** S14 → F7 → Q1 → bei Bedarf K-R2 → K-R6 und K-C → Q2 → T2 → TodayCoordinator → F3 → Q4 bzw. Q5 in der Vorschau.

**K-Q2 Ziehen.** Q6 → V5 commit → ReorderTask → MoveTodayItem.drop → today_placements → K-Q1. Priorität geht an die Verwaltung.

**K-Q3 Schritt.** Anlegen über Q7 → K-E4 → K-Q1. Satz über Q8 → Q2 → U14 → K-R4 → K-Q1. RewardReceipt → Q9 → AcknowledgeReward.

**K-Q4 Widget.** Q10 → Abschluss oder Schrittwechsel → Room → F14 → RemoteViews (K-F2). Handler akzeptiert zusätzlich LATER.

### L · Tagesansicht und Kartenvergleich (73)

- L1 (8) `main/J/ui/today/{CalendarLeafView,CompletedTodayView,HeaderView,TextLinkView,TodayDetailControls,TodayOverviewView,ViewportColumn} test/J/ui/today/ViewportColumnTest`. Projektion, Kalender und Auswahl → Zeilen, Details, Wiederherstellen und Undo. Q4, L2–L4.
- L2 (3) `main/J/ui/today/{EdgeAutoScroller,TaskRowDrag} test/J/EdgeAutoScrollerTest`. Ziehen und Randabstand → Scrollen, Vorschau und Ablageziel. L1, V5, L11.
- L3 (4) `main/J/ui/today/{SheetAction,StepActionDispatch,SwipeHeader,TaskHeaderActions}`. Wischgeste, Menü oder Bedienungshilfe → beschriftete Aktion, ggf. Verzögerungsdialog → TodayAction. L1/L4/L8/L10.
- L4 (8) `main/J/ui/today/{FocusCardUiModel,FocusCardView,FocusStepLayoutPolicy,FocusStepListLayout,FocusStepRowView} test/J/{FocusStepGrainVisibilityRobolectricTest,FocusStepLayoutPolicyTest,FocusStepUiModelTest}`. Fokus, Platz, Timer → aktive und folgende Schritte, Ausführen und Umordnen. L3, L5–L7, O5.
- L5 (9) `main/J/ui/today/{RepStepperView,SetBarsView} test/J/{RepStepperViewTest,SetBarsGoldenRobolectricTest,SetBarsViewTest} test/resources/golden/focus-task/set-bars-{20-412dp-20-dark,21-320dp-20-light,40-412dp-13-light,selected-3-412dp-10-light}.png`. Halten oder Satz auswählen → Wertänderung bzw. Korrekturindex. L4/L10, Q8.
- L6 (7) `main/J/ui/today/{DewDotView,XpVesselView} test/J/FocusRenderingGoldenRobolectricTest test/J/ui/today/{XpVesselGeometryTest,XpVesselLifecycleTest} test/resources/golden/focus-rendering/`. Belohnung, Sichtbarkeit und Zeit → Füllstand, Puls und Countdown. L1/L4/L10, Holzmaserung.
- L7 (12) `test/J/{FocusCardTestModels,FocusTaskViewGoldenRobolectricTest,FocusTaskViewTest} test/J/ui/today/{FocusCardAnimationController,FocusCardDecoration,FocusTaskView} test/resources/golden/focus-task/{active-without-amount,all-amount-kinds,gym-routine,hidden-following-rings,hygiene-unequal-rings,repetition-rings}.png`. Testmodelle → isolierte Karten, Aktions- und Bildvergleich. L4–L6.
- L8 (3) `main/J/ui/today/TodayDialogHost androidTest/J/ui/today/{StepNoteDialogInstrumentationTest,StepQuickEditInstrumentationTest}`. Entwurf oder Anfrage → Editor, Bestätigung und Quittung. Q7, L3.
- L9 (5) `androidTest/J/ui/today/{ProductActivitySession,TodayInteractionInstrumentationTest,TodayProductInteractionScenario,TouchGestureDriver} debug/J/ui/today/TodayInteractionHarnessActivity`. Gesten und Neustart → Aktionsfolge oder Produktzustand mit Room. L1–L4, L10.
- L10 (4) `main/K/CardPrototypeTrace.kt main/K/ui/today/PrototypeGraphicViews.kt main/K/ui/today/compose/{StepRowPrototype,TaskCardPrototype}.kt`. Zeile und Fokus → Compose-Karte, native Grafiken und TodayAction. Q5, L3–L6, L11/L12.
- L11 (4) `main/K/ui/today/compose/{PrototypeRemovalAnimation,StepReorderGesture}.kt test/K/ui/today/compose/PrototypeRemovalAnimationRobolectricTest.kt androidTest/K/ui/today/compose/PrototypeRecordingPixelProbe.kt`. Geste und Modellabgang → Reihenfolge bzw. eingefrorenes Ausblendbild. L2/L10/L12.
- L12 (6) `cardPrototype/ androidTest/K/{TaskCardComparisonInstrumentationTest,TaskCardPrototypeInstrumentationTest}.kt test/K/CardPrototypeSessionRobolectricTest.kt`. Szenario und Rendererwahl → Vergleich beider Darstellungen mit eigener In-Memory-Room-Datenbank. L1/L10/L11.

**K-L1 Anzeige.** K-Q1 mit F3 und Q4 → L1/L4. F3 aktiviert Q5 mit L10 nur bei DEBUG, Testpaket und Intent-Extra PREVIEW_COMPOSE_TODAY. L12 hat eine separate Sitzung.

**K-L2 Verschieben.** L2 → V5 → Q2 → K-R3 bei Tagesablage, bei Priorität über V1 → TaskDefinitions.reorderWithinPriority → R1 → K-V1. Schritt → TodayCoordinator → MoveTodayStep → R4 ExecutionStepDao → occurrence_steps → K-Q1. Erfolg oder Fehler auch zurück an TodayCoordinator.

**K-L3 Eingabe.** L5 ändert Eingabe oder Index. Erst Bestätigen → K-Q3 → repetition_results und ggf. Abschluss, Belohnung und Satzpause. Quittung F3 → Q2 → Q9. L8 → E13 → Q2 → Q7 → K-E4 → K-Q1.

### X · Gestaltung und Bildvergleiche (79)

- X1 (10) `main/J/{DayPalette,DayPaletteAnchor,DayPaletteInterpolator,ForestTokens,MotionTokens,SurfaceTokens,TypographyTokens} test/J/{DayPaletteTest,DesignSystemTest} test/resources/golden/day-palette-anchors.txt`. Uhrzeit und Modus → Farben, Sonnenstand, Bewegung, Gruß. F4, L1, X2–X6.
- X2 (6) `main/J/{ForestArtworkRenderer,ForestBackdropView,ForestPathData} test/J/{ForestBackdropLifecycleTest,ForestGoldenRobolectricTest} test/resources/golden/forest-anchors.sha256`. Palette, Größe und Sichtbarkeit → Wald und animierte Sonne. F3/F15.
- X3 (5) `main/J/{AccessibilityRoles,LeafShapeDrawable,UiStyle} test/J/{AccessibilityLayoutMatrixRobolectricTest,ViewTestQueries}`. Maße, Auswahl und Text → View-Stile, Fokus und Bedienrollen. F4, L4, L5 Wiederholungssteuerung.
- X4 (4) `main/K/presentation/mobile/ test/K/{CompactComposeContractsRobolectricTest,ComposeThemeBoundaryTest}.kt`. Palette, Restzeit und Klick → Beschriftung und Callback. O4, Verwaltung, Editorprüfungen.
- X5 (7) `main/J/ui/leaf/{GrainCoordinates,GrainOcclusion,GrainSpec,LeafShape,LeafSurface} test/J/ui/leaf/`. View-Layout → Blattumriss, lokale Anker und Masken. L1/L4, X8.
- X6 (2) `main/K/ui/leaf/ test/K/ui/leaf/`. Compose-Positionen und Textzeilen → sichtbare Anker und Masken. Q5, L10, X8.
- X7 (7) `main/J/ui/leaf/WoodGrain{Contours,Geometry,Paths,RenderBuilder,RenderData} test/J/WoodGrain{Contour,Geometry}Test`. Abstandsflächen → Konturpfade und Striche für X8.
- X8 (6) `main/J/ui/leaf/WoodGrain{RenderCache,RenderPipeline,RenderRequest,View} test/J/WoodGrain{Benchmark,RenderPipeline}Test`. Größe und Anker → gepufferte Geometrie, maskierte Zeichnung. X5–X7, X9.
- X9 (4) `test/J/WoodGrainGoldenRobolectricTest test/resources/golden/wood-grain/`. Drei Ankerkonstellationen → PNG-Vergleich. X8/X11.
- X10 (22) `debug/J/{DebugPreviewFixtures,HomescreenPreviewActivity} test/J/HomescreenGoldenRobolectricTest test/resources/golden/homescreen/`. Vorschauzustand → Telefon-, Chat- oder Widgetansicht, 19 Bildreferenzen. Q4, W3, X11.
- X11 (3) `test/J/{GoldenAssertions,GoldenAssertionsTest} test/resources/golden-risks.tsv`. Referenz und Aufnahme → Vergleichsbericht, ggf. Differenz und Testfehler. X9/X10 und weitere Golden-Tests. scripts/ci/golden_review.py liest das Risikoregister.
- X12 (2) `test/J/{PresentationContractsRobolectricTest,UiComponentRobolectricTest}`. Intents, Klicks und Animationen → sichtbare Zustände und Quittungen. F3, Editor, Q9.
- X13 (1) `test/J/PresentationStateRobolectricTest`. Befehle, Wiederherstellung und Room-Änderungen → Zustandsprüfungen für Shell, Editor, Heute und Verwaltung.

**K-X1 Darstellung.** Uhr oder Anzeigepräferenz → AppAppearance.read → X1 → AppShellViewModel.publishAppearance → MainActivity.renderShellState → X2 und Dashboard.

**K-X2 Maserung.** Header oder Karte → X5/X6 → X8 request → Cache oder X7 im Worker → View.post → Generation und Schlüssel prüfen → invalidateGrain → Canvas.

**K-X3 Prüfungen.** X10 → DashboardRenderer.render oder WidgetRemoteViewsFactory.create().apply → awaitIdleForTest und Hauptthread → Bitmap → X11 → Bericht und Testergebnis. X13 definitions.create → In-Memory-Room → refreshDatabase → Aufgabe in Heute und Verwaltung.

### AA · App-Build, Ressourcen, Hilfen und Geräteprüfungen (81)

Relativ zu app/src mit J und K wie oben, außer AA1. Sterne ersetzen Zeichen im selben Verzeichnis.

- AA1 (3) `app/{build.gradle.kts,proguard-debug.pro,proguard-release.pro}`. Modell, Releasevertrag, Signierung, Varianten → APKs, BuildConfig, Testassets. N, Room, CI.
- AA2 (5) `{androidTest,debug,cardBenchmark}/AndroidManifest.xml androidTest/AndroidManifest-upgrade.xml debug/res/`. Variante → Runner, Zielpaket, Test-Activities, Diagnoseprovider. AA1, AA14–AA16.
- AA3 (5) `main/AndroidManifest.xml main/res/{drawable/ic_launcher_foreground.xml,drawable/ic_timer_notification.xml,mipmap-anydpi/,xml/update_file_paths.xml}`. Systemereignis → Activities, Receiver, Widget oder APK-URI. F1, Timer, UpdateInstaller.
- AA4 (3) `main/J/{BundleValues,Utf16,ValidationIssue}`. Titel, Entwurf, Validierung → zeichensicherer Text, Bundle-Rückweg, Fehler je Seite und Schritt. E4–E7.
- AA5 (1) `main/J/EmptyStateView`. Palette und Platzhalterstatus → Leeransicht, Hinzufügen-Aktion nur ohne Platzhalter sichtbar. X3, AA11. Produktiver Aufrufer unbestätigt.
- AA6 (1) `main/J/UiCommand`. Aktion und ID → Gleichheitsschlüssel und Belohnungsanker. E2, V1, Q2/Q9.
- AA7 (4) `main/J/presentation/{AndroidUiTextProvider,UiTextProvider,StepTextFormatter} test/J/presentation/StepTextFormatterTest`. Menge, Notiz, Ressourcen → lokalisierter Schritttext. E11, W2.
- AA8 (10) `main/res/drawable-nodpi/ main/res/drawable/{ic_drag_handle,ic_expand_less,ic_expand_more,journal_*,nav_*,template_edit}.xml`. Bild- und Symbolressourcen → Hintergrund, Navigation und Bearbeitungszeichen. Dashboard, Editor.
- AA9 (16) `main/res/{layout/,drawable/widget_*.xml,xml/task_widget_info.xml,xml-v31/}`. Launchergröße und Modell → vier Widgetlayouts, Schrittzeilen und Aktionen. F14/F15.
- AA10 (7) `main/res/{font/,raw/}`. Schriften und Lizenzen → Typografie und vor Ressourcenbereinigung geschützte Lizenztexte. X3, E9, AA1.
- AA11 (6) `main/res/values/{colors,dimens,ids,strings,styles,task_sheet}.xml`. Ressourcen-ID → Texte, Maße, Stil, View- und Aktionskennungen. AA5–AA10, Aufgabenblatt.
- AA12 (3) `main/J/DiagnosticBootstrap androidTest/J/{EarlyDiagnosticInstrumentation,DiagnosticProbeInstrumentation}`. Protokoll 1 → geschützter Prozessstart, SQLite-Lesebericht. S1, AA13.
- AA13 (5) `androidTest/assets/ androidTest/J/{DiagnosticFixtureInstrumentation,DiagnosticFixtures,NormalDiagnosticRecoveryInstrumentation} debug/J/DiagnosticWitnessProvider`. Isoliertes Emulatorschema → Testdaten, Ereignisnachweise, Wiederanlaufprüfung. WorkManager, Timer.
- AA14 (3) `androidTest/J/{UpgradeExpectationInstrumentationTest,UpgradePersistenceProbe,UpgradeProbeInstrumentation}`. Installationsphase und Fixture → DB-, Einstellungs- und Fortsetzungsprüfung. H10, Q10.
- AA15 (5) `{debug,release}/J/PresentationTrace test/J/PresentationTraceTest androidTest/J/{PresentationAwaiter,PresentationAwaiterTest}`. Debug-Ereignis oder Frame → Bedingungsprüfung oder Fehlerbericht. Release ohne Aufzeichnung. F3, AA16.
- AA16 (2) `androidTest/K/Native*.kt`. Selektor → sichtbare Zielgrenzen, einmaliger Klick oder Fehler. UI Automator, AA15.
- AA17 (2) `test/J/{ArchitectureBoundaryTest,DependencyBoundaryRobolectricTest}`. Quellen, Einstellungen, Debug-Container → Grenzprüfungen. Editorprimitiven, S13, Updates.

**K-AA1 Produktion.** Editor → AA4 → E2 → K-E2. Widgetabschluss → Q10 → completeOccurrence → R3/R8 → Invalidierung → F14 → AA7/AA9 → Launcher.

**K-AA2 Diagnose.** AA12 vor Application und Providern → Geschäftsstart blockiert → SQLite OPEN_READONLY → Status-Bundle. Ohne unterstützten Vertrag unsupported ohne Lesen. AA13 prüft getrennt Datenbestand, Worker-Retry und normalen Neustart.

**K-AA3 Upgrade.** CI17 → AA14 seed → K-AA2 → install -r → K-AA2 → verify mit F3, Schema, Zeilen und Einstellungen. current_upgrade_clock.py wechselt zum Folgetag. Bei resume vor COMPLETE die Flowzweig-IDs lesen → Q10 → Abschluss, Timerabbau und Buchungen prüfen. Bei retry IDs und Buchungen abgleichen.

### CI · Infrastruktur und Build ab Wurzel (67)

- CI1 (10) `.gitignore .java-version {build,settings}.gradle.kts gradle.properties gradlew gradlew.bat gradle/`. Checkout → Gradle 9.4.1, JDK 21, Modulgraph, Classpath-Prüfung und lokale Ausschlüsse. Alle Module, CI6.
- CI2 (1) `.github/workflows/inspect.yml`. Diagnosebranch mit Ziel-SHA und Suchbegriffen → Git-Treffer, Debug-Kompilierung, Room-Schemaartefakt. CI1, S7–S10.
- CI3 (2) `.github/workflows/verify.yml scripts/release/test_workflow_contract.py`. PR oder Main-Push → Prüfjobs, Artefakte, PR-Status oder Veröffentlichung. CI4–CI12, CI14–CI17.
- CI4 (4) `scripts/ci/{change_scope,reuse_pr_verification,test_change_scope,test_reuse_pr_verification}.py`. Diff, Git-Baum und PR-Läufe → Profil, Soak-, Release- und Wiederverwendungsentscheidung. CI3/CI5/CI6.
- CI5 (2) `scripts/ci/{verification_gate,test_verification_gate}.py`. Profil und Jobresultate → Freigabe oder Fehler pro Stufe. CI3/CI4.
- CI6 (2) `scripts/ci/check-changes.sh scripts/ci/test_quality_runners.py`. Profil → Python-Verträge, JVM-Tests oder Lint, APK-Build und Größenprüfungen. CI1/CI3, CI7–CI9.
- CI7 (4) `scripts/assistant/ scripts/ci/{check-assistant-apk,test_assistant_model}.py`. N1 und Cache oder Download → geprüftes Modellasset und APK-Budgetprüfung. AA1, CI6/CI3.
- CI8 (5) `scripts/ci/golden-review.gradle.kts scripts/ci/{golden_review,test_golden_review,test_golden_review_gradle,test_golden_risk_register}.py`. Testbilder, Risikoregister und JUnit → HTML-Bericht, lokal explizit akzeptierte Referenzbilder. CI6, X11.
- CI9 (3) `scripts/ci/verify-instrumentation-identity.sh scripts/ci/{instrumentation_manifest,test_instrumentation_manifest}.py`. APK-Manifeste → Prüfung von Zielpaket und Runnern. CI3/CI6/CI12.
- CI10 (6) `.github/workflows/instrumentation-soak.yml scripts/ci/{prepare-preview-sdk-tools,run-instrumentation-soak}.sh scripts/ci/{emulator_clock,native_instrumentation_clock,test_native_instrumentation_clock}.py`. API und Testauswahl → kontrollierte Emulatorzeit, bei Soak fünf saubere Gestenläufe. CI11/CI17.
- CI11 (4) `scripts/ci/run-instrumentation.sh scripts/ci/{instrumentation_results,test_instrumentation_inventory,test_instrumentation_runner}.py`. Android-Testinventar oder Auswahl → Geräteausführung, Ergebnisabgleich, JSON und Fehlerdiagnostik. CI10/CI12, androidTest.
- CI12 (2) `scripts/ci/{run-diagnostic-lifecycle,test_diagnostic_lifecycle}.py`. Diagnose-Fixture und Geräteereignisse → Nachweise für Prozess, Abbruch und Wiederanlauf. CI9/CI11/CI16, AA12/AA13.
- CI13 (4) `.github/workflows/card-benchmark.yml scripts/benchmark/`. Beide Renderer-Reihenfolgen → B2 bedient L12 → Start- und Interaktionsmessungen, Traces, Vergleichsbericht.
- CI14 (3) `release/release.properties scripts/release/{release_tool,test_release_tool}.py`. Historie und Commit → Versionsplan, Tag- und Metadatenprüfung. CI3/CI15/CI16.
- CI15 (2) `scripts/release/{verify_apk,test_verify_apk}.py`. APK und Sollidentität → Signatur- und Paketprüfung. CI3/CI14.
- CI16 (7) `release/{current-smoke/scenario,upgrade-baseline}.json scripts/release/{current_upgrade_smoke,room_schema,test_current_upgrade_smoke,upgrade_fixture_tool,upgrade_scenario}.py`. Baseline, aktuelle Veröffentlichung und Room-Schemata → gebundene Quell-APKs, Seed- und Erwartungsdaten. CI14/CI17, AA1.
- CI17 (6) `scripts/ci/run-upgrade-test.sh scripts/ci/{current_upgrade_clock,test_current_upgrade_clock,test_upgrade_runner}.py scripts/release/{diagnostic_probe,test_diagnostic_probe}.py`. Signierte APKs und Fixture → Neuinstallations-, Diagnose- und Upgrade-Ergebnis. CI3/CI10/CI16, AA14.

**K-CI1 Prüfung.** PR → CI4 → CI6 je Profil. Android-Prüfung und optionaler Gesten-Soak hängen unabhängig an release_scope und nutzen CI10/CI11 → Ergebnisse gegen Inventar → CI5 → PR-Status.

**K-CI2 Release.** Main → CI14 → CI16 → signierter Build → CI7/CI9/CI15 → CI17 → AA14 seed schreibt SQLite und Preferences → Nur-Lese-Diagnose → adb install -r → Diagnose → verify prüft migrierte Zeilen und Preferences nach App-Start → CI5 → CI3 lädt APK und Metadaten hoch, lädt sie zur Prüfung erneut herunter und veröffentlicht.

### DO · Dokumentation und Arbeitsunterlagen ab Wurzel (80)

Historische Entwürfe und abgelöste Entscheidungen sind Prüfbestand ohne Vorgabewirkung.

- DO1 (5) `{README,AGENTS}.md docs/produktziele.md docs/architecture/{README,architecture-map}.md`. Nutzeraufgabe oder Änderung → Produktzusagen, Besitzer, Einstiegstests und Repositoryregeln. DO12/DO13/DO17.
- DO2 (4) `docs/architecture/adr-0{20,22}-* docs/implementation/{compose-task-card-prototype,tagesliste-compose}.md`. Modulgrenzen und isolierte Vorschau → Vergleich der Karten und Tageslisten. Y, L10–L12, B.
- DO3 (8) `docs/architecture/adr-0{02,03,04,11,12,19,26}-* docs/implementation/today-placement-actions.md`. Fälligkeit, Fokus und Aktion → Reihenfolge, Tageszustand und Widgetumfang. Y, Q, L, W.
- DO4 (5) `docs/architecture/adr-0{01,10,24,25}-* docs/mobile-ui/jahresringe.html`. Schrittmenge und Termin → Buchung, Gegenbuchung, Combo und Darstellung. M, R, L6.
- DO5 (3) `docs/architecture/adr-0{17,21}-* docs/architecture/all-tasks-characterization.md`. Platzierung und Archiv → Verwaltungsaktionen und Bildzustände. V, T2.
- DO6 (4) `docs/architecture/adr-0{14,18,31}-* docs/architecture/wood-grain-benchmark.md`. Zeile, Platz und Geometrie → Fokusdarstellung und Messverfahren. L4, X5–X9.
- DO7 (6) `docs/architecture/adr-0{15,16,32,39,40,41}-*`. Schrittdetail, Ist-Menge und Dauer → Notiz, Ergebnis, Timer und Satzpause. E13, L5, Q, Z.
- DO8 (4) `docs/architecture/adr-0{33,34,36}-* docs/architecture/flow-sheet-chain-vessels.md`. Ablaufdefinition und Fortschritt → parallele Zweige, Monitor und Gefäße. G, I, O, DO14.
- DO9 (6) `docs/architecture/adr-0{06,07,08,09,13,23}-*`. Optionen und Updatequelle → Prüfung, Fehler und Installer. A1–A8, F, DO13.
- DO10 (1) `docs/assistant.md`. Lokale Eingabe → Vorschau, Bestätigung und Speicherung. H, N, S12.
- DO11 (3) `docs/architecture/adr-0{35,38}-* docs/implementation/orphan-flow-recovery.md`. Altinstallation und Start → Archivbestand und aggregierte Diagnose. G7, S1–S6.
- DO12 (3) `docs/architecture/adr-0{37,42}-* docs/architecture/teststrategie.md`. Änderungsumfang → Prüfprofil und Nachweise. CI4, DO13.
- DO13 (4) `CHANGELOG.md docs/architecture/adr-005-* docs/{releasing,signing-and-recovery}.md`. Kandidat und Vorversionen → Signatur, Upgradeprüfung und Veröffentlichungsbeleg. CI14–CI17.
- DO14 (2) `docs/reference/flow-editor/`. Historischer HTML-Entwurf → Kachelbeispiele. DO8, I.
- DO15 (11) `docs/reference/homescreen/`. Zehn PNG und Legende → Tages- und Widgetvergleich. X10, W.
- DO16 (3) `docs/reference/task-editor/`. Zwei Kontaktblätter und Freigabe → visuelle Prüffälle. E16, X11.
- DO17 (4) `docs/refactor/{README,STATUS,ANALYSIS,COMPONENTS}.md`. Basisbaum und Befunde → Blattregister und Wiederaufnahme. DO1/DO18.
- DO18 (4) `docs/refactor/{PLANNING,TARGET,PACKAGES,IMPLEMENTATION}.md`. Spätere Arbeitsphasen → Ziel- und Paketunterlagen. DO17.

**K-DO1 Chat.** DO10 → H7/H8 → Vorschau bereits über K-H2 in Room. Erst nach Bestätigung Aufgabenänderung über K-H3/K-R1 → Room → StateFlow.

**K-DO2 Referenzen.** DO16 → E16 → Android-Goldens und Diffs. Designreferenzen getrennt, keine Baseline-Aktualisierung durch CI.

**K-DO3 Upgrade.** DO12/DO13 → Neuinstallation und signiertes Upgrade ab 0.2.226/Schema 36 sowie letztem stabilen Offline-Release → Archivinhalt erhalten, G7 protokolliert nur Anzahlen → Freigabe nach Nachweis.

## 3 · Blattprüfungen

Statisch am 9cb64bee7bbd152151713291688147ac837334fb. A/B/C gemäß [Analyse](ANALYSIS.md). Laufzeiten nicht gemessen. T1/T2 siehe Pilot oben.

### Y1 · Filter und Katalog

- A. TaskListFilter 20–25, 38–69 reicht fünf Änderungen über copy unverändert zum Konstruktor durch und wiederholt die Behandlung leerer oder fehlender Mengen für zwei Enumtypen. Direkter Aufruf und eine gemeinsame defensive Enum-Kopie verringern Doppelpflege. TaskListCatalog 64–92 indexiert aktuelle Platzierungen. byCard prüft den Slot, byTask liefert auch bei früherem Slot Sortierdaten derselben Aufgabe (T1 112–116).
- B. produktziele.md 29–35 nennt Verwaltungsfilter, architecture-map.md 44, 77 die gemeinsame Auswahl (#600) und den Zustandseigner. Der Filtereinstieg in der Karte 159 führt zum Lader und Robolectric-Test. Verweise auf TaskListCatalog und TaskManagementUiStateTest würden die Filterregeln leichter auffindbar machen.
- C. TaskManagementUiStateTest 62–76, 144–240 prüft Kombinationen, Treffer, Zähler und historische Slots. V4 TaskListProjectionTest 23–39 bindet sich per Reflexion an Feldnamen. Eingaben nachträglich ändern und Schreibzugriffe auf slots und recurrences in today-core prüfen. Z. 218–219 vergleicht beide Zähler mit 3. Verschiedene Sollwerte würden eine Vertauschung aufdecken.

### Y2 · Verwaltungszustand und Zeilen

- A. TaskManagementPresentationState 34–35, 43–66 kopiert auch unveränderte offene Kartenschlüssel. V1 TaskManagementViewModel 94 verkettet Filter und Sortierung, toggleExpanded kopiert vor dem Konstruktor. Intern bereits unveränderliche Mengen zu teilen spart bei der Verkettung zwei Kopien. Fremde Eingaben weiter defensiv kopieren.
- B. #503 erklärt den lokalen Sortierwochentag, #600 die gemeinsame Auswahl und ursprünglichen Schrittindizes in TaskManagementRow 56–62. all-tasks-characterization.md 3–6 nennt 13 Referenzen, V11 38–56 prüft zehn Szenarien. Die Zahl veraltet unabhängig vom Test. Der vorhandene Verweis in Z. 8 reicht.
- C. TaskManagementUiStateTest 79–142, 200–225 prüft Wochentagsgrenze und Wiederverwendung, V8 DispatcherTest 71–104 Suchtreffer und Verschiebeziele. In der JVM-Fixture 242–266 nur eine aktive Karte je Slot, in V10 item gleiche Katalog- und Platzierungsränge. Im selben Slot gegenläufige catalogOrder und displayOrder wählen und tasks und schedule getrennt prüfen. Das deckt vertauschte Kriterien in TaskManagementUiState 116–117 ohne Emulator auf.

### Y3 · Dashboardprojektion

- A. DashboardProjection 101–120 speichert den ersten offenen Schritttitel als nextAction. TodayReducer 81–89, 147–173 übernimmt ihn bei passender Bestätigung und identischen offenen IDs trotz Umsortierung unverändert. Wechselt die Spitze von A zu B, kann in TodayFeatureState.today.focus bis zur Neubindung noch A stehen. Die Listen behalten den alten Stand (TodayUiModel 98–109, 123–130). Ableitung aus der aktuellen Reihenfolge würde widersprüchliche Fokusdaten vermeiden. Kein sichtbarer Fehler belegt.
- B. #633 und architecture-map.md 194 erklären die gemeinsame Projektion. FocusTaskUiModel 9 spricht von gerenderten Daten, L4 FocusCardView 131–191 und Y8 TodayFocusProjector 18–41 nutzen Schritte direkt. Beschreibung auf tatsächliche Verwendung eingrenzen. Getrennte Sammelbereitschaft von Kopf und Detail ist beabsichtigt (TimelineTaskUiModel 48–52).
- C. DashboardProjectionTest 50–163 sichert Reihenfolge, Aktionsziel, Kalender und Tageswechsel. Z. 161 prüft nextAction nur ohne Schritte. TodayReducerTest 104–120 erkennt falsche Reihenfolge, keinen veralteten Titel. Im JVM-Erfolgsfall Titel A → B und Reihenfolge zusammen prüfen. Von IDs abweichende Titel einsetzen und den echten ersten Titel statt des pauschalen Werts aus FocusTaskFixtures 111 verwenden. DashboardRewardProjectionTest 89–104 und TodayActionIntegrationRobolectricTest 1285–1316 schützen Teilernte und Historie.

### Y4 · Kalender und Ausführungen

- A. CalendarRepository 222–223 sortiert nach Ortsminute, CalendarResult.Success 23–27 kopiert unveränderlich. TodayViewModel 583 übergibt auch wiederverwendete nichtleere Terminlisten (TodayContentReader 53–62) an TodayUiModel 112–116, das erneut kopiert und sortiert. Ein gemeinsamer unveränderlicher, sortierter Kalenderstand spart beides. Ortsminute und Instant bleiben nötig (T1 109, WidgetPresenter 119–130).
- B. architecture-map.md 194/200 trennt Projektion und Auswahl. #646 erklärt den gemeinsamen Positionsindex (TaskExecutions 21–55) für Liste, Menü und Fokus. Keine Änderung erforderlich.
- C. DashboardRewardProjectionTest 108–154 schützt den Positionserhalt für 128 Ausführungen bereits auf der JVM. DashboardProjectionTest 75–137 prüft Mehrfachkennzeichen, Auswahl und stabile Sortierung, Z. 128 Kalenderidentität bei Auswahl. Offen bleibt erneutes withCalendar desselben nichtleeren Stands bei neuer Veröffentlichung.

### Y5 · Schrittprojektion

- A. DashboardSteps 58–65, 118–122 baut Ausführungsschritte mit Dauer, Kandidaten und Laufschritte zweimal (ausgenommen Sammelzeilen). FocusStepUiModel 46–65, 117–126 kopiert und validiert erneut, bei Laufschritten mit unveränderter Ziel-ID. Dauer und Notizziel direkt übergeben. RepetitionProgressUiModel 32 kopiert eine bereits unveränderliche Liste (RepetitionProgress 76–80). Öffentliche Fabriken müssen fremde Eingaben weiter absichern.
- B. architecture-map.md 44, 105–108 und 9b0d3dc7 erklären die Unterscheidung zwischen Vorlage und Lauf. Hinweis bei noteTargetId würde Verwechslungen beim Bearbeiten vorbeugen (StepRowPrototype.kt 408). 90ac2442 erklärt die gemeinsame Projektion.
- C. DashboardRewardProjectionTest 108–191 prüft 1.024 Formatierungen, Objektidentität und Headeraktion. Dort unterscheiden sich Kandidaten- und Vorlagen-ID bereits. GraphFlowRuntimePersistenceTest 914 prüft das Kandidaten-Notizziel mit Robolectric. Ein JVM-Fall könnte zusätzlich den zurückgestellten Kandidaten „Morgen“ → „template-Morgen“ prüfen. TodayFocusProjectorTest 22–32 schützt nur die Weitergabe fünf vorgegebener Aktionen an kompakte Zeilen.

### Y6 · Ablaufketten und Gefäße

- A. FlowChainUiModel 21–43 sammelt IDs in einem separaten Durchlauf und ermittelt verfügbare Schritte und früheste Frist erneut (FlowRunSummary 82–93). IDs im Hauptdurchlauf sammeln, run.available.isEmpty() und den ersten Schritt zur vorhandenen Mindestfrist nutzen (Wertgleichheit, erster Treffer bei Gleichstand). So entfällt die doppelte Auswahlregel bei korrektem Zeitpaar. XpVesselUiModel 37–51 formatiert den Faktor je Gefäß zweimal (RewardTextFormatter 17–23). Einmal für beide Beschriftungen erzeugen.
- B. flow-sheet-chain-vessels.md 11–25, 30–34 und #373 erklären Modusvorrang, Zeitbasis und Warteauswahl passend zu FlowChainStripView 120–167 und XpVesselView 143–161, 263–287. Kein Verhaltensänderungsbedarf; der Y6-Entwurf prüft nur strukturelle Vereinfachung und Wiederverwendung vorhandener Werte.
- C. FlowChainProjectionTest 10–70 schützt Beträge, Modi und Zeitgrenzen, bei READY u. a. vessel.ready, aber nicht chain.mode. Den Kettenmodus deckt FlowChainStripViewTest 103–119 ab. FlowChainStripViewTest 71–85 prüft über Robolectric/Room die zweite Warte-ID, keine umgekehrte Fristfolge. Ein JVM-Fall mit früherem zweiten Ende und anderem Start erkennt falsche Zeitpaare ohne DB.

### Y7 · Aktionen und Ziele

- A. TimelineTaskUiModel 68 übergibt EndDayHint eine Ausführungs-ID. TodayAction 67–70 validiert und speichert sie, TodayViewModel 232–233 zeigt nur einen festen Hinweis. DashboardRewardProjectionTest 89–95 prüft die ID bei Teilernte ausdrücklich. Die Prüfung am öffentlichen Konstruktor und den getesteten Vertrag erhalten. Kopien beim Ziehen schützen vor nachträglichen Änderungen.
- B. today-placement-actions.md 20–25 beschreibt die Zuständigkeiten. 44f866fc erklärt typisierte unveränderliche Eingaben ohne Android-Record-Laufzeit. Kein Strukturbedarf.
- C. Vier JVM-Tests schützen Verzögerungen, Reihenfolgen und ungültige Eingaben. TodayActionTest 40–47 erkennt Quell-/Ankertausch, aber keine gemeinsame Schlüsselkollision und kein ignoriertes after. Verschiedenheit und beide after-Werte direkt prüfen. TodayComposeHostRobolectricTest 30–61 prüft Auswahl dreier Zielarten, keinen Drop.

### Y8 · Fokuszeilen

- A. TodayFocusProjector 27–54 platziert in „Alle“ den gewählten Schritt b einer verborgenen Ausführung vor a, wenn openTasks vor Katalogfilter leer ist. Mit einer weiteren Tageskarte bleibt [a,b] (TodayQueue 24–36, DashboardProjection 52–74, TaskExecutions 31–55). Beide Fälle bewahren. selectedFirst könnte die bereits lokal erzeugte Liste umstellen und die zweite Kopie sparen.
- B. today-placement-actions.md 20–25 klärt Auswahl und Speicherung. 7c980807 (#399) unterschied nach openTasks. Seit 502995c0 (#417) berücksichtigt ALL auch otherTasks, die alte Bedingung wirkt nun auf zwei reguläre Fälle. Grund der Ausnahme unklar, Angleichung gesperrt.
- C. TodayFocusProjectorTest 22–32 prüft compact direkt, 34–64 projiziert mit leerer Tagesliste. DashboardProjectionTest 75–94, 140–151 belegt beide Datenlagen getrennt. Dieselbe ALL-Ausführung mit und ohne weitere Tageskarte im JVM-Test auf Reihenfolge, expandedRow und Aktionsidentität vergleichen.

### Y9 · Verschiebevorschau und Bestätigung

- A. TodayReducer.begin 38–45 vergleicht die übergebene Reihenfolge mit sich selbst. Das prüft Eindeutigkeit, keine Fokuszugehörigkeit (130–135). Bei offenen [a,b] → begin(a,[a,x]) → preview(a,[x,a]) zeigt TodayFocusProjector 57–65 weiter [a,b]. drop(a,null) 67–78 erzeugt dennoch einen Auftrag ohne x, der a ans Ende verschieben kann (TodayStepOrder 42–70). Ein Mengenvergleich mit aktuellen offenen IDs würde fremde IDs erkennen und andere Anzeigereihenfolgen erlauben. Erreichbarkeit über die UI und tatsächliche Speicherung nicht belegt.
- B. today-placement-actions.md 20–25 entspricht der Trennung aus 7af12bae und e22b01cd. Z. 69–72 nennt API 26 und 35, TodayPlacementRoomTest 30 seit d850d596 nur 35. Nachweis präzisieren, damit die Abdeckung nicht überschätzt wird.
- C. TodayCoordinatorTest 21–49 prüft die Weitergabe, TodayReducerTest 24–134 Übergänge und veraltete Antworten. Beide übersehen fremde Start-IDs. JVM-Gegenprobe mit fremder ID und gültiger vertauschter Anzeige [b,a] trennt falsche Menge von abweichender Reihenfolge.

### Y10 · Testdaten und Modulgrenze

- A. FocusTaskFixtures 84–100 baut offene Schritte erneut aus dem Wiederholungsstatus auf, obwohl StepBuilder 142–150 die Aktion setzt. Sonderaktionen gehen verloren, noteTargetId fällt auf die Schritt-ID zurück, grainLevel auf reward.comboStage und plannedXp auf reward.resultXp (FocusStepUiModel 37–38, 86–126). Erledigte zählen und Schritte direkt übergeben erhält die Angaben. FocusTaskUiModel 34 kopiert die Liste bereits.
- B. today-core/build.gradle.kts 1–17 und app/build.gradle.kts 255 teilen Testdaten zwischen Modul und App (TodayReducerTest 157, FocusTaskViewTest 76). Keine Strukturänderung nötig. #400 erklärt das Hostprofil, change_scope.py 102–104, 139–141, test_change_scope.py 38–51 und teststrategie.md 99–104 belegen JVM und Robolectric samt Goldens.
- C. TodayFocusProjectorTest 39–57, 61–63 verliert toggleWithDelay mit 7.200.000 ms schon vor der Projektion. Die Kompaktprüfung besteht trotzdem (FocusStepRowUiModel 27–30). Im selben JVM-Test „c“ aufgeklappt prüfen und die ursprüngliche Aktion per assertSame absichern.

### N1 · Modellbeschreibung

- A. model.properties 1–5 liefert Quelle und Revision für die URL (model_contract.py 17–20), Dateiname, Länge und SHA-256 auch für App-Konstanten (app/build.gradle.kts 79–81). Die Altnamen in BundledModel 21–22, 55–65 ermöglichen bei identischem Inhalt Migration ohne zweite Modellkopie. Deskriptor beibehalten.
- B. 4ec6924d beseitigte getrennte Konstanten in App, Download und APK-Prüfung. docs/assistant.md 24–50 beschreibt das. README.md 12 und releasing.md 293–297 nennen rund 639 MB für APK-Inhalt bzw. privaten Zusatzspeicher. Größenänderungen erfordern doppelten Dokuabgleich.
- C. test_assistant_model.py 49–145 nutzt kleine Ersatzdaten. Z. 54 vergleicht die Download-URL mit derselben Berechnung. Ein fester Solltext für den simulierten Download erkennt fehlerhafte URL-Bildung auch bei warmem CI-Cache, keine falsch gewählte Produktrevision. Bei gültigem Cache entfällt der Download (62–77). Die APK-Prüfung liest je Paket 639.029.504 Modellbytes (check-assistant-apk.py 25–27).

### N2 · Native Bibliothek

- A. build.gradle.kts 3–4, 11–14, 20–24 akzeptiert mit assistantRuntimeDirectory eine vorhandene x86_64-Datei als Mindestnachweis für den alternativen Bezug statt des fixierten Builds (CMakeLists.txt 29–35). Zwei Bezugswege mit unterschiedlicher Prüfung. Externe Nutzung unbekannt, Entfernung offen. Manifest unauffällig.
- B. b2e2151d führte Wiederverwendung ein, d850d596 entfernte die CI-Verbraucher. Gradle-Kommentar blieb stehen. verify.yml 196–226 vergleicht das Instrumentation-APK-Paar im Workspace vor und nach dem Lauf per Hash, test_workflow_contract.py 251–258 sichert den Wechsel. docs/assistant.md 30–32 verlangt vier ABIs.
- C. check-assistant-apk.py 28–37 prüft ABI-Segment, Dateisuffix und komprimierte Gesamtsumme unter lib/. Auch Unterordner und Platzhalter bestehen (test_assistant_model.py 45–46). BundledAssistantInstrumentationTest 26–40 prüft echte Inferenz im CI-Emulator nur auf x86_64 (verify.yml 217). Ladefähigkeit der anderen ABIs damit nicht belegt. Buildkostenanteil unbekannt.

### N3 · Lokale Inferenz

- A. inference.cpp 94–95, 143, 161–163 wirft bei Eingabe über 3.200 Tokens bzw. 896 Ausgabetokens ohne Ende denselben Typ IllegalArgumentException mit verschiedenen Meldungen. Nur generateSection wiederholt beide einmal mit mehr Text (FormInterpreter.kt 233–249, FormPrompt 76). Bei zu langer Eingabe erneut Tokenisierung. Kein Vorteil einer neuen Fehlerart bei unveränderter Wiederholung belegt. Verhalten erhalten.
- B. docs/assistant.md 52 beschreibt den Zweck der Caches. Maßgeblich ist die abgerundete Präfixlänge (33–38, 98, 109–122), Hauptcache ab 1.025 rohen bzw. 1.024 gespeicherten Tokens. ce1f473e führte Fortschrittsmessung und Stillstandserkennung ein.
- C. AssistantParityTest.kt 59–70 simuliert einmal Fehler → Erfolg. Mit beiden Originalmeldungen Aufrufzahl, Zusatz im zweiten Prompt und Rückfrage bei doppeltem Fehler ohne Modelllauf prüfen (bei bestehender Vorschau als Ausnahme weitergegeben, FormInterpreter.kt 72–78). BundledAssistantInstrumentationTest 14–40 prüft den Endwert 100. SignedAssistantProbe 42–66 wartet maximal 360 Sekunden auf den Vorschlag, 180 Sekunden ohne neuen sichtbaren Höchstwert unter 100 %.

### B1 · Messaufbau

- A. build.gradle.kts 15–37, Manifest 3–5 und app/build.gradle.kts 137–155 trennen den selbstinstrumentierenden Treiber vom optimierten Ziel. Der Treiber überlebt dessen Neustart. Keine Änderung erforderlich.
- B. Seit c3438959 (#666) widerspricht README.md 26–28, 139 dem Treiber. Z. 9–12 beschreiben list teilweise. TaskCardBenchmark.kt 93–106, 174–184 nutzt für list im Messblock eingeklappt fünf Wischgesten je Richtung, bei Compose auf card_prototype_surface. Vorher ungemessen aufgeklappt eine je Richtung. Das dokumentierte card_prototype_scroll ist dort ausgeblendet (TaskCardComparisonActivity.kt 248–259). Die Ausnahme für reproduzierbare Messungen benennen.
- C. card-benchmark.yml 4–15, 42–45, 57–87 erfasst auch reine README-Änderungen. Zwei Jobs bauen jeweils beide APKs. 2 Reihenfolgen × 4 Szenarien × 2 Renderer × 2 Messarten × 5 = 160 Messiterationen bei vollständigem Lauf. Sie prüfen den Wortlaut ebenso wenig wie Parser-Tests und Listenvergleich (TaskCardComparisonInstrumentationTest.kt 196–244). Zusätzlich fällt die verschachtelte README unter full (change_scope.py 98–146). 160 zählt nur den Benchmark. Bestehende Gerätepflichten erhalten.

### B2 · Kartentreiber

- A. TaskCardBenchmark.kt 174–176 wiederholt die Layoutentscheidung aus TaskCardComparisonActivity 248–263. Szenario und Renderer bestimmen an beiden Stellen die sichtbare Wischfläche. Ob das vorhandene card_prototype_surface für beide identische Grenzen liefert, ist offen. Messbedingungen bewahren.
- B. c3438959 (#666) führte für list eine eingeklappte Fahrt ein. Abweichung zur beschriebenen Zahl der Durchgänge und zum Container siehe B1.
- C. Z. 108–115 prüfen Projektionsänderung, 177–184 nur sichtbare Fläche und Swipe-Rückgaben. TaskCardComparisonInstrumentationTest 229–233 scrollt programmatisch. Eingeklappte Position außerhalb der Messung je Renderer nach Hinweg und nach Rückweg prüfen. Der Gesamtvergleich allein erkennt Stillstand nicht. Umfang siehe B1 und run_task_card.py 138–145.

### M1 · Katalograng

- A. TaskOrdering 30–53 sortiert nach Rang und ID. Benachbarte Ränge beim Gruppenaufbau zu vergleichen spart distinct().count() samt zusätzlicher Menge. Gleichstände im gesamten Katalog beachten, nur bei Bewegung normalisieren und nur geänderte Ränge schreiben.
- B. aee16d88 trennte Katalog-, Platz- und Tagesordnung. Seit daf64e2b genügen ID, Priorität und Rang (TaskDefinitions 185–188, RoomCatalogRepository 61–68, CatalogDao 45–48). Entry hält die Abfrage schmal.
- C. UseCaseRobolectricTest 556–580 schützt Abfrage und Kalenderdaten bei verschiedenen Rängen. DomainModelTest 62–73 betrifft Tagesplätze. Ein JVM-Fall mit Ranggleichheit außerhalb der bewegten Gruppe könnte ID-Reihenfolge, Fremdpositionen und leere Änderungen ohne Bewegung sichern.

### M2 · Gleichzeitige Änderungen

- A. TaskDefinitionMerge 33–41, 69–75 klont bei leerer Konfliktmenge die Feldwahl und prüft dieselbe Kombination bei negativem erstem Ergebnis zweimal. Bei ONCE genügt dann ein Schrittdurchlauf. Die erste Prüfung und bei Konflikt beide Varianten erhalten.
- B. architecture-map.md 120–121 schreibt den Vergleich SaveTaskConfiguration zu, 157 verlinkt TaskDefinitions und TaskEditorSaveBoundaryRobolectricTest. Dort 36–45 liegen Beleg und Basis, erst TaskDefinitions 58–65 ruft TaskDefinitionMerge aus bb8dc8e3 auf. Ein direkter Verweis samt Konflikttest verkürzt die Suche.
- C. TaskEditorWriteOwnershipTest 147–168 prüft ONCE bei strittigem Zeitplan mit Robolectric und DB. Ein JVM-Fall mit ONCE nur im Entwurf und neuem Schrittrhythmus nur im Bestand sollte SCHEDULE und STEPS melden. Sonst kann TaskDefinition 82–86 den Rhythmus still löschen.

### M3 · Kalender

- A. TaskCalendar 33 garantiert mindestens einen Intervalltag. Die gleiche Begrenzung bei jedem Folgetermin in ScheduleCalculator 20–21 ist damit überflüssig.
- B. daf64e2b trennt Kalender und Abschluss. Präzisierung zu M3 oben. DueDatePlanner 60–83 ermittelt Folgetermin und zählt freie Plätze. MaterializeDueOccurrences 141–145 übergibt beides an TaskCalendar 64–74. CatalogDao 52–53 schreibt nur Termin und Restzahl.
- C. DuePlanningTest 17–64 prüft Kollisionen und Rückstandsmodi, UseCaseRobolectricTest 658–685 Rollback und Restzahl. TaskEntityMappingTest 22–36 erfasst leere Rhythmus- und Grenzcodes nicht. Ein JVM-Fall könnte den Unterschied zwischen FOREVER als Ersatz (TaskBoundKind 13–19) und Ablehnung (Recurrence 15–21) sichern.

### M4 · Zeitmaske und Plätze

- A. TaskSchedule 109–115 kopiert über ein EnumSet zurück in eine Liste. TimeOfDay 7–13, 30–35 liefert bereits eindeutige, geordnete, unveränderliche Plätze. TaskDefinition 54–55, 93 sichert nichtleere Wiederholungsmasken, TaskSlot 3–7 die gleiche Ordnung. Direkte Nutzung spart beide Kopien. Ersatzplatz bei ONCE und Reihenfolge der ID-Vergabe in DefinitionOrder 47–49 erhalten.
- B. 7b821833 und 00b0ac66 bündelten Plätze und Ränge in TaskSchedule 14–19, 40–49, 71–74 für OccurrencePlanner 141 und MoveScheduleEntry 62–87. TaskScheduleEntity 9–18 schützt zusätzlich die Eindeutigkeit in Room.
- C. DomainModelTest 41–106 prüft Ränge, Duplikate und Codes. UseCaseRobolectricTest 187–240 sortiert erneut. Ein JVM-Test von desiredSlots für alle 15 Wiederholungsmasken, NIGHT → LATER und ONCE würde auch vertauschte Reihenfolgen erkennen.

### M5 · Schrittvorlage

- A. TaskTemplates 40, 54–56 zerlegt eine geprüfte Definition. TaskStepTemplate 24–42 baut sie zur Prüfung erneut auf, kopiert Felder und rekonstruiert sie zum Vergleich. Direkte Weitergabe spart Feldlisten und Validierung. ID-Grenze beachten. Reine Leerzeichen bleiben in der Vorlage, werden in TaskStepDefinition 23 zu null und in TaskStepId 9–11 abgelehnt. Bestandsdaten unbekannt.
- B. 22a9ac17 bündelte Menge und Pause in StepPrescription. architecture-map.md 48, 133–134 und StepSnapshotFactory 20–42 erklären die getrennten Lebenszyklen von Vorlage, Ausführung und Lauf. Gemeinsamen Wert und getrennte Identitäten bewahren.
- C. RestTimerPolicyTest 12–26, StepPrescriptionTest 13–40 und TaskEntityMappingTest 38–62 schützen Standards, Pausen und gültige Mengen. DomainModelTest 146–157 scheitert bei 0 bereits in StepTestFixtures 25–29. Ein JVM-Fall über StepPrescription.draft mit 0 Sätzen könnte die getrennte Grenze prüfen. Entwurf erlaubt (14–20), Übernahme abgelehnt (TaskStepDefinition 33).

### M6 · Schnelländerung

- A. StepEditPlan 14–35 erzeugt auch ohne Änderung eine Vorlage, RoomStepEditRepository 23–25 schreibt sie vor der Ausführungsprüfung. Ein Vergleich der Definitionen (TaskStepDefinition 43–49) könnte bei unveränderter Live-Vorlage allein updateTemplate sparen. Die Ausführung kann trotzdem abweichen (EditableStep 20–23). changesExecution() allein übersieht Rhythmus und aufgeschobene Vorgaben. Ziel und Fortschritt weiterhin frisch prüfen.
- B. 55f88017 bündelte Zielauflösung und Abgleich. ADR-040 82–110 erklärt die Grenze, 126–128 nennt noch API 26/35. Seit d850d596 läuft StepQuickEditRobolectricTest 33–35 nur auf SDK 35. Nachweis berichtigen.
- C. StepEditPlanTest 11–37 schützt Pausen und Aufschub, StepQuickEditRobolectricTest 368–394 Zielverlust, Rollback und konkurrierende Notiz. Ein JVM-Fall je abweichender Vorlagen-ID bei vorhandener Ausführung könnte beide Vergleiche in StepEditPlan 15–16 absichern.

### M7 · Assistentenvorschläge

- A. AgentTaskSnapshot 40–84 ruft pro Fingerabdruck 32-mal String.format auf. Direkte Hexausgabe spart Formatierarbeit. Feldfolge, UTF-8 und 64 kleingeschriebene Hexzeichen müssen für gespeicherte Vorschläge identisch bleiben (ApplyAgentTaskChangeSet 62–64).
- B. 2a737160 führte die Modelltypen ein, 65cc9ab6 ergänzte die Wiederholung per Beleg. In assistant.md 11 die Upgradegrenze präzisieren. Bei STALE oder REJECTED bleibt die neue Vorschau offen, Altvorschläge erhalten den Ergebnisstatus (SecretaryConversation 280–296).
- C. AgentTaskIntegrationRobolectricTest 168–179, 233–249 prüft Titelwechsel und Veraltung. AgentJsonCodecRobolectricTest 23–42, 76–81 nutzt einen künstlichen Fingerabdruck und einen zu kurzen Wert. Ein JVM-Fall mit festem Erwartungswert und isolierter Pausenänderung könnte Formatdrift erkennen.

### M8 · Ausführung und Abrechnung

- A. Occurrence 65–96 wiederholt bei fünf Zustandswechseln neun unveränderte Felder. Eine gemeinsame Kopiermethode für Zustand und Datum senkt das Risiko, Herkunft oder Laufdaten zu verlieren. OPEN-Prüfungen 78–86 und CompletionStateMachine 25–43 erhalten.
- B. Zur Übersicht in architecture-map.md 160–161. 0742b6d4 führte die gezielte ID-Abfrage ein, a2bacbb4 den Abrechnungskandidaten mit Schutzmerkmal, 05dda3b9 OpenWork. OpenWork 9–24 verdichtet auch Flows, SettlementCandidate 3–12 schließt sie aus. Bei Wiedervorlage bleibt die Arbeit geschützt, die Timerprüfung läuft weiter (SettlePreviousPartialOccurrences 53–66). Beide Formen sinnvoll.
- C. CompletionArchitectureTest 81–92, 115–123 prüft Ernte und Wiederöffnung, CompletionRoomTest 489–519 einmaligen Übertrag. OccurrenceDao.updateOccurrenceState 15–16 schreibt nur Zustand und Datum. Ein JVM-Vergleich der fünf Kopien könnte verlorene Herkunft im Speicher erkennen.

### M9 · Satzfortschritt

- A. RepetitionProgress 38–50, 88–109 und OccurrenceStep 42–53, 128–151 kopieren die Satzliste bei Eingabe oder Korrektur dreimal. Den geprüften unveränderlichen Fortschritt direkt zu übernehmen spart eine Kopie und erneute Prüfung. Validierung beim Lesen, Herkunft, Combo- und Flow-ID erhalten.
- B. RepetitionProgress 11–14 nennt seit f96b8b08 „complete remaining“ für Abschluss ohne Ergebnisse. „Rest erledigen“ ergänzt Planwerte (OccurrenceCompletionService 74–95, CompletionBatch 55–56), „Für heute abschließen“ bewahrt Teilwerte (StepExecutionService 75–82, OccurrenceStep 94–99). Verweis auf produktziele.md 14–15 vermeidet Widersprüche.
- C. RepetitionProgressTest 31–53 prüft die Eingabegrenze nur für Zahlen. record und correct nehmen auch SetResult.restore(1200) an (SetResult 13–29, RepetitionProgress 88–113). Ist-Verhalten je Objektpfad im JVM-Test festhalten. Kein UI-Fehler belegt. Altwerte beim Lesen und Ergänzen bewahren (CompletionRoomTest 136–153).

### M10 · Ablaufgraph

- A. FlowEditorViewModel 211 → FlowEditorDraft 97–111, 135–140 → FlowTileGraph 27–49, 149–160, 209–218. Bei nicht leerem Graphen baut appendStep dreimal die Topologie samt Sortierung auf. Eine explizite Position kann danach noch eine Neuordnung auslösen (ViewModel 214). Alle offenen Enden in Kachelreihenfolge anzubinden und den Entwurf direkt zu erzeugen spart zwei Aufbauten und die erneute Schrittzuordnung. Unverbundenes add für Import und Tests erhalten. Überschneidung mit #663 beachten.
- B. FlowDelayPolicy 5 beschreibt eine Kantenwartezeit. Seit 06cd96b8b kann auch der letzte Knoten warten (FlowGraphDefinition 11, 39–54, FlowGraphExecution 109–128). Kommentar präzisieren.
- C. FlowTileGraphTest 83–91 prüft Enden und Starts. Vollständige Kantenfolge und unveränderter Ausgangsgraph nach append wären im selben JVM-Test prüfbar. FlowGraphExecutionTest 86–98, 289–300 schützt Schlusswartezeit und einmalige Abholung.

### M11 · Startangebot und Laufübersicht

- A. FlowCandidate 16–30 und FlowTaskSheetPlacement 25–30 trennen Fälligkeit und verschiebbaren Platz. LoadGraphFlowSheets 196–199 zerlegt FlowStart 5–15 für FlowTaskSheet.Entry.candidate 37–40 in Vorlage und Wartezeit. Das gemeinsame Startangebot als Argument hält beides zusammen, ohne Kapazität zu reservieren oder den Graphen früher einzufrieren.
- B. architecture-map.md 105–108 erklärt Einfrieren und Vorschau. Die gemeinsame Lesestrecke aus 29105e60 zeigen LoadFlowRuns 18–19, LoadGraphFlowSheets 32 und RoomFlowGraphRunRepository ab 34. FlowRunDao 25–37 filtert sichtbare Läufe, FlowRunSummary 75–93 leitet Aktionen, Abholung und Frist ab. Monitor und Tagesansicht sparen das Laden des Graphen.
- C. GraphPersistenceContractTest 68–112, 588–606 vergleicht Übersicht und Graph bei einer Frist je Lauf. Bei parallelen Zweigen in 419–429 könnte ein Vergleich mit visibleRuns() erkennen, wenn FlowRunSummary 86–93 den ersten statt des frühesten Termins übernimmt.

### M12 · Laufzustand und Übergang

- A. FlowGraphExecution 235–238 kopiert alle Schritte bei copy() in eine Liste. FlowGraphRun 33–59 iteriert sie nur und baut einen eigenen unveränderlichen Index. `Collection<Step>` und steps.values() könnten diese Zwischenkopie sparen. Reihenfolge, Prüfungen und defensive Kopie der Bindungen erhalten.
- B. architecture-map.md 105–108, FlowGraphRunRecord 6–30 und FlowResourceState 3–9 trennen Lauf, Platz und Belegung. Seit f123be9c genügt in FlowGraphRun 124–132 die Kontrolle direkter Nachfolger dank Vorgängerprüfung 55–59. Das spart einen Teilgraphen.
- C. FlowGraphExecutionTest 24–44 senkt beim Rücksprung alreadyPaidTau und setzt zugleich collected zurück. Jede Sperre in FlowRunTransition 24 könnte einzeln entfallen. Zwei getrennte JVM-Fälle würden beide Fehler unterscheiden. GraphPersistenceContractTest 172–184 schützt den Room-Rollback bei konkurrierender Zahlung.

### M13 · Combo und Rücknahme

- A. ComboProgress 39–50 begrenzt Änderung und Rücknahme zweimal auf 0 bis Integer.MAX_VALUE. Eine gemeinsame Begrenzung mit long verhindert abweichende Regeln. Keine Negation im int. Tatsächlich angewandtes Delta und Buchungsdatum erhalten (RewardAccounting 88–95, 191–195).
- B. ADR-024 47–48 beschreibt seit b3fa628a die Benutzerregel pauschal. Der explizite Bedingungsabschluss nutzt den Standardgewinn 2 (ComboPolicy 5, 20–22, RewardAccounting 202–204, RewardCalculator 18). Ein Verweis auf ADR-010 104–105 verhindert falsche Angleichung.
- C. ComboRulesTest 15–27, 47–52, ComboDecayRoomTest 138–171 und XpComboRobolectricTest 301–324, 369–409 schützen unter anderem Nullgrenze, Tagesbelege, XP-Überlauf und normales Undo. Eine JVM-Probe ab MAX_VALUE−1 mit +2, angewandt +1 und Rücknahme samt Datum würde die obere Combo-Grenze sichern.

### M14 · Buchungen und Quittungen

- A. RewardAccounting 142–159, 191–195 erzeugt beim Sammelabschluss pro Buchung eine Quittung samt Listenkopie und Summierung (RewardReceipt 17–46), um nur die Buchung weiterzureichen. Direkte Sammlung spart Zwischenobjekte. Reihenfolge, Nullfälle, Einzelquittungen und zielbezogene Summen erhalten (OccurrenceCompletionService 90–99).
- B. ADR-010 90–96, 107–111 ordnet die Stornoerkennung noch RewardLedger zu und nennt zwei Abfragen. a2bacbb43b reduzierte auf eine Abfrage plus eigene Buchungen, aabc8552af ersetzte die Vollauswertung durch Salden (RewardLedger 9–31, 47–57, RoomRewardRepository 207–232). RewardDao 68–73, 140–162 prüft Stornos in SQL. Ein Verweis auf den aktuellen Test verhindert falsche Prüfvorgaben. #641 berührt die ADR.
- C. XpComboRobolectricTest 341–366, 515–529 sichert Abfragezahl, Buchungszahl, gemeinsame ID und Kopf-XP. Eine JVM-Probe zu RewardReceipt 23–27, 38–46 könnte fehlende Ablehnung gemischter IDs und irrtümlich mitgezählte Gefäß-Kombopunkte erkennen.

### M15 · Tageskarten

- A. TodayQueue 152–154 kopiert für zurückgestellte Schritte die ganze Liste und filtert sie. DashboardTask 32–45 kopiert das Ergebnis erneut. Einmaliges Filtern in eine intern erzeugte, unveränderlich veröffentlichte Liste spart die Zwischenkopie. Externe Eingaben weiter defensiv kopieren und Original für „Alle“ bewahren.
- B. 2557303a trennte offene Karten und Netto-XP im Verlauf. DashboardRow 7–13, 25–43 und LoadDashboard 104–118 ordnen bei Gleichstand nach Katalograng, die Grundfolge des Tages zuletzt nach Identität. Gespeicherte Einträge folgen Position und Schlüssel, Rückkehrer kommen ans Abschnittsende (TodayQueue 265–300, today-placement-actions.md 46–53). Unterschiedliche Endkriterien erklären und erhalten. Die UI überspringt Archivzeilen ohne Ausführung (DashboardProjection 68–72).
- C. DashboardRewardProjectionTest 108–154 zählt Formatierungen und prüft sieben von acht sichtbaren Schritten, TodayPlacementRoomTest 589–619, 682–683 die volle XP-Basis. Ein JVM-Fall für nachträgliche Listenänderung, unverändertes Original und leere gefilterte Routine samt Salden und Rückstand würde die Kopiergrenze schützen.

### U1 · Aufrufgruppen und Buchungstag

- A. MoveTodayItem 16–26, 34–44 wiederholt dreimal die Tagesbindung aus DatedCommands 22–24. Wiederverwendung spart die getrennte Pflege von Uhr und Transaktion. MaterializeDueOccurrences 88–98 braucht beide Tagesprüfungen um die Abrechnung.
- B. #587 erklärt den gemeinsamen Buchungstag. DatedCommands 9–12 trennt ihn von laufenden Fristen. ApplicationUseCaseComposition 56–62 spricht von vier Gruppen. Es gibt drei Gruppenfelder, zusätzlich die Fabrik currentDay() in 155–159. Der Transaktionszugang ist keine Aufrufgruppe. Die Gruppen direkt benennen spart eine missverständliche Zählung.
- C. GraphFlowRuntimePersistenceTest 64–87 prüft die Uhr innerhalb der Transaktion beim Start. Für die Variante mit Besitzer prüfen 89–103 und CompletionRoomTest 79–118 den Tag. Ein JVM-Test mit protokollierendem TransactionRunner könnte falsche Besitzer-ID oder Uhrzugriff vor Transaktionseintritt erkennen (DatedCommands 26–28, TransactionRunner 29–33).

### U2 · Katalog und Verlauf

- A. LoadTaskHistory 96–120 führt Namen und Zähler je Schrittbesitzer in zwei Maps. Ein gemeinsamer Eintrag spart den zweiten Index und die Zuordnung beim Ausgeben. Reihenfolge des ersten Auftretens und letzten vorhandenen Namen je Zeitraum bewahren.
- B. #401 erklärt die drei Mengenabfragen in LoadTaskCatalog 31–32, #651 den Rückblick (produktziele.md 46–49). LoadTaskHistory.Reader 16–18 lässt die für den Namen maßgebliche Reihenfolge offen. Den aufsteigenden Verlauf aus RewardDao 29–30 dort festhalten, damit andere Leser denselben Namen liefern.
- C. TaskCatalogScaleTest 29–66 prüft drei SELECTs für 1.200 Aufgaben, LoadTaskCatalogTest 15–33 die Teilsortierung. TaskEditorSheetTest 123–138 prüft „Alt“ → „Neu“, TaskEditorFeatureRobolectricTest 64–86 Teilfortschritt und gelöschte Vorlage. Ein weiterer Eintrag mit null als Name nach „Neu“ könnte im JVM-Fall ein Überschreiben des letzten Namens erkennen.

### U3 · Definitionen speichern

- A. TaskTemplates 23–33, 47 sammelt bei Änderungen über edit alle aufgelösten Vorlagen. TaskDefinitions 173–174 verwirft die Liste, SaveFlowGraph 77–85 benötigt sie für die Zuordnung. Bei ausschließlich vorhandenen IDs (50–51) genügt der Entwurf selbst. Neue IDs beim Flow-Edit in der richtigen Reihenfolge zurückgeben. Eine Listenkopie entfiele.
- B. Seit 118797c5 bündelt TaskDefinitions 129–154 auch Löschungen samt Timererfassung. Die Unabhängigkeit der Ausführungen in DefinitionCatalog 14–17 auf Bearbeitungen eingrenzen. CatalogDao 98 löscht über OccurrenceEntity 12–14 kaskadierend. Belege bleiben erhalten (TaskWriteReceipts 6–11).
- C. TaskEditorFeatureRobolectricTest 89–108 schützt seit fd243409 unveränderte Vorlagen und neue IDs. Eine Kollision mit der im selben Edit entfernten ID erzwingt er nicht. Im Room-Test zusätzlich den Titel ändern (TaskDefinitions 166 vor 174), diese ID vorgeben und nach dem Fehler alten Titel und Vorlagen prüfen. So fällt vertauschtes Einfügen und Löschen auf (TaskTemplates 43–46).

### U4 · Vorschlag bestätigen

- A. LoadTaskCatalog 45–60 sortiert auch zur Bestätigung. LoadAgentTaskCatalog 28–32 verwirft die Reihenfolge im ID-Index, ApplyAgentTaskChangeSet 46–72 folgt dem Vorschlag. Bei höchstens 100 Operationen kein eigener Lesepfad gerechtfertigt. Geprüfte Zeilen wie seit fd24340994 wiederverwenden.
- B. architecture-map.md 58 verweist für die gemeinsame Chat-Transaktion auf AgentTaskIntegrationRobolectricTest. Dieser ruft den Fachbefehl direkt auf (188–195). SecretaryViewModelRobolectricTest 351–366, 813–814 belegt Rollback und Wiederholung in SecretaryConversation 261–297 samt Beleg seit 65cc9ab6b5. Die getrennten Einstiege in 181–182 stimmen.
- C. AgentTaskIntegrationRobolectricTest 233–304 schützt veraltete Fingerabdrücke, Rollback, Wiederholung und Lesezahl. Vor dem ersten Schreiben fehlen dort getrennte Fälle für fehlendes Ziel (STALE) und Ablaufaufgabe (REJECTED) in ApplyAgentTaskChangeSet 57–73. Jeweils eine gültige Änderung voranstellen und mit RoomTrace auch Schreibversuche für Aufgaben und Belege ausschließen. Die Archivprüfung gilt nur für UPDATE. DELETE-Verhalten bewahren.

### U5 · Platzierungen und offene Ränge

- A. ScheduleCatalog 8–12 beschränkt Änderungen auf bestehende Plätze. ScheduleExecutions 23–40 bündelt platzierte Rückstände je Aufgabe und erhält Einzel-IDs für den Rest. MoveScheduleEntry 62–87 korrigiert so auch bei Wiederholung nur abweichende Ränge. Keine Änderung erforderlich.
- B. 42366fe5 trennte die Katalogschreibrechte, b4992d9b bündelte offene Ränge. ScheduleExecutions 10–11 ist präziser als REJECTED_TODAY_SLOT_OCCUPIED (ScheduleMoveResult 8). Auch ein abgeschlossenes Ziel am Plandatum der ältesten offenen Nicht-Flow-Quelle blockiert (OccurrenceDao 29–33). Den Vertrag dort belassen.
- C. TaskManagementFeatureRobolectricTest 148–215 prüft 1.100 Rückstände, Schreibzahl, Konflikt, Restfolge und Rollback. Bei Abweichung ist stets das Minimum falsch. Nach Normalisierung nur old-1 auf 3 setzen, übrige Ränge und Soll 2. Beim erneuten Verschieben erst ein UPDATE, dann keines erwarten. So fällt ein fehlender Maximalvergleich auf. Das JVM-Double liefert je Zeile gleiche Grenzwerte (MoveScheduleEntryTest 218–229).

### U6 · Schritttransfer

- A. StepTransferRepository 9–16 und StepRewardTransfer 5–8 halten Reihenfolge und Kontenzugriff getrennt. TransferTaskSteps 28–30, 47–49, 65–80 koordiniert beide atomar. Beibehalten, damit weder Salden noch Buchungsherkunft überschrieben werden (RewardDao 57–60).
- B. 45235fb3 begrenzte den Kontozugriff. Bei placements fehlt die Zusage „je Aufgabe nach Position“ (StepTransferRepository 12, StepTransferDao 19–20). Sie erklärt, weshalb StepTransferPlan 55–62, 90–95 ungeordnete Eingaben ablehnt.
- C. TaskManagementFeatureRobolectricTest 746–766 prüft Rollback, 645–671 beim Tausch nur die linke Buchung. Im selben Test beide Schritte buchen und beide Konten, Herkunft und wirksames Ziel prüfen. So fällt auch ein fehlender Rücktransfer (TransferTaskSteps 74, 78) ohne weiteren Room-Aufbau auf.

### U7 · Schritte am aktuellen Tag

- A. StepEditRepository 16–26 und RoomStepEditRepository 35–38 reichen die ganze Vorlage weiter. RemoveTodayStep 28–35 braucht aus der Vorlage nur id und taskId, außerdem stepId, occurrenceId und die Schutzmerkmale started und hasRun. Eine schmalere Abfrage (StepEditDao 39–52) würde die Validierung in TaskEntityMapper 81–86 und TaskStepTemplate 24–27 umgehen. Bis zum Nachweis gleichen Fehlerverhaltens beibehalten.
- B. Seit e4b137b9 beschreiben ADR-040 59–80 und today-placement-actions.md 26–34 denselben Auftrag samt Beleg und Wiederholung. Ein Verweis auf den ADR spart Doppelpflege. Die getrennten Reihenfolgen beim Entfernen bleiben im Positionsvertrag 35–44 (dcfd2d2e).
- C. TodayActionIntegrationRobolectricTest 1022–1040 schützt das Entfernen bei done. StepQuickEditRobolectricTest 175–191 prüft Timer beim Bearbeiten. Im Timerfall zusätzlich beim Löschen PROTECTED und unveränderte Vorlage, Ausführung und Sitzung prüfen. So fällt fehlender Timerschutz ohne weiteren DB-Aufbau auf.

### U8 · Fälligkeiten und Tagesplanung

- A. DueDatePlanner 112–120 erzeugt selbst ohne Vorlagen je Datum mit freien Plätzen eine gemeinsame Liste samt Hülle, bei normalen COLLAPSE-Aufgaben zweimal (OccurrencePlanner 75–89). Eine unveränderliche leere Liste spart diese Objekte. Seit 53d2d15e begrenzt der erneute Durchlauf den Speicherbedarf. Schrittlose Termine und datierte Pflichten erhalten.
- B. OccurrenceReader 26–27 verschweigt die Speicherreihenfolge bei Gleichstand. 05dda3b9 verdichtete die Abfrage und sicherte die bestehende Regel per Test. Ein Hinweis auf OccurrenceDao 100–118 und OccurrenceRollover 50–58 schützt davor, durch Umsortieren die falsche Ausführung als verpasst zu markieren (UseCaseRobolectricTest 713–729).
- C. DuePlanningTest 17–35 und UseCaseRobolectricTest 793–804 prüfen Restzahl und fehlenden Anker getrennt. Ein JVM-Fall mit erschöpfter Restzahl, fehlendem Anker und fehlschlagendem Vorlagenabruf würde unnötiges Laden oder Ablehnen erkennen (DueDatePlanner 25–28, 86–89, 104–105).

### U9 · Übertrag und Schrittkopien

- A. OccurrencePlanner 128–131 übergibt die Herkunft separat an StepSnapshotFactory 26–33. RoomExecutionStepRepository 79–87 gruppiert nach occurrenceId (OccurrenceStep 196–201). source.occurrenceId spart den Parameter und verhindert widersprüchliche Angaben. Unmittelbaren Vorgänger, Satzwerte, Combo-ID und Laufschritt-ID erhalten.
- B. a7561b52 ergänzte das Anhängen bei Wiedervorlage (ADR-003 21–25, OccurrenceRollover 61–69). ADR-003 62–64 kündigt die Speicherung der Herkunft noch an. Ein Verweis auf TaskEntityMapper 108–126 klärt, dass beide Richtungen bestehen.
- C. CompletionRoomTest 316–336 prüft einmaligen Übertrag, FlowOccurrenceIdentityTest 23–35 Satzwert und Laufschritt-ID. Ein zweiter Übertrag im JVM-Test könnte erkennen, wenn statt des direkten Vorgängers die erste Ausführung als Herkunft stehen bleibt.

### U10 · Startkandidaten

- A. MaterializeDueOccurrences 132–142 ruft insert für jeden Flow auf. FlowCandidatePlan 36–45 legt auch ohne ausgewählten Start ein EnumSet an. Bei fehlendem Listeneintrag sofort false zurückgeben spart die leere Platzverwaltung. Kalenderfortschritt unabhängig fortschreiben.
- B. Seit f6e72e51 trennt die Planung Angebote vom Lauf. FlowOfferRepository 9–17 und GraphFlowRuntime 47–68 entsprechen architecture-map.md 105–108. FlowCandidatePlan 16–22, 37 gruppiert ohne Aufgaben-ID, weil TaskStepEntity 11–13 Schritt-IDs global sichert. Kurzer Verweis erklärt die Abweichung vom Dreierschlüssel in FlowCandidateEntity 12–13.
- C. GraphFlowRuntimePersistenceTest 224–247 findet die freie Quelle im ersten Block, 353–359 prüft große Listen direkt in Room. Ein JVM-Fall mit 512 gestarteten Quellen derselben Wurzel im selben Slot und freier 513. Quelle erkennt einen verlorenen Restblock (FlowCandidatePlan 25–39). Quellschlüssel, genau einen Kandidaten und Blattplatz prüfen. #663 berührt die Room-Tests.

### U11 · Dashboard und Verlauf

- A. DashboardSelection 16, 52, 65, 70–72 kopiert alle Kartenbesitzer für LoadDashboard 84–90. Ein lokales Set für Karten, Schritte und Ablaufblätter spart die Kopie. Auch zusätzliche Ausführungen und fortlaufende Bedingungen berücksichtigen.
- B. 0742b6d4 trennte Ablaufangebote von gewöhnlichen Schritten, 2557303a die Netto-XP im Verlauf. LoadDashboard 58–68, 82–93, 104–108 liest offene Kartendetails und gesonderte Verlaufs-XP. architecture-map.md 91–102 beschreibt die Lesegrenze zutreffend. Keine zweite Abfragebeschreibung nötig.
- C. UseCaseRobolectricTest 1369–1390 schützt die Flow-Sperre beim Tagesende mit COLLAPSE. Eine Gegenprobe mit heute geernteter SCHEDULED-Ausführung samt Schritten, aktiver Buchung und offenem FLOW_STEP derselben Aufgabe im gleichen Slot würde eine zu breite Sperre in Anzeige oder Undo erkennen (DashboardSelection 87–94, UndoQueueConflict 13–19, OccurrenceDao 35–42). undoAvailable und nach Undo OPEN prüfen (OccurrenceCompletionService 273–292).

### U12 · Tagesfolge, Agenda und Fokus

- A. LoadTodayQueue 49–64 baut auch beim Wiederanzeigen für jedes Flow-Blatt sämtliche Aktions-IDs auf (FlowAgenda 54–59). TodayQueue 77–78 kopiert sie, 201–210 nutzt nur Positionen und Schlüssel. Bei RESTORE (MoveTodayItem 45–49) entfallen sie. Sonst für sichtbare Blätter mit einzelnen zurückgestellten Schritten hasHeldSteps mit typisiertem Blattschlüssel prüfen. needsOpenSteps setzt OCCURRENCE voraus (DayResumptions 26–30). canDefer und Zielprüfung in LoadTodayQueue 25–30 erhalten.
- B. today-placement-actions.md 50–53 lässt den Assistenten aus. Seit 7ad28325 und c342e537 teilen Bewegung, Widget und Assistent die Auswahl. Ein Verweis auf LoadDashboard 62–68 und AgendaSelection 29–39 erklärt die unterschiedlichen Detailmengen und die Frist auch bei leerem Fokus.
- C. TodayPlacementRoomTest 356–389 prüft Schrittzugriffe bei zwei sichtbaren Aufgaben. Drei verschiedene normale Aufgaben-IDs würden über RoomTrace.bindings 76 und CatalogDao 95–96 zeigen, ob focus alle Aufgaben statt nur der ersten beiden lädt (AgendaSelection 34–50). Im selben Room-Test prüfbar.

### U13 · Tageskarten und Schritte verschieben

- A. MoveTodayStep 26–31 liest den Zielbesitzer vor der Schrittfolge, auch wenn sie das Ziel enthält (ExecutionStepDao 61–72). Zuerst die Folge samt erledigten Schritten laden. Nur bei darin fehlender, gesetzter Ziel-ID nachschlagen spart im Regelfall eine Abfrage. Fremdes Ziel, fehlendes Ziel und Anhängen weiter unterscheiden (TodayStepOrder 42–56).
- B. adc50922 trennte Planung und Speicherung. TodayPlacementRepository 11 spricht nur von Ausführungen. Auch fortlaufende Aufgaben ohne Vorkommen erhalten Plätze (LoadTodayQueue 84–87, TodayPlacementDao 73–74). Kommentar präzisieren, damit diese Plätze erhalten bleiben. Direkte Wiedervorlage schließt TASK aus (MoveTodayItem 23–29).
- C. StepExecutionReadTest 420–431 zählt Positions- und Detailabfragen, keine Besitzerabfragen. Den vorhandenen Room-Test um deren Anzahl sowie fehlendes und fremdes Ziel ohne Schreibzugriff ergänzen. TodayStepOrderTest 43–55 gibt die Zielzuordnung bereits vor.

### U14 · Schrittausführung

- A. StepExecutionService.advanceStepWithPlannedResult 156–188 liest bei vorhandenem Schritt für Abschluss oder Ablehnung Positionen und Status der Schrittfolge (ExecutionStepDao 70–72). TodayViewModel 488–490 nutzt nur den Beleg. Für diesen Aufrufer ließe sich eine Abfrage sparen. Offene IDs im Ergebnisvertrag und Umsortieren beim Teilsatz (187–188, 217–220) bewahren.
- B. architecture-map.md 161 verweist für Erfassung und Undo nur auf OccurrenceCompletionService. StepExecutionService 64–71, 89–116, 206–214 als Schritteinstieg ergänzen, damit die seit 509d5d53 atomare Satzpause auffindbar ist.
- C. TodayStepExecutionTest 136–142 prüft den einfachen Erfolgsfall. Bei offenem einfachem Schritt ohne repetitionProgress mit aktiver Originalbuchung lehnt StepCompletion 37–38 ab, StepExecutionService 169–172 meldet dennoch STEP_COMPLETED. Im bestehenden Room-Test Status, offene IDs und ausbleibende Doppelbuchung prüfen. Erreichbarkeit im Normalbetrieb ungeklärt.

### U15 · Abschluss und Rücknahme

- A. OccurrenceCompletionService 150–175 wiederholt in zwei Befehlen dieselben Basisbedingungen. Beim Tagesende zuerst das Datum innerhalb von DatedCommands 26–27 prüfen, dann wie beim Einsammeln nur für offene SCHEDULED die Aufgabe laden. Spart bei veralteter Bestätigung bis zu zwei Abfragen. Schritt- und Aufschubregeln getrennt lassen.
- B. 7e600728 trennte Einsammeln und Tagesende. ADR-003 59–61 nennt noch CompletionService und lässt die Modi offen. Verweis auf produktziele.md 13 und OccurrenceCompletionService 244–269 klärt die Grenze. STANDARD erlaubt offene Schritte bei positiver Basis, READY_ONLY nur übersprungene Restschritte, Aufschub sperrt beide. Die seit bac9bd70 gemeinsame Konfliktwahl entspricht ADR-003 34–42 (UndoQueueConflict 13–20, DashboardSelection 87–94, Dienst 273–283).
- C. CompletionRoomTest 446–487 prüft Wiederholung, Undo und Übertrag am gültigen Tag. Eine veraltete Bestätigung bei noch offener Routine mit Guthaben ergänzen. Unveränderten Zustand und Buchungen prüfen. Gezielte DAO-Lesezugriffe mit RoomTrace im UseCaseRobolectricTest 70–82, 1070–1104 zählen. CompletionRoomTest 54 hat keinen QueryCallback. Transaktion und Timerabgleich erhalten.

### U16 · Gebündelter Abschluss

- A. CompletionBatch 45–63 baut die Ergebnisliste frisch auf. CompletionSnapshot 21–30, 48–51 kopiert sie erneut. Die interne Liste direkt schreibgeschützt zu übernehmen spart eine Kopie je Ausführung. Besitzerprüfung und defensive Kopie fremder Listen erhalten.
- B. ADR-025 33–42 erklärt seit 97e785a4 die Ausnahme für heutige Buchungen bei ACCUMULATE gegenüber COLLAPSE. Verweis auf SettlementCandidate 3–12 ergänzt die vorgelagerte Wiedervorlage. Sie schützt Arbeit, die Timerprüfung bleibt aktiv (SettlePreviousPartialOccurrences 53–80).
- C. UseCaseRobolectricTest 1207–1262 schützt konstante Lesezahl und Rollback. CompletionArchitectureTest 81–93, 115–124 prüft gültige Übergänge. JVM-Negativfälle für fremde Schritte, Abschluss geschlossener Ausführungen und Wiederöffnung von MISSED würden gelockerte Sperren erkennen (CompletionStateMachine 11–44).

### U17 · Abrechnung und Terminbindung

- A. RewardAccounting 168–180 berechnet bei eingefrorenem Mengenplan frische XP und liest die aktuelle Gewinnregel, obwohl beide Werte entfallen (RewardCalculator 22–24, RewardPolicy 19–23). Berechnung nur bei fehlendem Plan spart Arbeit. Der Wegfall von policies.current() würde aber die Fehlerprotokollierung bei ungültigem Trigger ändern (UiPreferences 84–98). Diesen Zugriff deshalb erhalten. Korrektur auf null und gebuchtes Kombodelta erhalten.
- B. Seit 477c5f4bc und 2f4ca872c bindet ComboObligationResolver 34–55 Fortsetzungen an den Ursprung. Nur COLLAPSE löst zusätzlich die Slotgruppe, Undo öffnet nur direkt an Ursprung und Besitzer gebundene Pflichten mit resolvedOn am Tag der Gegenbuchung (RewardRepository 18–24, RewardDao 239–241, RewardAccounting 88–95). Ein Verweis in ADR-024 20–22, 70–71, 79–82 schützt vor fälschlich symmetrischem Undo.
- C. XpComboRobolectricTest 196–247 prüft lange Ketten durch die Aktion, defekte nur am Repository. Im vorhandenen Room-Fall eine defekte Fortsetzung bestätigen und auf null korrigieren. Nach beiden Aktionen jeweils getrennt prüfen. Unveränderte Pflichten und korrekte XP-Differenzen würden einen falschen Ersatztermin oder ausgelassene Buchungen aufdecken.

### U18 · Combo-Verfall

- A. ApplyComboDecay 48–55 liest die Richtlinie auch ohne überfällige Pflicht. Nach dem Leerabbruch entfielen drei Einstellungszugriffe (UiPreferences 84–98). Lesezeitpunkt und Fehlerprotokollierung ändern sich dabei, kein gemessener Engpass.
- B. ADR-024 34–35, 54–56 nennt die Auslöser, lässt deren Zeitgrenzen offen. Verweis auf ApplyComboDecay 94–117 verhindert Missverständnisse beim Übertrag. Seit 78f5491e genügen für die Terminabfrage die ersten offenen Slots und Belegzeiträume. Bei Lücken kommen Einzeltage hinzu (RoomDecayPeriods 52–62), bei positivem Abzug betroffene Konten (ApplyComboDecay 61–66).
- C. ComboDecayRoomTest 104–194 schützt Regelwechsel, Nullbelege, Wiederholung und Rollback mit Abzug 0/1. Ein Fall mit 2 Punkten und Abzug 3 würde einen fest verdrahteten Einpunktabzug und ein falsches Buchungsdelta erkennen (ApplyComboDecay 76–87, erwartet −2).

### U19 · Ablauf und Kapazitäten speichern

- A. SaveFlowGraph 44–56, 65–77 und TaskTemplates 24–46 indexieren dieselben Vorlagen zweimal. Ein gemeinsamer geordneter Index spart je Bearbeitung einen Durchlauf und eine Map. Live-Notizen, Vorgaben, Fehler mit Schritt-ID und Löschreihenfolge erhalten. Überschneidung mit #663.
- B. architecture-map.md 55, 171 und CapacityCatalog 8–13 passen zu 9641ab1db. LoadFlowGraph 22–29 liest den ganzen Katalog, FlowCapacityEdit 13–45 beim Speichern nur benötigte IDs und neu beanspruchte Namen. RoomCapacityCatalog 48–67 ermöglicht atomaren Namenstausch. Keine Änderung erforderlich.
- C. FlowGraphEditorPersistenceTest 362–377 prüft geänderte Live-Kapazität bei weiterhin ausreichendem Platz. GraphFlowRuntimePersistenceTest 625–665 prüft bei zwei Einheiten bereits die Absenkung von zwei auf eins, den Schlüssel der zweiten Bindung und den Titel-Rollback. Mit explizitem frischem Schlüssel speichern und dort zusätzlich den fehlenden Beleg prüfen (SaveFlowGraph 24–36, 104–109).

### U20 · Laufübergänge und Kapazität

- A. FlowCapacity 53–63 zählt bei Änderungen sämtliche Bindungen zweimal. GraphFlowRuntime 184–190 hat die geprüften Änderungen bereits (FlowRunTransition 57–71). Nur Belegungswechsel nachzuführen spart beide Durchläufe. Freigaben vor Zugängen verrechnen, Überlaufprüfung und erneute Runde erhalten.
- B. CapacityReader 7–9 liefert aktuelle Grenzen. f61f668a begrenzt die Ausführungsabfrage auf relevante IDs, 29105e60 bewahrt die getrennte Vorschauzählung (FlowCapacity 24–38, FlowRunDao 101–107). Die Vorschau zählt auch unsichtbare aktive Läufe, die Ausführung zusätzlich verbliebene Belegungen beendeter Läufe. Ein Verweis auf GraphPersistenceContractTest 392–415 schützt vor falscher Vereinheitlichung.
- C. GraphFlowRuntimePersistenceTest 750–807 prüft Wiederbelegung und spätere Freigabe. Ein JVM-Fall könnte von zwei Bindungen auf A eine erhalten, eine freigeben und auf B reservieren. Folgeläufe müssen genau eine freie Einheit auf A und Belegung auf B vorfinden. Ein Tausch nur auf A ließe auch bei fehlender Aktualisierung den Saldo gleich (FlowCapacity 41–63).

### U21 · Ablauf starten und fortsetzen

- A. ActivateReadyFlows 4–12 bindet zwei Methoden desselben GraphFlowRuntime. Eine Laufzeitreferenz spart beide Supplier. Aktivierung und Fristabfrage getrennt lassen (GraphFlowRuntime 160–161), auch ohne Änderung neu planen (CurrentDayPreparation 79–82).
- B. architecture-map.md 105–108, 173 und e07a03b5 erklären, warum GraphFlowRuntime 47–71, 76–99 den frisch angelegten bzw. geladenen Lauf bis zur Quittung weiterverwendet. Das spart erneute Graphabfragen. Keine weitere Dokumentation nötig.
- C. GraphFlowRuntimePersistenceTest 954–969 prüft die Sofortzahlung direkt, 1152–1153 und 1248–1260 die Startstatus. Ein Durchlauf des ersten Falls über StartFlowCandidate 8–15 würde auch einen verlorenen Beleg für TodayViewModel 423–426 erkennen, falls versehentlich started(runId) statt started(runId, reward) verwendet wird (StartFlowCandidateResult 25–30).

### U22 · Ausführungsnummern und Angebote

- A. FlowCandidatePlan 47–53 multipliziert den Rang mit einer Milliarde, FlowOccurrences 51–56, 129–137 teilt für den Ersatzrang durch denselben Wert. Eine gemeinsame Konstante verhindert abweichende Umrechnungen. Gespeicherter Blattplatz hat Vorrang, Begrenzung auf Integer.MAX_VALUE erhalten.
- B. ADR-033 66–69, 85–87 trennt Blatt und interne FLOW_STEP-Ausführung. Seit e07a03b5 verwaltet FlowOccurrences die Angebote, seit 6c8ba3ec reserviert FlowGraphRunRepository 30–53 die Nummern gebündelt. Ein Hinweis bei Allocation auf mögliche Lücken durch Altschlüssel erklärt die Sequenzliste (FlowExecutionAllocator 26–38).
- C. GraphFlowRuntimePersistenceTest 338–352 schützt den gespeicherten Rang, 405–455 Stapelzugriffe und Rollback. 64–86 prüft beim Start ohne Platz nur dessen Datum. Ein Kandidat mit queueOrder = 2_000_000_123L und erwartetem Rang 2 für Blatt und Vorkommen würde einen konstanten Ersatzrang entlarven. Testdatei auch in #663.

### U23 · Laufübersicht, Blätter und Agenda

- A. LoadGraphFlowSheets 184–205 hängt je Blatt erst Laufaktionen, dann Starts in zugesicherter Reihenfolge an (FlowRunReader 10–11, FlowSheetReader 17–18). FlowRunDao 34–37, 52 und FlowOfferDao 30, 51 ordnen bereits. Die erneute Sortierung 203–204 entfiele, wenn auch die Reihenfolge bei Gleichständen stabil bleibt.
- B. Seit 29105e60 teilen Monitor und Dashboard die Laufübersicht (LoadFlowRuns 18–19, LoadGraphFlowSheets 32). Die kompakte Agenda liest Zeilen, die Vorschau berücksichtigt auch verdeckte Belegung ohne Reservierung (77–94, 120–129, FlowCapacity 24–28). Das entspricht architecture-map.md 99–108 und spart Graphzugriffe.
- C. GraphFlowRuntimePersistenceTest 675–679, 1657–1683, 1788–1794 prüft Starts und Läufe getrennt mit steigenden Rängen. 1677–1682 übernimmt die Dashboard-Reihenfolge als Soll. Gegenprobe mit drei ranggleichen Starts b und a zum Zeitpunkt 2, z zum Zeitpunkt 1. In Dashboard, Agenda und Fokus trotz höherer Rangzahl zuerst die Laufaktion erwarten, dann z, a, b. Damit fallen gemeinsame Fehler bei Vorrang, Zeit und ID auf.

### D1 · Modulbau

- A. core-domain/build.gradle.kts 1–17 und today-core/build.gradle.kts 1–18 unterscheiden sich nur im API-Export. Für zwei kurze Dateien kein klarer Gewinn durch zusätzliche Buildlogik.
- B. architecture-map.md 43–46 entspricht der Modultrennung seit a419524a. Seit e378243e nutzen Domain und App gemeinsame Testdaten (CompletionArchitectureTest 84, TodayStepExecutionTest 157–164, app/build.gradle.kts 255–256).
- C. build.gradle.kts 17–51 prüft beim Test Produktionsabhängigkeiten und API. test_quality_runners.py 36, 59–75 zählt Aufrufe. verify.yml 140–149 sammelt alle Module gemeinsam. Eine fehlende Domain-XML fiele bei vorhandenen App-Ergebnissen im Upload nicht auf. Ergebnis je Modul prüfen.

### D2 · Ortszeit und Fristen

- A. AppContainer 112, 159–160 reicht dieselbe dynamische Zone zweimal zum Kalender. SystemClock 26–27 bestimmt damit die Ortszeit, CalendarRepository 131–143 liest die Zone erneut. Ein Wechsel dazwischen kann Tag und Abfragefenster verschiedener Zonen koppeln. Eine gemeinsame zonierte Zeit pro Cacheprüfung spart den zweiten Zugriff. Die Nachprüfung nach dem Lesen (152–153) bleibt nötig.
- B. #587 und DatedCommands 9–12 erklären den festen Buchungstag bei laufenden Fristen (GraphFlowRuntime 57, 70). „Monotonic-enough“ in MomentSource 3 suggeriert Schutz vor Rücksprüngen, den System.currentTimeMillis() (SystemMomentSource 4) nicht bietet. Als verstellbare Systemzeit in EpochMillis benennen.
- C. GraphFlowRuntimePersistenceTest 64–103 prüft mit MidnightClock 14 den Buchungstag. CalendarIntegrationRobolectricTest 359–386 schützt Rücksprung und Tageslängen mit fester Zone. Bei wechselnder Zone und festem Zeitpunkt nahe Mitternacht jedes abgefragte Fenster erfassen, da die Nachprüfung das erste Ergebnis verwerfen kann. EnvironmentInvalidationSourcesTest 169–190 zählt Zonenlesungen nur für ClockSnapshot.

### D3 · Transaktionen und Timer

- A. Die Schleifen in TransactionRunner 18–26 sind Rückfallpfade. RoomTransactionRunner 49–59 bündelt die Abfragen über RoomIdQueries 34–50. Einzelmeldungen würden je ID eine Abfrage auslösen. Beibehalten.
- B. Seit 118797c5 beschreibt Z. 23 nur Löschungen (TaskDefinitions 136, 152–153). MaterializeDueOccurrences 155–159 erfasst auch vor Archivierung. Beide Fälle nennen, damit die Timererfassung beim Archivieren erkennbar bleibt.
- C. UseCaseRobolectricTest 242–244 prüft nur einen konstanten Rückgabewert. Z. 382–400 nutzt bereits das Ergebnis desselben Runners als Startschlüssel. Eine falsche Wurzel scheitert an GraphFlowRuntime 54 und dem Laufvergleich. Der Einzeltest samt Room-Aufbau (77–100) erscheint verzichtbar. TaskWritePathTest 306–318, 516–553 schützt Rollback und Alarmabgleich nach Commit.

### D4 · Kalenderregeln

- A. ScheduleCalculator 40–44, 59–65 berechnet dasselbe Wochentagsbit zweimal. Nach der Prüfung auf die leere Maske genügt in der Suche appliesOn(mask, candidate). Die Ausnahme für Aufgaben und die freie Tageswahl für Schritte bleiben erhalten.
- B. Seit ff427041 bleibt der Schrittanker bei Änderungen erhalten (TaskCalendar 14–15, 50–52, produktziele.md 41–43). Auch E12 hängt daran. TaskWeek 27–30, 55–59 nutzt dieselbe Schrittregel wie DueDatePlanner 35–37, 114–119.
- C. ScheduleCalculatorTest 30–35 prüft den Wechsel von Sonntag auf Mittwoch, DuePlanningTest 17–35 tägliche Termine. Als zusätzlichen JVM-Fall nur Montag zulassen und prüfen, ob firstDue am Montag und nextDue genau sieben Tage später liegen. Das erkennt einen übersprungenen Starttag oder eine zu kurze Suche (ScheduleCalculator 22–23, 36–38, 61).

### D5 · Planplätze und offene Ränge

- A. MoveScheduleEntry 47–56 lädt und sortiert vor der Aktivitätsprüfung bis zu zwei vollständige Slots (CatalogDao 113–114, TaskSchedule 31–49). findTask unmittelbar nach der Eintragsprüfung spart bei inaktiven Aufgaben diese Abfragen und den Indexaufbau. Vorrang vor der Duplikatprüfung erhalten.
- B. Seit 4849dd1c liegt die Quellwahl in der Verschiebetransaktion. Bei null gilt die erste Platzierung nach Slotrang (MoveScheduleEntry 35–42, TaskSchedule 22–25, 40–49, MoveScheduleEntryTest 88–101). Ein Hinweis an moveToEnd erklärt den Unterschied zur expliziten Eintrags-ID. DefinitionOrder 12–16, 39–53 dokumentiert die getrennte Stapelverarbeitung in TaskDefinitions 138–154, 175 bereits.
- C. MoveScheduleEntryTest 39–119 und TaskManagementFeatureRobolectricTest 80–105, 181–215 schützen Auswahl, Duplikat, Zielkonflikt und Rollback. Im JVM-Test je eine archivierte und eine bedingungserledigte Aufgabe mit bereits beplantem Ziel verschieben. REJECTED_INACTIVE_TASK und leere written prüfen, nach Vorziehen der Aktivitätsprüfung auch leere readSlots (144–145, 193–206, 218–220). Das erkennt vertauschte Ablehnungen und unnötige Slotabfragen ohne Room-Aufbau.

### D6 · Modellgrenzen und Katalog

- A. DomainModelTest 146–157 mischt leeren Titel, fehlenden Wochentag und Schrittmengen. Die ersten beiden Fälle passen zu 27–39 und 108–119. Nach geprüfter Regel gruppieren, damit Fehlschläge leichter zuzuordnen sind.
- B. f96b8b08 führte RepetitionProgressTest ein. D14 prüft dort 14–52 Grenz- und Altwerte direkt, DomainModelTest 121–144 zusätzlich über OccurrenceStep (M9) samt Abschluss. Diese Unterscheidung erklärt die Überschneidung. teststrategie.md 57–61 nennt den schnellen JVM-Einstieg.
- C. LoadTaskCatalogTest 15–41 schützt die Sortierung unveränderlicher Eingaben und verwirft Einzel- und Vollabfragen. Snapshot ignoriert IDs und liefert weder Schritte noch Plätze. Falsche IDs oder ausgelassene Nebenabfragen in LoadTaskCatalog 45–58 blieben grün. Ein JVM-Fall mit geprüften IDs und je einer zugeordneten Vorlage und Platzierung schließt die Lücke. TaskCatalogScaleTest 29–66 prüft seit #401 den Vollkatalog.

### D7 · Abschlussprojektion

- A. ScheduleProjector 15–20 prüft viermal dasselbe Erntedatum. Ein lokales hasHarvest verdeutlicht, wann das Datumspaar und der Abschlussmerker aus M1 erhalten bleiben. U16/CompletionBatch 82–89 lädt den Stand gebündelt aus R3 und schreibt über R1.
- B. Architekturkarte 91–95 erklärt den Erhalt der Historie nach Löschungen. Seit 94d098f7 vergleicht CatalogDao 31–37 alle fünf Abschlussfelder nullsicher. Ein zweiter Änderungsvergleich im Projektor würde diese Regel duplizieren.
- C. CompletionArchitectureTest 126–143 setzt Fälligkeit und Abschluss beide auf TODAY. Eine Übernahme des Abschlussdatums bliebe dort unbemerkt, Room schreibt den Kalender ohnehin nicht. Im JVM-Test auf morgen planen und nach Abschluss und Undo prüfen. CompletionRoomTest 194–236 schützt Schreibzahl und Archivwechsel. Für ONCE mit Ernte und weiterer offener Ausführung die Archivierung separat ausschließen (ScheduleProjector 15–16).

### D8 · Übertragung offener Schritte

- A. StepTransferPlan 97–104, 146–149, 172–174 validiert Positionen als Listenindizes, sucht den gefundenen Schritt beim Entfernen aus der Kopie erneut. remaining.remove(step.position) spart je betroffener Quelle die zweite lineare Suche.
- B. ADR-017 53–61 beschreibt die seit f79a9bed bei aufgabenübergreifenden Transfers begrenzte Nachsortierung korrekt, nennt aber alte Klassen und Repositories. Auf architecture-map 164 und TransferTaskSteps 15–25, 65–79 verweisen. So bleiben U6 und die getrennten Schreibwege R6/R8 auffindbar.
- C. TransferTaskStepsTest 61–76 prüft den vollständigen Abbruch bei Slotkonflikt, TaskManagementFeatureRobolectricTest 726–744 nur fehlerhafte Vorlagenränge. In einem reinen Plantest eine Lücke in offenen Schritten und eine doppelte Schritt-ID über zwei Ausführungen prüfen. Damit fällt der Wegfall von validOrders vor der Indexnutzung ohne Room-Aufbau auf.

### D9 · Schrittpositionen

- A. StepPositionCompaction 12–21 verwirft bei negativen oder nicht streng steigenden Positionen alle vorgemerkten Änderungen. Diese Regel für S3, R2 und R4 behalten. RoomExecutionStepRepository 149–155 kann nach dem Flow-Ausschluss alle geänderten IDs vor dem ersten Schreiben wie TodayStepPositionUpdate 8–12 auf null und leere Werte prüfen und dann die Indizes wie RoomStepTemplateRepository 69–72 direkt schreiben. Das spart eine zweite Liste und ein Objekt je Änderung.
- B. today-placement-actions.md 35–44 und #525 (dcfd2d2e) erklären getrennte Reihenfolgen nach Entfernen, Migration 37→38 und Verdichtung geschlossener Historie erst bei Undo. R2 als direkten Nutzer neben StepPositionMigration 55–57 und R4 ergänzt.
- C. CurrentUpgradeSmokeRoomTest 547–635, 674–779 schützt Altgruppen, Wiederöffnung und Undo, TodayActionIntegrationRobolectricTest 902–927, 999–1017 Löschung und Rollback. Endwerte zeigen unnötige Schreibzugriffe nicht. Ein JVM-Test [0,2,4] → [1,2], [0,2,2] → [] prüft Präfix und Abbruch an der Indexliste. Die Zahl der SQL-Schreibzugriffe bleibt offen.

### D10 · Verdeckte Schritte und Rückkehr

- A. TodayQueue 250–260 prüft für jede offene ID mit held und deferred dieselbe Menge zweimal (DayResumptions 49–52). Einmal deferred, sonst skipped prüfen spart den zweiten Zugriff. Nur übersprungene Schritte lassen normale Ausführungen einsammelbar, leere Flow-Blätter bleiben verborgen.
- B. Seit aee16d88 gruppiert TodayQueue 286–297 Rückkehrer nach Abschnitt. today-placement-actions.md 12–16, 46–48 beschreibt das Abschnittsende, lässt den leeren Zielabschnitt offen. Die Regel aus TodayQueue 158–166 ergänzen – hinter dem letzten niedrigeren Rang, sonst an den Anfang. Sie gilt auch für „Später“ (TodayMove 47–65).
- C. Beide 500er-Serien in TodayQueueTest 41–110 verwenden für den Sollwert selbst sectionEnd. TodayPlacementRoomTest 484–505 prüft eine Einzelkarte und einen belegten Rückkehrabschnitt. Ein JVM-Fall mit [MORNING, EVENING] und zurückkehrendem MIDDAY samt fest erwarteter Mitte erkennt irrtümliches Anhängen ohne weiteren Room-Lauf.

### D11 · Agenda und Fokus

- A. TodayAgenda 13–15, 30–52 übernimmt intern erzeugte Aufgabenschritte direkt und kopiert fremde Listen vor der Freigabe. FlowAgenda 61–79 baut die Angebote frisch auf, die öffentliche Fabrik muss auch veränderliche Eingaben abfangen. Beibehalten. Pfad ebenfalls in #502.
- B. 7ad28325 löste die Projektion von TodayQueue.Entry, c342e537 verlagerte die Angebotsauswahl zu FlowAgenda. TodayAgenda 8, 76 und architecture-map.md 99–102 passen. „Sichtbar“ umfasst erledigte Schritte für das Widget (WidgetDashboardMapper 28–36), erst AssistantDay 34–40 entfernt sie.
- C. AgendaReference 21–27 nutzt ebenfalls Step.offer, GraphFlowRuntimePersistenceTest 1607–1618 vergleicht done nicht. Im Fall 1570–1573 für „Start: Sätze“ direkt done=false und den Titel unter AssistantDay.from(...).items[0].openSteps prüfen. Sonst kann ein fälschlich erledigtes Angebot (TodayAgenda 71–72) aus der Auskunft fallen. Keine zusätzliche Room-Abfrage.

### D12 · Heutige Schritte verschieben

- A. TodayStepOrder 61–74 erzeugt die Gesamtfolge auch bei Ablehnung, TodayStepMoveResult 23–29 kopiert sie erneut. MoveTodayStep 26–32, StepExecutionService 217–220 und TodayReducer 81–89 benötigen nur Status, Änderungen bzw. offene IDs. Entfall von orderedStepIds nach vollständiger Verwendungsprüfung spart beide Listen. Im geprüften Pfad liest nur TodayStepOrderTest 28–37 die Gesamtfolge.
- B. produktziele.md 27, today-placement-actions.md 20–25 und 7af12bae trennen Vorschau und Speicherung je Ausführung. ExecutionStepDao 70–72, 96–97 liefert die sortierten Plätze und schreibt nur Positionen. Keine zusätzliche Dokumentation nötig.
- C. TodayStepOrderTest 24–55, 71–74 prüft Änderungs-IDs, TodayStepOrderRoomTest 69–84 die Anzahl. Im JVM-Test a vor c verschieben und die Änderungen b → 0, a → 2 auf die Ausgangsfolge anwenden. Das prüft Vorwärtsbewegung vor einem konkreten Ziel, unveränderte erledigte Plätze und korrekte Zielwerte auch ohne Gesamtfolge im Ergebnis.

### D13 · Schrittergebnisse

- A. AdvanceTodayStepResult 23–32 und StepExecutionResult 20–35 speichern XP zusätzlich zum unveränderlichen RewardReceipt 13–29. Direkter Zugriff über rewardReceipt.xp spart zwei Felder und Zuweisungen. Testzugriffe wie TodayStepExecutionTest 72 und XpComboRobolectricTest 627–636 beachten. TodayViewModel 488–500 nutzt bereits den Beleg.
- B. Seit 509d5d53 meldet restStarted die gespeicherte Satzpause, keine erfolgreiche Alarmplanung (RoomSetRest 34–41, ADR-041 7–10, 34–39). Ein Verweis bei StepExecutionResult 22 klärt die Grenze. Planwert und Korrektur starten keine Pause.
- C. XpComboRobolectricTest 696–718 prüft beim Nullabschluss und erneuten Versuch jeweils 0 XP. Im selben Room-Test COMPLETED mit changed() und OCCURRENCE_CLOSED ohne Änderung unterscheiden (StepExecutionService 99–113, StepExecutionResult 38–40). So fällt eine falsche Erfolgsmeldung trotz korrekter Buchungen auf.

### D14 · Schrittprüfungen und Testdaten

- A. StepTestFixtures 20–151 enthält für Definition, Vorlage und Ausführung je fünf, sieben und sechs Varianten. Delegation an die vollständigen Varianten spart wiederholte Feldlisten. Altwerte weiterhin über SetResult.restore einlesen (153–154, DomainModelTest 139–144).
- B. Seit e378243e teilen Kern und App die Fixtures. RestTimerPolicyTest 18–26 verspricht Ablehnung, prüft aber Standardwerte (M5). Entsprechend umbenennen. Die Ablehnung prüft StepPrescriptionTest 13–16. StepEditPlanTest 11–37 prüft Erhalt und Übernahme der Pause (ADR-040 107–109). Der Wechsel einer ungeschützten Satzausführung zu einer anderen Mengenart mit restFor(true) == OFF bleibt dort ungeprüft (ADR-040 110, StepEditPlan 39–43).
- C. RepetitionProgressTest 87–96 prüft nur den Schreibschutz der Zahlenprojektion. Im selben JVM-Test nach restoreResults die veränderliche Eingabeliste leeren, unveränderte results und abgelehntes results.clear() prüfen. Das erkennt fehlende Kopie und fehlenden Schreibschutz getrennt (M9, RepetitionProgress 38–49, 76–80).

### D15 · Kombo, Rundung und Buchungsreferenz

- A. RewardLedgerTest 20–26, 35–47 benötigt aus ReferenceLedger.completion 64–70 nur Saldo und afterSteps (RewardLedger 17–21, 48–57). Leere Maps für Schrittsalden und Buchungstage sparen das Befüllen und Kopieren der Einträge. Die unabhängige Vollauswertung für den Room-Vergleich erhalten.
- B. aabc8552af verlagerte die Vollhistorie nach testFixtures. RewardLedgerTest 50–102 prüft vorwiegend diese Referenz. In teststrategie.md 51–63 auf StepExecutionReadTest 368–402 verweisen, damit der Vergleich mit den echten Room-Salden und Originalen (RewardDao 68–85, 140–162) auffindbar ist.
- C. ComboRulesTest 15–44 und RewardBreakdownTest 10–21 schützen Schwellen und Rundung. RewardLedgerTest 46–47 ändert bei Teilernte Ziel und Art zugleich, 107–108 setzt beide Besitzer gleich. Ein VESSEL-Storno und eine STEP_EARNED mit getrennter Herkunft und wirksamem Besitzer würden auf der JVM fehlende Artprüfung und falsche Besitzerwahl in RewardLedger 52–54 aufdecken.

### D16 · Aufgabenart und Graphkanten

- A. In FlowTileGraphTest 47–52 schließt der exakte Mengenvergleich s bereits aus. Set.of wie in Zeile 122 vereinfacht den Aufbau. Die zweite Traversierung (FlowTileGraph 135–146) im Test kann entfallen.
- B. 06cd96b8 führte Aufgabenart und Kacheltests ein. f65f04cd korrigierte die gemeinsame Fortsetzung. ADR-036 25, 30–37 und 64–68 stimmt mit TaskKind 3–4 und FlowTileGraphTest 55–81 überein.
- C. FlowTaskKindTest 21–35 lässt withPriority(HIGH) und withPlanningProgress aus (Task 102–119). Beide passen in die JVM-Prüfschleife. FlowTileGraphTest 104–112 erkennt bei AFTER eine verbliebene Direktkante a→b über die topologische Reihenfolge allein nicht. Ein Vergleich der Kantenmengen würde sie erkennen.

### D17 · Graphlauf und Schrittidentität

- A. FlowGraphExecutionTest 311–319 baut edited nur für den Vergleich zweier Testwerte. Der Lauf erhält diese Definition nie (FlowGraphExecution 31–42, 103–113). Zweiten Graphen streichen, ursprüngliche Regel und gewählte Dauer prüfen. GraphFlowRuntimePersistenceTest 1004–1026 ändert die Wartevorlage per SQL und prüft, dass der zweite Lauf die neuen Vorlagenwerte nicht überschreibt. Die gewählte Laufdauer prüft er danach nicht direkt.
- B. architecture-map.md 105–108 und f123be9c passen zu FlowGraphExecutionTest 114–137 und FlowGraphRun 124–132. Nach Fristablauf kann eine Verlängerung Angebote bis zur Aktion eines direkten Nachfolgers zurückziehen. Room prüft erhaltene IDs in GraphFlowRuntimePersistenceTest 1307–1331.
- C. FlowOccurrenceIdentityTest 37–40, 52–55 prüft nur BLOCKED und WAITING_RESOURCE als Ablehnungen. Ließe StepSnapshotFactory 36–42 bereits ausgeführte Schritte zu, bliebe der Test grün. Gültige WAITING_TIME- und DONE-Schritte mit Aktionszeit, Dauer und ggf. Frist vor dem assertThrows bauen (FlowGraphRun 160–169), damit der Konstruktor die Prüfung nicht versehentlich erfüllt.

### A1 · Updatekonfiguration und Ausführung

- A. UpdateConfiguration 16–50 übergibt zusätzlich zur Umgebung zwei stets gleiche Schalter. Beide aus Environment.PRODUCTION abzuleiten spart zwei Parameter und die unerreichbare Fehlerprüfung. Koordinatenprüfung und getrennte Verbraucher in AppContainer 126–142 und OptionsViewModel 155–158, 458 erhalten.
- B. c5db0cf3 trennte Netzfreigabe und Ausführung von der UI. 3718e38c ersetzte shutdownNow() durch shutdown(). ADR-008 21–32, 44–49 erklärt den Lebenszyklus. Die Deduplizierung in ADR-023 45–49 gilt je OptionsViewModel (411–419, 451–461). SerialUpdateExecutor 9–23 koordiniert keine Zugriffe verschiedener Instanzen auf dasselbe Cacheverzeichnis (GitHubUpdateRepository 112–116).
- C. UpdateConfigurationTest 9–23 prüft Schalter, DependencyBoundaryRobolectricTest 69–76 die Debug-Verdrahtung. OptionsViewModelTest 412–424, 531–546 simuliert den Executor. Ein JVM-Test mit blockiertem ersten und eingereihtem zweiten Auftrag, close() und anschließender Freigabe würde Unterbrechung oder Auftragsverlust beim echten Executor erkennen. #545 berührt DisabledUpdateRepository.

### A2 · Prüffrist und Aufschub

- A. AppContainer 133–134 liefert Uhr und Speicher. SharedUpdatePreferences 10–41 hält beide 24-h-Fristen. OptionsViewModelTest 507–523 dupliziert die Regeln im Fake. Steuerbare Antworten würden Doppelpflege vermeiden. OptionsViewModel 206–225 markiert die Prüfung vor der Belegtprüfung. Bei laufendem Download kann so ein Prüfintervall ohne Abfrage verstreichen.
- B. c5db0cf trennte Uhr und forest_updates von UI-Einstellungen. releasing.md 258–259 verkürzt auf täglich. Tatsächlich gelten rollende 24 h mit Freigabe bei Uhrenrückstellung. Aufschub betrifft nur den automatischen Dialog derselben Version (UpdateDialogs 7, OptionsRequestHost 60, OptionsViewModel 163–167, 237–240).
- C. SharedUpdatePreferencesRobolectricTest 17–38 prüft auf SDK 26/35 erneute Instanziierung, kurze Sperre und Versionswechsel. OptionsViewModelTest 143–151 schützt automatische Drosselung und manuellen Zugriff per Fake. Am echten Speicher fehlen Fälle knapp vor und genau bei 24 h sowie bei Uhrenrückstellung. Dauerhafte Sperren könnten unentdeckt bleiben.

### A3 · Releaseauswahl und Download

- A. GitHubUpdateRepository 31, 84–86, 140–170 prüft das Präfix mehrfach und liest die ausgewählte Versionsnummer erneut. Auswahl und Versionsauswertung bündeln. A1 liefert produktiv bereits forest-offline-. Die getrennten URL-Prüfungen in A3/A5 und die Freigabe über A4/A6 vor Übergabe an A8 erhalten. F10 verarbeitet Fortschritt und Fehler über A7. Alle drei Dateien auch in #545.
- B. #434 ergänzte das feste Offline-Präfix für den alten Kanal. Heute stimmen release.properties 6/11, app/build.gradle.kts 90–91, AppContainer 126–142 und releasing.md 293–301 überein. ADR-009 20–22, 31–38 erklärt die doppelte Hostprüfung und atomare Freigabe.
- C. GitHubUpdateRepositoryTest 34–35, 46–74, 180–193 nutzt auf SDK 26/35 immer das alte Präfix. Mit Produktionspräfix forest-offline- trotz höherer Altkanal-, Entwurfs- und Vorabversionen die höchste stabile Offline-Version erwarten. Z. 119–150 prüft Erfolg und Hashfehler. Ein korrekter Hash bei falschem Archivsignierer würde zusätzlich Aufruf von A6 und Bereinigung vor A8 absichern. UpdateDomainTest 46–60 prüft das falsche Archivpaket isoliert.

### A4 · Release-Metadaten und Angebot

- A. ReleaseMetadataJsonParser 12–26 fängt UpdateFailure nur zum Weiterwerfen. Als geprüfte Exception (UpdateFailure 4) passiert sie den JSON-/Runtime-Catch ohnehin. ReleaseMetadata 31–45 schützt auch die Wiederherstellung (OptionsRequestSavedStateAdapter 75–81). UpdateInfo 21–33 prüft die URL-Form, A3 91–97 und A5 36–52 zusätzlich das Vertrauen, A6 9–26 die Kompatibilität. UpdateInfo auch in #545.
- B. 3494c6c1 trennte Parser und Domäne. Seit 46ca3170 gilt für die Offline-APK das Limit von 768 MiB (releasing.md 293–295). ReleaseMetadata 7 und release_tool.py 31, 268–277 pflegen es separat. Ein Verweis auf beide Stellen beim Limit erleichtert den Abgleich.
- C. UpdateDomainTest 18–44 prüft Angebot und Ergebnis, GitHubUpdateRepositoryTest 34–35, 152–160 unter Robolectric Schema, Zusatzfeld und Limit + 1. Genau 805306368 Bytes als Größenwert im JVM-Test akzeptieren, 0 und 805306369 als INVALID_RELEASE abweisen. Das erkennt eine versehentlich exklusive Grenze ohne große APK oder Android-Lauf.

### A5 · Transport und Weiterleitungen

- A. UrlConnectionHttpTransport 22, 72–89, 144–164, 185–189 behandelt auch lokale Fehler beim Öffnen, Schreiben oder Synchronisieren der .partial als NETWORK. Dadurch sind bis zu drei APK-Abrufe möglich. Eine Trennung als STORAGE wie in GitHubUpdateRepository 126–136, 203–204 könnte Übertragungen sparen, würde aber die Wiederholungen und die gemeldete Fehlerart ändern. Der sichtbare Text bleibt gleich (OptionsViewModel 267–268, 319–325, OptionsView 322–323, OptionsRequestHost 77–78, strings.xml 228). Unter Verhaltenserhalt ausklammern.
- B. b4052f93, ADR-009 16–37 und releasing.md 263–269 erklären die doppelte URL-Prüfung. AppContainer 136–141 übergibt A3 und A5 dieselbe UpdateTrustPolicy. A3 prüft vorab, A5 zusätzlich jeden Redirect. Beibehalten.
- C. UrlConnectionHttpTransportTest 32–124 prüft mit simulierten Verbindungen und Wartezeiten einen Redirect, 404, Ratenlimits, Timeout, GET-Größenlimits, APK-Erfolg bis 99 % und Abbruch vor Netzstart. UpdateDomainTest 62–77 ergänzt Hostregeln. Lokale Schreibfehler samt Versuchszahl, APK-Längenabweichungen und Redirect-Grenze bleiben offen. GitHubUpdateRepositoryTest 223–240 ersetzt den Transport und meldet Schreibfehler selbst als STORAGE.

### A6 · Paket- und Signaturnachweise

- A. AndroidPackageEvidenceReader 29–33, 41–44 wählt das Signaturflag für Installation und Archiv doppelt. Eine gemeinsame Methode bündelt die Flagwahl. Beide Zweige bleiben nötig (minSdk 26, app/build.gradle.kts 66). Installation nach dem Download erneut lesen (GitHubUpdateRepository 80, 123–125).
- B. 3494c6c1 trennte Paketabfrage und Kompatibilitätsregeln. releasing.md 259–261 spricht von derselben Signatur. UpdateRules 19–21, 39–42 verlangt den Fingerabdruck aus ReleaseMetadata in beiden Signaturmengen. Ein Verweis klärt die genaue Bedingung bei mehreren Signierern.
- C. GitHubUpdateRepositoryTest 34–35, 246–259 ersetzt den Leser auf beiden SDKs. UpdateDomainTest 46–60 prüft einen falschen Signierer nur beim Angebot. Im JVM-Test bei passendem Paket und gültiger Version jeweils nur den Archiv- oder Installationssignierer austauschen und SIGNATURE_MISMATCH erwarten. So fällt jede fehlende Einzelprüfung auf.

### A7 · Updateanzeige und Fehler

- A. OptionsView 326–331 und OptionsViewModel 213–219, 402–405 bestimmen dreimal, dass CHECKING und DOWNLOADING weitere Aktionen sperren. Ein gemeinsames isBusy() bei UpdateUiState 6–13 hält Schaltfläche und Ausführung synchron.
- B. Seit 3494c6c1 trennen UpdateFailure 5–38 und UpdateErrorReporter 5–8 Fehlerart und Protokollierung. Seit 3718e38c quittiert der Host Dialogantworten per Anfrage-ID (UpdateDialogs 5–9, OptionsRequestHost 57–81). ADR-006 46–47 und ADR-023 30–41 decken das ab.
- C. OptionsViewModelTest 170–188, 492–503 prüft READY, simuliert nur 50 %. GitHubUpdateRepository 131–132 meldet 100 vor Rückgabe. Ein JVM-Test für UpdateUiState 40–47 mit −1, 50, 100 → 0, 50, 99 und erst READY → 100 deckt vorzeitige Vollanzeige auf.

### A8 · Übergabe an Android

- A. GitHubUpdateRepository 114–132 prüft vor der atomaren Freigabe und verwendet je Version denselben Dateinamen. OptionsRequestSavedStateAdapter 52–58, 75–81 rekonstruiert zuerst Metadaten und URL. VerifiedUpdate 18–23 prüft die Datei nur per isFile(). Fehlt sie, überspringt SavedRequests 56–64 den Auftrag, andernfalls folgt READY (OptionsViewModel 100–112). UpdateInstaller 22–27 verlässt sich auf die Zuordnung zum Pfad. Bei Wiederverwendung des Pfads wäre die Identität des Inhalts offen. Keine Änderung der Freigaberegeln im Refactoring.
- B. Schon in ad5fba87 trennt UpdateInstaller die Intent-Erzeugung vom Start. 3494c6c1 verschiebt ihn nach infrastructure (heute AndroidUpdatePlatform 33–74, OptionsRequestHost 65–81). fc69e5d8 macht den Einstellungsstart quittierbar, die Freigabe prüft der Host erst bei Rückkehr (UpdatePlatform 9–10, Host 32–35). ADR-009 31–42 und ADR-023 30–36 benennen die Annahme unveränderter Cache-Inhalte beim Restore nicht ausdrücklich. #545 berührt UpdatePlatform.
- C. VerifiedUpdateTest 21–35 und OptionsViewModelTest 170–189, 492–503 verwenden leere Dateien und belegen keine Inhaltsbindung. UpdateInstallerRobolectricTest 25–51 prüft auf API 26/35 Aktion, Schema, MIME, Leseflag und Einstellungen. Eine Datei außerhalb updates/ als negative Gegenprobe würde die Begrenzung aus update_file_paths.xml 3 schützen (Manifest 51–59).

### W1 · Widget-Inhalt und Kalender

- A. WidgetContentReader 30–47 verwirft den Fokus, behält dessen Frist bis zum nächsten Lesen. Ersetzt ein Hostsignal nach Fälligkeit den Lesevorgang (LatestReadPipeline 68–76), kann dieselbe Frist erneut Tagesvorbereitung samt Weckplanung auslösen (CurrentDayPreparation 64–82). Die Frist an den gültigen Fokusstand zu binden könnte Wiederholungen sparen. Neue Fälligkeiten und fehlgeschlagene Vorbereitung berücksichtigen.
- B. 7ad28325 erklärt den gezielten Fokus (LoadDashboard 66–68 → W2), 70221ff6 den gemeinsamen Zeitpunkt (W3 59–67). architecture-map.md 97–103, 176–178 trennt Kalendergültigkeit und Lesepipeline korrekt. Ein Verweis auf WidgetCalendarRecoveryTest verbindet beide Einstiege.
- C. WidgetContentReaderTest 21–36, 53–83 prüft Tageswechsel, Frist und Verdrängung getrennt. Nach prepare(CLOCK, 20) vor dem Laden WIDGET_HOST einschieben und Vorbereitungen sowie Fokuszugriffe zählen. WidgetObservableUpdateTest 299–308 ersetzt die Vorbereitung. Der JVM-Fall braucht kein Robolectric. WidgetCalendarRecoveryTest 47–88 schützt Provider-Wiederanlauf, Größen und Zonenwechsel.

### W2 · Widget-Fokus

- A. WidgetDashboardMapper 26–40 formatiert alle Schritte, WidgetTaskUiModel 30 kopiert sie für den Cache (WidgetContentReader 42–46). WidgetPresenter 77–85, 99 braucht drei Details, Gesamtzahl und Abschlussstatus. Nur drei Untertitel und Schrittmodelle aufzubereiten spart Arbeit bei langen Listen. Validierung weiterer Schritte (WidgetStepUiModel 13–15) und unveränderliche Übergabe erhalten.
- B. Seit ebdfed8b liest der Mapper direkt TodayAgenda.Focus (architecture-map.md 99–101). WidgetTaskUiModel 7 verspricht genau den Layoutbedarf, erklärt die vollständige Liste aber nicht. Die Listenlänge liefert die Zusatzanzahl. Den Aktionstext bestimmt der Mapper schon vor dem Kopieren anhand aller Schritte.
- C. WidgetDashboardMapperTest 65–87 prüft einen Schritt, WidgetPresenterTest 39–59 zwei vorgefertigte, StepFlowRuntimeRobolectricTest 76–87 die App-Pflicht. Drei erledigte und ein vierter offener Schritt im vorhandenen Mapper-Test mit WIDE würden vorzeitiges Abschneiden erkennen. Drei sichtbare Schritte, Zusatzanzahl 1 und „Rest erledigen“ erwarten, bei weiterhin offener Ausführung nach Setzen des vierten done-Flags erneut abbilden und „Alle erledigen“ erwarten (strings.xml 61–62).

### W3 · Darstellung und Aktionen

- A. WidgetUpdateCoordinator 238–242 projiziert je Instanz. WidgetPresenter 77–85, 99 bildet immer Fortschritt und berechnet aus der Listenlänge die Anzahl ausgeblendeter Schritte einschließlich erledigter, WidgetUiModel 54–55 kopiert beide Listen erneut. WidgetRemoteViewsFactory 73–104 liest Fortschritt nur für SMALL und Rest nur für WIDE. Gemeinsame Dreiergrenze und nur benötigte Werte aus der unveränderlichen W2-Liste (WidgetTaskUiModel 30) sparen Doppelarbeit.
- B. 70221ff6 erklärt die gemeinsame Startauswahl je Zyklus (Presenter 27–31, 119–130). produktziele.md 28 verspricht „später setzen“. TaskActionHandler 26–29, 48–55 verarbeitet LATER, WidgetUiModel 13 und Factory 149–196 bieten keinen Auslöser. Umfang offen, Änderungen daran ausklammern.
- C. WidgetPresenterTest 39–132 schützt Größen, Leere, Bestätigung und Zeitumstellung. StepFlowRuntimeRobolectricTest 76–87 prüft nur W2-Flags. Ein Klicktest im WIDE-Layout in WidgetRemoteViewsFactoryTest analog 159–177 könnte OPEN_APP für Flow-Aktion und Schritt gegen versehentliche Schreibbroadcasts absichern (Presenter 90–94, Factory 141–142, 158).

### Z1 · Sitzung und Uhr

- A. TimerSession 45–62 hält Pausensperre und Frist für RoomSetRest 28–31 und TimerManager 55–76, 343–354 zentral. observed() 80–82 kopiert auch bei bereits bestätigtem Abschluss. Bei Wiederholung dieselbe Instanz zurückzugeben spart über Z2 einen Schreibzugriff und die Veröffentlichung.
- B. Seit 7528b608 gilt im selben Boot die Laufzeit, nach Bootwechsel oder bei Altzeilen einmalig die Uhrzeit. Architekturkarte 62–69 könnte auf TimerSession 54–62 und TimerClock 4–15 verweisen, um fehlenden gespeicherten Bootzähler von unbekanntem aktuellem Boot zu unterscheiden. AndroidTimerClock 15–25 speichert nur erfolgreiche Abfragen.
- C. TimerSessionTest 13–35 prüft Pause, Fortsetzen und erste Bestätigung. TaskWritePathTest 626–692, 839–869 schützt Uhrzeitsprünge und Aufschub, CurrentUpgradeSmokeRoomTest 812–859 Altzeilen. Ein zweites observed() mit assertSame erkennt die überflüssige Kopie im JVM-Test. Für die Auswirkung auf Room siehe Z2.

### Z2 · Timerstart und Zustandswechsel

- A. Beim erneuten Bestätigen führt die Kopie aus Z1 über TimerSessionTransitions 63–65, 103–105 zu erneutem Speichern und Veröffentlichen (TimerManager 304–314). FocusStepRowView 329–336 filtert schon lokal. Häufigkeit unbekannt.
- B. 509d5d53 erklärt den gemeinsamen Starter 28–46 für RoomSetRest 34–41 und TimerSessionTransitions 35–37. ADR-041 19–39 und architecture-map.md 62–70 passen zur atomaren Wiederherstellung seit 1274834a. Die Transaktionsgrenzen erhalten.
- C. TodayActionIntegrationRobolectricTest 345–420 schützt Ersatz und Rollback. TaskWritePathTest 342–346 wiederholt den Alarm, bestätigt aber nur einmal. Vor einer zweiten Bestätigung den vorhandenen no_rewrite-Trigger aus 650–652 einsetzen. So fällt ein unnötiges REPLACE (TimerSessionDao 13) ohne weiteren DB-Aufbau auf.

### Z3 · Timerspeicher

- A. RoomTimerSessionStore 28, 64, 70 und RoomTransactionRunner 95 wandeln denselben festen Marker (TaskResumption 9) bei jeder Abfrage in Text um. Eine gemeinsame Stringkonstante bei TimerSessionDao 18–24 spart die Wiederholung. Bindungsreserve im Runner 45–46 erhalten.
- B. Seit 1274834a liefert Checked (TimerSessionStore 12–24) Sitzung und Gültigkeit zusammen. architecture-map.md 62–70 passt zu TimerSessionTransitions 39–45, 84–95. Ungültige Zeilen werden für den Alarmabgleich nach Commit benötigt. RoomSetRest 28–40 nutzt den Speicher innerhalb der Satztransaktion.
- C. TaskWritePathTest 219–238 zählt beim Wiederanlauf eine Abfrage. 485–500 prüft beim Einzelalarm nur das Ergebnis. Dort ohne voriges reconcile den vorhandenen Trace um finishIfDue legen und eine gemeinsame Leseabfrage auf Sitzung und Schritt erwarten. So fiele eine getrennte Gültigkeitsabfrage ohne weiteren Room-Aufbau auf.

### Z4 · Timerverwaltung

- A. TimerManager 292–301 kopiert die Sitzungen unter Sperre und sortiert sie, Snapshot 34–37 kopiert sie erneut, auch beim Sekundentakt 343–355. Die private sortierte Liste unveränderlich verpacken spart eine Kopie pro Takt. Bei Snapshot.of 48–53 die fremde Liste weiter defensiv kopieren.
- B. architecture-map.md 62–70 beschreibt den Abgleich nach Commit (1274834a) und den weiterlaufenden Countdown bei Alarmfehler (f1a0960b). In der Einstiegstabelle 180 zusätzlich TaskWritePathTest verlinken. TimerSessionTest 13–36 prüft nur Z1. RoomTransactionRunner 108–110 meldet Änderungen nach Commit, MainActivity 113, 192 stößt Abgleich und Wiederholung an.
- C. TaskWritePathTest 185–216 trennt ungenaue von abgewiesenen Alarmen, löst den Ablauf aber selbst über finishIfDue aus. Mit vorhandener Testuhr und synchronem Executor 893–915 bei abgewiesenem Alarm den Robolectric-Hauptlooper bis zum nächsten Takt vorziehen. FINISHED in Room und Listener bei offenem Schritt prüfen. So fällt ein ausgefallener Vordergrundtakt auf.

### Z5 · Weckalarme und Wiederanlauf

- A. TimerScheduler 4–5 meldet Genauigkeit, TimerPlatform 19–22 verwirft den Wert und meldet Erfolg bei ausbleibender Ausnahme an TimerManager 179–181. Nach Verwendungsprüfung void schedule erwägen. Das spart zwei Bedeutungen desselben Rückgabetyps, auch im Kartenvergleich (CardPrototypeSession 303–313). Exaktversuch und Rückfall bei entzogener Freigabe erhalten (AndroidTimerScheduler 19–32).
- B. In 0a45f45d gab es Alarme nur mit ID. In architecture-map.md 67 „bei mitgelieferter Zielzeit“ präzisieren (TimerAlarmReceiver 18–23, TimerSessionTransitions 48–50). Manifest 37–43 und beide Receiver 17 bzw. 12–14 passen zu ADR-038 30–31. ADR-041 50–54 erklärt seit f1a0960b den Unterschied zwischen ungenauem und fehlgeschlagenem Auftrag.
- C. TaskWritePathTest 185–190, 320–346, 893–915 nutzt einen Ersatzplaner und direkte Manageraufrufe. run-diagnostic-lifecycle.py 104–107 prüft die Receiver im Diagnosemodus. In Robolectric ohne Room dieselbe Sitzung mit neuer Frist erneut planen, genau einen Weckalarm mit neuer monotoner Frist und aktualisiertem Epoch-Extra prüfen, danach stornieren (AndroidTimerScheduler 35–50). Das erkennt veraltete Extras oder falsche Alarmidentität.

### Z6 · Timermeldungen

- A. TimerNotificationPublisher 32–39 und MainActivity 390–397 prüfen dieselbe Android-Version und Freigabe mit umgekehrtem Vorzeichen. Eine gemeinsame Abfrage spart die doppelte Regel. Vor Versand und Freigabeanfrage jeweils frisch prüfen. TimerPlatform 36–58 hält Abfragefehler von einer Ablehnung getrennt.
- B. Seit 0a45f45d registriert der Publisher den Kanal bereits im Konstruktor (21–29, AppContainer 103–105). Die Fehlerisolation seit f1a0960b gilt für Einzelaufträge nach Commit (TimerManager 171–181, 242–245), wie ADR-041 50–54 beschreibt. Den Kommentar in TimerPlatform 7 darauf eingrenzen.
- C. TaskWritePathTest 286–303, 800–836 prüft einmaligen Versand für Dauer und Pause, entfernt beide Meldungen aber selbst. In einem separaten Durchlauf bei noch sichtbarer Meldung reset auslösen und ihr Verschwinden prüfen. Die bisherige Wiederholungsprüfung mit manuellem Storno erhalten. So fällt ein unterlassenes dismiss auf (TimerManager 167–176, TimerNotificationPublisher 62–64).

### C1 · Kalendertag und Auswahl

- A. CalendarDayWindow 8–22 speichert Datum und Zone nach Berechnung der Grenzen erneut. CalendarRepository 55–68, 186–192 hält beide bereits und liest nur begin und endExclusive. Nach Verwendungsprüfung können zwei Felder und Konstruktorparameter entfallen. Den nächsten lokalen Tagesbeginn für Zeitumstellungen erhalten.
- B. Seit a3c96a7b liefert CalendarPolicyProvider 3–4 die aktuelle Auswahl aus UiPreferences 136–147 über AppContainer 112–113. Die Enum-Namen sind gespeicherte Werte. architecture-map.md 101–103 beschreibt die erneute Prüfung im Cache korrekt (CalendarRepository 135–153).
- C. CalendarIntegrationRobolectricTest 88–104, 137–144, 347–378 schützt Auswahl, Richtlinienwechsel und Tageslängen. RecordingCalendarProvider 45–54 ignoriert die URI. Im bestehenden Test beide Millisekundengrenzen für den Berliner Frühjahrswechsel fest prüfen. So fällt ein vertauschter oder um eine Stunde versetzter Abfragezeitraum auf.

### C2 · Kalenderergebnis und Gültigkeit

- A. CalendarResult.Success 23–27 kopiert die Eingabe und schützt die Liste. CalendarEventSnapshot 6–18 ist unveränderlich. CalendarUiState 25–30, 33–50 erhält über private Konstruktion nur diesen Stand, leere Listen oder den Vorgänger. Direkt übernehmen spart die zweite Kopie in F13 bei Veröffentlichung über OptionsViewModel 343–346.
- B. a3c96a7b führte Ergebnisarten und Abo ein (Abmeldung über S15, CalendarInvalidationSource 19–22). CalendarDataSource 6–9 hält jeden Erfolg für gültig. Auf die abweichende Prüfung nach Identität, Schlüssel und ggf. Minute in CalendarRepository 94–99, 135–143, 157–159 und architecture-map.md 101–103 verweisen. Q1 prüft vor Wiederverwendung (TodayContentReader 35–37, 53–57), W1 liest je Zyklus (WidgetContentReader 47).
- C. CalendarIntegrationRobolectricTest 88–115 prüft Terminwerte, 289–294 die Identität des Ergebnisses. Ein JVM-Fall mit einem Termin, anschließend geleerter Eingabeliste und abgewiesenem events().clear() erkennt fehlende Kopie und fehlenden Schreibschutz getrennt. Damit wäre auch die direkte Übernahme abgesichert.

### C3 · Android-Protokollierung

- A. AppLogger 3–6 und AndroidAppLogger 5–12 trennen Android-Log und prüfbare Fehlerübergabe ohne eigenen Zustand. Beibehalten. In FocusStepLimitPreferencesTest 35–38, 57–60, 83–86 genügt ein gemeinsamer Logger für drei identische leere Implementierungen.
- B. architecture-map.md 46 und #574 erklären Verdrahtung und Fehlerisolation nach dem Timer-Commit. Weitere Nachbarn von C3 sind Z4 → Z2/Z6, O7, H2 und Q2 → Q7 (AppContainer 103–105, 121, 149–153, TimerManager 102–103, TodayViewModel 159).
- C. TodayActionIntegrationRobolectricTest 57–72, 456–461 schützt Tag, Meldung, Ausnahmeidentität und Fortbestand des Timers. WidgetObservableUpdateTest 139–163, 386–391 zählt nur Fehler. Im bestehenden Ladefehlerfall dieselbe Ausnahme werfen und im Logger auf Identität prüfen. Das erkennt den Verlust der Ursache in WidgetUpdateCoordinator 216–218 ohne weiteren Testaufbau.

### R1 · Aufgabenkatalog und Schreibbelege

- A. CatalogDao 79–93 wiederholt den Filter für aktive normale Aufgaben. Ein gemeinsames SQL-Fragment hält Kandidatensuche und Duplikatprüfung in H6/RoomAssistantTaskLookup 23–49, 63–72 synchron. Die Planung in 63–70 berücksichtigt zusätzlich Abläufe.
- B. #617 und architecture-map.md 118–125 erklären die gemeinsame Schreibtransaktion. TaskWriteReceipts 6–12 unterscheidet fehlende und leere Belege. RoomTaskWriteReceipts 15–31 und TaskWriteReceiptEntity 6–15 bewahren diese Unterscheidung auch nach Löschung. Keine Änderung erforderlich.
- C. TaskEntityMappingTest 22–36 setzt Fälligkeit und Anker gleich. Ein JVM-Fall mit fehlender Fälligkeit und vorhandenem Anker würde eine Vertauschung erkennen. Beim Rückweg nextDueOn="", unveränderten Anker und lastCompletedOn=null prüfen (TaskEntity 23–26, TaskEntityMapper 50–60, 130–140). TaskEditorSaveBoundaryRobolectricTest 188–233 prüft abweichende Termine über den separaten Updatepfad in RoomCatalogRepository 43–49.

### R2 · Schrittvorlagen

- A. TaskStepEntity 32–47, 60–69 setzt den Pausenstandard dreimal. Die kurzen @Ignore-Konstruktoren über die Variante mit Aktivierungsart führen. Das bündelt die Wahl INHERIT für SETS_REPS, sonst OFF. TaskEntityMapper 89–95 übergibt die gespeicherte Vorgabe weiterhin explizit.
- B. #595 (fd243409) führte die Zeilenzahlprüfung in RoomStepRepository ein, heute RoomStepTemplateRepository 30–32 für TaskTemplates 40–46. Für das Entfernen beschreibt today-placement-actions.md 35–41 seit #525 die getrennte Verdichtung von Vorlage und Ausführung korrekt (R4, D9). RemoveTodayStep 32–35 verdichtet die Ausführung nur ohne Laufbindung (StepEditDao 45–52).
- C. TodayActionIntegrationRobolectricTest 866–927 entfernt die letzte Vorlage, nach Umordnung aber den ersten Ausführungsschritt. Nur bei removedIndex == 2 in verifyDenseRemoval vor Zeile 902 per Trigger UPDATE OF position ON task_steps verbieten. So fällt ein unnötiges Schreiben trotz korrekter Endwerte auf (RoomStepTemplateRepository 69–72, StepTemplateDao 14–15, 34–35). Kein zusätzlicher Room-Aufbau.

### R3 · Ausführungen und Combo-Pflichten

- A. RoomOccurrenceRepository 34–39, 132–139 übersetzt Aufgaben-IDs zweimal wie R1/RoomCatalogRepository 152–156 und R2/RoomStepTemplateRepository 63–67. Eine gemeinsame, vorab dimensionierte taskKeys-Liste je Aufruf in R12/RoomIdQueries spart vierfach gepflegte Schleifen und Array-Wachstum. Die zwei Bindungen für Erntestatus bei scheduleInputs weiter reservieren.
- B. 52d1b82b trennte die Suche nach Restarbeit bei ACCUMULATE ab (heute MaterializeDueOccurrences 108–112, OccurrenceDao 120–127). architecture-map.md 160 verweist für Übertrag nur auf UseCaseRobolectricTest. Ein zusätzlicher Verweis auf CompletionRoomTest 489–519 macht die Prüfung über mehrere Folgetage auffindbar.
- C. UseCaseRobolectricTest 502–536 erzwingt einen SQL-Abbruch beim Planungsstand. Die Zeilenzahlprüfung beim Markieren als MISSED (RoomOccurrenceRepository 55–59, OccurrenceDao 17–18) bleibt dabei ungetestet. In derselben Room-Anordnung für eine der beiden alten Ausführungen per BEFORE UPDATE RAISE(IGNORE) auslösen. IllegalStateException und beide alten Zeilen weiterhin OPEN prüfen. So fällt ein stiller Teilwechsel auf.

### R4 · Schrittfortschritt und Satzergebnisse

- A. RoomExecutionStepRepository 158–174 legt für jeden Schritt vorab eine leere Ergebnisliste an. ExecutionStepDao 104–106 liefert nur angeforderte IDs in Satzfolge. computeIfAbsent je Treffer und getOrDefault(id, Collections.emptyList()) beim Mapping sparen Map-Einträge und Listen für Schritte ohne Ergebnisse. Lückenprüfung 183–186 erhalten.
- B. Seit #625 trennt Room Vorlagen und Ausführungen, seit #635 bündelt es Fortschrittsänderungen. today-placement-actions.md 20–25, 67–79 erklärt die getrennte Reihenfolge. Ein Verweis auf TodayStepOrderRoomTest 49–84 macht den Nachweis der Schreibgrenze für U13 und R2 auffindbar. R7 nutzt dieselbe Offenheitsprüfung wie U14 (TodayPlacementDao 43–47, ExecutionStepDao 27–33, 70–72).
- C. StepExecutionReadTest 405–417 prüft bei Slots 0 und 2 die offenen IDs und den Nullabschluss. Nach Einfügen von Slot 1 zusätzlich über database.steps().repetitionResults(sets.id) genau [0,1] erwarten. Ein verbliebener Slot 2 fällt bei hasOpenSteps außerhalb des Planbereichs nicht auf. So prüft derselbe Room-Test auch die Bereinigung in RoomExecutionStepRepository 135–137.

### R5 · Schrittänderungen und Notizen

- A. RoomStepEditRepository 23–32 lädt alle verknüpften Angebote und ruft je Zeile ein Room-Update auf. Die mit StepDetailsUpdate 26–42 individuell angepasste Liste gesammelt an StepEditDao 56–63 übergeben. Das spart DAO-Aufrufe und erhält lokale Pausen. Die Anzahl der SQL-Updates bleibt gleich.
- B. Seit 55f88017 teilen U7 und R5 die Zielauflösung. ADR-039 24–27 und ADR-040 87–105 lassen offen, wie mehrere Angebote desselben Laufschritts behandelt werden. Unter den Angeboten ändert eine reine Notiz per Ausführungsschritt-ID nur das gewählte, per Laufschritt-ID alle zugehörigen. Ein vollständiger Edit aktualisiert bei changesExecution() alle Angebote desselben Laufschritts. Laufschritt und vorhandene Vorlage erhalten die Notiz ebenfalls (RoomStepEditRepository 23–31, 50–58, StepEditDao 30–34, 56–73). Diese Unterscheidung einmal beim Notizvertrag festhalten.
- C. PersistedStepNotesTest 32–60, 88–91 prüft Wiederöffnung und Rollback, aber other hat keine Laufschritt-ID. Ein zweites Angebot mit derselben flowRunStepId wie in StepQuickEditRobolectricTest 106–127 ergänzen. Nach save("step", …) muss dessen Notiz unverändert bleiben, nach save("runtime", …) mitwechseln. Erkennt vertauschte Schreibbereiche ohne weiteren DB-Aufbau.

### R6 · Schritttransfer in Room

- A. RoomStepTransferRepository 41–55 erstellt je Ausführung eine temporäre Liste, die OpenStepOrder 17–21 sofort kopiert. Eine Liste vor der Schleife anlegen und nach Übernahme leeren spart bei Rückständen wiederholte Allokationen. Die einzelne LEFT-JOIN-Abfrage für leere Ziele behalten (StepTransferDao 36–42).
- B. Seit caa42de3 liest R6 nur Zuordnung, Rhythmus und Reihenfolge, getrennt von R2/R4 und den Buchungen in R8. Beim DAO-Kommentar 36 auf StepTransferRepository 14–15 und StepTransferPlan 123–132, 168–169 verweisen. Das erklärt die zwei Sortierungen für Zielwahl und Gleichstände. Die Paarungsregel bleibt offen (architecture-map 110–114, d52e56f3).
- C. TaskManagementFeatureRobolectricTest 769–824 prüft leeres ältestes Ziel, 40 Quellen und SQL-Zahl. Ein noch älteres offenes FLOW_STEP-Ziel im selben Slot ergänzen und unveränderte Zuordnung prüfen. So fällt ein fehlender Ausschluss in StepTransferDao 40 ohne zusätzlichen Room-Aufbau auf.

### R7 · Anzeigeplätze und Wiedervorlagen

- A. TodayPlacementDao 42–44 sortiert offene Schritte auch nach s.id. RoomTodayQueueReader 36–40 gruppiert nach Besitzer, LoadTodayQueue 78–82 und TodayQueue 250–260 benötigen nur Mengen und Verfügbarkeit. Nur nach occurrenceId sortieren erhält den Vertrag von RoomIdQueries 33–35 und erspart die sekundäre Ordnung ohne gemeinsamen Index (OccurrenceStepEntity 12–18).
- B. 571cf5b4 führte Anzeigeplätze ein, 9deceb7e die Wiedervorlage. today-placement-actions.md 12–16, 46–48 erklärt nur die Rückkehr am Abschnittsende. Direkte Aktion „Morgen“ schreibt allein den Marker (MoveTodayItem 23–30), „Später“ am Ende des Abschnitts LATER zusätzlich den Rückkehrplatz und nur für OCCURRENCE einen Marker (TodayMove 52–53, 80–88). Die Unterscheidung verhindert falsche Rangannahmen.
- C. TodayPlacementRoomTest 167–183 schützt den gemeinsamen Rollback. 1147–1157 prüft „Morgen“ mit einer einzigen Karte ohne Schritte. Ein bereits verschobenes Paar im selben Test mit unverändertem gespeicherten Rang und Abschnitt vor und nach dem Tageswechsel würde ein versehentliches Umplatzieren ans Ende erkennen.

### R8 · Buchungen und Konten

- A. RoomRewardRepository 69–92 prüft die Transaktion beim Abrechnen und erneut je aktualisiertem Konto. Die Schreiboperation mit Zeilenzahlprüfung intern teilen und nur an beiden öffentlichen Einstiegen prüfen. Der separate Verfall über U18/R9 (ApplyComboDecay 87) braucht die Prüfung weiterhin. Laufzeitgewinn ungemessen.
- B. Seit 6013ff52a5 schreibt U17 die Kontenendstände zusammen mit den Einzelbuchungen. ADR-010 16–19, 78, 85–86 könnte die Eindeutigkeit präzisieren. Die Buchungs-ID ist Primärschlüssel, mehrere Buchungen teilen die Transaktions-ID (RewardBookingEntity 18–23, CompletionRoomTest 166–168). Beim Transfer schreibt R6 Vorlagen und ggf. auch erledigte Schritte offener Ausführungen (StepTransferDao 37–45, TaskManagementFeatureRobolectricTest 263–277). In R8 ändern sich nur combo_progress.taskId und reward_bookings.effectiveOccurrenceId (TransferTaskSteps 71–79, RoomRewardRepository 56–64, RewardDao 57–60).
- C. CompletionRoomTest 156–192, 277–295 und XpComboRobolectricTest 281–299 prüfen Undo, Rollback und doppelte Buchung. Im vorhandenen Room-Aufbau für denselben Owner einzeln falsche Aufgabe und falsche Kontoart an updateCombo übergeben. Innerhalb der Transaktion jeweils IllegalStateException und unveränderten Kontostand erwarten. Das erkennt fehlende Zuordnungsprüfungen in RewardDao 36–38.

### R9 · Verfallsbelege und offene Zeiträume

- A. RoomDecayPeriods 27–32, 59–62 liest bei lückenhafter Historie denselben Tag zweimal als LocalDate. Für Einzeltage das erste Datum wiederverwenden. Im Fall ComboDecayRoomTest 144–154 entfallen so 999 zweite Parse-Aufrufe. Laufzeitgewinn ungemessen.
- B. Seit 8063388a sichert ComboDecayEventEntity 8–13 den eindeutigen Tagesbeleg auch ohne Buchung (ADR-024 24–28). Darauf beruht die Verdichtung seit 78f5491e. R3 speichert Pflichten (OccurrenceDao 154–155), R8 liest die offenen Termine (RewardDao 193–206), U18 plant Zeiträume (ApplyComboDecay 48–58), R8 liest und schreibt in der Transaktion (RoomRewardRepository 293–308). Architekturkarte 163 passt. #630 berührt ComboDecayRoomTest.
- C. ComboDecayRoomTest 66–101, 138–229 schützt Bindungsgrenze, Lücken, Rollback und verdichtete Wiederholung. Die Eingabereihenfolge aus ComboDecayRepository 22–23 bleibt indirekt geprüft. Im bestehenden Room-Aufbau zwei Konten in umgekehrter Namensfolge mit je einer Lücke direkt in der Transaktion abfragen und die Ergebnisfolge prüfen. So fällt eine Sortierung nach Konto statt Eingabeposition auf.

### R10 · Kapazitätskatalog und Schrittbindungen

- A. RoomCapacityCatalog 50–67 sammelt auch Namen neuer Ressourcen. Übernimmt eine neue Ressource den alten Namen einer umbenannten, entsteht ein überflüssiges temporäres UPDATE. Nur Zielnamen bestehender Ressourcen sammeln. Updates laufen vor Inserts, der eindeutige Index und echte Tausche bleiben geschützt (CapacityResourceEntity 8–9, CapacityDao 25–29).
- B. 9641ab1db6 und architecture-map.md 105–108, 171–174 passen zur Trennung von U19 und U20. R12 bündelt ID- und Namensabfragen (RoomCapacityCatalog 31–39). R2-Schrittlöschung entfernt Definitionsbindungen per Kaskade, G1 berücksichtigt das beim erneuten Speichern (StepResourceLeaseEntity 9–19, RoomFlowGraphDefinitionRepository 68–69, 93–107).
- C. FlowGraphEditorPersistenceTest 258–315 schützt Tausch samt Rollback, 1001 Einträge und einfache Umbenennung. Mit vorhandenen Triggern 151–163 zusätzlich Umbenennung und Neuanlage unter altem Namen gemeinsam prüfen. Genau ein UPDATE und ein INSERT sowie beide Namensinhaber erkennen unnötige Zwischenänderungen und falsche Identitäten.

### R11 · Satzpause im Schreibpfad

- A. Beim regulären Zwischensatz mit Pause liest TimerSessionDao.forStep 66–67 denselben Bestand dreimal für Erfassung, Sperre und Start (RoomTransactionRunner 49–50, RoomSetRest 28–38, TimerSessionStarter 31–36). Die Sitzungen innerhalb dieses Satzbefehls wiederzuverwenden spart bis zu zwei Abfragen samt Umwandlung. Besitzerprüfung vor Start und vor äußerem Commit erhalten.
- B. Seit 509d5d53 gehören Satz, XP und Pause in denselben Commit (StepExecutionService 89–116, ADR-041 34–39). architecture-map.md 57, 177 verlinkt TaskWritePathTest über Widget und Abschluss. Ein direkter Verweis von der Satzpause auf RoomSetRest und TodayActionIntegrationRobolectricTest 188–229 macht die Sperre vor der Alarmplanung auffindbar.
- C. TaskWritePathTest 839–888 schützt Rollback bei fehlender Boot-ID und Sperre trotz abgelaufener Frist mit parallelem Dauertimer. Der vorhandene RoomTrace 46–50 misst nur den Wiederanlauf 219–238. Um den ersten Satz 876 gelegt, könnte er wiederholte identische forStep-Abfragen getrennt von Gültigkeitsprüfungen erkennen. Kein weiterer Room-Aufbau nötig.

### R12 · RoomIdQueries

- A. RoomIdQueries 38–50 sortiert die fertige Ergebnisliste noch in der Lesetransaktion. Die Sortierung nach runInTransaction verschieben. Das verkürzt bei eigenständigen Aufrufen die Transaktion, ohne den gemeinsamen Lesestand aufzugeben. Eine äußere Transaktion bleibt bestehen. Laufzeitgewinn unbekannt.
- B. 0c6938c7 führte geteilte Lesezugriffe ein, 1acda6f3 Schreibgruppen innerhalb der Aufrufertransaktion. Kommentar 33 präzisieren. byId benötigt bei geordneten Listen zuerst die Filter-ID (CatalogDao 95–96). Für Mengen entfällt diese Bedingung (ExecutionStepDao 16–23, RoomExecutionStepRepository 98–103). Bindungsreserven für Timer und Planung erhalten (RoomTransactionRunner 44–46, RoomOccurrenceRepository 135–138).
- C. UseCaseRobolectricTest 317–334 prüft zwei Abfragen und globale Zeitfensterfolge bei doppelter ID. TodayPlacementRoomTest 393–419 prüft Unicode ohne Gruppengrenze. Im bestehenden Room-Aufbau tasksFor mit 998 fehlenden ASCII-IDs und zwei vorhandenen IDs U+E000 und U+10000 lesen (RoomCatalogRepository 111–112). Diese Reihenfolge über beide Gruppen erkennt den Ersatz von compareText 53–62 durch Java-Stringordnung.

### G1 · Ablaufdefinition und Speicherbeleg

- A. RoomFlowGraphDefinitionRepository 56–65 kopiert bei jedem Speichern alle Vorlagen-IDs in ein HashSet. FlowDefinitionDao 20–21 liest eindeutige Primärschlüssel (R2 TaskStepEntity 13). Gleiche Größe und definition.nodes.keySet().containsAll(ids) nutzen den vorhandenen Index (M10 FlowGraphDefinition 22–28) und sparen die zweite Menge bei unveränderter Besitzprüfung.
- B. architecture-map.md 55, 171 und 9d245c370 (#621) passen. Nach TaskTemplates 43–46 berücksichtigt der Abgleich bereits kaskadierte Kanten und Bindungen (Repository 68–107, R10 StepResourceLeaseEntity 9–17). G3 behält den Snapshot.
- C. FlowGraphEditorPersistenceTest 99–108, 151–163, 309–315 zählt bei identischer Eingabe mit neuem Zufallsschlüssel keine Fachänderung. Der Trigger erfasst flow_editor_saves nicht. 410–420 wiederholt eine Neuanlage mit demselben Schlüssel. Im bestehenden Test mit explizitem frischem Schlüssel zusätzlich dessen Task-ID im Beleg prüfen. So fällt ein übersprungener Beleg bei unverändertem Graphen auf (U19 SaveFlowGraph 24–36).

### G2 · Startangebote und Platzierung

- A. FlowOfferDao 29–31, 76–78 wiederholt die Reihenfolge Rang, Erzeugungszeit und ID für fällige Starts aktiver Aufgaben bzw. sämtliche Kandidaten einer einzelnen Aufgabe. Gleicher Tabellenalias und eine lokale Sortierklausel verhindern abweichende Gleichstände (FlowSheetReader 17–18). Tages- und Aktivfilter nur bei dueCandidates belassen.
- B. f6e72e51, ADR-033 29–37, 66–69 und FlowCandidateEntity 9–14 / FlowTaskSheetPlacementEntity 9–13 trennen offene Starts und Blattplatz. Seit 117944e1 teilen Agenda und Dashboard SHEET_TASK (FlowOfferDao 22–35, CatalogDao 73–77). Laufstatus kommt aus G3, Fälligkeit betrifft nur Starts.
- C. GraphFlowRuntimePersistenceTest 338–359, 1788–1794 prüft abgeschlossene und offene Quellen sowie gespeicherten Platz. RoomIdQueries 38–48 sortiert beide source:… vor 1.000 unused-… in den ersten 999er-Block. Ein verlorener Folgeblock bliebe unbemerkt. Im selben Test die 1.000 unused-… durch 999 a-… ersetzen, beide Treffer im zweiten Block erwarten. Abgebrochene Läufe (FlowOfferRepository 14–15) bleiben dort ungeprüft.

### G3 · Laufpersistenz und Konflikte

- A. FlowCapacity 24–38 liefert eindeutige Ressourcen-IDs. RoomFlowGraphRunRepository 77–89 sammelt die Summen in einer Map. Über 999 IDs sortiert und dedupliziert RoomIdQueries 38–50 sie erneut. Die Teilung aus 25–31 genügt hier innerhalb der geprüften Transaktion und spart TreeSet und Zwischenlisten. Getrennte Zählweisen für Vorschau und Ausführung erhalten (FlowRunDao 101–107, GraphPersistenceContractTest 392–415).
- B. GraphRunEntity 6 behauptet seit 06cd96b8, der Ausführungszustand liege ausschließlich am Schritt. Den Kommentar auf Schrittfortschritt eingrenzen. Abrechnung und Abschluss stehen am Lauf (24–26), Belegung und Zeitpunkte an GraphRunResourceEntity 20–23. Das erklärt die drei Schreibziele von GraphFlowRuntime 124 über FlowRunDao 123–144 und ergänzt architecture-map.md 105–108, 174.
- C. GraphPersistenceContractTest 162–184 prüft veraltete Schritte und Zahlungen. Im gleichen Aufbau allein den gespeicherten Belegungsstatus vor Abschluss ändern. Ablehnung, unveränderte Belegung und Rücknahme des Schrittabschlusses prüfen. So fällt ein fehlender Vorzustandsvergleich in FlowRunDao 137 oder eine ignorierte Zeilenzahl in RoomFlowGraphRunRepository 126–130 auf.

### G4 · Reservierung von Ausführungsnummern

- A. FlowExecutionAllocator 61–70 bildet jeden Schlüssel zweimal und berechnet dieselbe Bereichsgrenze doppelt. Bei leerer Treffermenge spart occupied.isEmpty() || … die zweite Schlüsselbildung und Suche. Die Grenze mit Math.addExact an einer Stelle berechnen. Abfragebündelung und Reihenfolge für FlowOccurrences 77–105, 121–132 erhalten.
- B. Seit 6c8ba3ec gemeinsame Reservierung. ADR-033 66–69, 85–87 trennt Blattplatz und Ausführung. FlowRunDao 156–166 liest Historienmaximum und prüft Schlüssel separat, weil Altschlüssel von der Sequenzspalte abweichen können (FlowExecutionAllocator 9, 26–27, OccurrenceEntity 15–16, 26–28). Begründung am Code genügt.
- C. GraphPersistenceContractTest 339–390 schützt Lücken über 999 Bindungen, fehlende Läufe und Überlauf. GraphFlowRuntimePersistenceTest 405–455 prüft Abfragebudget und Rollback. Die Ersatznummern sind jeweils frei. Im bestehenden Einzelfall auch Schlüssel 11 belegen und 12, 13 sowie Folgezähler 14 erwarten. Das erkennt einen Abbruch nach nur einer Ersatzrunde ohne weiteren Testaufbau.

### G5 · Wartezeiten im Dialog

- A. FlowWaitPersistenceFixture 46–60, 72 lädt für Ketten, Fristen und XP jeweils das ganze Dashboard (LoadDashboard 58–60, 78–118). FlowChainStripViewTest 73–75, 81–83 liest so dreimal vor und zweimal nach der Auswahl. Je Stand einmal laden, die gebundenen Ketten wiederverwenden und nach dem Befehl frisch lesen. Das spart hier drei Room-Transaktionen.
- B. Seit 83750722 prüft O5 den Dialog mit SQLite. flow-sheet-chain-vessels.md 54, 75–86 beschreibt die Abdeckung in zwei Abschnitten. Beim Testeintrag bündeln und die Grenze zu O6 verdeutlichen. Die Fixture 63–71 ruft U21 direkt auf (GraphFlowRuntime 147–160 → G3), FlowDeadlineIntegrationTest 75–84 prüft den Weg über das ViewModel.
- C. FlowChainStripViewTest 71–84 prüft alle projizierten Fristen und XP, gewinnt die erwartete ID aber aus derselben Liste wie der Dialog (Y6 FlowChainUiModel 37–38, FlowChainStripView 153–167). Vertauschte Beschriftungen blieben grün. Im vorhandenen Fall „Lang“ über den angezeigten Titel wählen und die Frist am gleichnamigen Schritt des zweiten gestarteten Laufs prüfen (Fixture 28–29, 43–48, FlowRunSummary 9–18).

### G6 · Laufprüfungen in Room

- A. GraphFlowRuntimePersistenceTest 483–487, 509–513, 539–543, 809–813, 826–830, 1621–1626, 1653–1657 baut dieselbe Start-Ende-Kette ohne Wartezeit. Ein lokaler Erzeuger wie training (1689–1700) spart Entwurfspflege. Eigenes Setup 43–59 wegen RoomTrace und steuerbarem now sinnvoll (ExecutionDatabase 16–28 bietet beides nicht).
- B. architecture-map.md 105–108, 173–175 und teststrategie.md 66–95 passen. 01e4bcb3 fügte Konkurrenztests mit produktiver Verdrahtung 1130–1238 ein, 117944e1 die datierten G2-Zugriffe 123–190. G3 GraphPersistenceContractTest 251–268 prüft die Speichergrenze separat.
- C. Fehlertrigger 1288–1305, 1385–1401 und 1702–1744 treffen Start, Aktion und letzten Satz. Explizites collect nach Wartezeit prüft 1186–1201 konkurrierend, ohne Buchungsfehler. GraphFlowRuntime 132–145 und FlowOccurrences 116–126 legen dafür eine interne Ausführung an und vergeben eine Sequenz. Der Trigger 1740–1744 könnte prüfen, dass beides zurückgerollt wird, der Lauf sammelbar bleibt und ein erneuter Versuch genau einmal zahlt.

### G7 · Archivbericht

- A. DatabaseFactory 19–28 ruft beim regulären Öffnen OrphanFlowRecovery 11–16 auf. Eine gruppierte Abfrage über die ersten beiden Schlüsselspalten von MigrationRecoveryEntity 6–13 liefert je Quellschema und Tabelle eine Logzeile, bei leerem Archiv keine. Kein Schreibzugriff, kein Payload, kein eigener Zustand. Keine Vereinfachung mit belegtem Nutzen.
- B. implementation/orphan-flow-recovery.md 3–13 und produktziele.md 62 bestätigen Bericht und Datenerhalt. Mit 2eb24974 entfielen createArchive, recover und encode des Vorgängers bc962bde, der Bericht blieb. Der historische Klassenname suggeriert noch eine Reparatur. Die eigenständige Diagnose sperrt Room (DiagnosticBootstrap 31–35, ADR-038 29–31).
- C. release/current-smoke/scenario.json 424–434, 1049–1062 enthält einen Archiveintrag. CurrentUpgradeSmokeRoomTest 42–82, 112–139 und UpgradePersistenceProbe 118–127, 237–297 prüfen ihn einschließlich Payload bei Room-Wiederöffnung bzw. signiertem Upgrade. Entferntes Logging, falsche Gruppierung oder Ausgabe der Nutzdaten blieben in diesen Tests unbemerkt. Ein Mehrgruppenfall mit Logprüfung im vorhandenen Robolectric-Test könnte das ohne weiteren Gerätelauf erkennen.

### S1 · Datenbank öffnen

- A. DatabaseFactory 12–21 ist final und zustandslos. AppContainer 86–99, 161 reicht die Instanz durch zwei Konstruktoren für einen Aufruf. Statisches create spart Objekt und Parameter (weiterer Aufruf in DiagnosticFixtures 96). Gemeinsamen builder mit Diagnosesperre, Migrationen und Testdateien erhalten.
- B. DatabaseContract 3–5 liefert nur die Zielversion für AppDatabase 54–55. Den Kommentar zur Upgradegrenze auf upgrade-baseline.json 2–6 und DatabaseFactory 22–23 verweisen lassen (2eb24974, releasing.md 209–226). Das trennt die Zuständigkeiten beim Versionswechsel.
- C. CurrentUpgradeSmokeRoomTest 74–83, 112–138 prüft das Archiv, erkennt aber keinen fehlenden onOpen-Bericht (DatabaseFactory 24–28). G7 im selben Aufbau prüfen. Bei pass 1 die seit Wiederöffnung hinzugekommenen ShadowLog-Einträge für MigrationRecovery isolieren (Seed scenario.json 424–433, erwartete Zeile 1049–1060). Für den unveränderten Seed genau eine neue Meldung „Committed recovery: schema=24 table=flow_run_steps archivedRows=1“ ohne Nutzdaten erwarten.

### S2 · Buchungszuordnung 36 → 37

- A. RewardLedgerMigration 23–33 nutzt dieselbe Quelle für Kopie und zwei EXCEPT-Vergleiche. Trotz dreifachem Join beibehalten. Zeilenzahlen allein übersehen vertauschte Werte.
- B. Seit 4be59995 unterscheiden sich Herkunft und löschwirksamer Besitzer (13–22, 34–41, RewardBookingEntity 11–26). ADR-010 45–66 erklärt auch getrennte Altstornos und fehlende Originale. Keine weitere Dokumentation nötig.
- C. CurrentUpgradeSmokeRoomTest 144–200, 230–293 prüft Kopie, Altfehler und Löschfolgen. 504–532 erzwingt den Abbruch erst nach dem Umbau. Für Zeile 33 in einer isolierten 36er Testkopie nach gültiger Befüllung die FK-Erzwingung außerhalb der Transaktion abschalten (884–888, 36.json 981). Eine Zuordnung auf ein fehlendes Vorkommen setzen. Migration direkt in einer Testtransaktion ausführen und „Reward ledger foreign key violation“ sowie beide Quelltabellen vor Rollback prüfen. Sonst kann das INSERT zuerst scheitern oder der Rollback einen verfrühten Tabellenwechsel verdecken.

### S3 · Schrittpositionen 37 → 38

- A. StepPositionMigration 33–57 sammelt Änderungen vor dem Schreiben und nutzt StepPositionCompaction 12–21. Pro Tabelle ein vorbereitetes UPDATE mit neu gebundenen Werten ersetzt wiederholte execSQL-Aufrufe und spart Argumentarrays. Effekt des Statement-Caches und Laufzeitgewinn unbekannt.
- B. dcfd2d2e, ADR-040 115–116 und today-placement-actions.md 35–44 erklären Datenreparatur und späteres Undo. S8/S9 unterscheiden sich nur in der Version. Keine weitere Dokumentation nötig.
- C. CurrentUpgradeSmokeRoomTest 547–635 prüft beide Startversionen, Ausschlüsse und Wiederöffnung. Der positive Normalfall nutzt SCHEDULED (scenario.json 187–194). Eine offene CONDITION-Gruppe mit Positionen 2, 4 → 0, 1 im selben Aufbau erkennt den Verlust des zweiten zulässigen Typs in StepPositionMigration 26.

### S4 · Timer nach Upgrade 38 → 39

- A. TimerBootMigration 11–14 ergänzt bootCount ohne Tabellenkopie. NULL bewahrt die unbekannte Boot-Zuordnung (TimerSessionEntity 26). Keine Änderung nötig.
- B. Seit 7528b608 erhalten nur laufende Altzeilen mit positiver Restzeit eine Boot-ID. Abgelaufene wechseln zu FINISHED und behalten NULL (TimerSession 54–61, 76–87). „until first recovery“ in Zeile 7 für pausierte und fertige Zeilen einschränken.
- C. CurrentUpgradeSmokeRoomTest 812–859 prüft 36–38, NULL, Neuberechnung und Pause. Der zweite Durchlauf kann trotz erneutem INSERT grün bleiben. TimerManager 116–134 fängt den Triggerfehler ab und behält den alten Snapshot. „Timer reconstruction failed“ beim zweiten reconcile im Testlogger erfassen und ausschließen.

### S5 · Transaktionen und Timerfolgen

- A. RoomTransactionRunner 93–100 kopiert nach der Gültigkeitsabfrage die übrigen Schlüssel erneut, um einzelne Einträge zu entfernen. Iterator mit remove spart die zweite Liste. Nie veröffentlichte Neuerstellungen weiterhin herausfiltern.
- B. bdb5c800 und 509d5d53 erklären die getrennten Mengen (24–31, 67–73). Nur vorbestehende Verluste stornieren und überlebende Starts nach dem äußeren Commit übernehmen (108–110, TimerManager 188–206). architecture-map.md 85–86 passt.
- C. TodayActionIntegrationRobolectricTest 495–525 prüft äußeren Abbruch und Abschluss im selben Commit. Ein innen ausgelöster, außen gefangener Fehler prüft zusätzlich 76–83, 91–92. Äußeren Abbruch, unveränderte DB und leere Timerwarteschlange erwarten.

### S6 · Upgradeprüfung mit Room

- A. CurrentUpgradeSmokeRoomTest 221–245 und 328–354 pflegt Buchungsspalten und COALESCE-Join doppelt. Eine testinterne Projektion spart Doppelpflege und bleibt unabhängig von RewardLedgerMigration 23–32. Testzeilen 559–578, 684–692, 821 per ID statt Arrayposition wählen, damit Umsortieren die Fälle erhält.
- B. 90060001 bündelt Szenarien (upgrade_scenario.py 27–65, app/build.gradle.kts 203–216, releasing.md 217–234). Zeile 833 fixiert 39 erneut trotz DatabaseContract.VERSION in 80. Testnamen mit RestoresEntireSourceSchema (484–543) präzisieren. Geprüft werden Buchungsstruktur, Belege, Zuordnungen, stats, combo_progress und Wiederanlauf.
- C. 144–482 schützt auch inkonsistente Historie und Löschfolgen, 547–779 Ausnahmen, Undo und Transfer, 812–859 siehe S4. Am Folgetag überspringt continue (98–106) die Prüfungen 112–138. Positive XP und danach 0 XP schließen zusätzliche Buchungen beim Wiederholen nicht aus. Im vorhandenen Aufbau Buchungen vor und nach dem zweiten Abschluss vergleichen (vgl. UpgradePersistenceProbe 135–175).

### S7 · Schema 36

- A. 36.json 828–1037 trennt reward_assignments und Herkunft mit Löschkaskade. Den historischen Export mit 31 Tabellen unverändert als unabhängige Eingabe erhalten.
- B. Textgleich mit 7a677c7e, Untergrenze laut upgrade-baseline.json 2–6. Direkter Leser aller vier Exporte auch CI16 (test_current_upgrade_smoke.py 271–303).
- C. S6 144–201, 484–544 prüft Übertrag, Löschung und Rollback. Die reine SQLite-Befüllung in CI16 prüft diese Migration nicht.

### S8 · Schema 37

- A. 37.json 828–978 ersetzt die Zuordnung durch effectiveOccurrenceId mit Index und Löschkaskade, behält die Herkunft. 30 Tabellen. Ableiten aus 36 würde den Test an S2 koppeln.
- B. Textgleich mit 4be59995, passt zu RewardLedgerMigration 16–40. Keine zusätzliche Beschreibung neben S2 nötig.
- C. S6 547–635 prüft die Positionsreparatur ab 36 und 37. Die Callback-Version kommt aus dem Parameter (45–83, 879–903). Ein Vergleich mit database.version im JSON würde vertauschte Versionsfelder 37/38 erkennen.

### S9 · Schema 38

- A. In 38.json unterscheidet sich gegenüber 37 nur Zeile 4. Gleicher Hash, gleiches Setup. Beide Eingaben erhalten, da die Version über den Aufruf von S3 entscheidet.
- B. Textgleich mit dcfd2d2e. upgrade_scenario.py 30–53 erzeugt Lücken nur für 36/37. Das erklärt die Trennung bereits.
- C. Ab 38 läuft nur S4 (S6 812–859). Der gleiche Strukturhash erkennt keine erneut ausgeführte Datenreparatur. Die Versionsprüfung aus S8 deckt nur die Zuordnung der Eingabe ab. In einer separaten 38er Probe offene reguläre Schritte mit Positionen 2 und 4 nach S4 unverändert erwarten.

### S10 · Schema 39

- A. Einzige fachliche Ergänzung gegenüber 38 ist timer_sessions.bootCount als optionales INTEGER (39.json 1121–1194). Generierten Export als Vergleichsstand erhalten.
- B. Textgleich mit 7528b608, passt zu TimerSessionEntity 26 und releasing.md 209–234. Keine zweite Feldliste nötig.
- C. S6 45–83 erzeugt 39 direkt mit Room. CI16 prüft Tabellen, Befüllung und Fremdschlüssel ohne Index- und Setup-SQL. room_schema.py 8–24 prüft Format und Nummer des höchsten Exports. AA13 führt auch Index- und Setup-SQL aus (DiagnosticFixtures 35–62, app/build.gradle.kts 185, CI12 run-diagnostic-lifecycle.py 238–248). Das erkennt nicht ausführbares SQL. Der Vorher-Nachher-Vergleich (105–107, 201–203) hat keine unabhängige Referenz für eine ausführbare, aber falsche Indexdefinition.

### S11 · Gültigkeit gespeicherter Timer

- A. TimerSessionDao 44–46 ordnet gültige IDs, RoomTransactionRunner 93–96 entfernt sie nur aus einer Map. Ohne ORDER BY ts.id entfiele hier eine Ordnungsanforderung. Gemeinsames LIVE_OWNER für alle vier Prüfungen 18–46 erhalten.
- B. Die Kaskade (TimerSessionEntity 9–13) greift nur bei Löschung. Für geschlossene Schritte liefert der DAO 31–39 seit 1274834a auch ungültige Zeilen zum Alarmstorno nach Commit. Kommentar und architecture-map.md 62–65 passen.
- C. TaskWritePathTest 516–553 löscht zwei Aufgaben. Im bestehenden Aufbau 999 Timer mit verschiedenen IDs für denselben offenen Schritt per SQL anlegen und trackExecution(Owner.STEP, stepId) in einer Transaktion ausführen. Für SELECT ts.id mit RoomTrace.bindCounts (72–73) die Bindungszahlen [999, 2] erwarten (998 + 1 und 1 + 1). Das erkennt eine verlorene Bindungsreserve für skippedOn (S5 45–46, DAO 20–21, 44–46).

### S12 · Gesprächsspeicher

- A. Der eindeutige Sequenzindex (AgentMessageEntity 9) passt zu AgentDao 16–26. Der Quellenindex (AgentProposalEntity 9) hilft bei der Suche nach dem ersten offenen Vorschlag nach Zeit und ID nicht (AgentDao 31–35). Ein Index über Status, Zeit und ID könnte die Suche verkürzen. Nutzen gegenüber Schemawechsel und Schreibkosten unbelegt.
- B. „immutable proposal“ (AgentProposalEntity 8, 2a737160) beschreibt nur den gelesenen Stand. Seit d5398278 ersetzt AgentDao 49–50 offene Entwürfe unter derselben ID (SecretaryConversation 234–239, assistant.md 11). Kommentar präzisieren.
- C. AgentPersistenceRobolectricTest 26–62 prüft Status und verspätete Antwort im RAM. Wiederöffnen deckt SecretaryViewModelRobolectricTest 494–529, 542–565 ab. Im ersten Test nach einem Entwurfswechsel den alten Stand erneut anbieten und nach Abschluss sowohl erneut entscheiden als auch replaceDraft mit dem aktuellen Inhalt versuchen. Je null geänderte Zeilen und unveränderter Inhalt, Status und Zeitpunkt prüfen die SQL-Sperren ohne weitere DB.

### S13 · Einstellungen

- A. UiPreferences 110–126, 150–162 verwendet je Abo einen eigenen Listener mit Startwert und idempotenter Abmeldung. Gemeinsamer Ablauf spart doppelte Abmeldelogik. Getrennte Schlüsselfilter erhalten.
- B. Seit b3fa628a speichert UiPreferences 84–107 die drei Werte aus ADR-024 30–38, 47–48 und liefert sie der Fachlogik (AppContainer 101–107). Der Name FocusStepLimitPreferencesTest verdeckt die Kombo- und Kalenderfälle (49–65, 94–107).
- C. Robolectric schützt Fokus-Fallback, Kombo aus neuer Instanz und Abmeldung (41–107), DependencyBoundaryRobolectricTest 61–67 den Theme-Fehler. UpgradePersistenceProbe 79–82, 299–303 prüft in forest_ui nur Theme und Kalender. Umbenannte Kombo-Schlüssel könnten trotz grünem Schreib-/Lesetest alte Werte verlieren.

### S14 · Datenbankänderungen

- A. DatabaseInvalidationSource 8–38 meldet Änderungen an 22 von 30 Tabellen des Schemas 39 ohne Nachladen. Erst PresentationInvalidationSource 214–232 trennt Ziele. Unabhängige Änderungen erhalten, sonst kann stats ein tasks-Signal verdecken.
- B. a18efba2 entfernte dafür conflate. Kommentar 8–9 und architecture-map.md 97–99 passen. Die Auswahl schließt etwa Timer und Chat aus.
- C. DatabaseInvalidationSourceTest 31–65, 73–115, 122–214 prüft Startmenge, Commit, Rollback, unveränderten Abschluss und Transfer mit In-Memory-Room und direkten Executoren. Die identische Zweitliste entdeckt Abweichungen, keine beidseits fehlende Tabelle. Schnelle Folgen bei langsamem Leser bleiben hier ungeprüft. PresentationInvalidationSourceTest 88–101 speist Änderungen selbst ein.

### S15 · Kalender, Uhr und Einstellungsänderungen

- A. CalendarInvalidationSource 19–29 und ClockInvalidationSource 35–47, 105–119 bündeln Impulse bzw. Zeit aus einem Moment. PreferenceInvalidationSource 17–21 vergleicht nur drei von vier Feldern (DisplayPreferences 7–10). Reine Komboänderungen gehen im Signalweg verloren. Ein vollständiger Wertvergleich würde sie erkennen. ComboPolicy 4–24 hat keine Wertgleichheit.
- B. 3718e38c ergänzte den Vergleich um die Pause. b3fa628a erweiterte Snapshot und Listener (UiPreferences 79–82, 110–120), ließ den Vergleich unverändert. ADR-023 17–24 beschreibt den gemeinsamen Rückweg nur allgemein.
- C. EnvironmentInvalidationSourcesTest 50–78, 107–210 schützt Abmeldung, Berechtigungssignal, Tageswechsel, doppelte Stunde und Ticker. 81–105 und OptionsViewModelTest 107–126 lassen reine Komboänderung und Folgeklick aus. OptionsView 268–304 bindet die ganze Regel, OptionsViewModel 145–146 schreibt sie. Bis die Ansicht neu eingelesene Einstellungen bindet, können Gewinn und danach Verfall im Speicher aus (+2, −1) über (+3, −1) zu (+2, −2) führen (OptionsInvalidationRouting 17–22, OptionsViewModel 328–339). Statisches Risiko für die Kettenprüfung. Keine Verhaltensänderung ableiten.

### S16 · Room-Testaufbau

- A. RoomRepositoryFixture 50–57, 97–105 liest erledigte Pflichten direkt beim DAO, offene über die Testmethode RoomRewardRepository 258–261. Beide Kontrollen über RewardDao 191–192, 243–246 führen, auch den Gesamtbestand (XpComboRobolectricTest 123–128). So entfällt ein Testzugang im Produktivcode.
- B. 73570852 beseitigte den Testpfad ohne Ablaufsteuerung. teststrategie.md 51–79 trennt App-Befehle und unabhängige Kontrolle. AssistantRoomFixture 11–27 öffnet dem Nachbarpaket die interne Verdrahtung (AssistantPromptTest 35–42, 232–257). Keine zweite Befehlslogik.
- C. CompletionRoomTest 277–295 schützt Rollback, GraphFlowRuntimePersistenceTest 483–507 einmalige XP nach Neuverdrahtung. ExecutionDatabase 22–27 und AssistantRoomFixture 23–24 setzen keine Satzpause (ApplicationUseCaseComposition 64–72, 128–130). TaskWritePathTest 48–60, 839–888 prüft mit Timer. Eigener Aufbau hier begründet.

### S17 · SQL-Aufzeichnung

- A. RoomTrace 58–69 baut für readSql() nach dem Snapshot zwei Ergebnislisten. Filtern und Abbilden im selben Stream spart die Zwischenliste. AgentTaskIntegrationRobolectricTest 79–82, 307–308 wertet dieselbe Messung fünfmal aus. Eine SQL-Liste reicht.
- B. teststrategie.md 81–95 trennt Versuch und Commit seit b12448eb. 117944e1 erklärt den veralteten Präfix nach Aliaswechsel. RoomTrace 17–22 unterscheidet beide Abfragen über die DAO-Texte (CatalogDao 73–76, FlowOfferDao 25–34). Keine Änderung nötig.
- C. RoomTraceTest 38–50 schützt Nullwerte und Reihenfolge. bindings() 76–77 liefert auch bei einer Abfrage ohne Parameter eine leere Liste. UseCaseRobolectricTest 765–766 filtert zudem auf den Präfix mit WHERE stepId IN. Ein separater Vollscan auf repetition_results fällt bereits durch diesen Filter. In denselben reads() jeden separaten Zugriff ausschließen, die Unterabfrage des LEFT JOIN in ExecutionStepDao 32–46 zulassen. Kein neuer Room-Aufbau.

### H1 · Chatoberfläche

- A. SecretaryComposeHostView 123, 131–133 wiederholt den Retry-Knopf samt ID in Vorschau und Verlauf. Gemeinsame Darstellung bei getrennter Platzierung spart Doppelpflege. Die Eingabelänge wird in 175–187 vor trim geprüft, in SecretaryConversation 123–130 danach. Den Unterschied erhalten, Zählzeitpunkt in assistant.md 5 offen.
- B. SecretaryScreenBinding 12, 26, 36–42 beschreibt Beobachtung nur bei sichtbarem Tab. hide trennt die View, der Activity-Beobachter bleibt (LegacyStateFlowBinder 11–12, MainActivity 310–320). Kommentar zum Lebenszyklus präzisieren. #548 erklärt den Fensterhalter, #612 die zusätzliche Vorschau.
- C. SecretaryHostActionsRobolectricTest 32–87 schützt alte Klicks, Sperre und Entwurf beim Altvorschlag. SecretaryHistoryInstrumentationTest 38–92 prüft zwei Seitenanker und 83 → 40 Nachrichten. 100.000 x plus Leerzeichen sperrt nur die UI. SecretaryViewModelRobolectricTest 261–265 prüft reinen Leerraum und 100.001 x. Randzeichen am Limit und Retry aus der Vorschau fehlen in diesen Fällen.

### H2 · Gesprächssteuerung

- A. SecretaryConversation 379–396 baut je Seite oder Nachricht den sichtbaren Verlauf neu auf. SecretaryScreenState 62–79 kopiert ihn nochmals. Eine gemeinsam genutzte unveränderliche Momentaufnahme spart die zweite lineare Kopie. Bei Verkleinerung die letzten 40 vom alten Speicher lösen, damit subList keinen ganzen Verlauf festhält (74–85, 394–395).
- B. Zur gemeinsamen Transaktion in architecture-map.md 58 siehe U4 B. Die getrennten Einstiege 181–182 stimmen. #548 erklärt Prozessbesitz, #660 Textantworten.
- C. SecretaryViewModelRobolectricTest 129–148, 275–349, 568–618, 693–711, 760–770 schützt Hostwechsel, Revision, Abbruch, SQL und Index. messageQueries filtert nur SELECT * FROM agent_messages. Trotz 248 Seitenschritten bliebe ein zusätzlicher Zugriff auf agent_proposals beim Nachladen unentdeckt. Vor assertReads und trace.clear beim ersten Nachladen (575–577) ausschließen.

### H3 · Gesprächsspeicher anbinden

- A. AgentConversationStore 47 liefert für replaceDraft standardmäßig false (Testadapter in SecretaryViewModelRobolectricTest 773–816). RoomAgentConversationStore 78–80 und AgentDao 49–50 melden so auch echte Konflikte. Eine Pflichtmethode macht fehlende Umsetzung beim Kompilieren sichtbar.
- B. AgentProposalEntity 8 siehe S12. Seit #612 kann sich bei unveränderter ID der offene Entwurf ändern (assistant.md 9–11). Eine Korrektur am gemeinsamen Beleg reicht.
- C. AgentPersistenceRobolectricTest 50–63 verhindert zweite Antwort. Der ViewModel-Test 325–344 prüft erfolgreiche Ersetzung und veraltete Bestätigung nach SELECT, vor dem Schreiben (SecretaryConversation 261–268). Den SQL-Fall mit falschem altem Inhalt bei gleichem PENDING in S12 prüfen.

### H4 · Modellzugriff

- A. Bei freier Auskunft (FormInterpreter 73, SecretaryConversation 169–190) öffnen BundledAssistant 51, 71 und BundledModel 44–49, 122–131 denselben Cache zweimal samt Bereinigung. Ein Pfad je Anfrage spart Dateizugriffe. Keine doppelte Extraktion unterstellt.
- B. #655 und assistant.md 24–44 erklären Deskriptor und Wiederverwendung nach Identität und Länge, #660 den Textpfad. Eingabefortschritt in Zeile 54 präzisieren. Nur review übergibt den Callback an JNI, auch wenn danach eine Auskunft folgt. answer selbst meldet keinen Eingabefortschritt (BundledAssistant 53, 71, NativeInference 15–21).
- C. BundledModelTest 30–315 schützt Wechsel, Abbruch, Altbestand und Wiederanlauf auf 26/35. BundledAssistantInstrumentationTest 14–40 prüft ab 35 Tagestext ohne Modell und echte Vorschau samt 100 %, SignedAssistantProbe 26–38 ebenfalls Vorschau. Defekte JNI-Freitextantworten bleiben dort unentdeckt. check-assistant-apk.py 18–37 prüft GGUF, ABIs und Budgets, keine Lizenzdateien.

### H5 · Tagesauskunft und Prompt

- A. SecretaryConversation 156–162 und AssistantPrompt 33–34, 115–121 puffern denselben Tagesstand. Ein Cache im Prompt spart den zweiten Zustand. Verzögerten Abruf nach review (Conversation 190) erhalten.
- B. 86886bfe trennte Vorschläge von Auskünften wie assistant.md 13–18. AssistantPromptTest 179–315 prüft weiterhin FormInterpreter, Speicherung und Bestätigung. Der Klassenname verdeckt diese Integrationsfälle.
- C. AssistantPromptTest 113–148 schützt einmaliges Lesen und Katalogverzicht. Befehle gehen dort direkt an den Interpreter ohne Tageslieferanten. Null Abrufe erkennen keinen Fehler in Conversation 190. SecretaryViewModelRobolectricTest 419–442 nutzt für den Sollwert ebenfalls AssistantDay.from 34–40. Falsch mitgelieferte erledigte Schritte können durchgehen.

### H6 · Aufgabensuche

- A. Bei fehlendem Treffer laufen matches und candidates mit denselben Argumenten nacheinander (FormInterpreter 132–135, RoomAssistantTaskLookup 23–35, 44–55). Ein gemeinsamer Durchlauf für Treffer und Ersatzwahl spart die zweite sortierte Abfrage. 64 begrenzt nur die Java-Auswahl, CatalogDao 83–86 lässt alle Nicht-ASCII-Titel durch.
- B. 183aced4 trennte Namen von Definitionen. AssistantTaskLookup 7 beschreibt nur die Auswahl. AssistantPrompt 43–50 lädt auch für jeden ins Budget passenden genannten Titel Details. Die Einschränkung auf eine Auswahl gilt für die Bindung in FormInterpreter 154–158.
- C. AssistantPromptTest 48–72, 150–177 schützt eindeutige Auswahl und gezielte Definitionsabrufe, nicht die SQL-Anzahl bei fehlendem Ziel. SecretaryViewModelRobolectricTest 331–339 erkennt nachträgliche Namenskollisionen. Der Testadapter in FormInterpreterTest 16–19 liefert stets leere Treffer.

### H7 · Formular aus Modellfeldern

- A. FormEvidence 13–14, 99–113 wertet mit removeAll alle Zeilen mit demselben Teiltext als berücksichtigt. Ein Modellschritt „Füttern“ kann auch eine ausgelassene Zeile „Füttern vorbereiten“ verdecken. Eine Zuordnung je Zeile würde die Lücke sichtbar machen. Gewollte Mehrfachbezüge offen.
- B. d967636f (#611) führte die fünf Dateien ein, #614 erweiterte sie. assistant.md 7 nennt den nächsten passenden Kalendertag. FormValues 15–19, 66–68 fragt bei „29. Februar“ im Jahr 2026 nach und liefert ab März 2028 den 28. Februar 2029. Sonderfall für die Kettenprüfung festhalten.
- C. FormInterpreterTest 29–40, 245–255 prüft Jahreswechsel und fehlende Zeilen mit anderem Wortlaut. Schaltjahr und überlappende Zeilen fehlen. Mit bestehendem Modellstub (22–27) an deadlineOn und ready prüfbar, ohne JNI.

### H8 · Vorschau und gespeicherter Entwurf

- A. ReviewEdit 27–36 und FormInterpreter 226–227 übernehmen die Duplikatfreigabe nur bei unverändertem Titel. Ein gemeinsamer Entwurfswechsel in ReviewRow spart doppelte Pflege für Editor und Chat.
- B. d5398278 führte ReviewCodec und ReviewEdit ein, 86886bfe die Beschreibung in assistant.md 9–11. ReviewCodec 15, 21–23, 45–47, 54–74 macht die Bundle-Schlüssel von TaskEditorDraft 84–100, 126–140 zum dauerhaften Vertrag von review-1. Ein Querverweis dort macht die Bindung sichtbar.
- C. SecretaryViewModelRobolectricTest 275–348 schützt Wiederöffnung, Revision, Toggle und KeepBoth. AssistantParityScenario 90–95 schreibt und liest mit demselben Codec. Gleichzeitige Schlüsseländerungen blieben für alte Entwürfe unentdeckt. Ein fester review-1-Stand mit Ziel und Original würde sie zeigen.

### H9 · Ältere Vorschläge

- A. SecretaryConversation 198–203 schreibt ReviewCodec, 280 und 372 lesen altes JSON. AgentJsonCodec 14–19, 28–40, 67–85, 105–122 bildet das Altformat für Tests nochmals schreibend ab (AgentTaskIntegrationRobolectricTest 208–223). AssistantPromptTest 266–267, 281–283, 340–341 nutzt definition für Vergleiche. SecretaryViewModelRobolectricTest 667–675 erzeugt CREATE mit dem aktuellen Schreiber. Testhilfe und feste CREATE-Datei könnten Feldpflege im Hauptcode sparen und die Eingabe vom Schreiber lösen. Vor Entfernung alle Aufrufer prüfen.
- B. assistant.md 11, 13–17 und ac5d6c7c trennen Antwort und Altleser zutreffend. delete.json und rename.json aus bb8dc8e3 bewahren 0.2.226-Fingerabdrücke (SecretaryViewModelRobolectricTest 494–566). Keine Doppelpflege.
- C. AgentJsonCodecRobolectricTest 45–74 schützt große Schritte und Textfehler. 76–81 prüft trotz Namen nur einen kurzen DELETE-Fingerabdruck. Ein sonst gültiges UPDATE mit Folgeschritt würde den Wegfall der Sperre in AgentTaskOperation 47–50 erkennen.

### H10 · Vergleich mit manueller Eingabe

- A. EverydayScenario 117–129, 159–167 kann ready für ausgewählte Zeilen beim Zählen und Bewerten doppelt prüfen (AssistantReview 31–32 validiert den Editor). Ein Ergebnis je Zeile reicht für beide Angaben.
- B. #614 erklärt den Editorvergleich, #653 die Alltagsprobe. assistant.md 86 fasst technische Fehler zu weit. FormInterpreter 72–79, 233–249 kann ohne vorherige Vorschau zwei Fehlversuche in eine Rückfrage verwandeln. EverydayScenario 117–124, 146 kann diese bei unklarem Auftrag als CLARIFIED zählen. ERROR erfasst solche Fälle nicht zuverlässig.
- C. AssistantParityScenario 76–110 prüft 50 Neuanlagen, 137 Schritte, Wiederholungs-IDs und fünf Room-Tabellen gegen den Editor. JSONL 40 erzwingt Retry. Gerätevergleich und 36 Alltagsfälle nur per Argument (BundledAssistantInstrumentationTest 41–46). SignedAssistantProbe 31–39 endet vor dem Bestätigen und prüft keine Sperre vor „Einmalig“. Auswahl und Commit separat in SecretaryViewModelRobolectricTest 275–348.

### V1 · Zustand der Aufgabenverwaltung

- A. TaskManagementViewModel 250–254, 276–285 setzt bei Ladefehler intern catalogLoading zurück. Ist dieselbe Meldung nach Wiederherstellung offen, liefert PendingRequests 30–34 dieselbe Schlange. Der frühe Rücksprung kann den StateFlow bis zur nächsten Veröffentlichung, etwa einer Quittung, auf „lädt“ lassen. Die Positionswiederherstellung betrifft hier die Compose-Testvorschau (TodayComposeScreen 87, 206–207, MainActivity 139–142, DashboardRenderer 304–314). Eine gemeinsame Veröffentlichung von Ladeende und Anfragen würde zwei Zustände vermeiden. Verhalten zuerst festhalten.
- B. #271 erklärt den eigenen Bildschirmzustand, #466 die gemeinsamen Filter. „only screen input“ (ViewModel 102) übersieht bindControls 92–94 und MainActivity 137. Den Kommentar auf dispatch-Aktionen begrenzen, damit der zweite Weg über T2 erkennbar ist.
- C. PresentationStateRobolectricTest 1279–1293, 1447–1460 schützt erfolgreiche Aktualisierung. Mit werfender TaskCatalogQuery das ViewModel zweimal am selben Handle starten. Nach dem zweiten Start am StateFlow auf eine offene Anfrage und catalogLoading=false prüfen. Der DirectExecutor 1836–1839 genügt.

### V2 · Anfragen und Rückmeldungen

- A. TaskManagementRequestHost 21–32 verwirft bei jedem ERROR die Verschiebevorschau, auch bei Katalog- oder Löschfehlern (TaskManagementViewModel 181–204, 250–254). DashboardRenderer 271–273 trifft je nach vorhandenem Host beide Tageslisten, TaskRowDrag 80–85 setzt die Ordnung zurück. Ob fremde Fehler die Vorschau aufheben sollen, bleibt offen.
- B. #636 erklärt die gemeinsame ID-Sicherung. teststrategie.md 17–26 verweist auf den zweifachen Wiederanlauf. Die alten all_tasks-Schlüssel und das Präfix im TaskManagementRequestSavedStateAdapter 15–16 sind durch UiComponentRobolectricTest 116–175 als Kompatibilitätsgrenze belegt. Keine zweite Beschreibung nötig.
- C. PresentationStateRobolectricTest 1635–1697 schützt verspätete Bestätigung, UiComponentRobolectricTest 303–327 den negativen Button. INFO einmal, Katalog- und Verschiebefehler je zweimal vor Quittung zeigen. Quittungen und Rücknahmen zählen. Aktuell lösen beide Fehler je eine Rücknahme aus, INFO quittiert sofort.

### V3 · Gesicherte Listensteuerung

- A. TaskManagementSavedStateAdapter 30–39 wandelt die Kartenliste in ein LinkedHashSet, TaskManagementPresentationState 34–35 kopiert es sofort nochmals. Einmaliges defensives Übernehmen der Liste im Konstruktor spart beim Wiederherstellen einen Mengendurchlauf.
- B. #503 erklärt den lokalen Wochentag. architecture-map.md 200–201 nennt Filter gemeinsam, der lokale Sortierwochentag fehlt. Der Zusatz bei der Verwaltung macht verständlich, warum TaskListSavedControls 37–40 weekday nur liest.
- C. TaskManagementSavedStateAdapterTest 43–52 prüft nach exakter Schlüsselmenge drei Ausschlüsse doppelt. Stattdessen unbekannten Modus, Status und gemischte gültige und alte Slot- und Rhythmusnamen prüfen. So fallen fehlende Rückfälle auf LIST und ACTIVE oder der Verlust gültiger Werte auf (Adapter 31–39, TaskListSavedControls 27–34, 46–60).

### V4 · Filterdialog und Projektion

- A. TaskListControls 127–144 bietet ARCHIVED auch bei fortbestehendem SORT an und wechselt ggf. zu ALL. MainActivity 137 reicht an T2 62–66 weiter. V1 92–94, 120–122 erzwingt dann ACTIVE. Die Statuswahl kann wirkungslos bleiben. withStatus und withQuery in 140 kopieren zweimal beide Mengen (TaskListFilter 20–25, 38–43).
- B. #421 und produktziele.md 3 erklären den Einstieg. TaskListProjectionTest 23–61 vermischt reine Y1/T1-Regeln mit V5 57–61. 23–56 und die Schlüsselprüfung in 58 sind ohne app ausführbar.
- C. UiComponentRobolectricTest 461–491 prüft Abbruch und ARCHIVED → ALL samt Suche und Sortierung über Rückrufe. Er erreicht den gespeicherten Status bei SORT nicht. TaskListProjectionTest 53–56 zählt rows, PresentationStateRobolectricTest 1546–1558 prüft nur today.taskCount. Für T1 den ALL-Zähler mit drei Platzierungen bei zwei Definitionen getrennt von der Zeilenzahl prüfen.

### V5 · Verschiebevorschau

- A. TaskListDrop 78–105 berechnet die Einfügeposition an drei Stellen. Eine gemeinsame Berechnung für Vorschau und Prüfung spart Wiederholung. Der Nachbarwechsel in einen anderen Slot (82–86) bleibt ein Auftrag ohne Umordnung.
- B. #454 und #633 erklären die sofortige Vorschau auf T1-Zeilen. Kommentar 123 ist stärker als 90–96. A nach C aus [A,B,C] bleibt auch für [A,C,B] als Vorschau [C,A,B] bestehen. Nur der Quellindex wird mit dem alten Stand verglichen.
- C. PresentationStateRobolectricTest 1555–1599 prüft Ziele, TaskDragGroupBoundsTest 39–72 Gruppen, TodayProductInteractionScenario 202–214, 229–245 Vorschau bei blockierter DB nur für TODAY und Activity-Neuanlage für beide Listen. Im JVM-Fall Quellindex gleich lassen und Ziel verschieben. Bei Nachbarn gleichen und anderen Slot unterscheiden und Vorschau und Auftragszahl separat prüfen. Erwartung bei geänderter Fremdreihenfolge offen.

### V6 · Verwaltung in Compose

- A. TaskManagementComposeHostView 69–75, 107–123 und TaskManagementComposeScreen 59–76 erhalten im erzwungenen Test-Drag nur einen Schlüssel. Ohne Zeigerhöhe bleibt die Zielmarkierung aus. Der Sonderpfad schützt diese Darstellung nicht.
- B. architecture-map.md 200–204 trennt Zustand und Darstellung. d850d596 erklärt den echten Scrollmesspunkt (HostView 79–86, Screen 93–112). Beibehalten.
- C. TaskManagementComposeGoldenRobolectricTest 46, 94 siehe V11. GraphFlowRunWaitInstrumentationTest 68–79 öffnet die Vorschau tatsächlich. Zwei Läufe in TaskManagementComposeFixture 23–26 erreichen den Überhang ab drei (TaskManagementRunningFlows 56–76) nicht.

### V7 · Karten, Auswahl und Aktionen

- A. TaskManagementComposeControls 284–301 und TaskManagementComposeRows 345–360, 448–470 pflegen dieselben Slot- und Rhythmusressourcen doppelt. Eine Zuordnung verhindert abweichende Anzeige und Ansage.
- B. 7e5e4882 benannte AllTasks in TaskManagement um. ADR-034 21–38 nennt die Verwaltung weiter Alles-Tab, produktziele.md 3 trennt beide. Das erschwert das Auffinden der zuständigen Karten.
- C. TaskManagementComposePrimitives 109–124 übergibt Auswahl über Stil und Fettdruck. MobileComposePrimitives 135–145 meldet eine Taste ohne Auswahlzustand. TaskManagementComposeInstrumentationTest 28–64 prüft Filterwirkung, 224–245 Schrittaktionen, nicht die Auswahlansage der Filterchips. Bei Schritttreffern fehlt der Zuklappversuch (70–83). Rows 151–173, 437–445 bietet ihn an, Y2 TaskManagementUiState 79–80 erzwingt offen, V1 126–128 ändert den manuellen Kartenstand.

### V8 · Gesten und Zielwahl

- A. TaskManagementComposeDrag 83–95 nimmt außer der Quelle jeden Schlüssel, auch Slotköpfe. TaskManagementComposeScreen 74–76, 193–199 erfasst und markiert auch diese (TaskManagementComposeRows 57–76, 292–300, 472–481), TaskManagementComposeDispatcher 36–65 verwirft ungeeignete. Gemeinsame Zielprüfung könnte wirkungslose Markierungen und temporäre Filterkopien je Bewegung vermeiden. Tatsächliche Anzeige am Gerät offen.
- B. 856ecd54 erklärt geteilte Zeilenindizes (Dispatcher 68–87, 130–131). produktziele.md 34–35 nennt ausschließlich Drag, tatsächlich sind auch Bedienhilfen aktiv (TaskManagementComposeRows 315–352, ADR-034 45–47).
- C. TaskManagementComposeDragTest 20–40 und DispatcherTest 13–39, 72–104 prüfen Geometrie, Schlüssel, Such- und Slotgrenzen getrennt. TaskManagementComposeInstrumentationTest 147–220 belegt Tausch und Randscrollen. Übereinstimmung von Markierung und Auftrag bei ungültigen Zielen bleibt offen.

### V9 · Verwaltungsbefehle mit Room

- A. TaskManagementFeatureRobolectricTest 236–244, 451–456, 778–781, 836–840 verwirft die von TaskDefinitions.create 43–48 gelieferte ID und liest pro Titel alle Aufgaben. Direkte IDs sparen Abfragen und die Annahme eindeutiger Titel.
- B. Seit 73570852 (#645) bezieht der Test die Befehle aus ApplicationUseCaseComposition (63–75). architecture-map.md 159, 164 trifft Platzierung und Transfer, für Filter führt der Verweis ins Leere. TaskManagementUiStateTest 62–78, 175–198 prüft sie.
- C. Trigger und RoomTrace belegen Rangkorrektur, Wiederholung und Rollback bis zur Buchung (148–215, 746–814), zusätzlich zu D5/D8. Beim Rangabbruch 199–205 genügt jede RuntimeException. Ein früher Fehler lässt den Rollback unbewiesen. Die Ursache wie in 759–760 prüfen.

### V10 · Verwaltungsinteraktion

- A. TaskManagementComposeHarnessActivity 22–41 baut den Katalog zweimal (TaskManagementComposeFixture 29–32) und ersetzt den ersten Zustand sofort. 63–90 führt Aktionen lokal nach, während TaskManagementViewModel 108–128 den gemeinsamen Listenbesitzer nutzt. Das kostet Aufbau und lässt Filterpfade auseinanderlaufen.
- B. Fixture 20–35 speist DispatcherTest 15, Goldens 37–47 und Gerätefälle 96–122. Die Phasenkommentare (auch Harness 15) verdecken diese Mehrfachnutzung seit #466. all-tasks-characterization.md 3–16 nennt keinen Verwaltungsgestentest.
- C. TaskManagementComposeInstrumentationTest 146–167, 169–220, 223–246 prüft echten Tauschauftrag, Randscrollen, Stopp und Bedienhilfen. Am Rand reicht „drop“, das TaskManagementComposeScreen 160–168 auch bei handled=false meldet. Der Auftrag kann dort ausbleiben. X13 1447–1460 prüft ViewModel, Room und Rückprojektion zusammen, getrennt vom Gestentest.

### V11 · Bildvergleiche der Verwaltung

- A. TaskManagementComposeGoldenRobolectricTest 39–55 baut dieselbe offene Morgenkarte viermal. Ein benannter Zustand vermeidet Drift zwischen Standard-, Größen- und Nachtfällen. Zehn separate Activity-Aufbauten bleiben (58–113).
- B. d850d596 entfernte vier Szenarien samt Bildern und Registereinträgen. golden-risks.tsv 12 (AT-04) nennt einen leeren Bestand. Test 47–48 und TaskManagementComposeFixture 35–62 zeigen ein leeres Archiv bei vier aktiven Aufgaben. AT-10 (17) siehe V6. Test 46, 94 setzt nur die Quelle, ohne Zeigerhöhe fehlt der Zielstrich.
- C. Alle zehn PNG dekodiert. Paarvergleich der acht hellen Referenzen mit 824 × 1404 Pixeln nach Test 67–68 und GoldenAssertions 129–144, 204–208. Pixel zählen bei maximaler absoluter RGB-Kanaldifferenz über 64, Fehler erst über 10 %. 26 von 28 Paaren bleiben darunter. standard gegen empty-status 31.856 von 1.156.896 (2,75 %), gegen filters-dropdown 38.104 (3,29 %), gegen sort-drag-targets 76.586 (6,62 %). Ein Standardbild als Ersatz würde jeden anderen gleich großen hellen Fall bestehen. Statischer Bildvergleich, keine Neudarstellung.

### V12 · Großer Katalog und Rückkehr

- A. TaskCatalogScaleTest 33–35 zählt nur SELECT am Stringanfang. Anders als RoomTrace 85–95 (Host) übersieht die eigene Geräteauswertung zusätzliche WITH-Lesezugriffe. Einheitliche Erkennung macht den Abfragevergleich belastbarer.
- B. all-tasks-characterization.md 14–16 nennt nur den nativen Pfad. Seit #666 durchläuft TaskListViewportTest 46–68 auch Compose. ComposeCatalogViewport 59–68 zählt zudem für TaskCardComparisonInstrumentationTest 197–214. Der zweite Nutzer erklärt den separaten Helfer.
- C. TaskCatalogScaleTest 38–66 sichert drei SELECTs für 1.200 Aufgaben (#401). Slotfolge und Anzahl allein erkennen keine vertauschten Platzierungs-IDs bei gleicher Belegung. TaskListViewportTest 139–155, 169–225 vergleicht beide Rückkehrpositionen mit 3 px Toleranz. Nur Views begrenzen montierte Zeilen. Die Zeit bis OnPreDraw steht im Log, der 90-s-Wächter prüft Ankunft ohne eigenes Framebudget.

### F1 · Prozessstart und Verdrahtung

- A. AppExecutors 8–17 dupliziert die Daemon-Erzeugung. Gemeinsame Fabrik spart die zweite Definition. Getrennte Warteschlangen bewahren, Widget-Lesen und -Aktionen teilen eine (AppContainer 105, 125, TaskActionReceiver 22).
- B. architecture-map.md 46, 218–221 und #548 erklären Verdrahtung und prozessweites Gespräch (AppContainer 149–155). AppExecutors 6 erwähnt nur Widgets, Timer fehlen.
- C. WidgetObservableUpdateTest 46–84 prüft Start und Stopp direkt am Koordinator. Ein entfallener Startaufruf in AutoSecretaryApplication 17 bliebe dort grün.

### F2 · Tagesvorbereitung

- A. CurrentDayPreparation 14, 55–76 verschachtelt zwei Dreiergrenzen. Bei wiederholtem Datumswechsel sind bis zu neun executePrepared-Aufrufe für eine Agenda möglich. Ein gemeinsames Limit würde die Fehlerschwelle ändern. Kein gemessener Engpass, Grenzen erhalten.
- B. #520 und architecture-map.md 91–94 erklären die gemeinsame Schreibgrenze (MaterializeDueOccurrences 88–98). FlowWakeWorker 19 nutzt nur Aktivierung samt Neuplanung (79–82), auch ohne Änderung.
- C. TaskWritePathTest 569–593 prüft Timer vor Weckplanung. SecretaryViewModelRobolectricTest 381–417 wechselt den Tag vor dem Lesen. Wechsel während agenda und Abbruch bei instabilem Datum (58–61) bleiben dort offen.

### F3 · Activity und Startziel

- A. MainActivity 115, 120–132, 268–271 bindet AUTO und TASK_LIST, gleich darauf liefert AppShellViewModel 46–49 die tatsächliche Palette und das gespeicherte Ziel. Direkte Erstbindung dieser Werte spart die vorläufige Auswahl und zwei Uhrzugriffe. Kein sichtbares Flackern belegt.
- B. #279 und ADR-026 30–42 erklären Shell und Host. Der Headerflug läuft heute nur nach Wahl „Aufgabe“ (MainActivity 342–356, TaskEditorNavigator 30–34), „Ablauf“ startet FlowSetupActivity. Vom Widget bleibt selbst „Aufgabe“ ohne Flug (AppDestination 33–38, MainActivity 439–441).
- C. PresentationStateRobolectricTest 494–513 prüft die Shell isoliert. OptionsActivityRecreationRobolectricTest 30–59 prüft den Updatefehler. Beide erkennen keine falsche Erstbindung oder doppelte Erstellungswahl nach Widget-Start und Activity-Neuanlage (MainActivity 331–352, 439–441).

### F4 · Shell und Fußleiste

- A. MainActivity 274–281 → AppShellAction 5–20 → AppShellViewModel 74–93 verpackt nur ein Ziel und entpackt es per Typprüfung. Auch ein erneuter Tipp aufs aktive Ziel speichert und veröffentlicht ein neues Objekt (AppShellScreenState 27–29), worauf render 291–322 erneut bindet. Direkte Zielwahl spart den Wrapper. Vor Unterdrückung gleicher Ziele Nebenwirkungen der Bindung prüfen.
- B. architecture-map.md 198–199 beschreibt die Trennung von Shell und Heute seit 10e1777e. Gemeinsame AppAppearance seit 18266b56. AppShellViewModel 67–72, 105–112 liest zusätzlich den früheren Listenbereich (bereits in 003cecc6).
- C. PresentationStateRobolectricTest 494–527 schützt Palette und Minutentakt, UiComponentRobolectricTest 89–110, 495–519 Altzustand und Klick. Im Klicktest MANAGEMENT binden und Auswahl von TASK_LIST prüfen (FooterNavigationView 86–91).

### F5 · Editorziele

- A. MainActivity 331–351 und TaskEditorNavigator 25–35 prüfen beide den offenen Entwurf und taskId == null. Einmal entscheiden spart Cast und doppelte Verzweigung. Bei Neuanlage erst Wahl oder Abbruch quittieren, damit die Wahl bei Rotation bleibt.
- B. ADR-026 41–42 verortet den Headerflug vor AppNavigator. Seit der Typwahl (06cd96b8) startet ihn der Navigator erst nach „Aufgabe“ (30–32). Das erklärt den Pfad ohne Flug bei „Ablauf“ (F3).
- C. PresentationStateRobolectricTest 1727–1743 überspringt die Wahl, FlowProductEditorInstrumentationTest 48–54 prüft Activity-Neuanlage bei offener Typwahl (ProductActivitySession 46–50). In UiComponentRobolectricTest 217–220 zunächst abbrechen, Hauptlooper abarbeiten, erneut öffnen und einen anderen sichtbaren Dialog verlangen. Das erkennt einen belegten Zielplatz (AppShellViewModel 59–64) ohne Gerät.

### F6 · Offene Hostanfragen

- A. SavedRequests 50–75 baut eine private ArrayList auf und PendingRequests 16–17 kopiert sie erneut. Interne Übernahme spart die zweite Kopie, fremde Listen weiter schützen. Nur enqueue 30–34 bündelt gleiche Arbeit. restore erhält auch gleiche Inhalte mit verschiedenen IDs.
- B. Seit e4166c02 teilen vier Adapter das Format, auch TodayRequestSavedStateAdapter 12–24 (Q3). teststrategie.md 17–27 belegt die Zählersicherung. Keine eigene Formatbeschreibung je Adapter nötig.
- C. TodayRequestSavedStateAdapterTest 18–40 schützt fehlerhafte Einträge und die höchste Nummer, PresentationStateRobolectricTest 1635–1662 alte Antworten. Bei zwei gültigen Einträgen mit derselben ID nimmt find den ersten, acknowledge entfernt beide, replace ersetzt beide (PendingRequests 25–27, 37–49). Der beschädigte Speicherstand fehlt im Adaptertest. Kein regulärer Erzeuger dafür belegt.

### F7 · Ereignisse verteilen

- A. DashboardInvalidationRouting 26–30, 45–60 liest für jede Meldung loadedDate unter stateLock (TodayViewModel 168–170, 567–569). Nur der Minutentakt braucht es. Spätes Lesen spart Sperren vor der Bündelung, auch bei Room-Meldungen.
- B. Seit d5b9cc55 und a18efba2 trennt die gemeinsame Quelle die Leser (architecture-map.md 97–103). OptionsInvalidationRouting 17–22 und AppAppearance 20–24 pflegen denselben Filter doppelt. Eine Definition verhindert Abweichungen. DashboardInvalidationRouting 35–42 lässt INITIAL aus.
- C. PresentationInvalidationSourceTest 141–158 prüft stats und reward_bookings gemeinsam. combo_progress und repetition_results einzeln vor task_resumptions einspeisen. Bleibt letzteres die erste Widget-Meldung, schützt das auch die beiden weiteren Ausnahmen in PresentationInvalidationSource 222–231 ohne neuen Testaufbau.

### F8 · Leseaufträge bündeln

- A. DayRefresh 14–18 erzeugt bei jeder Zusammenfassung ein Objekt (LatestReadPipeline 46–51). Deckt next alle bisherigen Bedarfe, ist es bereits das Ergebnis einschließlich seiner Uhr. Bei 1.000 vor der Entnahme gebündelten gleichen DB-Signalen entfallen rechnerisch 999 Objekte.
- B. 380212a5 bündelt je Leser bis zur Entnahme beim Vorbereiten (DayRefresh 41–53, LatestReadPipeline 41–50, 67–78). architecture-map.md 97–101 erklärt den Abbruch. Ein Verweis auf diese Grenze unterscheidet wartende von laufender Arbeit bei Heute und Widget (TodayViewModel 170–172, WidgetUpdateCoordinator 192–200).
- C. DayRefreshTest 23–35, 51–56 gibt auch dem letzten DB-Signal eine Uhr. Für Heute bleibt die Uhr bei DATABASE null, widgetChanges ergänzt sie (PresentationInvalidationSource 51–58, 121–126, 164–173). CLOCK → DATABASE für Heute vor der gemeinsamen Entnahme mit Uhr null und beiden Bedarfen prüfen. TodayContentReaderTest 156–169 sendet DATABASE erst während des laufenden Lesens. Sonst bleibt der Rückgriff auf den alten Zeitpunkt statt currentDate unentdeckt (TodayContentReader 40–43).

### F9 · Optionsansicht und Eingaben

- A. OptionsView 212–233, 288–299 färbt Auswahl und Rand dreimal gleich. Eine gemeinsame Methode spart die Kopien. Nur die Fokusgrenze setzt zusätzlich setSelected (227).
- B. 3718e38c führte OptionsActionSink 3–6 ein. DashboardRenderer 120–121, 226 und MainActivity 136 verbinden auch die Laufübersicht der Verwaltung mit demselben Eingang (ADR-023 17–20). Getrennte Eingänge würden den Vertrag doppeln.
- C. OptionsViewTest 33–83 prüft Fokuswahl und zwei Klicks ab derselben Pause. Im selben Robolectric-Aufbau eine abweichende Komboregel binden und nach jedem Einzelklick auch die unveränderten Felder der Aktion prüfen. Das trennt vertauschte Regler vom fehlenden Rückweg in S15.

### F10 · Optionszustand und Updateablauf

- A. OptionsViewModel 99–116, 328–339 zerlegt DisplayPreferences 7–10 in vier Werte, die OptionsScreenState 60–88 bei jedem Wechsel weiterreicht. Das unveränderliche Objekt zusammenhalten spart wiederholte Feldübergaben. Die Palette braucht zusätzlich die Uhrzeit.
- B. b3fa628a ergänzte die Kombo in allen Kopien. Seit e4166c02 behält OptionsScreenState 57 die Warteschlange über PendingRequests 16–18 bei. OptionsViewModel 392–395 speichert so nur geänderte Aufträge (ADR-023 30–33).
- C. OptionsViewModelTest 384–395, 526–529 prüft die Bündelung weiterer Installationsaufträge erst nach synchronem Download in READY. Mit dem vorhandenen QueuedUpdateExecutor 531–546 während DOWNLOADING erneut klicken und anschließend genau einen Download und Installationsauftrag prüfen. 412–425 startet check() erst über queued.runPending() nach onCleared().

### F11 · Optionen und Systemaufrufe

- A. OptionsRequestHost 72–81 startet in den Dialogrückrufen Einstellungen bzw. Releases vor der ID-Prüfung. Bei doppeltem Rückruf kann die Wirkung trotz verworfener Statusmeldung zweimal eintreten (OptionsViewModel 301–307, 382–383). Einmalige Ausführung würde einen zweiten Startversuch vermeiden. Auftreten am Gerät offen.
- B. Seit 3718e38c bestehen stabile IDs. ADR-023 30–34 beim Schutz verspäteter Rückrufe zwischen Warteschlange und externer Wirkung unterscheiden.
- C. OptionsActivityRecreationRobolectricTest 38–58 belegt erneuten Fehlerdialog und Abbruch. OptionsViewModelTest 219–232 ruft Öffnen zweimal auf, zählt Starts nur vor dem zweiten Aufruf. Der Testadapter (365–367) erhält zwei Aufrufversuche und meldet jeweils false. Nur der erste Fehler wird verarbeitet. Kein erfolgreicher Android-Start belegt.

### F12 · Update-Dialoge

- A. AndroidUpdateDialogs 19–50 unterscheidet beim Angebot Aufschub und Abbruch. AndroidUpdatePlatform 37–73 meldet Installer- und Einstellungsfehler zurück, der Release-Link protokolliert Fehler nur. Installer und Releases teilen launch, Einstellungen nutzen den eigenen Launcher. Keine weitere Schicht nötig.
- B. Seit fc69e5d8 bestätigt openInstallSettings nur den Start (UpdatePlatform 9–10). MainActivity 102–104, 151–157 und OptionsRequestHost 32–35 prüfen die Freigabe bei Rückkehr, passend zu ADR-023 38–41.
- C. AndroidUpdateDialogsRobolectricTest 41–115 prüft auf API 26/35 positive Tasten und synchronen Startfehler mit Wiederholung. Vertauschte Aufschub- und Abbruchrückrufe blieben unentdeckt. Je ein frisches Angebot über BUTTON_NEGATIVE und cancel() schließen und mit getrennten Zählern ausschließlich Aufschub bzw. Abbruch erwarten.

### F13 · Kalenderzugriff

- A. OptionsView 250–260 liest nur Kalenderstatus und Recht. CalendarUiState 25–50 kopiert dennoch alle Termine des bereits unveränderlichen CalendarResult.Success 23–27. Übernahme spart die Kopie (C2).
- B. Seit a3c96a7b bestimmen Tag, Zone, Richtlinie und Recht die Wiederverwendung. architecture-map.md 101–103 trifft auch die heutige Minutenfrist (CalendarRepository 135–159).
- C. CalendarIntegrationRobolectricTest 241–294 sichert gemeinsame Wiederholung, hängt aber bis zu 500 × 10 ms an Threadzustand und privatem Methodennamen. RecordingCalendarProvider 45–54 liefert alle Zeilen ungefiltert. Tests 88–104, 137–144 prüfen Konto. Ein Wegfall von Sichtbarkeit, Absage oder Ablehnung (Repository 195–199) bliebe unbemerkt.

### F14 · Widget-Aktualisierung

- A. TaskWidgetProvider 20–39 reicht Manager, ID und Optionen weiter. WidgetUpdateCoordinator 113–125 nutzt nur die Leerprüfung der ID-Liste, 206–208, 238–242 liest alle IDs und Maße vom Host. Ein gemeinsamer Aufruf für Aktualisierung und Größenwechsel spart die doppelten Fehlerpfade. Bei null oder leerer Liste sofort quittieren und installierte Widgets neu abgleichen.
- B. Seit f7963f48 trennt die Vorbereitung die auf diesen Durchlauf wartenden Quittungen von späteren (Coordinator 196–200, 221–234). Das erklärt die Liste trotz gebündelter Leseanforderungen seit 380212a5. architecture-map.md 97–101, 176 und Test 170–188 passen.
- C. WidgetObservableUpdateTest 110–128 übergibt alle installierten IDs, 170–185 ändert keine Maße. Im Viererfall nur eine ID anfordern und beim Größenwechsel abweichende Hostmaße setzen. Das erkennt versehentliche Teilaktualisierung und veraltete Größe ohne weiteren Testaufbau.

### F15 · Widget-Darstellung und Aktionen

- A. WidgetRemoteViewsFactory 84–104 wiederholt Sichtbarkeit und Bindung der Schritte für drei Größen. Gemeinsame Bindung für alle außer SMALL spart zwei der drei Pflegestellen. WidgetSizeClassifier 9–15 hält die Schwellen bereits zentral.
- B. WidgetForestCache 11–15 verspricht ein geprüftes Binder-Budget. WidgetRemoteViewsFactoryTest 59–75 prüft seit mindestens efc36bed nur das TALL-Parcel, 179–205 Wiederverwendung und einzelne Waldbitmaps. Die Speichergrenzen getrennt benennen. Weder Verdrängung nach 20 Einträgen noch die Gesamtgröße bei xxhdpi sind damit belegt.
- C. Factory 141–145 öffnet bei requiresApp die App, kündigt aber stets „Schritt … umschalten“ an (strings.xml 35). Der Metadatentest 118–134 prüft nur normale Schritte. Beim in W3 vorgeschlagenen Klickfall auch die Beschreibung mit dem tatsächlichen Ziel abgleichen. WidgetSizeClassifierTest 18–28 schützt Schwellen und Standard.

### F16 · Widget-Projektionstests

- A. DashboardFixtures 69–75, WidgetPresenterTest 52–54 und WidgetRemoteViewsFactoryTest 128–133 wiederholen „3 Sätze · 8 Wiederholungen“. Der Mapper liefert über StepTextFormatter „3 × 8 Wdh. · 60 kg“ (WidgetDashboardMapperTest 83–85, strings.xml 380). Den Wortlaut beim Mapper und die Weitergabe anhand der Eingabe prüfen spart parallele Textpflege.
- B. WidgetDashboardMapperTest 44–62 nutzt AgendaReference 14–18, 31–36 mit vollständigem Dashboard. Seit 7ad28325 liest das Widget gezielt. TodayPlacementRoomTest 364–371 prüft die gezielte Detailauswahl, 106 und 481 die Abbildung. Zum Gleichlauf siehe today-placement-actions.md 69–72. Der Test selbst läuft laut Zeile 30 nur auf API 35.
- C. WidgetPresenterTest 88–132 prüft Minutenwechsel, Gleichstand und Zeitumstellung. Bei „Urlaub“ 39–56 ist der Arzttermin bereits vorbei (DashboardFixtures 86–89). Mit demselben Kalender vor 10:15 UTC wäre erkennbar, ob der erste ganztägige Eintrag weiterhin Vorrang hat (WidgetPresenter 122–126).

### F17 · TimerSessionTest

- A. TimerSessionTest 13–42 prüft Zustandswechsel der unveränderlichen Sitzung mit einer gemeinsamen JVM-Fixture. Keine zusätzliche Infrastruktur nötig.
- B. Der Name finishDoesNotCompleteTheTask… (28–35) verspricht eine Aufgabenprüfung ohne Aufgabe. Seit 7528b608 prüft 21–25 auch den Bootzähler beim Fortsetzen. Für Wiederherstellung und Alarme ist architecture-map.md 62–70 mit TaskWritePathTest 219–285, 666 ff. treffender als der Einzelverweis 180.
- C. Zeile 32 prüft 0 erst nach finished(). Beim noch laufenden Timer eine Millisekunde vor und nach der Frist 1 bzw. 0 erwarten. Das schützt die Untergrenze in TimerSession 49–51, auf deren exakte Null TimerManager 350–351 beim verspäteten Takt angewiesen ist.

### E1 · Editor und Host

- A. TaskEditorCoordinator 82–96 blendet das Dashboard schon bei loading aus, montiert aber noch keinen Host. MainActivity 164–175 leitet Zurück dann zur Shell weiter, obwohl TaskEditorStateReducer 29–32 DISMISS kennt. Eine Entscheidung anhand des offenen Zustands samt Generation könnte das Durchreichen vermeiden. Sollverhalten offen.
- B. architecture-map.md 208–209 verweist auf den historischen ADR-022 (3). Ein direkter Verweis auf TaskEditorComposeHostView 76–96 zeigt seit 99f4b9e1, welche Generation ein Picker festhält.
- C. TaskEditorHostActionsRobolectricTest 33–65 prüft den echten Picker, PresentationContractsRobolectricTest 136–191 die Montage, PresentationStateRobolectricTest 744–759 den direkten Schließbefehl. Zurück vor der ersten Montage bleibt offen.

### E2 · Laden und Speichern

- A. TaskEditorViewModel 212–219, 350–356 setzt intern closed und veröffentlicht über publishRequests 378–390. Ein identischer offener Fehler oder FLOW-Auftrag kann die Schlange unverändert lassen (PendingRequests 30–34). Der StateFlow kann bis zur Quittung loading zeigen. Beim Wiederherstellungsfehler 142–144 wird dagegen auch bei gleicher Schlange veröffentlicht. Ladeende und Anfragen gemeinsam zu veröffentlichen vermeidet den Zwischenstand (V1).
- B. 56740c3f führte den Rückblick ein. produktziele.md 46–49 beschreibt ihn als stabil. Das ViewModel 119–131 lädt ihn beim Wiederherstellen neu. Ein Hinweis auf diese Grenze erklärt Änderungen trotz gleichem Entwurf.
- C. TaskEditorSaveBoundaryRobolectricTest 39–108 schützt Commit trotz Tagesfehler, TaskEditorFeatureRobolectricTest 64–87 die Historienabfrage. In PresentationStateRobolectricTest 1010–1027 vor Quittung dieselbe fehlende Aufgabe erneut öffnen, geschlossenen Zustand und genau eine Meldung prüfen.

### E3 · Rückmeldungen und Ablaufübergabe

- A. TaskEditorRequest 23–34, TaskEditorViewModel 218 und TaskEditorRequestHost 30–40. FLOW erzwingt und vergleicht den Platzhalter „Ablauf bearbeiten“, obwohl allein die Aufgaben-ID den Start bestimmt. ID-Vergleich für FLOW würde die Bündelung vom Text lösen. Kein abweichender Text im regulären Start belegt.
- B. 36604a9b trennte die Editoren. af4241d5 erzeugte beim Wiederherstellen noch TaskEditorRequest.notice (19–21). 2eb24974 entfernte den Aufruf, 9486a251 korrigierte ADR-036 148–159. Gespeicherte Hinweise bleiben über den Adapter 16–24 lesbar.
- C. PresentationStateRobolectricTest 1010–1027 prüft Fehler-ID und Quittung, FlowProductEditorInstrumentationTest 140–168 reguläres Öffnen. Doppeltes show bei offenem Dialog und einmalige Quittung bei Abbruch getrennt prüfen. Beim FLOW-Start setzt die synchrone Quittung die Sperre sofort zurück (Host 28–45).

### E4 · Entwurfszustand und Navigation

- A. EditorUiState 49–50 bildet ohne Ausgangsstand zweimal denselben Snapshot. TaskEditorDraft 75 → TaskDraftSnapshot 17–24 normalisiert jeweils den Titel. Einmal reicht.
- B. 85de8827 bündelte Zustandskopien. ADR-036 150–158 trennt Altimport und v4. TaskEditorNavigation 49–52 übersetzt FLOW auch in v4 für Seite und Validierungsversuche (TaskEditorFeedback 51–54). Hinweis dort verhindert Verwechslung mit Altimport.
- C. TaskEditorStateModelRobolectricTest 45–103 wiederholt dirty, Schritt und Prompt in zwei Robolectric-Rundläufen. Im zweiten zusätzlich unbekannten Seitennamen in attempted_pages prüfen, der aktuell TITLE als versucht markiert (Feedback 54).

### E5 · Entwurf und Vergleich

- A. TaskEditorDraft 40, 51–70 kopiert bei jedem Titelzeichen alle Schrittverweise erneut (TaskEditorStateReducer 277–278). Die intern unveränderliche Liste bei unveränderten Schritten weiterzuverwenden spart lineare Kopien. Fremdlisten brauchen den Schutz.
- B. 85de8827 führte die Kotlin-Kopie ein. architecture-map.md 118–120 nennt den semantischen Vergleich. TaskDraftSnapshot 11, 55–65 ignoriert den ID-Zähler, EditorStepState 155 vergleicht Schritt-IDs. Ein präziser Kommentar vermeidet Verwechslung auch für FormInterpreter 224.
- C. TaskEditorDraftCopyRobolectricTest 47–65 schützt vor Listenmutation, TaskDraftSnapshotRobolectricTest 15–55 prüft Reihenfolge und Zähler. Nur die ID eines sonst gleichen Schritts zu wechseln isoliert den fehlenden Fall. Für den Vergleich reicht JVM ohne Bundle.

### E6 · Schrittzustand und Feldänderungen

- A. EditorStepSavedStateCodec 56–67 wiederholt Enum-Rückfall und optionale Zahlen aus BundleValues 10–16, 27–31. positive ist hier unbenutzt. Ein gemeinsamer Leser und Schreiber hält die Bedeutung von *_set an einer Stelle.
- B. 99f4b9e1 und ADR-040 29–35 erklären die geteilten Feldaktionen. TaskEditorValidator 41–44 und TodayStepDialogs 159, 175 nutzen denselben Prüfer. Die getrennten Speicherwege sind begründet.
- C. EditorStepChangeTest 12–60 schützt Nachbarwerte und verspätete Eingaben. Erneut auf CUSTOM tippen kann 135 s auf 60 zurücksetzen (TaskEditorComposeSteps 442–443, TaskEditorComposePrimitives 215, EditorStepChange 95–104). Den zweiten Aufruf im JVM-Fall 36–45 sieht der bisherige Test nicht.

### E7 · Änderungen und Rücknahme

- A. TaskEditorEdits 41–60 merkt sich die Tippgruppe auch ohne Undo-Eintrag. Bei bestehendem Titel „Lesen“ → „Lesen “ → „Lesen X“ ist das Leerzeichen semantisch gleich (TaskDraftSnapshot 19, 55, TaskTitle.normalize 9–10), das X schon gruppiert. Die Gruppe erst mit dem ersten Eintrag zu beginnen würde Undo erhalten. Verhalten vor Änderungen klären.
- B. 56740c3f ergänzte das Blatt. produktziele.md 40–44 nennt bis zu 40 Änderungen. Die Gruppierung pro Textfeld in TaskEditorEdits 41–60 erklärt die Zähleinheit. Im Produkttext präzisieren.
- C. TaskEditorActionJourneyTest 75–77 umgeht den Stapel. TaskEditorSheetTest 22–40, 55–77 prüft Verschieben und Stapelerfassung. Im gleichen JVM-Aufbau die Titelserie, canUndo und Rückkehr zur Basis prüfen.

### E8 · Sitzung sichern und wiederherstellen

- A. EditorSessionCodec 16–23 kopiert den gesamten Puffer für CRC32 und Rückgabe. Prüfsumme beim Schreiben mitführen spart die erste Kopie. I9 nutzt denselben Codec (FlowSessionCodec 9–13). Byteformat erhalten.
- B. Seit c59098b9 trennt der Editor Entwurf und Activity-Zustand. architecture-map.md 118–120 nennt den Sitzungsadapter. TaskEditorSessionStore 28–33 erhöht schon beim Lesen die Revision, TaskEditorViewModel 95–106 prüft vorher den Beleg. Verweis klärt die Reihenfolge.
- C. TaskEditorHostRestorationTest 21–69 schützt über 1 MiB bei unter 16 KiB Hostdaten, TaskEditorSessionStoreTest 37–52 sperrt den Vorbesitzer. Die 480 Einzeltexte bleiben kurz. Eine Notiz mit 65.536 ASCII-Zeichen und einzelnem UTF-16-Surrogat im Store-Test erkennt Kürzung oder Ersetzung (Codec 46–51) ohne zweiten Activity-Aufbau.

### E9 · Eingaben und Seiten

- A. TaskEditorComposePages 324–351 leitet den Eingabemodus aus der Dauer ab. Nach 45 Minuten lässt „Minuten…“ den Festwert stehen (TaskEditorStateReducer 132, 289–290). Beim Leeren liefert TaskEditorComposeInputs 133–134 null und das Feld verschwindet. Ein getrennter Eingabemodus würde das Verhalten ändern.
- B. Seit 56740c3f öffnet TaskEditorComposeScreen 104–120 bestehende Aufgaben im TaskSheet (71–73). Der Löschzweig im Assistenten 338–343 ist auf diesem Weg unerreichbar. docs/reference/task-editor/README.md 5–8 als historischen Bildstand einordnen, architecture-map.md 130 stimmt.
- C. CompactComposeContractsRobolectricTest 99–112 wählt 45. Drei unabhängige Fälle prüfen. Ab 45 „Minuten…“ wählen, ein sichtbares Freifeld leeren, einen Freiwert direkt durch 1 → 15 → 150 ersetzen. So fallen fehlender Wechsel und Rücksprung bei 15 auf. TaskEditorComposeInstrumentationTest 223–237 prüft Löschen im Blatt.

### E10 · Konfliktwahl

- A. TaskEditorConflictScreen 42–59 zeigt beide Fassungen über TaskEditorTextFormatter 83–110. „dd.MM.“ (strings.xml 310) macht bei gleichem Tag und Monat verschiedene Fristjahre ununterscheidbar, obwohl TaskDefinitionMerge 64–65 → TaskDefinition 115–120 das ganze Datum vergleicht. Eine Änderung der Anzeige bleibt ausgeklammert.
- B. Seit bb8dc8e3 trennt TaskEditorConflict 30–49, 52–77 die neue Basis current von beiden zusammengeführten Varianten und der Teilwahl (EditorUiState 165–168). architecture-map.md 124–128 passt. stored enthält auch unstrittige eigene Änderungen (TaskDefinitionMerge 42–46).
- C. TaskEditorWriteOwnershipTest 147–168 prüft unzulässige Kombinationen im Kern, PresentationStateRobolectricTest 832–870 Teilwahl und erneute Konkurrenz. TaskEditorComposeInstrumentationTest 45–62 prüft beide Titel, Sperre und Auftragszahl. FlowProductEditorInstrumentationTest 115–127 prüft gemischte Titel- und Notizwahl bis Room. Zwei sonst gleiche Fristen verschiedener Jahre im Formatter-Test 37–55 decken die Verwechslung ohne Gerät auf.

### E11 · Editor-Texte

- A. TaskEditorTextFormatter 58–64, 103–110 ordnet Einmal-Slots zweimal zu. time(draft) deckt im Zeitplankonflikt beide Fälle ab.
- B. bb8dc8e3 ergänzte Konflikttexte für die Wahl laut architecture-map.md 126–128, 56740c3f die Kurzform fürs Blatt. SheetRows 112 und TaskEditorComposeSteps 115 verwenden verschiedene Metadaten (134–156).
- C. TaskEditorTextFormatterRobolectricTest 37–67 prüft Zusammenfassung und Schritttexte, FlowProductEditorInstrumentationTest 117–126 wählt über Tags und prüft Titel und Notiz in Room. Ein vertauschter Slot in conflictValue bliebe dort unbemerkt. Kurzdatum der normalen Zusammenfassung bei E10 erhalten.

### E12 · Aufgabenblatt

- A. TaskWeek 53–60 zählt je Schritt und Tag die Auswahl, SheetWeek 87–93 berechnet sie für die Zellen erneut. Eine gemeinsame Tagesmaske je Zeile spart die zweite Kalenderprüfung.
- B. 56740c3f bündelte Blatt und Rückblick. produktziele.md 40–49 trennt Vorschau und abgeschlossene Wochen. TaskEditorViewModel 119–131, 225–230, 251–260 lädt beim Öffnen und bei Wiederherstellung neu (E2).
- C. TaskEditorSheetTest 103–139 prüft Termine, Phasen und Rückblickzahlen. Zum Rückblick sucht TaskEditorComposeInstrumentationTest 117 nur das Tag der klickbaren Zeile (SheetHistory 31–36). TaskEditorComposeHarnessActivity 111 liefert keine Historie. Unterschiedliche Zahlen für eine und vier Wochen und Wechsel in beide Richtungen würden vertauschte Zeiträume in SheetHistory 22–25, 48–52 erkennen.

### E13 · Einzelner Schritt

- A. StepEditorComposeHostView 60–61 und TodayStepDialogs 115–124 prüfen die Ziel-IDs nur bei Vollfeldern. Eine verspätete reine Notiz könnte den nächsten Notizentwurf treffen. Übergabe der vorhandenen ID ermöglicht dieselbe Prüfung bei einem anderen Ziel (TodayViewModel 311–314, TodayStepDialogs 115–131). Statisches Risiko.
- B. 91f4f83e vereinte Notiz und Bearbeitung, e4b137b9 ergänzte Anlage. ADR-040 24–30, 97–104 grenzt gemeinsamen Rahmen und Schreibumfang ab.
- C. StepEditorHostRobolectricTest 104–185 schützt die Fensterfolge, StepNoteDialogInstrumentationTest 140–177 echte Eingabe und Wiederherstellung. StepQuickEditRobolectricTest 457–479 verwirft alte Feldereignisse nur für Vollentwürfe. Der entsprechende Notizwechsel ist am Besitzer prüfbar.

### E14 · Zeilenumbruch

- A. EditorFlowLayout 18–34, 37–50 wiederholt Umbruch und Zeilenhöhe beim Messen und Platzieren. Gemeinsame Berechnung hält beide Grenzen deckungsgleich.
- B. f7f1b1c7 entfernte die früheren Editoraufrufe. Der Kommentar 8 verweist noch auf Editorchips, OptionsView 78, 145, 167 nutzt den Umbruch für drei Optionsgruppen.
- C. OptionsViewTest 41–55 misst bei 320 dp, prüft Größe und performClick. Überlappungen oder abgeschnittene Zeilen erkennt erst ein Vergleich der Kindgrenzen im vorhandenen Aufbau.

### E15 · Editorinteraktion

- A. TaskEditorComposeInstrumentationTest 66–74, 217–222 wiederholt Speichern, Sperre und zweiten Druck (assertDisabled 260–267). Gemeinsam prüfen spart Doppelpflege, der erste Fall durchläuft zusätzlich alle Seiten.
- B. f7f1b1c7 schaltete auf Compose um. TaskEditorComposeHarnessActivity 36–38, 69–71, 87–112 nutzt Bundle und Effektzähler. Der Sitzungsadapter aus architecture-map.md 118–122 liegt außerhalb dieser Prüfung.
- C. TaskEditorComposeTestFixtures 12–20 übernimmt DAILY aus EditorUiState 56–60. Beim Klick auf „täglich“ sendet TaskEditorComposePages 238–240 deshalb keine Aktion. InstrumentationTest 38–41 wäre selbst bei kaputtem Wechsel grün. Im selben Gerätefall zuerst den Rhythmus wechseln und dann zurück auf „täglich“ schalten.

### E16 · Bildvergleich des Aufgabeneditors

- A. TaskEditorComposeGoldenRobolectricTest 26–136 verdoppelt Vergleich, Aufbau und Abbau. Gemeinsamer Ablauf spart Pflege. Benannte Fälle statt Listenpositionen 5/7 (TaskEditorAdaptiveGoldenScenario 12–17, 39–40) verhindern stille Vertauschungen.
- B. Seit 56740c3f führen 08 und 10 sowie die von 08 abgeleiteten Fälle 11 und 15 über task_id ins Aufgabenblatt (TaskEditorGoldenScenario 47–58, 99–102, TaskEditorComposeScreen 104–119). Die PNG 08/15 zeigen noch „ändern“-Zeilen und „Löschen“ unten. TaskSheet 67–76, 181–203 zeigt Wochenplan und „Löschen“ nur in den Details. docs/reference/task-editor/README.md 5–8, 81–89 beschreibt „Löschen“ auf der Übersicht ohne Trennung zwischen Neuanlage und Bestandsblatt. TaskEditorComposeInstrumentationTest 78–120 trennt sie.
- C. Alle 23 PNG dekodiert. TaskEditorGoldenCatalogTest 18–50 prüft die zehn HTML-Referenzen nur nach Namen. Statischer Paarvergleich nach Golden-Test 38–39, 62–63 und GoldenAssertions 129–144, 204–208 (größte RGB-Kanaldifferenz über 64, Fehler über 25 % geänderter Pixel). 30/56 gleich große Android-Paare bestehen, darunter alle 28 Paare aus 01–08. Abbrechen gegen Löschen 3,77 %, kompakte Schritte gegen Übersicht 6,81 %. Keine Neudarstellung.

### E17 · Bildvergleich des Schritteditors

- A. StepQuickEditorGoldenRobolectricTest 42–44, 87–95 schreibt sieben Aufnahmen doppelt. Seit 54de4527 liefert GoldenAssertions 91–99 bereits die Ist-PNG. Deren Wiederverwendung spart sieben Kompressionen und Schreibvorgänge.
- B. d850d596 ersetzte dunkle Notiz und Neuanlage durch CompactComposeContractsRobolectricTest 147–195. Dieser prüft Eingabe und Speichern, keinen Farbkontrast. Das Register 69–75 passt zur verbliebenen Auswahl.
- C. Sieben PNG 320 × 700 dekodiert. Bei gleicher Schwelle wie E16 (Test 92–95) bestehen 7/21 Paare, auch compact-light gegen create-light (40.118/224.000, 17,91 %). Der Bytevergleich 42–44 erkennt identische Aufnahmen nur beim Bearbeiten. Dateigröße und leere Rückrufe 73, 91 belegen kein Scrollen bei 160 % (SQE-03/09). StepQuickEditInstrumentationTest 165–193, 238–256 sucht Felder bei Bedarf per Scrollen und prüft das Speichern ohne festgelegte Großschrift.

### I1 · Einstieg in den Ablaufeditor

- A. FlowSetupActivity 39–51, 61–76 bündelt Speichern und Abbruch. Bei canDiscard und geschlossenem Formular fragt System-Zurück auf Seite 1 nach, Abbrechen beendet direkt (FlowTileEditorScreen 59, FlowTileBoard 93 fängt Gesten und Auswahl ab). MainActivity 349, OptionsRequestHost 51–53 und TaskEditorRequestHost 31–32 starten ohne Ergebnisauswertung. Den Rückgabevertrag trotz dieser Aufrufer erhalten.
- B. 36604a9b erklärt getrennte Wege, 3edab9a8 das Löschen erst nach finish. FlowProductEditorInstrumentationTest 41–130 prüft auch normale Aufgaben und Konflikte, unter Flow schwer auffindbar (E5–E12).
- C. 140–192, 195–246 prüft über Gerät und Room ID, Wartezeit, Abbruch und Zuordnung. Kein Beleg für RESULT_OK samt TASK_ID, Weckauftrag oder System-Zurück. FlowEditorHostRestorationTest 17–30 nutzt nur den Testhost.

### I2 · Entwurf und Kapazitäten

- A. FlowEditorDraft 88–90, 135–140 sucht beim Umordnen pro ID linear. Ein lokaler ID-Index ermöglicht lineare Zuordnung statt quadratischer Suche. Prüfung der identischen ID-Menge erhalten.
- B. 3edab9a8 verlagerte Sitzungen in Dateien. FlowSessionCodec 143–149 nutzt weiterhin Draft 214–262 und FlowEditorCapacities 67–119. ADR-036 74–80 betrifft weggefallene Inline-Bundles. Die Bundle-Leser für Dateien bleiben erforderlich.
- C. FlowEditorDraftTest 42–64 schützt gültiges Parcel, FlowEditorSessionStoreTest 272–282 eine beschädigte Datei. Bei lesbarem Bundle mit ungültiger Ressource verwirft FlowEditorCapacities 100–118 auch intakte Zuordnungen still. Gemischten Fall mit leerem Ressourcenschlüssel prüfen (FlowGraphEdit 65–69). Kein realer Dateischaden belegt.

### I3 · Formular und Anordnung

- A. FlowStepArrangement 25, 39–47 prüft bei f Vorgängern bis zu f(f+1)/2 Teilfolgen über tileWidthProposal (FlowTileInteraction 43–46), jeweils mit Graphaufbau. Gültige Folgen wie die Zieloptionen 50–54 je Graph und Quelle zu merken spart Wiederholung.
- B. 832ce235 erklärt typisierte Positionen. Kommentar 16 verspricht gleiche Platzierungen wie Ziehen. FlowTileInteraction 105–115 kombiniert place und after, FlowEditorForm 69–73 führt je eine Operation aus.
- C. FlowEditorFormTest 9–40 schützt Kopie und alle drei Varianten, FlowTileEditorInstrumentationTest 108–135 zwei Spuren. FlowTileInteractionTest 26–40 vergleicht Ziehen und Breitenänderung in derselben Zeile. Mit drei Vorgängern gültige zusammenhängende Teilfolgen ohne unveränderte Auswahl prüfen.

### I4 · Kachelansicht

- A. FlowTileBoard 53–61, 194, 300 berechnet für jeden Schritt sämtliche möglichen Vorgänger. Nur die Auswahl braucht deren Anzahl. Für diese allein zu prüfen spart bei unberührter Kette n Durchläufe über die Spannen (FlowTileInteraction 34–40).
- B. Seit 7a677c7e stehen Rhythmus und Anordnung im Schrittdialog (FlowTileEditorScreen 189–195). ADR-036 36–37, 44–50 beschreibt noch die frühere Trennung.
- C. FlowTileEditorInstrumentationTest 148–181, 182–243 deckt Dialog, Touch, Maus, Undo und zugängliche Auswahl ab. Leertaste → Pfeil → Escape bzw. Enter (Board 130–142, 159–165) bleibt dort ungeprüft.

### I5 · Anordnung und Kanten

- A. FlowTileLayout 25, 74, 119 sucht je Schritt über alle IDs und holt pro ID eine neue unveränderliche Nachfolgeransicht (FlowTileGraph 57–60). Einmal je Suche die Nachfolger zu lesen spart Hüllen und bewahrt die Kachelreihenfolge.
- B. f65f04cd erklärt Teilvereinigungen (Layout 40–57, ADR-036 64–70). Seit 7a677c7e zeichnet Board 212 mit FlowTileArrows 18–49 Kanten entgegen ADR-036 29 und docs/reference/flow-editor/README.md 17–20.
- C. Der Überlappungstest in FlowTileLayoutTest 15–17 prüft nur gleiche Startzeilen. Beim Altgraph fehlt die positive Prüfung von explicitParents. Der JVM-Fall könnte belegte Zeilenintervalle und Altgraph-Markierung absichern. I11 RenderTest 58–78 enthält keine übersprungene Zeile mit Außenpfeil (Arrows 28–37).

### I6 · Kachelgesten

- A. FlowTileInteraction 52, 57 → 34–35 berechnet beim Kantenziehen dieselben Spannen zweimal. Vorhandene Spannen weiterzugeben spart je Bewegung einen Layoutlauf.
- B. f65f04cd erklärt den Bezug zum Aufsetzpunkt (164–167). Seit 7a677c7e löst die Mitte der Zielkachel beim Zweigziehen JOIN aus (98–103). Der Testname in FlowTileInteractionTest 44 behauptet einen expliziten Modus entgegen 45–47 und ADR-036 40–41.
- C. Im JVM-Beispiel mit vier gleich breiten benachbarten Starts A–D und separater Quelle S haben B+C und A–D dieselbe Zielmitte. 76–86, 106–114 bevorzugt bei Gleichstand die zuerst erzeugten vier. Test 26–42 hat nur ein Ziel und erkennt diese Mehrdeutigkeit nicht.

### I7 · Ablaufzustand

- A. FlowTileEditorScreen 102 → FlowSetupActivity 50–51 → FlowEditorViewModel 253–257, 270–271 prüft bei „Fertig“ einen gültigen Entwurf zweimal auf dem UI-Thread. I10 prüft im Worker erneut (ViewModel 309–312, UseCaseFlowEditorGateway 18, FlowEditorDraft 77–78). Eine UI-Prüfung spart je Bindung einen Erreichbarkeitstest (FlowEditorDraft 159–184). Harness 52 zählt nur Speicheraufrufe.
- B. 3edab9a8 und ADR-036 74–84 erklären den Wiederanlauf. architecture-map.md 172 verweist passend auf den Persistenztest.
- C. FlowEditorViewModelTest 121–203 schützt Rohwerte und Undo. FlowEditorPersistenceViewModelTest 44–80 simuliert Abbruch vor der Bestätigung. Der Rückweg mit bereits gesicherter savedTaskId ohne erneutes Laden oder Speichern (ViewModel 87–91) bleibt dort ungeprüft.

### I8 · Gespeicherte Ablaufsitzung

- A. FlowEditorViewModel 370–374 und FlowEditorSessionStore 49–53 kopieren die Historie pro Eingabe zweimal, bevor EditorCheckpointWriter 22–29 Aufträge zusammenfasst. Die Kopie am Store genügt für bis zu 100 Einträge.
- B. Seit 3edab9a8 trennt die Sitzung Kopf und Struktur. ADR-036 74–80 entspricht dem Dateiformat und grenzt die entfallene Inline-Übernahme ab.
- C. FlowEditorHostRestorationTest 29–88 prüft 105 Änderungen und 100 Undo-Schritte unter API 26/35. FlowEditorSessionStoreTest 172–189, 239–269, 317–348 schützt Kopie, Schreibfehler und Besitzerwechsel. Abbruch nach Revisionsschreiben vor Wechsel eines vorhandenen Kopfes bleibt offen. Beim Wiederöffnen kennt stored nur referenzierte Dateien, verwaiste Revisionen bleiben bis zum Verwerfen (Store 64–86, 117–131).

### I9 · Sitzungsformat

- A. FlowSessionCodec 56–59 und TaskEditorSessionStore 75–78 lesen denselben Headeraufbau samt Versionszähler. Gemeinsames Lesen in EditorSessionCodec 42–44 spart doppelte Formatpflege. Die Fachformate unterscheiden sich.
- B. 1c566d94 brachte sechs, 832ce235 sieben weitere v1-Köpfe. FlowEditorSessionStoreTest 211–216 beschreibt die Herkunft korrekt. Alle 13 Köpfe dekodiert, zusammen 169.346 Bytes, FLSH v1, CRC32 und Dateiende jeweils gültig.
- C. StoreTest 75–170 prüft auch drei absichtlich unbekannte Werte sowie 81.001 UTF-16-Codeeinheiten mit offenem Surrogat. Die .draft-Dateien erzeugt der aktuelle Codec (218–227). Gleichzeitige inkompatible Änderungen an Strukturleser und -schreiber (FlowSessionCodec 143–149) fallen so nicht auf.

### I10 · Anbindung an Fachbefehle

- A. FlowEditorGateway 3–6 und UseCaseFlowEditorGateway 13–18 trennen blockierende Aufrufe, ID-Konvertierung und Testersatz ohne eigenen Zustand. Keine weitere Schicht erforderlich.
- B. Beide Dateien seit 06cd96b8 unverändert. architecture-map.md 171–172 nennt SaveFlowGraph und FlowEditorViewModel mit Tests. FlowSetupActivity 25–32 verbindet Laden und Speichern.
- C. FlowProductEditorInstrumentationTest 140–191, 195–245 prüft Anlegen und Bearbeiten über Room. Wiederholung prüft der ViewModel-Test 52–79, 220–237 mit Ersatz, FlowGraphEditorPersistenceTest 410–420 direkt am Use Case. Ein Wechsel im Adapter zu execute(draft.edit()) bliebe dabei unentdeckt. SaveFlowGraph 24–26 erzeugt dann pro Aufruf eine neue UUID.

### I11 · Bildvergleich der Kacheln

- A. FlowTileEditorRenderTest 58–80 verwirft für beide Stapel erst einen aufgebauten Acht-Schritt-Graphen. 111–117 schreibt dasselbe Istbild doppelt (GoldenAssertions 99). Nur der gewählte Entwurf und ein Bericht sparen Aufbau und PNG-Kodierung.
- B. #438, FlowTileEditorScreen 187–194 und beide step-Bilder zeigen auch Startintervall und Anordnung. golden-risks.tsv 7 (FL-02) nennt „nur“ drei Felder. test_golden_risk_register.py 13–30 prüft Zuordnung, Eindeutigkeit und nichtleere Texte, keine inhaltliche Übereinstimmung.
- C. Alle fünf RGBA-PNG mit 320 × 1000 Pixeln dekodiert. RenderTest 28–42, 89–117 und GoldenAssertions 129–144, 204–208 erkennen schon ein abweichendes Pixel. Das separat gezeichnete, manuell zentrierte Dialogfenster belegt keine echte Fensterlage bei offener Tastatur (Screen 107–115).

### I12 · Interaktion auf dem Gerät

- A. FlowTileEditorInstrumentationTest 44–58 wartet in allen neun Fällen auf „Waschen“. 61, 113, 251 ersetzen diesen Entwurf. FlowTileEditorHarnessActivity 40–45, 64–78 hält je Generation ein ViewModel (FlowEditorHostRestorationTest 91–97). Direkter Start mit dem benötigten Entwurf spart drei zusätzliche Sitzungen und das Warten auf „Waschen“. Fokus und Fensterstabilität am Zielentwurf weiter prüfen.
- B. #356 erklärt Fokus- und Fensterwarten, #490 die Beschränkung auf API 37.0. Test 22 („every matrix API“) überzeichnet die Abdeckung (change_scope.py 15, teststrategie.md 47).
- C. Test 73–105, 182–264, 267–311 prüft Graph, Abbruch, Undo und rohe Wartezeiteingabe nach recreate. 93, 101, 137–146 schreiben nur PNGs. recreate kann dasselbe ViewModel behalten. Erst FlowEditorHostRestorationTest 17–25, 48–87 belegt neuen Besitzer nach Parcel und 100 Undo-Schritte. Kein nachgewiesener Prozessneustart auf Gerät.

### O1 · Wartezeit eingeben

- A. FlowWaitInput 19–28, 32–43 hält Dezimaltext bis zur Bestätigung und erhält bei gleichem Vorschlag und Modus die Policy samt Standard und letztem Wert (FlowEditorViewModel 209–212). Die Grenzen bleiben bei FlowDelayPolicy 49–51. Keine Änderung erforderlich.
- B. 1c566d94 erklärt die typisierte Eingabe bei unverändertem Speicherformat. FlowSessionCodec 68–70, 117–127 speichert die Einheit über Millisekunden. Ein Hinweis bei FlowWaitUnit 7–11 macht diese Bindung sichtbar.
- C. FlowWaitInputTest 25–78 prüft Rundung, Grenzen und Werterhalt einzeln. Mit gemerkten 1.234 ms und abweichendem Standard im Identitätstest 49–57 fiele der Verlust des Standards beim Dezimalrückweg ohne Gerät auf.

### O2 · Dauer im Dialog

- A. FlowDurationDialog 19–21, 85–99 wiederholt Einheiten und Auswahl aus O1 7–11, 34–38. Ein gemeinsamer Einheitenentscheid spart Doppelpflege. Ganzzahliges Aufrunden bleibt dialogspezifisch (90.000 ms → 2 Minuten, O1 → 1,5).
- B. strings.xml 433 verspricht den letzten Wert auch beim Nachstellen (Dialog 30–31). fcba9047 behielt die Restzeit als Vorgabe für einzelne Wartephasen bei (FlowRunsActivity 69–72, ebenso FlowChainStripView 164–167). Den Hinweis auf die Rückfrage bei Ausführung begrenzen (architecture-map.md 55, 203).
- C. FlowDurationDialogTest 9–15 prüft Parser und Tageswahl. FlowChainStripViewTest 41–85 und GraphFlowRunWaitInstrumentationTest 80–99 brechen ab oder überschreiben den Vorschlag. Der JVM-Fall 60.001 ms → 2 Minuten erkennt Abrunden ohne Gerät.

### O3 · Laufübersicht

- A. FlowRunsViewModel 105–116, 148–155 plant selbst nach Rückgabe false aus GraphFlowRuntime 147–156 sofort und beim anschließenden Refresh über CurrentDayPreparation 79–82 erneut. Bei gleicher vorhandener Frist und erfolgter Vorbereitung kann zweimal REPLACE anfallen (FlowWakeScheduler 44–61). Eine entbehrliche Ersetzung spart Arbeit. Sofortige Planung auch bei Schließen vor dem Refresh erhalten (112, 130–135).
- B. architecture-map.md 202–203 erklärt Live-Aktualisierung und Schreiben (18266b56, fcba9047). Vor LoadFlowRuns 18–19 aktiviert der Monitor selbst Fälliges (ViewModel 56–57, 148–149). Ein Verweis auf F2 macht den Schreibanteil des Lesepfads sichtbar.
- C. FlowRunsCurrentReadRobolectricTest 68–105 schützt Aktivierung, FlowMonitorLiveInstrumentationTest 29–71 externe Änderung und Palette, GraphFlowRunWaitInstrumentationTest 80–117 Zweig und Wiederöffnung. FlowRunsViewModelTest 57–96 prüft A,A,B → A,B. A,B,A mit gleicher Warte-ID und nur bei B geänderter Frist entlarvt zu breite Entdopplung im JVM-Test (ViewModel 73–78).

### O4 · Laufkarten in Compose

- A. FlowRunCard 56–62 ersetzt eine fehlende Frist durch die Anzeigezeit. FlowRunsActivity 69–72 zieht beim Öffnen die Systemzeit ab, FlowChainStripView 164–167 setzt bei fehlender Frist direkt null Minuten. Die optionale Frist bis zum Dialog durchzureichen (FlowRunsComposeHostView 16–17) und dort gemeinsam umzurechnen könnte abweichende Vorschläge bei zurückgestellter Uhr vermeiden. Die neue Frist zählt ab Bestätigung.
- B. Seit fcba9047 unterscheidet der Monitor parallele Wartephasen (FlowRunCard 44–66). architecture-map.md 175, 199–203 stimmt. FlowRunsTimeTest 1, 8–17 liegt unter flowruns, prüft aber das Paket mobile (X4, Import FlowRunCard 21). Einordnung beim Zeitformat erleichtert das Auffinden.
- C. FlowRunsComposeInstrumentationTest 27–65 prüft IDs, Fristen, Status, Sperre und Rückrufe. Von sieben PNG bestehen 7/11 gleich große Paare den statischen Vergleich, darunter alle hellen Paare gleicher Größe. Standard statt leer 34.703/1.156.896 Pixel (3,00 %), Fehler statt Standard 5,86 %, beide 320er 5,99 % (Golden-Test 49–57, GoldenAssertions 129–144, 204–208, RGB-Kanaldifferenz über 64, Fehler erst über 10 %). Keine Neudarstellung.

### O5 · Fortschrittsanzeige der Ablaufketten

- A. FlowChainStripView 56–59 prüft beim Scrollen jedes Gefäß. Jedes angehängte XpVesselView 61–65, 82–105, 326–330 beobachtet Scrollen bereits selbst und entfernt den Uhr-Rückruf. Nur bei sichtbarem aktivem Countdown setzt es ihn neu. Ein Sichtbarkeitsweg spart doppelte Prüfungen. Die Maserung braucht weiter grainChanged.
- B. Kommentar FlowChainStripView 18 und flow-sheet-chain-vessels.md 3–5 beschreiben die rechte Titelhälfte aus 12a8aec4. Seit 7e600728 liegt die Leiste im nativen Dashboard unter der Kopfzeile über die ganze Breite der aufgeklappten Zeile (TodayOverviewView 310, 329–334, 471–473). Getrennte Beschreibung vermeidet Verwechslung mit der Testkarte.
- C. FlowChainStripViewTest 55–119 schützt Auswahl, Abbruch, Frist und Langdruck, TodayInteractionInstrumentationTest 241–310 die Geste. Vier pixelgenaue PNG (GraphFlowSheetGoldenRobolectricTest 71–97) zeigen nur die Testhülle FocusTaskView 40–70 mit höchstens halber Innenbreite (FocusCardView 215–222). Ein Ausfall der Bindung in TodayOverviewView 472 bliebe in den Bildern grün (golden-risks.tsv 4–5, 63–64). FlowDeadlineIntegrationTest 94–102, 157–175, 202–207 sucht im echten Dashboard den Text. Lage und Breite dort ergänzen.

### O6 · Fristen im Vordergrund

- A. FlowDeadlineScheduler 28–36, 46–62 sucht nach jedem Wecken nochmals alle Fristen ab, auch beim 60-s-Zwischentakt. Beim Markieren fälliger Schlüssel den nächsten Termin mitermitteln spart einen Durchlauf auf dem Hauptthread. Schlüssel aus Warte-ID und Termin unterdrückt Wiederholungen.
- B. cd7c51df belegt den Heute-Pfad. architecture-map.md 56 verlinkt für Hintergrundarbeit FlowDeadlineIntegrationTest 148–154 mit leerer Weckplanung. FlowDeadlineProductScenario 95–149 weist die Plattformplanung nach. Die Trennung vermeidet falsche Erwartungen an den Test.
- C. FlowDeadlineSchedulerTest 17–43 prüft Neubindung und Rückkehr mit je einem Lauf. Zwei gleichzeitig fällige Läufe und ein späterer im selben Test würden Mehrfachmeldungen und verlorene Folgetermine zeigen. GraphFlowRuntimePersistenceTest 578–589 aktiviert 30 Läufe direkt, ohne Handler.

### O7 · Im Hintergrund wecken

- A. Doppelplanung siehe O3. Bei unveränderter vorhandener Frist kosten beide Aufrufe je MIN und REPLACE (FlowRunDao 76–79, FlowWakeScheduler 44–61). Erste Planung schützt bei geschlossenem Monitor. Erneuter Ersatz ist in FlowDeadlineProductScenario 124–127 ausdrücklich geprüft.
- B. 17ed7d3c erklärt die Sperre von Lesen bis Einreichen am gemeinsamen Scheduler (AppContainer 121–122). Der Kommentar 43 trifft die Grenze, der asynchrone Abschluss liegt außerhalb.
- C. FlowWakeSchedulerTest 24–94 prüft die Reihenfolge, ist an BLOCKED und Stackframe gebunden. FlowDeadlineProductScenario 115–117 ruft die Fachoperation direkt. Diagnose und Aktivierungsfehler → retry (FlowWakeWorker 15–24) bleiben dort offen. Synchrone RuntimeExceptions bei Abfrage oder Einreichung protokolliert der Scheduler (44–49), das asynchrone Ergebnis wertet er nicht aus (54, 61).

### O8 · Materialisierung und Laufprüfung

- A. StepFlowMaterializationRobolectricTest 100–117 und StepFlowRuntimeRobolectricTest 377–397 wiederholen sieben Vorlagen neben LaundryFlowFixture 17–31. Eine gemeinsame Liste spart ID- und Reihenfolgepflege. Dauer und Notizen unterscheiden sich.
- B. 06cd96b8 ersetzte die frühere Belegungsprüfung durch dieselbe Abfrage aktiver Läufe wie zwei Zeilen davor (Materialization 72–74). Eine Room-Transaktion ist redundant. Runtime 64–68, 359–365 leitet Belegungen ebenfalls aus aktiven Läufen ab.
- C. Materialization 81–98 zählt bei Rückstand nur vier Kandidaten. Die vier erwarteten seedStepId und je eine stabile Kandidaten-ID pro Wäscheart vor und nach Wiederholung prüfen. Das erkennt falsche Wurzeln oder ausgetauschte IDs bei gleicher Zahl. Runtime 121–145 greift auf alle Wäschearten nur im normalen Tagesfall zu.

### Q1 · Tagesdaten lesen

- A. TodayContentReader 40–57 bindet das Datum vor dem Lesen. DashboardPresenter 22–26 liest dafür, CalendarRepository 102–113, 135–153 für den aktuellen Tag. Wechselt der Tag dazwischen, kann TodayViewModel 581–586 alte Aufgaben und neue Termine verbinden. Eine gemeinsame Tagesprüfung wie in CurrentDayPreparation 55–60 könnte das erkennen.
- B. 380212a5 bündelte Signale vor der Vorbereitung. architecture-map.md 91–103 beschreibt die getrennten Prüfungen zutreffend. „latest“ in TodayContentReader 11–14 bezieht sich auf eingetroffene Signale (LatestReadPipeline 68–78), keine Garantie über Mitternacht.
- C. TodayContentReaderTest 34–67, 134–175 wechselt den Tag während der Vorbereitung oder vor dem Signal. Ohne Threads im Dashboard-Lambda den Tag wechseln und Termin mit neuem Datum liefern. Dann Termin und Content.date abgleichen.

### Q2 · Tageszustand veröffentlichen

- A. TodayViewModel 193–194, 505–511, 553–559 übernimmt Snapshots erst nach Freigabe der Sperre von RewardEffectQueue 12–23. Quittiert die UI A, nachdem der Worker [A,B] erzeugt hat, kann [A,B] nach [B] erscheinen. Ein gemeinsamer kritischer Abschnitt für Änderung und Veröffentlichung könnte erneute Anzeige verhindern (MainActivity 408–419). Die Buchung bleibt unberührt.
- B. e22b01cd bündelte Schreibbefehle, 44f866fc typisierte Eingaben. today-placement-actions.md 20–23 begrenzt die Serialisierung auf Aktionen. TodayViewModel 181 verspricht mehr, als actionLock 184 für Worker 507 und direkte Dialogaufrufe 310–316 leistet. Präzisierung macht die Sperrgrenze sichtbar.
- C. TodayActionIntegrationRobolectricTest 125–180, 1446–1448, 1547–1554 nutzt einen direkten Worker. PresentationStateRobolectricTest 1070–1099 prüft Reihenfolge schrittweise. Bei überlappender Quittung A und Einreihung B im StateFlow ausschließlich B als Endstand prüfen.

### Q3 · Aufträge an die Tagesansicht

- A. TodayRequest 89–96 bündelt Menüs nach taskId. PendingRequests 30–34 verwirft so das zweite Menü einer anderen Ausführung derselben Aufgabe. TodayDialogHost 82–99 ermittelt Gesten jedoch je item.key(). Derselbe Zielschlüssel beim Einreihen würde diese Aktionen trennen. Gleichzeitige Menüeingaben über die Oberfläche nicht belegt.
- B. 75fdaf62 ersetzte beim Menü SwipeHeader durch TaskHeaderActions. Der Ausführungsschlüssel blieb gleich. c3438959 schloss alte untypisierte Menüs aus (TodayRequestSavedStateAdapter 50–70). Der Rückfall auf Vorkommen für andere Anfragen bleibt davon getrennt.
- C. TodayRequestSavedStateAdapterTest 75–93 speichert Listen direkt, PresentationStateRobolectricTest 1194–1207 öffnet zweimal dasselbe Ziel. Im JVM-Test zwei Menüs derselben Aufgabe für verschiedene Vorkommen und ein Duplikat über enqueue schicken. Derzeit bleibt nur das erste Ziel.

### Q4 · Dashboard und Beobachter

- A. DashboardRenderer 130–169 wählt mit if/else höchstens eine sichtbare Liste. Ein einzelnes Ziel spart ArrayList, Schleife, Staffelung und Restzähler. Die Sicherung gegen den zweiten Abschluss bei Abbruch und Ende bleibt nötig.
- B. Seit 1ce8a8cf bleibt Compose für Heute auf DEBUG, Testpaket und Extra begrenzt (MainActivity 139–142, architecture-map.md 74–78). FlowRunsActivity 28–42 erklärt die zwei Brücken. LegacyStateFlowBinder 11–12 beobachtet Zustand über LiveData, LifecycleFlowBinder 18–22 sammelt Signale ab STARTED.
- C. UiComponentRobolectricTest 207–244 prüft nach Abbruch und Ende denselben Editor und Entwurf. Die Zahl der finished-Aufrufe und die Rücksetzung von Alpha, Drehung und Verschiebung bleiben offen. DashboardCharacterizationTest 244–319 zählt bei 1.200 Zeilen und zehn Ticks die View-Projektionen.

### Q5 · Compose-Listenvorschau

- A. TodayComposeScreen 88–102, 131–195 pflegt Schlüssel und Reihenfolge für Leerstand, verborgene und erledigte Aufgaben zweimal. Ein reiner loading-Wechsel baut die Schlüsselliste neu auf, obwohl die Schlüssel gleich bleiben. Gemeinsame Schlüssel und stabile Eingaben sparen Kopien und verhindern abweichende Sprungziele.
- B. 1ce8a8cf und c3438959 erklären Kalenderblatt und Positionsvergleich. Die Historie beginnt eingeklappt (produktziele.md 14). Die Vorschau speichert die Öffnung je Umfang (TodayComposeHostView 69–73, TodayComposeScreen 85–86), DashboardRenderer 314–318 klappt bei Wechsel zu. Gewünschtes Verhalten bei Rückkehr offen.
- C. TodayComposeHostRobolectricTest 69–81, 166–198 prüft Terminduplikate und Undo-Typ. TaskListViewportTest 139–155 prüft Rückkehr zu einer Vorlage auf 3 px. Ein Hostfall mit geöffneter Historie, Umfangwechsel und eingefügtem Termin würde Anker und genaue Undo-ID zusammen prüfen.

### Q6 · Ziehen in der Vorschau

- A. TodayTaskDrag 369–379 ruft auch beim Loslassen move und sofort drop auf. Beide berechnen bei Bewegung das Ziel (184–216, 330–334) samt Gruppenfiltern (219–238). Beim Loslassen reicht die Zielberechnung in move mit der letzten Zeigerposition, da drop unmittelbar folgt (374–376). Beim Randscrollen 107–110 bleibt die Neuberechnung nötig.
- B. c3438959 prüft beide Listen. Die Darstellung besitzt Gesten (architecture-map.md 77–78). Bei gleichem Umfang und Sortiermodus bricht die Vorschau bei geänderter Folge der Projektionsschlüssel ab (TodayTaskDrag 61–67, 124–135, TaskListProjection 88–95, Kalender null), die View prüft beim Binden nur Quelle und Ziel (TaskRowDrag 49–68). Gewünschte Reaktion bei weiterhin gültigem Paar offen.
- C. TaskDragGroupBoundsTest 39–87 prüft Einfügung, Gruppenmitte und Auftrag. TodayProductInteractionScenario 343–366 belegt Randscrollen und Speicherung nach Neuanlage. Eine Umsortierung gleich vieler Zeilen während des Haltens mit gültigem Paar und anschließendem Loslassen würde einen ungewollten Auftrag aufdecken.

### Q7 · Schritte am aktuellen Tag

- A. StepCreateDraft 29–36 erzeugt einen leeren Schritt mit ID `draft:` + `requestId`, kopiert sieben Felder in den Entwurf und wiederholt das Präfix aus EditorStepState 13, 39–43, 68. Die Receipt-ID und die Draft-ID sind aktuell getrennte Werte. Eine Zusammenlegung spart Formatpflege nur nach einem Nachweis für AddTodayStep, Feldereignisse und Compose-Aufrufer.
- B. ADR-040 126 nennt API 26/35. Seit d850d596 laufen StepQuickEditRobolectricTest 33–35 und AddTodayStepRobolectricTest 31–33 nur auf 35. Korrekte Angabe verhindert einen falschen Nachweis für 26.
- C. StepQuickEditRobolectricTest 457–478, 583–599 variiert die Dialog-ID allein oder beide IDs. Mit gültiger Dialog-ID und fremder Schritt-ID je eine Feldänderung senden und denselben Entwurf erwarten. Erst das erkennt den Wegfall der inneren Prüfung in TodayStepDialogs 124, 129 ohne weiteren Room-Aufbau.

### Q8 · Wiederholungen eingeben

- A. RepetitionInputReducer 40–42, 54–56 und RepetitionInputState 50–57 suchen bei veraltetem Ereignis mit aktivem Entwurf zweimal die aufgeklappte Zeile (FocusStepListUiModel 25–28). Abgleich mit dem ermittelten Schritt spart den zweiten Durchlauf. Fokuswechsel über TodayScreenState 67 erhalten.
- B. architecture-map.md 196 ordnet den Entwurf TodayScreenState zu. d850d596 verschob den Grenzwerttest aus RepetitionInputStateTest nach RepetitionInputReducerTest 79–90. Ein Verweis bei teststrategie.md 5–15 erschließt die Eingabeprüfung vor der XP-Buchung.
- C. RepetitionInputReducerTest 64–77 prüft die Korrektur. Mit demselben Entwurf auch SubmitNextRepetition (Wischen, FocusStepRowView 359–360) prüfen. Wert 11 und Index −1 statt 0 unterscheiden Anhängen und Überschreiben (Reducer 47–50). GymRoutineAcceptanceRobolectricTest 91–97 schreibt 12 direkt am Reducer vorbei.

### Q9 · Belohnungsanzeige

- A. RewardEffectQueue 12–23 sperrt die Momentaufnahme, TodayViewModel 193–194, 507–511, 553–559 erst danach die Veröffentlichung (Q2). Zusätzlich halten MainActivity 87, 408–420 und RewardAnimator 13, 24–26, 83–87 dieselbe aktive ID. Beide Rücksetzungen vor einer Zusammenlegung beachten.
- B. #483 bündelt die Belegübergabe. ADR-001 55–56 und ADR-010 78–80 passen zu RewardEffect 17–21 und RewardAnimator 28–30, 49–52. Keine weitere Beschreibung nötig.
- C. RewardEffectQueueTest 15–31 prüft FIFO und Duplikate, PresentationContractsRobolectricTest 90–134 Abschaltung und Abbruch. PresentationStateRobolectricTest 1331–1366 quittiert mit DirectExecutor. Die Überlappung aus Q2 bleibt offen.

### Q10 · Externe Aufgabenaktionen

- A. TaskActionReceiver 17–24, 34–42 löst bei abgelehnter Einplanung den Container erneut auf. Einmalige Auflösung und gemeinsame Fehlerbehandlung sparen die Wiederholung. Nach goAsync() auch getApplicationContext() und Intent-Kopie in den geschützten Abschnitt aufnehmen, damit pending.finish() im Fehlerfall erreichbar bleibt.
- B. Seit 51eb8db4 kennt der Handler LATER ohne entsprechenden Factory-Knopf (TaskActionHandler 26–30, 48–49, WidgetRemoteViewsFactory 141–145, 157–163, 183–196). produktziele.md 28 verspricht „später setzen“ (W3). ReminderReceiver 7–9 ist laut Kommentar für Altalarme reserviert, im Manifest 36–49 unregistriert.
- C. TaskActionHandlerTest 16–25, 48–54 speichert nur letzte ID und Vorbereitungszahl. Eine Aufruffolge erkennt doppelte oder vertauschte Aufrufe im selben Test. TaskWritePathTest 139–151, 369–378 ruft den Handler direkt auf. UpgradePersistenceProbe 157–162, 181–189 prüft COMPLETE als geordneten Broadcast mit Room-Ergebnis. Der Wegfall von finish() im finally bei abgelehnter Einplanung bliebe unbemerkt.

### Q11 · Agenda und Room-Befehle

- A. UseCaseRobolectricTest 731–740 markiert vor trace.clear() 999 Schritte einzeln. Zwei setDone-Aufrufe für 997 und 2 IDs sparen 997 Updates. ExecutionStepDao 81–82 bindet done zweimal (RoomExecutionStepRepository 133).
- B. „Independent“ in AgendaReference 10–18 gilt seit 7ad28325 für die Datenbeschaffung. AgendaSelection 54–67 nutzt dieselbe Item.task-Fabrik. Der Hinweis grenzt den Schlüsselvergleich in TodayPlacementRoomTest 363–377 von direkten Feldprüfungen ab.
- C. UseCaseRobolectricTest 1393–1421 prüft Zustand und Saldo. Beide Abschlüsse ergeben je 15 XP. Im selben Fall reversesBookingId gegen die erste Beleg-ID prüfen. So fällt ein Storno der jüngeren Buchung auf (OccurrenceCompletionService 285–295, CompletionRoomTest 175–179 prüft einen Abschluss).

### Q12 · Anzeige, Buchungen und Verfall

- A. ScheduleAwareComboDecayTest 196–204, 217–225 lädt im unveränderten Rückstand fünfmal alle offenen Pflichten (RoomRewardRepository 258–260). Eine Liste je Fall spart vier Abfragen. Gesamtzählung einschließlich erledigter Pflichten 207–215 separat erhalten.
- B. Seit aabc8552 nutzt DashboardRewardProjectionTest 65–105 ReferenceLedger für die Anzeige. XpComboRobolectricTest 428–493 prüft den echten Room-Saldo samt Wiederöffnung (8 XP bei sichtbaren 10). Die Trennung passt zu teststrategie.md 44, 51–58.
- C. ScheduleAwareComboDecayTest 72–106 erwartet für MISSED_OCCURRENCE erst mittwochs den Endstand 9. Anders als beim nächsten Termin fehlt die Dienstagsprobe. Bereits nach Zeile 82 die 9 und den Dienstagsbeleg prüfen. Eine um einen Tag verspätete Abbuchung bliebe sonst grün (ApplyComboDecay 103–113). ComboDecayRoomTest 116–124 nutzt dort Abzug 0.

### Q13 · Bestätigte Sammeländerungen

- A. AgentTaskIntegrationRobolectricTest 233–243, 311–313 lädt den gesamten Katalog zweimal für die beiden Fingerabdrücke. Beide vor der externen Änderung an Aufgabe zwei aus demselben Bestand nehmen. Das spart drei Mengenabfragen (LoadTaskCatalog 31–32) und bildet einen Vorschlag ab.
- B. Der Testname staleOperationRollsBackEveryOperation (233) vermischt Vorprüfung und Rollback. 118797c5 ersetzte die Schreibschleife durch TaskDefinitions.apply. Die Prüfung auf STALE blieb davor (ApplyAgentTaskChangeSet 49–73). Erst 251–264 erzwingt einen Abbruch beim Schreiben des Belegs. Getrennte Bezeichnungen erleichtern die Fehlersuche (teststrategie.md 93–95).
- C. 91–116 prüft IDs und Ränge in Reihenfolge, 181–201 nur das Vorkommen der Titel. In der bereits geladenen Liste zusätzlich „Bleibt, Erste, Zweite“ erwarten. So fällt ein Tausch der zwei sonst gleichen Neuanlagen trotz passender IDs und Ränge auf (TaskDefinitions 140–149).

### L1 · Übersicht und Verlauf

- A. CompletedTodayView 52–62, 94–95 baut auch eingeklappt alle Undo-Zeilen neu und behält bei leerer Liste die alten Kinder. DashboardRenderer 330–345 ruft dies bei geändertem Listenstand auf. Aufbau erst beim Öffnen wie in TodayOverviewView 256–270 spart unsichtbare Views und Listener.
- B. Seit 5be850e1 (#428) montiert ViewportColumn 208–269 nur ein Fenster plus Auswahl. TodayOverviewView 36 suggeriert alle Blätter. Der Hinweis auf das Fenster erklärt fehlende Kopf-Views (222–224). Einklappen und exaktes Undo siehe produktziele.md 14.
- C. ViewportColumnTest 25–70 schützt Anker, Fokus und begrenzte Kinderzahl für 300 Zeilen. DashboardCharacterizationTest 181–201 prüft Sichtbarkeit und Undo einer Ausführung. Ein großer geschlossener Verlauf und Wechsel auf leer würden unnötig gehaltene Kinder aufdecken.

### L2 · Aufgaben ziehen und am Rand scrollen

- A. TaskRowDrag 61–77, 183–200 hält bei geänderter Schlüsselfolge weiter, solange Quelle und Ziel zulässig bleiben. TodayTaskDrag 62–68, 129–135 bricht dann ab (Q6). Eine gemeinsame Entscheidung verhindert unterschiedliche Ablagen bei einem Einschub unter dem Finger. Gewünschtes Verhalten offen.
- B. 2fe956a6 (#454) erklärt die sofortige Vorschau bis zur Rückmeldung. today-placement-actions.md 20–25 beschreibt den Schrittauftrag. Ein Verweis auf TaskRowDrag 221–235 und TaskListDrop 31–41 trennt davon Tages- und Prioritätsablage.
- C. EdgeAutoScrollerTest 12–44 prüft Weg und Stopp. FakeHost 59–62 setzt pendingFrames immer auf 1. Mehrfachplanung bliebe grün. Aufrufe zählen. TaskDragGroupBoundsTest 39–45 erkennt Einschub nur im Vergleich, TodayProductInteractionScenario 377–397 prüft Fensterwechsel ohne gezielte Umordnung während des Haltens.

### L3 · Wischaktionen und Menü

- A. TaskHeaderActions 16–33 bündelt Kopfaktionen. Die Sonderfälle der Schrittbeschriftung und SubmitNextRepetition stehen doppelt in FocusStepRowView 353–363 und StepRowPrototype 117–130. Eine gemeinsame Zuordnung spart Abgleich und wahrt die Korrektur per Tippen auf Tau (StepActionDispatch 42–44). Die Rechtsaktion hängt auch an Menü und Bedienungshilfe (FocusStepRowView 389–392, 463–465, StepRowPrototype 153, 404).
- B. StepActionDispatch 11 verspricht dieselbe Aktion. Seit c7d22541 (#419) erfasst Wischen den nächsten Satz auch bei Korrekturauswahl. Diese Ausnahme erklärt den Unterschied zum Tippen. Gemeinsame Kopfaktionen seit 75fdaf62 (#637) auch in TodayDialogHost 82–99.
- C. TodayProductInteractionScenario 429–462 prüft Rückziehen, Abschluss und Morgen in Heute und Alle an Schritten ohne Menge. TaskCardPrototypeInstrumentationTest 223–238 wischt erst nach gespeicherter Korrektur. Direkt bei aktiver Korrektur wischen und alten sowie neuen Satz prüfen (Q8, RepetitionInputReducer 47–50 wechselt schon bei Abgabe zu idle).

### L4 · Fokuskarte und Schritte

- A. DashboardRenderer 330–355 → TodayOverviewView 237–247 bindet bei Timerticks auch den ausgeblendeten Kopf (FocusCardView 144–173) und baut selbst zugeklappte Erledigt-Zeilen neu (FocusStepListLayout 182–207). Beides zu überspringen spart Bindungen und TextViews. rowIds und reorderIds erhalten dieselben IDs (43–44, 95–100).
- B. Seit 7e600728 sitzt der Kopf im Tagesblatt. architecture-map.md 167 verweist für das Layout auf FocusTaskViewTest 53–68. Die dort gemessenen 12 dp gelten beim Testhost, inline ist der obere Schritt-Rand 0 (FocusCardView 138–139).
- C. DashboardCharacterizationTest 244–291 sichert Timertext, Kartenidentität, Fokus, Scrollstand und eine Listenprojektion, zählt keine inneren Neubauten. FocusStepGrainVisibilityRobolectricTest 30–57, 93–101 schützt seit d836c36d die Ankerzahl bei Höhenwechsel, lässt falsche Anker gleicher Anzahl durch.

### L5 · Wiederholungen und Satzringe

- A. SetBarsView 75–79, 88–107, 112–119, 195–199, 234–237 und StepRowPrototype 249–250 verteilen dieselbe Geometrie auf Größe, Zeichnung und Treffer. 44 dp breite virtuelle Ziele überlappen bei 30 dp Abstand um 14 dp. Ein gemeinsames Raster spart doppelte Trefferrechnung. Grenzverhalten erhalten.
- B. Seit bab13383 hat jeder gespeicherte Satz einen virtuellen Knoten. Der Kommentar „point wrapping“ (SetBarsGoldenRobolectricTest 29) widerspricht der horizontalen Zeile (FocusStepRowView 110–117, golden-risks.tsv 33–36).
- C. Vier RGBA-PNG dekodiert. Golden-Test 70–97 vergleicht den Anfang pixelgenau. Im ausgewählten Dreiersatz ist der linke Rand des ersten Rings bereits angeschnitten (SetBarsView 105). SetBarsViewTest 54–126 prüft Scrollende, Knoten und Enter, keine Touchgrenzen. RepStepperViewTest 31–71 prüft Halten und Detach, keinen ACTION_CANCEL.

### L6 · Tau und Füllstand

- A. XpVesselView 73–85, 93–99, 143–156 plant beim Kettenbinden die Uhr zweimal, jeweils mit Entfernen des vorigen Callbacks. Ein Aufruf über bindAppearance spart die zweite Sichtprüfung und erneutes Einreihen.
- B. 5e03b00a erklärt Sichtbarkeitsprüfung und Beobachter für Puls und Countdown. Die Bildverträge FV-01/02 (golden-risks.tsv 27–28, seit b9058d00 entsprechende Aufnahmen) betreffen Textmasken und Füllstände.
- C. Beide RGBA-PNG dekodiert (420 × 340, 440 × 120), pixelgenauer Vergleich (FocusRenderingGoldenRobolectricTest 78–101, 119–134). XpVesselLifecycleTest 36–44, 95–122 prüft Wiederanheften beim Puls und den Sollfüllstand. Beim Abhängen während der Füllung kann displayedFill ohne Neubindung auf einem Zwischenwert bleiben (XpVesselView 101–107, 166–180, 193, 219, 325–336).

### L7 · Testkarte und Bildvergleich

- A. FocusTaskViewGoldenRobolectricTest 78–133 baut Fenster, Messung und Vergleich zweimal. Nur 86–93 sichert die Höhe nach dem Leerlauf. Ein gemeinsamer Aufbau mit fester Fenstergröße verhindert abweichende Ausschnitte. Der Parameter allowDefer 105 bleibt ungenutzt (FocusCardView 191).
- B. Seit 7e600728 öffnet TodayOverviewView 229–247 die Karte inline. FocusTaskView 14–52 dekoriert nur den Test. architecture-map.md 167 verweist für Bilder auf den Layout- und Aktionstest FocusTaskViewTest. HomescreenGoldenRobolectricTest 73 zeigt den eingebetteten Zustand.
- C. Alle sechs RGBA-PNG dekodiert. GoldenAssertions 129–144, 204–205 erkennt bei Toleranz null jedes andere Pixel. In hygiene-unequal-rings sind die letzten 66 von 1.850 Zeilen komplett transparent (54.384 Pixel). Die Zeilenzahl wird vor dem Leerlauf geprüft (Golden-Test 67, 115–132), die Endhöhe bleibt offen. Statischer Bildbefund.

### L8 · Dialoge und Geräteeingaben

- A. StepNoteDialogInstrumentationTest 44–74, 184–223, 272–280 und StepQuickEditInstrumentationTest 45–75, 263–301, 320–328 wiederholen 79 Zeilen bis auf eine zusätzliche Notiz-ID. Gemeinsame Testeinrichtung hält Paketprüfung, Room-Daten und Rücksetzen der Tastatur synchron.
- B. bc74b8dc erklärt die Fensterreihenfolge, 91f4f83e und e4b137b9 den gemeinsamen Editor. architecture-map.md 138–139 trennt Entwurf und Fenster zutreffend. Die gesicherte sichtbare ID (TodayDialogHost 47–71, 165–168) hält die Bestätigung vor einem spät geladenen Entwurf.
- C. 15 Gerätetests schützen Eingabe, Activity-Wechsel und Room, StepEditorHostRobolectricTest 104–185 die Fensterfolge. TodayDialogHost 89–99 quittiert vor Priorität und Gesten ohne Gültigkeitsprüfung, anders als 145–162. Ein alter Menürückruf könnte noch handeln. PresentationStateRobolectricTest 1220–1222 prüft eine veraltete Quittung, keinen verspäteten Menüklick.

### L9 · Gesten auf dem Gerät

- A. TodayInteractionInstrumentationTest 449–471 und TodayProductInteractionScenario 574–588 prüfen Fokus, Sichtbarkeit und Fensterschnitt bis zur selben 3-Pixel-Grenze doppelt. Eine gemeinsame Prüfung vermeidet verschiedene Berührungsziele. Scrollen und Diagnose bleiben fallspezifisch.
- B. Seit 7e600728 prüft das Produktszenario 136–154 Tagesabschluss und Undo. today-placement-actions.md 78–79 und Testname 90 nennen Wiederherstellung versteckter Aufgaben. Dafür ist TodayActionIntegrationRobolectricTest 758–772, 1481–1495 der belastbare Einstieg.
- C. Der bedingte Soak wiederholt 16 Methoden fünfmal (a2e95992, run-instrumentation-soak.sh 4–15). Der native Schritt-Drag prüft nur einen Auftrag für a, kein Ziel und kein Room (Test 130–147, 539–556). Auch eine falsche Einfügeposition bestünde. Der Produktfall 100–134 liest Room nach Bedienungshilfe. TodayInteractionInstrumentationTest 184–205 löst den Abbruch durch manuelles rebind am alten Koordinator aus.

### L10 · Kartenprototyp

- A. StepRowPrototype 177–178, 460–480 und FocusStepRowView 237–248 wählen die Ansage getrennt. In der Inhaltsbeschreibung der Belohnung fehlt bei *_WITH_DELAY der Wartezeithinweis, obwohl StepActionDispatch 24–41 die Wartezeit abfragt (strings.xml 43, 439). Gemeinsame Textwahl könnte die Abweichung vermeiden. Bestehende Ansagen getrennt erfassen.
- B. #475 erklärt den isolierten Vergleich. Bereits #664 fügte den Aufruf in TodayComposeScreen hinzu (139–161), #665 erweiterte ihn. architecture-map.md 167 nennt beim Zeilenlayout nur den nativen Einstieg.
- C. TodayComposeHostRobolectricTest 99–158 prüft Kopf, Auswahl und Laufziel, TaskCardPrototypeInstrumentationTest 210–259 Korrektur, Folgesatz und Timer. Die Wartezeitansage bleibt offen.

### L11 · Verschieben und Ausblenden

- A. StepReorderGesture 280, 344 wiederholt für Anzeige und Freigabe das Minimum aus 96 dp und 32 % Breite. SwipeHeader 61 definiert es einmal für 138 und 196. Eine gemeinsame Funktion mit aktueller Breite verhindert Drift.
- B. today-placement-actions.md 20–25 trennt Gesten und gespeicherte Reihenfolge zutreffend. #490 erklärt den Intercept-Schutz 102–105.
- C. PrototypeRemovalAnimationRobolectricTest 43–88, 98–164 prüft Alpha und abgelöste native Pixel, PrototypeRecordingPixelProbe 86–112 zusätzlich Hardwaretext. TaskCardPrototypeInstrumentationTest 74–125, 262–284 prüft Abbruch, Drop und Schrittabgang. Ablauf nach 2 s und Rückkehr derselben ID (PrototypeRemovalAnimation 116, 170, 227–230) bleiben offen.

### L12 · Kartenvergleich

- A. TaskCardComparisonActivity 144–152, 338, 385, 519–529 erzeugt auch für Timer-Updates und im Listenszenario für Verwaltungsupdates einen Text aus allen offenen Aufgaben und Schritten. Der Änderungsnachweis (TaskCardBenchmark 108–115) trägt so selbst zur Messlast bei. Wiederverwendung bei unveränderter Projektion spart Durchläufe, Zeitanteil unbekannt.
- B. #475 und #666 erklären Sitzung und Listenvergleich. app/build.gradle.kts 170–181 bindet cardPrototype nur in Debug, Instrumentierung und Benchmark ein.
- C. CardPrototypeSessionRobolectricTest 27–79 schützt Isolation und Abbau. TaskCardComparisonInstrumentationTest 36–64, 134–194, 196–244 prüft Wechsel, Scrollposition, 16 Bildaufnahmen und sichtbare Zeilen. Farbgrenze nur für drei Routinebilder, kein automatischer Paarvergleich.

### X1 · Tagespalette und Gestaltung

- A. DayPalette 67–77 wiederholt alle acht Minutenwerte aus DayPaletteAnchor 5–12, die DayPaletteInterpolator 7–23 nutzt. Gemeinsame Grenzen verhindern Drift zwischen Gruß und Farbe.
- B. 0e22ce98 erklärt die Kompatibilitätsfelder (DayPalette 16–60), AppAppearance 31 liefert die Palette wie in architecture-map.md 199 beschrieben.
- C. DesignSystemTest 19–45 prüft Ankerwerte direkt ohne Uhrzeit und vier Paare viertelstündlich, DayPaletteTest 21–31 die Grüße. Verschobene Farbgrenzen können grün bleiben. Kontrast siehe X4.

### X2 · Waldhintergrund

- A. ForestArtworkRenderer 32–34, 75–81, 137–139 parst je Renderer-Erzeugung selbst fürs Journal 23 Vektorpfade (ForestPathData 7–9, 10+8+5), obwohl der Bitmapzweig vorher zurückkehrt. Nur für Vektoren nötig.
- B. 1c68bda4 ergänzte den Bitmapzweig. Kommentar 19 verwischt MainActivity 226 → forJournal und WidgetForestCache 38 → Vektoren.
- C. ForestGoldenRobolectricTest 39–53 prüft acht statische Vektoranker 180 × 320, Journal separat (HomescreenGoldenRobolectricTest 54–61, HomescreenPreviewActivity 59–63). ForestBackdropLifecycleTest 25–48 deckt An- und Abhängen und deaktivierte Animationen, keinen Sichtbarkeitswechsel (ForestBackdropView 46–49).

### X3 · Rollen und Layout

- A. AccessibilityRoles 25–42 erweitert nur Knotengrenzen. RepStepperView 54–62, 95 setzt echte 44 dp selbst. Getrennte Begriffe vermeiden falsche Touch-Zusagen. Die Bedingung in UiStyle 33 ist bei minSdk 26 (app/build.gradle.kts 66) immer wahr.
- B. 32af9e7c entfernte frühere Touch-Helfer. AccessibilityLayoutMatrixRobolectricTest 54–64 nennt Inline-Editor, rendert Dashboard und Fokus. FocusTaskView im Testbaum 14–46 ist nur Host der echten FocusCardView.
- C. Matrix 74–125, 176–184, 313–322 prüft Rollen, Enter, Maße, leitet aber die TalkBack-Reihenfolge aus der View-Kindfolge ab. Abweichende tatsächliche Traversierung bleibt offen.

### X4 · Gemeinsame Compose-Elemente

- A. MobileComposePrimitives 114–150 nutzt ink2 auf leaf1 für sekundäre Aktionen (TaskManagementComposeControls 45–50 → TaskManagementComposePrimitives 128–145, Filter). AUTO 06:30 ergibt aus day-palette-anchors.txt 2 für #818b77 auf #9a9e8e rechnerisch 1,30 zu 1. DayPaletteInterpolator 39, 69–71 prüft ink, mischt ink2 direkt. Keine Änderung der Farben ableiten.
- B. 80476639 bündelte die Restzeit für FlowRunsComposeScreen und AllTasksRunningFlows. Heute nutzen FlowRunCard 48 und TaskManagementRunningFlows 92 den RemainingDurationFormatter 3–15. FlowRunsTimeTest 1, 10–17 liegt unter flowruns trotz Paket mobile (O4). Das erschwert das Auffinden.
- C. CompactComposeContractsRobolectricTest 117–145, 204–215 prüft sichtbare Knoten und semantischen Klick bei 320 dp, ComposeThemeBoundaryTest 11–20 sucht Literale und Imports nur in editor und management. Keiner erfasst den Kontrast, DesignSystemTest 110–116 fixiert beide Werte, 39–42 lässt ink2 bei der Verhältnisprüfung aus.

### X5 · Blatt und Textmasken

- A. GrainOcclusion 42–52 schneidet jede Textzeile erneut an allen Eltern. GrainCoordinates 10–27, 30–52 läuft dafür je Clip bis zur Wurzel zurück. Ein gemeinsamer Clip je Text spart wiederholte Elternwege.
- B. d836c36d erklärt die Sichtbarkeitsprüfung nach der Messung (GrainSpec 70–75), f09d7645 die gemeinsame Koordinatenhilfe für native Streifen.
- C. LeafGeometryRobolectricTest 22–48, GrainOcclusionRobolectricTest 25–94 und FocusStepGrainVisibilityRobolectricTest 39–57 decken Ecken, Scrollen, Zeilen und ausgeblendete Schritte ab. Der teilweise sichtbare Streifenanker behält sein volles Rechteck, direkt ungeprüft.

### X6 · Koordinaten aus Compose

- A. ComposeGrainBridge 336–352 löst beim Layout sofort und nochmals per post auf. Der Gleichheitsvergleich folgt erst nach den Koordinaten- und Maskenberechnungen (234–273). Bei unverändertem Stand kostet die zweite Auflösung Arbeit, bei später Platzierung ist sie relevant.
- B. f09d7645 und tagesliste-compose.md 21 erklären den nativen Streifen. Zeile 27 nennt Ringpositionen nach Größenwechsel und Zuklappen. TaskCardPrototype 102–111 übergibt auch bei offenen Details false für expanded.
- C. ComposeGrainBridgeRobolectricTest 74–179 prüft Clipping, Größenwechsel und Buildzahl. 104–130 prüft Maße, Sichtbarkeit und Ankerzahl. Ankerpositionen und ein verschobener NativeGrainStrip 133–147 bleiben dort offen. TodayComposeHostRobolectricTest 124–155 prüft dort Sammeln.

### X7 · Maserung berechnen

- A. WoodGrainRenderBuilder 19–23, 81–96 teilt Distanzfelder je Anker, legt aber pro Ringgruppe ein gleich großes Zwischenraster neu an. Der erste Ring überschreibt jede Zelle, Wiederverwendung spart Allokationen.
- B. Seit ae68a2a3 gehen auch Einzelanker und Ecken über Dreiecke. wood-grain-benchmark.md 82–85 beschreibt noch den Sonderweg aus 14caa39d.
- C. WoodGrainContourTest 81–109 prüft Verschachtelung, Doppelungen und Kreuzungen über WoodGrainGeometry.groupDistance 89–97. Fehler im separaten Zusammenführen des Builders oder beim Verketten in WoodGrainPaths 37–55 erfasst primär X9.

### X8 · Maserung bereithalten

- A. WoodGrainRenderRequest 60–73 kodiert Eingabereihenfolge und auch inaktive Anker. WoodGrainRenderBuilder 41–45 filtert, WoodGrainGeometry 62–67 sortiert. Gleiche Konturen können daher mehrere Cacheplätze und Builds kosten. Umgekehrt ergeben bei 100 × 100, Dichte 1, Ecke (50,50) die Werte 0,08332 und 0,08334 denselben Schlüsselanteil 833, aber 0 bzw. 1 Ring (WoodGrainGeometryTest 13–15, Builder 49–56). Vorkommen in der UI offen.
- B. f09d7645 erklärt die Streifen bei hohen Blättern (WoodGrainView 136–172). wood-grain-benchmark.md 89–101 nennt historische Hostbudgets.
- C. WoodGrainRenderPipelineTest 34–110 schützt gleichen Schlüssel, Gewicht, Ecke und Wiederanbindung. WoodGrainBenchmarkTest 31–32, 77–87 ist optional und prüft nur einen nichtnegativen Median. TaskCardComparisonInstrumentationTest 175–186 zählt Farbpixel, erkennt keine einzelnen Streifennähte zuverlässig.

### X9 · Referenzbilder der Maserung

- A. WoodGrainGoldenRobolectricTest 101–112 scannt alle Pixel vor dem exakten Vergleich in GoldenAssertions 129–157. Scheitert die Farbprobe, fehlt der Differenzbericht. Ein gemeinsamer Durchlauf spart die zweite Auswertung und erhält die Diagnose.
- B. 14caa39d führte die drei Fälle aus golden-risks.tsv 66–68 samt GoldenAssertions.compare ein, ae68a2a3 änderte alle drei PNGs, 54de4527 stellte die gemeinsame Diagnose um.
- C. PNGs vollständig dekodiert, jeweils 720 px breit, Höhen 1470/680/820, Farbtreffer 87.753/34.551/79.592 in Registerreihenfolge. Der Test prüft SDK 35, xhdpi, hell, ohne Textmasken (31–65). Masken separat in FocusRenderingGoldenRobolectricTest 42–78.

### X10 · Startbildschirm und Vorschauen

- A. DebugPreviewFixtures 185–200, 268–289 erzeugt offene Schritte immer mit Toggle und kopiert sie mit derselben Aktion. Direktes Weiterreichen und Zählen spart die zweite Aktionswahl und neue Objekte.
- B. HomescreenPreviewActivity 43 zählt noch die zehn Vorlagen aus 6f9f766e. Seit #422 umfasst die Galerie auch Chat. HomescreenGoldenRobolectricTest 36–105 und golden-risks.tsv 38–49, 77–83 führen 19 Bildreferenzen. Diese zählen keine Galerieoptionen. Der Test rendert `overview` in zwei Breiten (41, 67), vergleicht `grown-leaf` mit `expanded-320` (73) und prüft weitere Szenarien ohne Golden (107–149). Ein Registerverweis erspart eine weitere Zählung.
- C. Alle 19 PNG vollständig dekodiert, Maße wie im Test, keine Neudarstellung. Pixelvergleich exakt (222–226). HS-01 verspricht die erledigte Aufgabe. complete.png zeigt nur den eingeklappten Zähler (CompletedTodayView 52–62, 94–96). Eine fehlende Zeile bei gleichem Zähler bleibt im Bild unentdeckt.

### X11 · Bildprüfung und Register

- A. GoldenAssertions 99, 132–150 klont das Ist-Array selbst bei Übereinstimmung. Das Ist-PNG ist bereits geschrieben. Bereits verglichene Elemente direkt zu markieren spart bei 824 × 1784 rund 5,6 MiB je Vergleich.
- B. Seit 54de4527 (#474) übernimmt golden_review.py 440 ff. ausgewählte Bilder (teststrategie.md 199–205, 239–254). GoldenAssertions 30–50, 101 liest die Ressource und prüft File baseline nur auf null. Ohne den Parameter entfällt die doppelte Pfadangabe bei Aufrufern.
- C. GoldenAssertionsTest 96–159, 280–324 prüft Unterschiede, Grenzen, Größen und Konflikte. GoldenAssertions 204–208 vergleicht bei Toleranz null ARGB, sonst nur RGB. Reine Alphaänderungen bleiben dann unerkannt (V11, E16/E17 mit Toleranz 64, X9/X10 mit 0 ausgenommen). Der Grenztest 122–135 variiert nur Blau.

### X12 · Verträge und Komponenten

- A. UiComponentRobolectricTest 331–344 prüft trotz „EveryEditorConstraint“ nur Titel, Wochentage und einen gültigen Einmalfall. TaskEditorValidator 13–45 braucht dafür kein Android. Ein JVM-Fall wie TaskEditorStateReducerTest 133–159 käme ohne Robolectric aus.
- B. #445 (b2c80c0a) belegt den verlorenen Langdruck beim Minutenwechsel. UiComponentRobolectricTest 545–574 bindet genau zwischen Down und LongClick neu und prüft Aktion samt Ausführungs-ID. Eigenständiger Schutz neben dem Gerätelauf (teststrategie.md 45–47).
- C. PresentationContractsRobolectricTest 90–134 prüft sofortige Quittung per Boolean und Ausbleiben nach dispose. Ein fehlender Aufruf im regulären Endpfad withEndAction oder eine Doppelquittung (RewardAnimator 58–65, 81–87) bliebe grün. RewardEffectQueueTest 21–31 quittiert selbst. Ein Zähler nach Ablauf trennt 0/1/2 und schützt das Weiterschalten (MainActivity 408–420).

### X13 · PresentationStateRobolectricTest

- A. 129–161 initialisiert für alle 61 Fälle Room mit SQL-Protokoll, Fachlogik und Preferences. Die Projektionen 420–447 und 1525–1564 nutzen davon nichts. Getrennte Modellfälle sparen drei Aufbauten. Laufzeitgewinn ungemessen.
- B. #503 (99c64cc9) erklärt die historischen Wochentagsfelder 1405–1445. teststrategie.md 17–27 verlinkt den separaten Schutz gegen verspätetes Löschen 1635–1662. Dort wird derselbe SavedStateHandle weitergereicht. Die Bezeichnung Prozesswiederherstellung verdeckt diese Grenze. Activity-Checkpoints separat in UiComponentRobolectricTest 115–176.
- C. 729–742 sichert das sofortige Öffnen ohne wartende Arbeit (TaskEditorViewModel 185–194). Auch ein synchrones Kataloglesen ließe die Ressource unverändert und die Queue leer. RoomTrace 57–70 vor 735 leeren und readSql().isEmpty() vor dem eigenen Kontrolllesen in 741 prüfen. Das erfasst zusätzliche SELECTs ohne neuen Aufbau.

### AA1 · Build und R8

- A. app/build.gradle.kts 237–247, 264–265 wiederholt die Versionen für Room und Lifecycle je viermal, die Compose-BOM zweimal. Je ein lokaler Wert vermeidet Teilaktualisierungen bei getrennten Abhängigkeiten.
- B. proguard-release.pro 5–6 schützt seit b2e2151d den JNI-Einstieg. releasing.md 287–289 führt den Pflichtschalter als Voraussetzung der Signierung. Bereits die vollständige Umgebung aktiviert sie (Gradle 44–57, 104–113, 137–139). Der Schalter erzwingt den Abbruch bei fehlenden Angaben. Das ist für den erwarteten unsignierten Dateinamen in check-changes.sh 45–51 relevant.
- C. test_workflow_contract.py 169–186 sucht `isMinifyEnabled = true` im gesamten Skript. Auch ohne Debug-Minifizierung trifft der Release-Eintrag 140. Varianten getrennt prüfen, sofern der Schalter selbst zählt. check-assistant-apk.py 18–37 prüft am APK Budget, ABIs und Gewichte.

### AA2 · Test- und Benchmarkmanifeste

- A. androidTest/AndroidManifest{,-upgrade}.xml 1–11 sind identisch. Nur das reguläre Manifest 12–21 erlaubt Fixture und normalen Wiederanlauf. Die kurze getrennte Positivliste macht den Ausschluss direkt prüfbar. Auch der Export der Vergleichsactivity unterscheidet sich (debug 4–8, cardBenchmark 4–9). Vier Harnesses teilen debug/res/values/styles.xml 3–8. Kein klarer Gewinn durch Zusammenlegen.
- B. 3c0a873e führte beide Listen und den Diagnoseprovider ein. „Debugseitig“ in ADR-038 55–59, 93–96, 106–108 umfasst über app/build.gradle.kts 175 auch instrumentation. Paketname und Diagnosemodus begrenzen die Beobachtung (DiagnosticWitnessProvider 34–38).
- C. verify-instrumentation-identity.sh 12–24, verify.yml 429–430 und instrumentation_manifest.py 20–49 prüfen die gebauten Helper auf Runner und Zielpaket (test_instrumentation_manifest.py 14–46). Ein versehentlicher Export des Providers im Ziel (debug 9–13) bleibt dabei unbemerkt. Sichtbarkeit am gebauten Ziel-APK ohne Gerätestart prüfbar.

### AA3 · Produkteinstiege und Symbole

- A. main/AndroidManifest.xml 13, mipmap-anydpi/ic_launcher.xml 3–5 und ic_launcher_foreground.xml 7–9 teilen die Vordergrundform für normales und monochromes Symbol. TimerNotificationPublisher 44–52 nutzt ic_timer_notification.xml 3–9 für beide Timerarten. Keine unnötige Kopie.
- B. Seit b2e2151d ist Klartext gesperrt (Manifest 3, 11). Der HTTPS-Updater benötigt weiter Internet, der Assistent arbeitet lokal (AppContainer 126–146, releasing.md 263–273, 293–297). `verified_updates` benennt den URI-Pfad (update_file_paths.xml 3). Auch .partial liegt dort. Erst nach Prüfung und Umbenennung folgt die Freigabe (GitHubUpdateRepository 50, 115–134, UpdateInstaller 22–27, ADR-009 31–38).
- C. test_workflow_contract.py 136–153 prüft Hochformat im Quellmanifest. run-diagnostic-lifecycle.py 80–82, 104–105, 111–118 adressiert Komponenten explizit. Fehlende Boot-, Paketwechsel- oder Launcher-Filter (Manifest 30–33, 39–42) können diese Prüfungen passieren. Aktionen und Launcher-Kategorie am gebauten APK abgleichen. Pfadbegrenzung siehe A8.

### AA4 · Entwurfswerte, Textgrenzen und Fehler

- A. ValidationIssue 9–18, 31–32, 57, 63–65 zählt die drei Schrittfelder zweimal auf. Eine Zuordnung für Seite und ID-Pflicht verhindert abweichende Prüfung beim Anlegen und Wiederherstellen. Doppelte *_set-Logik siehe E6.
- B. ADR-036 150–158 und EditorUiState 22, 175–197 erklären den v4-Rückweg. Seit #568 teilen sich Editor und Assistent die Kürzung ohne getrennte Surrogatpaare (Utf16 7–12, TaskEditorComposePages 91, AssistantPrompt 63).
- C. TaskEditorStateModelRobolectricTest 80–103 erhält einen gültigen Schrittfehler. Ein unbekanntes Feld und eine fehlende Schritt-ID neben dem gültigen Eintrag würden dessen isolierten Erhalt prüfen (TaskEditorFeedback 45–50). AssistantPromptTest 74–81 prüft Präfix und UTF-8-Kodierbarkeit am Surrogatpaar. Auch das vollständige ungekürzte Emoji bestünde. TaskEditorActionValidationTest 20–31 umgeht die Eingabekürzung.

### AA5 · Leeransicht

- A. EmptyStateView 16–54 pflegt zwei Varianten samt Hinzufügen-Aktion. DashboardRenderer 207–210, 287–290 und TodayOverviewView 136–161 zeigen bei leerer Liste eine Textzeile. Die Testvorschau nutzt denselben Leertext today_no_open_work und beim Laden task_list_loading (MainActivity 139–142, TodayComposeScreen 131–138). Ohne weiteren Aufrufer entfiele die separate Gestaltung.
- B. 4c9bb60e entfernte die Platzhalterverwendung, #399 die leere Ansicht aus DashboardRenderer. „Alles ansehen kommt später“ (strings.xml 172–173) ist seit der gemeinsamen Liste überholt (produktziele.md 3). Weitere Verwendung außerhalb der geprüften Pfade offen.
- C. DashboardCharacterizationTest 323–344 prüft Sichtbarkeit und Reihenfolge von Übersicht und Verlauf. Eine fehlende Leerzeile bliebe grün. Den sichtbaren Text today_no_open_work im selben Aufbau prüfen.

### AA6 · Befehlsschlüssel und Belohnungsanker

- A. UiCommand 14–18, 34–39 hält Art und ID gemeinsam. TodayViewModel 473–475 reicht beide nur an den Konstruktor weiter, Editor und Verwaltung nutzen ihn direkt (TaskEditorViewModel 195, TaskManagementViewModel 130–135). Die Weiterleitung spart keine Entscheidung. Die getrennten Sperrmengen gelten jeweils nur im eigenen Bildschirm.
- B. #483 bündelte die Belegübergabe. UiCommand 20–31 liefert die Quelle, RewardEffect 17–21 entnimmt Ziel und XP dem Beleg. Die Richtung folgt dem Vorzeichen (ADR-010 78–80). Keine weitere Beschreibung nötig.
- C. PresentationStateRobolectricTest 1056–1099 prüft Art, Ziel, Doppelausführung und Schrittanker. RewardEffectQueueTest 15–41 prüft Reihenfolge. Vertauschte Quellen für HARVEST, COMPLETE_REMAINING und CLOSE blieben dort grün. Ein JVM-Vergleich von Ankertyp und ID reicht.

### AA7 · Mengen- und Notiztexte

- A. StepTextFormatter 23–37 prüft und zerlegt SetsReps zweimal. Nur die Ressourcen-ID unterscheidet sich (strings.xml 380–381). Eine gemeinsame Ausgabe mit der jeweils gewählten ID spart Doppelpflege. UiTextProvider ermöglicht den JVM-Test ohne Android-Kontext.
- B. 9c8fce93 stellte auf StepAmount um. ADR-004 40–42 und ADR-011 24–29 wiederholen die gemeinsame Formatierung und nennen das Dashboard als Widget-Eingang. WidgetDashboardMapper 22–32 erhält inzwischen TodayAgenda.Focus. Ein aktueller Verweis verhindert abweichende Angaben.
- C. StepTextFormatterTest 11–39 bildet sechs Ressourcen nach. WidgetDashboardMapperTest 70–85 und TaskEditorTextFormatterRobolectricTest 55–63 prüfen echte Satztexte. 45 und 120 Sekunden erkennen kein Abrunden von 61 auf eine Minute. Ein JVM-Fall mit 61 Sekunden prüft auch den kompakten Rückfall (23–29, 42–47).

### AA8 · Journal und Symbole

- A. Für ic_drag_handle.xml 2–5 und journal_pencil.xml 1–6 kein direkter App-Verweis gefunden. Die Vorlagenzeile bindet Ziehen und Bearbeiten an die Zeile und zeigt den anderen 20-dp-Stift (TodayComposeScreen.kt 243–257, template_edit.xml 2–5). Die Altdateien erschweren die Zuordnung. APK-Gewinn wegen Ressourcenbereinigung offen (app/build.gradle.kts 137–141).
- B. 394a5579 entfernte die Griff-Aufrufer, 921d5dcb den Aufruf des Journalstifts, 1ce8a8cf ergänzte template_edit. journal_woodland.webp (157.628 Byte, 784 × 1440) liefert die Waldsilhouetten für ForestBackdropView 14–16. nav_options bedient auch den Filter (FooterNavigationView 27–29, CalendarSheet.kt 141–148).
- C. HomescreenGoldenRobolectricTest 52–62, 76–86 schützt Journal und Navigation bildlich. HomescreenPreviewActivity 86–106 wählt nur Aufgaben oder Assistent und übergibt eine leere Verwaltung. Aktive Optionen und Vorlagenstift bleiben in diesen Bildern ungeprüft.

### AA9 · Widget-Ressourcen

- A. Alle vier task_widget*.xml binden in Zeile 3 widget_background. Für widget_{add,button,forest,leaf_calendar,leaf_task,progress_off} seit der Bitmapdarstellung (858b46ee, WidgetRemoteViewsFactory 57, 78, 110–117, 155–156, 179–180) keine direkten Verweise gefunden. Der Kalenderinhalt ist doppelt gepflegt (tall 33–52, large 52–71). Die drei widget_step_row_* 1–16 unterscheiden sich durch separat gebundene IDs (Factory 15–22, 124–145).
- B. xml/task_widget_info.xml 1–9 und xml-v31/task_widget_info.xml 1–11 unterscheiden sich durch die 2×2-Zielzellen seit e1c67d2e. ADR-004 27–34 lässt die Primäraktion bei WIDE unerwähnt (task_widget_wide 18–24, Factory 84–93, TaskWritePathTest 367–375).
- C. 48-dp-Taupunkte liegen in 41-dp-Zeilen (widget_step_row_* 2–4), das 48-dp-Plus in einem 30-dp-Kopf (large 9–21). WidgetRemoteViewsFactoryTest 90–116 prüft deklarierte Maße, HomescreenGoldenRobolectricTest 88–105 vier Bildgrößen. Effektive Trefferfläche und Randklicks bleiben offen. Bei WIDE beanspruchen drei Zeilen plus Abstand 143 dp vor der Restzahl, bei 160 dp Höhe bleiben innen 137 dp (wide 7–8, 26–35, HomescreenPreviewActivity 142–145). Sichtbarkeit im Launcher unbestätigt.

### AA10 · Schriften und Lizenzen

- A. Vier lokale Schnitte, Alegreya Sans 2.004 Regular/Bold und Newsreader 1.003 Regular/Italic (TTF-name 1/2/5). UiStyle 21–24 und TaskEditorComposePrimitives 53–58 nutzen alle vier. Keine entbehrliche Kopie.
- B. TypographyTokens 3–23 enthält Farbwerte, die Schriftwahl liegt bei UiStyle und Compose. Direkte Querverweise ersparen den Umweg. ea5e0966 brachte Schriften und Lizenzen, e1c67d2e den Erhalt beider Texte (raw/keep.xml 1–2, beide Lizenzen 1, 56–61).
- C. Release aktiviert die Ressourcenbereinigung ausdrücklich, cardBenchmark übernimmt die Release-Konfiguration per initWith (app/build.gradle.kts 137–142, 147–155). check-assistant-apk.py 14–37 und verify_apk.py 40–71 prüfen Modell, Größe und Identität, keinen Verbleib der Lizenztexte. Ein Verlust wäre auch im Bildvergleich unsichtbar. APK-Inhalt nicht gemessen.

### AA11 · Werte und Texte

- A. strings.xml 133–134 enthält denselben Filterhinweis zweimal. Nur für diese Wahl erhält EmptyRow den gesamten Zustand (TaskManagementComposeRows 79, 366–404). Ein Text genügt ohne Moduszweig und zusätzliche Zustandsübergabe.
- B. Beide Texte schon bei bbe7820a gleich. Getrennte Ansichten sind belegt (produktziele.md 29–35), unterschiedliche Hinweise offen. task_sheet.xml 21–31 aus 56740c3f bildet die getrennten Rückblickzustände ab (SheetHistory 25–57, 86–94, produktziele.md 46–50).
- C. TaskManagementComposeInstrumentationTest 70–100, 258–263 prüft Leergründe und Texte anhand derselben Ressourcen. Der Wortlaut ist keine unabhängige Erwartung. TaskManagementComposeGoldenRobolectricTest 38–56 zeigt leeren Status, keinen leeren Sortierfilter. Ein abweichender zweiter Text bliebe dort unbemerkt.

### AA12 · Start und Nur-Lese-Diagnose

- A. DiagnosticProbeInstrumentation 82–101 liest getVersion zweimal und zählt zwei unabhängige EXISTS über dieselben step_flow_runs. Ein Versionswert und zwei bedingte COUNT in einer Abfrage sparen einen Cursor und einen äußeren Durchlauf. Beide Fehler können denselben Lauf betreffen. OPEN_READONLY und beide Lesezeitpunkte erhalten. Nur der letzte Bericht wird ausgegeben (35, 56, 67, 71).
- B. 3c0a873e und ADR-038 9–24 erklären die Reflexion in EarlyDiagnosticInstrumentation 13–37. DiagnosticBootstrap 6–35 schützt mit @Keep, Eintritt vor Providern und Room-Sperre auch getrennte APKs.
- C. diagnostic_probe.py 17–29 und test_diagnostic_probe.py 17–25 akzeptieren bei gültigem Protokoll schon `schema=27; foreignKeys={}`. run-diagnostic-lifecycle.py 181–203 prüft PID/Token und Erfolg, keine Zähler. Eine isolierte SQLite-Datei mit nur veraltetem Zähler, nur belegtem Schlüssel und beidem trennt vertauschte oder fehlende Werte ohne weitere Installation.

### AA13 · Diagnose-Fixture und Wiederanlauf

- A. DiagnosticFixtureInstrumentation 22–30 bietet assert mit optionaler Fremd-PID. run-diagnostic-lifecycle.py 239–250 startet dort nur seed. DiagnosticProbeInstrumentation 49–60 prüft Snapshot und Ereignisse bereits im Originalprozess. Zweiter Einstieg bringt für diesen Ablauf keinen Nachweis, externe Verwendung offen.
- B. ADR-038 98–104 nennt noch API 26/35/37. Seit d850d596 gilt für die native Vollsuite API 37.0 mit Diagnose (ADR-042 13–22, change_scope.py 15, verify.yml 179, 215). Verweis verhindert überschätzte Abdeckung.
- C. DiagnosticWitnessProvider 76–95, DiagnosticFixtures 110–141 prüfen Retry und später SUCCEEDED. Fehlt beim Neustart die Nachweisdatei, wird wie in der Kontrolle `work == null` akzeptiert. run-diagnostic-lifecycle.py 140–146, 239–250 kennt bereits die Worker-ID. Diese bei regulärem Ende und Abbruch an NormalDiagnosticRecoveryInstrumentation 17–25 binden, damit ein verlorener oder ersetzter Beleg auffällt.

### AA14 · Upgradeprüfung

- A. UpgradePersistenceProbe 57–61, 83–87 schreibt dieselben drei Updatewerte vor und nach Activity-Start. Gemeinsamer Schreibcode vermeidet auseinanderlaufende Schlüssel bei beiden Zeitpunkten.
- B. fe59d775 ergänzte resume/retry. UpgradeProbeInstrumentation 8–12, 24–51 und ADR-042 38–43 erklären den separaten Runner. UpgradePersistenceProbe 30 suggeriert gemeinsame Produktprüfung mit JUnit. UpgradeExpectationInstrumentationTest 18–73 nutzt nur Versionswartezeit und Zeilenvergleich.
- C. releasing.md 101–104 verlangt je ein Angebot pro Folgeschritt. UpgradePersistenceProbe 143–154, 169–175 zählt Join-Zeilen und vergleicht Paare beim Wiederholen. Zwei Schritte an derselben offenen Ausführung liefern ebenfalls zwei stabile Paare. Verschiedene o.id im vorhandenen Lauf prüfen. CurrentUpgradeSmokeRoomTest 98–106 prüft nur Aktivierung und Abschluss der zurückgestellten Aufgabe.

### AA15 · Präsentationssignale

- A. Debug-PresentationTrace 53–60 vergibt Sequenznummern vor der Puffersperre. Zwei Sender können 2 vor 1 ablegen. Nummer und Eintrag im selben kritischen Abschnitt sparen den separaten atomaren Zähler und halten den Bericht geordnet. Listener außerhalb lassen, Release 29–42 bleibt inaktiv.
- B. 5ef40cdc und d850d596 erklären Signal und Frame bei unveränderter Größe. „hard timeout“ (PresentationAwaiter 15) überschätzt die Grenze. Nur das Warten in 70 ist befristet, runOnMainSync in 58 und 77 kann länger blockieren.
- C. PresentationTraceTest 15–35 prüft Reihenfolge nur seriell. PresentationAwaiterTest 10–30 prüft Signal, Ursache und Meldung ohne View. Ein entfallener PreDraw-Listener (Awaiter 48–53, 63) bliebe dort grün. NativeScreen 37–41 beobachtet den Decor-View.

### AA16 · Native Eingaben

- A. NativeScreen 44–59, 63–89, 203–225 sucht ohne Scrollziel mit einem kooperativen Zeitbudget von 5 s nach gültigen Grenzen. Mit Scrollziel wiederholt ein veralteter Knoten die ganze Suche einmal, leere Grenzen scheitern sofort. Scrollsuche und Grenzprüfung trennen, um doppelte Sucharbeit zu vermeiden. Eingabe selbst nie wiederholen.
- B. 66baf07c erklärt die begrenzte Fehleraufnahme vor dem Abbau. NativeScreen 57–60, 74–77, 110–113 nutzen sie. Die Knotensuche 141–158 kann bereits aus 96 mit bloßer Assertion aussteigen. Dort fehlt beim selben Listenfehler der Fensterzustand (TaskManagementComposeInstrumentationTest 120–127).
- C. NativeClickBoundsTest 10–75 prüft mit künstlicher Uhr Wechsel, Zeitbudget und einmalige Eingabe bei Fehler für den Helfer ohne Scrollziel. TaskEditorComposeInstrumentationTest 55–62 prüft mit Scrollziel die Zahl der angeforderten Speichervorgänge (saveCount 0 → 1, TaskEditorComposeHarnessActivity 69–71, 87–96), erzwingt dort keinen zweiten veralteten Knoten oder leere Grenzen.

### AA17 · Abhängigkeitsgrenzen

- A. ArchitectureBoundaryTest 62–95 schreibt und liest elf künstliche Quellvarianten einzeln über eine temporäre Datei. Dieselbe Textprüfung direkt auf den Varianten spart Dateioperationen und Aufräumen. Der echte Pfad bleibt durch 58–60 geprüft.
- B. 1ff1d28d erklärt die Trennung von Eingabe und Editorprimitiven (ArchitectureBoundaryTest 22–39). DependencyBoundaryRobolectricTest 45–76 bündelt unabhängig davon Einstellungen und Updateverdrahtung. Die Zuordnung zu UiPreferences 41–52, 128–148 und AppContainer 126–142 macht beide Verträge auffindbar (releasing.md 271–273).
- C. ArchitectureBoundaryTest 17–21, 41–52 erkennt container.database, übersieht aber AutoSecretaryApplication.from(context).container().database ohne Typnennung (AutoSecretaryApplication 20–26, AppContainer 52). Die Negativproben 66–81 prüfen AppDatabase ausdrücklich. Der echte Debug-Containertest 69–76 ergänzt UpdateConfigurationTest 9–23 um die Repositorywahl.

### CI1 · Modulgraph und Wrapper

- A. build.gradle.kts 19–46 prüft beide Produktionsklassenpfade und die exportierte API gegen denselben unabhängigen Sollwert. today-core/build.gradle.kts 12 könnte api durch implementation ersetzen, ohne die eigenen Klassenpfade zu ändern. Die getrennte API-Prüfung erkennt den Verlust. Keine Änderung erforderlich.
- B. 13199fd8 band die Kontrolle an die Kerntests. architecture-map.md 39–46 beschreibt die vier Produktmodule. settings.gradle.kts 25 enthält zusätzlich :card-benchmark, laut card-benchmark/build.gradle.kts 15–24 ein separater Testtreiber.
- C. Wrapper-JAR 48.966 Byte, ZIP fehlerfrei, SHA-256 entspricht test_workflow_contract.py 155–159. Z. 160–167 prüfen Startskripte und JVM nur als Teiltext. Isolierte Gegenprobe am Originaltest mit .java-version 1 = 21 und gradle/gradle-daemon-jvm.properties 12 ergab für 21 und 210 grün, für 17 rot. Ein Vergleich des ganzen Werts erkennt die Abweichung ohne Gradle-Start. Die Klassenpfadprüfung läuft über build.gradle.kts 49–51 und check-changes.sh 36–41 nur bei Host/Full.

### CI2 · Diagnoseworkflow

- A. inspect.yml 25–50 koppelt jede Textsuche einschließlich null Treffern an Java-Einrichtung und Debug-Kompilierung ohne Build-Cache. Die Treffer liegen schon in 35–38 vor. Reine Suchen benötigen die Kompilierung nicht. Zeitanteil unbekannt.
- B. 4ea9ca9f führte Suche und Room-Export bei fehlendem Git-Zugriff ein. AGENTS.md 32–46 unterscheidet Workflow- und Zielcommit, Fundstellen und Treffertext. inspect.yml 18–24, 31–32 prüft SHA-Format und Checkout. Die Vertrauensprüfung des ausgeführten Gradle-Codes bleibt beim Aufrufer.
- C. Nach erfolgreicher Kompilierung protokolliert inspect.yml 46–50 Status und Hashes aller Schema-JSONs. Der Upload 51–60 läuft auch nach Buildfehlern für vorhandene Dateien. Schon S7–S10 liegen im Checkout. Selbst bei erfolgreicher Kompilierung beweisen unveränderte Hashes keinen frischen Export. app/build.gradle.kts 92–96, 239 konfiguriert den Prozessor. Inhalt und Migration separat prüfen (AGENTS.md 44–47, releasing.md 224–234).

### CI3 · Prüf- und Veröffentlichungsworkflow

- A. verify.yml 657–662 bestimmt Latest mit jq tonumber, release_tool.py 93–100, 192–215 wählt stabile Versionen strenger. Ein Tag mit Suffix 9999999999 kann nur in jq gewinnen. Dieselbe Tagregel vermeidet abweichende Kanäle.
- B. 3abfc0d2 serialisiert Planung bis Veröffentlichung. releasing.md 108–113, 171–172 beschreibt Latest und Wiederanlauf. Nach erfolgreichem ersten PATCH (654–655) und Fehler beim zweiten (664–665) beendet already_published den erneuten Publish vor Latest (603–605, release_tool.py 156–159). Das verhindert ein Duplikat, lässt die Reparatur aber aus.
- C. test_workflow_contract.py 313–329, 411–433 prüft Reihenfolge und Hashargumente am Text, test_release_tool.py 150–159 den Duplikatstopp. Ein simulierter Abbruch zwischen den PATCH-Aufrufen erkennt einen grünen Wiederanlauf ohne Latest, ohne echten Upload.

### CI4 · Änderungsumfang und Wiederverwendung

- A. verify.yml 49–64 übergibt die Basis explizit. change_scope.py 186–196, 207–214 vermischt fehlende Git-Evidenz mit dem Pfadlistenmodus. Gegenprobe mit leerer Basis per --base '' und leerem stdin liefert docs ohne Soak oder Release, ein unbekannter nichtleerer Ref full mit beidem. Eindeutige Trennung schützt den konservativen Rückfall.
- B. a2e95992 bindet Soak an Policy und Wiederverwendung. releasing.md 123–137 verlangt auch bei unvollständiger API-Antwort erneute Main-Prüfung. reuse_pr_verification.py 95–110, 159–174 prüft die Gesamtzahl, sortiert fehlendes created_at aber als Leerstring.
- C. test_change_scope.py 171–177 simuliert Git-Fehler, keine leere CLI-Basis. test_reuse_pr_verification.py 274–305, 323–332 prüft Anzahl, Gleichstand und jüngsten Fehlschlag. Gegenprobe mit EvidenceApi(2) und rotem Lauf 2 sperrt die Wiederverwendung. Ohne dessen created_at gewinnt grüner Lauf 1. Zusatzfall ohne weiteren API-Aufruf.

### CI5 · Freigabe je Stufe

- A. verification_gate.py 31–38 rekonstruiert für die Konsistenzprüfung aus ChangeScope.github_output() ein Wörterbuch und verwirft die Gründe. test_verification_gate.py 17–21 wiederholt den Umweg. Gemeinsame Feldwerte vor der Textausgabe (change_scope.py 65–76) sparen Zerlegung, eine unabhängige Ausgabeprobe bleibt nötig.
- B. 9009b27a erklärt frühere Produzentenversuche desselben Laufs (verification_gate.py 57–81, releasing.md 157–180). Quellenwahl liegt vor dem Gate bei current_upgrade_smoke.py 85–95, 120–132 und verify.yml 371–380, 478–481.
- C. test_verification_gate.py 35–46, 146–167, 199–217 schützt IDs und Sammelergebnis. validate akzeptiert bei grünem Aggregat auch nur baseline-production oder fehlendes upgrade_sources. Das zeigt die Gate-Grenze. test_current_upgrade_smoke.py 162–182 prüft die Auswahl, test_workflow_contract.py 290–292 nur den Matrixausdruck. Ein Wegfall einer Quelle bei Übergabe ans Workflow-Output bliebe dort unerkannt.

### CI6 · Prüfprofile

- A. check-changes.sh 21–32 druckt die Scope-Ausgabe und liest das Profil in beiden Zweigen gleich aus (change_scope.py 65–76). Ein gemeinsamer Auswertungsschritt erhält die Begründungen und spart doppelte Pflege.
- B. d850d596 ersetzte fünf Einstiege. teststrategie.md 99–106 und verify.yml 115–116, 135–139, 196 erklären den geteilten Volllauf. --build-only verhindert doppelte Hostprüfungen.
- C. test_quality_runners.py 31–37, 59–75, 84–104 prüft Gradle-Aufrufe, Identitätsaufruf und Budgets. Die Python-Aufzeichnung wird nur für --build-only ausgewertet. Das Weglassen einer der beiden Testsuiten (check-changes.sh 36–38) bestünde den Profiltest, selbst bei docs.

### CI7 · Modell und APK

- A. prepare_model.py 20–29, 36–42 liest beim Download die vollständige temporäre Datei zur Hashprüfung erneut. Ein beim Schreiben mitgeführter Hash spart einen Lesedurchgang über 639.029.504 Bytes (model.properties 2), prüft allerdings nur die eingelesenen Bytes. Cache- und APK-Inhaltsprüfung sowie atomarer Austausch schützen andere Übergänge.
- B. Seit 4ec6924d lesen Bereitstellung und APK-Prüfung denselben Deskriptor (model_contract.py 6–43, app/build.gradle.kts 29–36, 79–81). assistant.md 24–44 trennt gemeinsamen Buildcache und privaten Offlinebestand. Keine weitere Modellkonfiguration nötig.
- C. test_assistant_model.py 49–130 schützt Offlinebezug, Austausch, Fehlerrücknahme, Paketinhalt und fehlende ABI. test_quality_runners.py 84–93 simuliert die Ablehnung. Ein Wegfall der drei Grenzprüfungen in check-assistant-apk.py 33–37 bliebe in beiden Tests grün. Kleine ZIPs mit verkleinerter MiB-Konstante können Gleichheit und Überschreitung je Grenze isolieren.

### CI8 · Bildbericht und Übernahme

- A. golden_review.py 196–197, 320–325, 480–485 liest denselben Vergleichsdatensatz je Schritt getrennt zum Parsen und Hashen. Ein Bytebestand je Schritt spart den zweiten Lesezugriff und bindet Prüfsumme und Inhalt an dieselbe Dateifassung. Die erneute Prüfung bei Übernahme bleibt nötig.
- B. 54de4527 bindet die Einzelfreigabe an den Lauf (teststrategie.md 201–222, 239–255). golden-review.gradle.kts 23 verspricht unverändertes Testergebnis. Der Bericht kann bei widersprüchlichen Nachweisen den Build trotz grünem Testtask stoppen (10–11, golden_review.py 548–551, test_golden_review_gradle.py 202–206).
- C. test_golden_risk_register.py 13–41 gleicht Dateien und Register ab. golden_review.py 313–352 prüft nur vorliegende Vergleiche gegen ausgeführte JUnit-Klassen. Fehlt im vollständigen Hostlauf einer von 80 PNG-Vergleichen, können die übrigen 79 grünen Fälle passed ergeben. Eine Vollständigkeitsprüfung nur im Gesamtlauf erhält gezielte Teilprüfungen und no-goldens (test_golden_review.py 285–295).

### CI9 · Instrumentierungsidentität

- A. check-changes.sh 49 und run-diagnostic-lifecycle.py 221–234 prüfen dasselbe APK-Paar nach dem Build und vor privilegierter Einrichtung. Die zweite Prüfung schützt auch den direkten Diagnoseaufruf. Kein sicherer Wegfall belegt.
- B. 3c0a873e erklärt die getrennten Diagnosezugänge. app/build.gradle.kts 71–78, 132–135, 182–184 wählt AndroidManifest.xml 2–21 oder AndroidManifest-upgrade.xml 2–11 unter src/androidTest. releasing.md 104–106, 118–119 trennt Diagnose und Upgrade. Das Manifest des signierten Helfers registriert weder Fixture- noch Wiederanlauf-Runner. Beide Klassen liegen im gemeinsamen androidTest-Quellensatz.
- C. instrumentation_manifest.py 32–44 liest android:name auch aus eingerückten Kindelementen. Ein gültiger Runner mit benannter meta-data würde als doppeltes Attribut scheitern. test_instrumentation_manifest.py 6–10, 14–46 erzeugt nur flache Einträge. Ein verschachtelter Testfall trennt direkte Attribute von Kindattributen ohne Geräteausführung.

### CI10 · Gesten-Soak und Emulatorzeit

- A. native_instrumentation_clock.py 12–16 und emulator_clock.py 52–55 pflegen dieselben drei SDKs. Nur der äußere Aufruf übersetzt 37.0 in 37. Eine gemeinsame Zulässigkeitsprüfung spart doppelte Pflege. Die strengere Upgradegrenze 37 bleibt eigenständig (current_upgrade_clock.py 25–28).
- B. 66077e99 erklärt den Start mittags gegen Tageswechsel, b7a4f5ea die UID-Prüfung nach Wiederverbindung. teststrategie.md 136–155 unterscheidet laufende Gerätezeit und festen Upgradetag. Die gemeinsame Wiederherstellung in emulator_clock.py 66–111 schützt beide.
- C. releasing.md 119–128 verlangt fünf saubere Läufe. run-instrumentation-soak.sh 7–15 ignoriert beide Deinstallationsfehler vor der Emulatorprüfung. test_workflow_contract.py 567–601 prüft nur Befehlsfragmente. Ein verbliebenes Testpaket wäre von einem bereits fehlenden nicht unterscheidbar. Abwesenheit beider Pakete am geprüften Ziel nachweisen.

### CI11 · Instrumentierung und Ergebnisnachweis

- A. instrumentation_results.py 138–148 durchsucht auch im exakten Modus für jede Pflichtmethode die ausgeführten Paare und vergleicht danach beide Mengen. Fehlende Methoden lösen vorher einen Abbruch aus. Der Mengenvergleich allein spart dort die quadratische Suche und meldet sämtliche Abweichungen. Teilselektion braucht die eigene Klassenprüfung.
- B. Seit b7a4f5ea liefert das Quellinventar nur das Soll. run-instrumentation.sh 14–25, 37–40 und releasing.md 115–123 trennen freie Vollsuche, vollständige Soak-Klasse und bewusste Teilwahl. Diese Trennung macht unerwartete Methoden sichtbar.
- C. Bei ungültiger Voll- oder Klassenauswahl endet run-instrumentation.sh 14–25 vor dem Löschen des alten Erfolgsberichts 45–48, entgegen teststrategie.md 186–189. Exit 45 bleibt rot. test_instrumentation_runner.py 354–356, 382–388 prüft dafür neue Verzeichnisse, 424–432 nur fehlendes XML im selben Verzeichnis. Ein wiederverwendeter Pfad mit ungültiger Auswahl zeigt den irreführenden Altbeleg.

### CI12 · Diagnose und Wiederanlauf

- A. run-diagnostic-lifecycle.py 238–251 wiederholt Seed, Schemabindung und Normalstart für Kontrolle und beide Diagnosefälle. Ein gemeinsamer Rahmen vermeidet auseinanderlaufende Vergleichsbedingungen. Nur die beiden Diagnosefälle halten den Prozess und prüfen Ende bzw. Abbruch.
- B. 3c0a873e erklärt die Prozessbindung. Zur veralteten Matrix in ADR-038 siehe AA13. Die Vollsuite nutzt 37.0 (change_scope.py 15, 61–63, verify.yml 167–179, 215–224).
- C. test_diagnostic_lifecycle.py 12–34 schützt Activity, PID, Token und Gerätewahl. Nach bestätigtem Worker-Retry (DiagnosticFixtures 110–118) startet run-diagnostic-lifecycle.py 249–250 denselben Normalnachweis wie die Kontrolle. Nur diese erwartet keinen Worker. Die vorher belegte Work-ID unterscheidet beide Fälle bei fehlender Datei (AA13).

### CI13 · Kartenvergleich

- A. run_task_card.py 153–155 und compare_task_card.py 224–226 erzeugen JSON und Markdown zweimal im Quelltext. Gemeinsame Ausgabe verhindert, dass Erstlauf und Neuauswertung unterschiedliche Berichte schreiben.
- B. Seit c3438959 (#666) archiviert der Runner pro Szenario (run_task_card.py 53–78, 138–146). card-benchmark/README.md 37–43, 112–114 verspricht vollständige Traces. compare_task_card.py 107–110 zählt nur nichtleere Dateien pro Reihenfolge. Die Gesamtzahl ist kein Einzelnachweis.
- C. test_compare_task_card.py 72–108, 167–174 prüft getrennte Ablage, fehlende und leere Traces. Ein zusätzlicher Trace in einem Szenario kann einen fehlenden in einem anderen ausgleichen. Ein solcher Gegenfall zeigt die Lücke ohne weiteren Gerätelauf. Beide Reihenfolgen und die Trennung von Emulator- und Gerätenachweis erhalten.

### CI14 · Releaseplanung und Metadaten

- A. release_tool.py 234–250, 286 liest die APK beim Erzeugen zweimal vollständig für SHA-256, verify.yml 432–435 direkt danach ein drittes Mal. Ein Durchlauf weniger innerhalb der Erzeugung spart bis zu 768 MiB gelesene Daten. Prüfung der geschriebenen Metadaten und unabhängige Downloadprüfungen 511–513, 618–620, 642–645 bleiben eigenständig.
- B. b2e2151d (#436) erhöhte die Grenze von 8 auf 768 MiB (release_tool.py 31, releasing.md 293–295). test_release_tool.py 185–191 heißt noch larger_than_eight_mib, prüft aber 768 MiB plus ein Byte. Ein zutreffender Name verhindert Fehldiagnosen.
- C. release_tool.py 149–159, 220–221 wertet auch ein Prerelease desselben Commits als already_published. verify.yml 359–363, 373, 383, 603–605 überspringt dann die reguläre Veröffentlichung. Die stabile Quellauswahl 196–198 schließt Vorabversionen aus. test_release_tool.py 86–107 prüft die Vorabversion nur auf einem anderen Commit. Der Gleichstand fehlt als Gegenprobe. Tatsächliches Vorkommen offen.

### CI15 · APK-Identität

- A. verify_apk.py 40–48 startet apksigner verify je Datei zweimal. verify.yml 421–428, 528–539 ergibt bei zwei Upgradequellen 16 Aufrufe für acht Dateiüberprüfungen. signing-and-recovery.md 31, 86 verwendet beide Optionen gemeinsam. Ein gemeinsamer Aufruf könnte Prozessstarts sparen, Gleichwertigkeit von Ausgabe und Fehlererkennung ist offen. Beide Prüfgrenzen erhalten.
- B. ba5d71de (#659) ersetzte getrennte Shell-Auswertungen durch einen gemeinsamen Prüfer. releasing.md 37–43 erklärt die erneute Prüfung tatsächlicher Dateien und die getrennte Byte- und Manifestbindung zutreffend. Keine Änderung erforderlich.
- C. test_verify_apk.py 62–76 schreibt die zwei Aufrufe fest, 84–155 schützt Signer, SDK-Fehler, Paket, Versionsreihenfolge und ungültige Argumente. Der Probentest 78–82 prüft die Ablehnung nur im Produktmodus mit abweichender Version. Ein falsches Paket bei alleiniger Paketvorgabe (verify_apk.py 49–63, verify.yml 425–428) fehlt als isolierter Gegenfall.

### CI16 · Upgrade-Fixtures

- A. current_upgrade_smoke.py 53–61 und upgrade_fixture_tool.py 129–144, 159–162 lesen und hashen jede Quell-APK beim Paketieren zweimal. Auch die Fixture wird zweimal validiert. Ein Durchlauf je Quelle spart einen vollständigen Dateizugriff. Die unabhängige Prüfung nach Artefaktdownload bleibt nötig (verify.yml 519–525).
- B. 90060001 erklärt das gemeinsame Szenario mit unabhängigen Sollwerten (upgrade_scenario.py 27–54, releasing.md 217–234). Die Zuordnung der GitHub-Zugriffe zum Workflow in releasing.md 251–254 gilt für release_tool.py. Die separate Upgrade-Vorbereitung greift in current_upgrade_smoke.py 65–79, 105–109 selbst auf Schema, Tag und Download zu. Die Unterscheidung erleichtert die Fehlersuche bei der Quellbindung.
- C. test_current_upgrade_smoke.py 138–182, 244–251 prüft gültige Paketierung, geänderten Commit und nachträglich veränderte Dateien. Der Wegfall des Vergleichs mit den festgeschriebenen Hashes (current_upgrade_smoke.py 112–113) bliebe dort grün. Im vorhandenen Download-Doppel jeweils nur apkSha256 oder metadataSha256 der Baseline ändern und Ablehnung erwarten.

### CI17 · Signierter Upgrade-Lauf

- A. run-upgrade-test.sh 15, 64–79 und current_upgrade_clock.py 36–43 bauen denselben Instrumentierungsaufruf samt Erfolgsauswertung zweimal. Eine gemeinsame Auswertung verhindert abweichende Fehlerbehandlung an beiden Tagen. Die separate Nur-Lese-Diagnose prüft zusätzlich Protokoll und Prozessende (diagnostic_probe.py 17–29, 49–66).
- B. fe59d775 ergänzte resume und retry, 79c90798 beendete den API-35-Übergang. teststrategie.md 145–153 und ADR-042 38–49 erklären Uhrwiederherstellung und beide Quellen auf API 37. releasing.md 88–96 und run-upgrade-test.sh 86–105 stimmen beim einmaligen Modellnachweis überein. Keine Änderung erforderlich.
- C. run-upgrade-test.sh 68–75 und current_upgrade_clock.py 38–42 akzeptieren bei Exit 0 auch „OK (1 probe)“ zusammen mit „Process crashed“. Die Testdoppel liefern diese Signale nur getrennt (test_upgrade_runner.py 52–66, 214–220, test_current_upgrade_clock.py 53–54, 129–133). Ein Mischfall je Runner deckt den falschen Erfolg ohne Emulator auf. Vergleichbare Ablehnung in run-diagnostic-lifecycle.py 25–28.

### DO1 · Einstieg und Produktvertrag

- A. README 44–48 und architecture-map 11–16 wiederholen Pflegegrenzen. Ein Verweis spart Doppelpflege.
- B. README 93–96 zählt zehn Wizard-Ansichten. Seit 56740c3f führen 08 und 10 mit task_id ins Bestandsblatt (TaskEditorGoldenScenario 47–58, 99–102, TaskEditorComposeScreen 104–106, produktziele 40–41).
- C. TaskEditorComposeGoldenRobolectricTest 27–40, 81–95 vergleicht Pixel ohne Prüfung der Oberflächenart. Der Testname belegt keine zehn Wizard-Fälle.

### DO2 · Kartenvergleich und Tagesliste

- A. compose-task-card-prototype 69–72, 90–93 und tagesliste-compose 31 pflegen den Umfang doppelt. Seit c3438959 zählt CardPrototypeSession 233 vier Szenarien einschließlich list, der Bildabschnitt noch drei.
- B. ADR-020 24–25 und Prototyp 85–88 nennen unterschiedliche alte API-Matrizen. Seit d850d596 gilt für die native Vollsuite 37.0 mit Animationen (change_scope.py 15, verify.yml 215, test_workflow_contract.py 491–502). Ein Profilverweis verhindert Scheinsicherheit.
- C. TaskCardComparisonInstrumentationTest 150–186, 235–243 erzeugt 16 PNGs, prüft Farbpixel für drei Routinebilder und sichtbare Zeilenzahlen, keine visuelle Gleichheit. Physische Abnahme separat (tagesliste-compose 31).

### DO3 · Tagesprojektion und Widget

- A. ADR-004 40–42 und ADR-011 24–29 wiederholen den Dashboard-Eingang. Seit ebdfed8b erhält WidgetDashboardMapper 22–32 TodayAgenda.Focus (D11 → W2, siehe auch AA7 B). Ein Verweis vermeidet die Annahme eines Vollabrufs.
- B. „Refresh ist lesend“ (ADR-004 21) verdeckt die bedingte Tagesvorbereitung vor dem Lesen (WidgetPresenter 50–51, 59–61, WidgetContentReader 30–47, CurrentDayPreparation 64–80). Getrennte Phasen erklären mögliche Schreibkosten.
- C. WidgetContentReaderTest 39–81 zählt Vorbereitung, Lesezugriffe und Kalender mit Testdoubles. today-placement-actions 69–72 nennt API 26 und 35, TodayPlacementRoomTest 29–30 seit d850d596 nur 35.

### DO4 · Jahresringe und Buchungen

- A. jahresringe.html 152–162, 215–218 aus 0292fa2f bildet Abstand und Dreiecksteilung aus WoodGrainGeometry 40–42 und WoodGrainContours 25–30 separat nach. Vergleichsstand kennzeichnen, um parallele Pflege als Produktreferenz zu vermeiden.
- B. ADR-001 18–20, 35–36 nennt täglichen Fixabzug und Buchung erst beim Abschluss. ADR-024 30–40 und ADR-025 22–27 erklären Terminregel und sofortige Differenzen (ComboPolicy 5–6, 20–22, StepExecutionService 106–109, RewardAccounting 177–186, #577 477c5f4b).
- C. ScheduleAwareComboDecayTest 41–55 und XpComboRobolectricTest 641–650 schützen freien Tag und Teilbuchungen. Bestätigter Nullabschluss löst die Pflicht, Korrektur auf null öffnet sie wieder (RewardAccounting 52–55, XpComboRobolectricTest 211–216, 696–710). Die Unterscheidung fehlt in ADR-025 25–27.

### DO5 · Platzierung und Archiv

- A. ADR-021 17–28 und produktziele.md 29–34 führen Karten und Archivbearbeitung doppelt. Der Produktvertrag genügt für die Bedienung. Schlüssel und Sortierfolgen erklären TaskListCatalog 53–65, 82 und TaskManagementUiState 112–118.
- B. ADR-021 45–47 ersetzt zwei Aussagen aus ADR-017 25–27, übergeht die Notizsuche. Tatsächlich gelten nur Titel (ADR-021 29–31, TaskListCatalog 51–52, 70–75, TaskManagementUiStateTest 166–173). Vollständiger Ablösehinweis vermeidet falsche Erwartungen.
- C. all-tasks-characterization.md 3–8 nennt 13 Bilder. Seit d850d596 prüft TaskManagementComposeGoldenRobolectricTest 38–68 zehn. Leere Suche und Filter prüft TaskManagementComposeInstrumentationTest 70–102 funktional. Beide Tests verlinken spart die veraltende Zählung.

### DO6 · Fokus und Maserung

- A. ADR-014 25–31, 44–47 nennt nur Drag als Ausnahme vom Zeilenlimit. Im Detail öffnet auch „weitere“ alle Zeilen (DashboardRenderer 353–355, FocusStepListLayout 164–173, 244–246). FocusTaskViewTest 451–474 verlangt den nicht klickbaren Hinweis nur im isolierten Test.
- B. ADR-018 29–30 und wood-grain-benchmark.md 82–85 beschreiben Marching Squares. Seit ae68a2a3 laufen auch Ecken und Einzelanker über Dreiecke (WoodGrainRenderBuilder 13–23, 38–56, WoodGrainContours 25–30). Den damaligen Messstand kennzeichnen vermeidet einen vermeintlichen zweiten Algorithmus.
- C. wood-grain-benchmark.md 7–10, 70–72, 89–97 nennt 8–14 Konturen und doppelt die Hostbudgets. WoodGrainBenchmarkTest 116–131, 146–155 setzt 12/10/8 zweimal, 31–32, 77–87 prüft optional nur den nichtnegativen Median. Gemeinsame Anker verhindern abweichende Messungen. Ein grüner Lauf belegt keine Budgeteinhaltung.

### DO7 · Schritte und Satzpausen

- A. ADR-040 59–80 und today-placement-actions.md 26–34 wiederholen seit e4b137b9 Auftrag, Anhängen und Wiederholung. Ein Verweis auf den Speichervertrag genügt (AddTodayStep 71–92, AddTodayStepRobolectricTest 233–301).
- B. ADR-015 3, 20–27 gilt als ersetzt, ADR-032 17–20, 30–32 schließt virtuelle Aktionen aus. Mit ADR-039 13–18 kehrten Balken samt virtuellen Tasten zurück (FocusStepRowView 110–117, SetBarsView 192–237). Ein Hinweis dort macht die weiter benötigte Tastaturbedienung auffindbar.
- C. ADR-015 45–46 nennt Mindestgrenzen. SetBarsViewTest 85–86, 96–126 misst die View, prüft Klick und Enter, aber keine Knotengrenzen. Ein verkleinertes touchBounds 234–237 bliebe grün. ADR-040 126 nennt API 26/35, seit d850d596 läuft StepQuickEditRobolectricTest 33–35 nur auf 35.

### DO8 · Ablauf und Gefäße

- A. ADR-036 100–102 beschreibt nur Verlängern. flow-sheet-chain-vessels.md 81–86 und FlowDeadlineIntegrationTest 75–84 belegen auch Verkürzen. Einmalige Beschreibung am Wartevertrag vermeidet eine falsche Einschränkung (FlowGraphExecution 136–181).
- B. Seit 7a677c7e widersprechen Pfeile, Startrhythmus und Anordnung im Dialog ADR-036 29, 44–50 (FlowTileBoard 210–212, FlowTileEditorScreen 187–196). Historische Trennung kennzeichnen, um vorhandene Bedienwege zu schützen.
- C. flow-sheet-chain-vessels.md 3–6, 55–56 beschreibt die frühere Titelhälfte aus 12a8aec4. Seit 7e600728 sitzt die Leiste über die volle Zeilenbreite (TodayOverviewView 329–334, 472–473). GraphFlowSheetGoldenRobolectricTest 71–97 zeigt weiter den Testkopf (FocusCardView 215–222). FlowDeadlineIntegrationTest 94–103 prüft Text und Auszahlung, keine Breite. Die Bildnachweise gelten nur für die isolierte Karte.

### DO9 · Optionen und Updates

- A. ADR-009 16–29 wiederholt Hostliste und Grenzwerte aus UpdateTrustPolicy 18–21 und UrlConnectionHttpTransport 20–24. Verweise sparen doppelte Wertpflege. Prüfung jedes Redirects und der APK bleibt maßgeblich.
- B. 3718e38c erklärt den Wechsel von ADR-007/013 (je 3–7) zu ADR-023. ADR-008 45–48 und ADR-023 45–49 wiederholen denselben Lebenszyklus. Die Serialisierung gilt je ViewModel (OptionsViewModel 411–419, 450–461), der Cache ist gemeinsam (GitHubUpdateRepository 50, 114–116).
- C. ADR-009 31–42 und ADR-023 34–36 trennen Erstprüfung und Wiederherstellung unzureichend. Beim Restore werden Metadaten und URL rekonstruiert. Für die APK selbst zählt nur isFile() (OptionsRequestSavedStateAdapter 52–53, 75–81, VerifiedUpdate 18–23). OptionsViewModelTest 170–189, 492–503 belegt READY mit leerer Datei, keine Inhaltsbindung. Siehe A8.

### DO10 · Assistent

- A. assistant.md 58–62, 86–97 wiederholt Fallzahlen, Tabellen und Bewertungsregeln aus AssistantParityScenario 76–110 und EverydayScenario 115–131. Direkte Testverweise sparen Pflege, die Trennung von Wiedergabe und echter Geräteinferenz bleibt wichtig.
- B. Seit 86886bfe beschreibt assistant.md 7 den nächsten passenden Kalendertag zu allgemein. FormValues 66–68 bildet den 29. Februar nach März 2028 auf den 28. Februar 2029 ab. FormInterpreterTest 29–40 prüft den Jahreswechsel am 15. Februar. Siehe H7.
- C. Die Alltagsprobe aus ce1f473e kann trotz assistant.md 86 technische Fehler übersehen. Nach zwei Fehlversuchen entsteht eine Rückfrage (FormInterpreter 72–79, 233–249), die bei unklarem Auftrag als CLARIFIED zählt (EverydayScenario 121–123, 146). Siehe H10.

### DO11 · Altbestand und Diagnose

- A. orphan-flow-recovery.md 5–11 wiederholt die Gruppierung aus OrphanFlowRecovery 11–15. Der Verweis auf den Öffnungsbericht genügt. Die separate Diagnose sperrt Room (DatabaseFactory 20–26) und meldet Schema, FK- und Ablaufprobleme ohne Archivzählung (DiagnosticProbeInstrumentation 82–101).
- B. 2eb24974 erklärt die historische Grenze in ADR-035 3. Zeilen 79–98 nennen sechs alte Pflichtläufe noch „aktuell“. Maßgeblich sind 0.2.226/36 und letzter stabiler Offline-Release, bei Gleichheit einmal (releasing.md 77–78, current_upgrade_smoke.py 85–95, test_current_upgrade_smoke.py 173–181). Spaltenweise Kopie 24–33 bleibt relevant.
- C. scenario.json 424–434, 1049–1062 schützt den Archivinhalt. ADR-038 67–70 verspricht nur aggregierte Diagnose. diagnostic_probe.py 25–29 akzeptiert beliebigen nichtleeren Bericht bei gültigem Protokoll, test_diagnostic_probe.py 17–25 sogar ohne Ablaufzähler. Fehlende Zähler oder Nutzdaten im Bericht blieben dort unentdeckt.

### DO12 · Prüfstrategie

- A. ADR-042 30–39, teststrategie.md 166–172 und releasing.md 115–123 beschreiben denselben Methodenabgleich. Ein Verweis spart dreifache Pflege, ohne Vollsuite, Klassen-Soak und signierte Probe zu vermischen.
- B. ADR-037 3, 19–28 ist ausdrücklich historisch. ADR-042 22–30 schichtet mehrere Soak-Regeln übereinander (#509, b7a4f5ea). Bei den Workflows zählt nur die Soak-Datei, verify.yml allein genügt nicht (change_scope.py 13–21, 142, test_change_scope.py 145–147).
- C. test_change_scope.py 134–153 übernimmt die Auslöser aus SOAK_INPUTS selbst. Ein entfallener Einzelpfad bliebe dort grün. Unabhängige Pfadfälle kosten keinen Gerätelauf. test_instrumentation_runner.py 335–385 schützt erst die ausgewählte Ausführung.

### DO13 · Signierung und Wiederherstellung

- A. ADR-005 7 schreibt Paket und Fingerprint auch dem Gradle-Vertrag zu. app/build.gradle.kts 65, 82–91 setzt die ID wörtlich und liest nur Repository, Assets und Präfix aus dem Releasevertrag. release_tool.py 178–185 und verify.yml 399–402, 420–424 prüfen die Identität separat.
- B. CHANGELOG.md 3–5 verweist auf Releases und Historie. Auch signing-and-recovery.md 20–23 bündelt Verweise (#544). Beim Recovery-Befehl 65–84 fehlen die Sollwerte aus verify.yml 512–513. validate allein akzeptiert intern stimmige Fremdkandidaten (test_release_tool.py 198–210). Der unabhängige Handvergleich bleibt entscheidend.
- C. signing-and-recovery.md 216–220 untersagt Passwörter als Argumente bei der Secretpflege. Im Paketjob setzt keytool das Store-Passwort als Argument ein (verify.yml 399–400). test_workflow_contract.py 475–486 prüft die Umgebungsübergabe nur für apksigner (416–417). Dieselbe Kontrolle für beide Werkzeuge verkleinert die Offenlegungsfläche.

### DO14 · Kachelbeispiele

- A. approved-tiles.html 95–96, 137–141, 213–214 hält eigene Beispiele und Geometrie, der Beispielwechsel hängt von externem Tweak ab. Historischer Entwurf ohne Android-Prüfung.
- B. README im Referenzordner flow-editor 7–13, 17–22 nennt vier Starts ohne Graph-Verzierungen. Seit 7a677c7e zeichnet FlowTileBoard 211–212 Pfeile, tiles-320.png zeigt fünf Starts. Getrennte Datierung vermeidet falsche Regressionsmeldungen.
- C. FlowTileEditorRenderTest 31–44, 58–77, 115–117 vergleicht fünf Android-Bilder exakt, mit abweichenden Wäsche- und Essensbeispielen. Die Browserfälle aus README 30–35 sind dadurch nicht belegt.

### DO15 · Tages- und Widgetbilder

- A. README im Referenzordner homescreen 10–19 beschreibt sechs Telefon- und vier Widgetbilder. Alle vier zeigen Morgenroutine, die Vorschau nutzt ein gemeinsames Gym-Beispiel (HomescreenPreviewActivity 126–140, DebugPreviewFixtures 45–55). Eigenständiger Designbeleg.
- B. 47da6577 und 76beb23c erklären die Ausgangsbilder. README 3–6, 21–23 verweist auf externes HTML und künftige Vergleiche. Der heutige Prüfumfang steht bereits in golden-risks.tsv 38–49, 77–83. Ein Verweis vermeidet eine zweite Zustandsliste.
- C. HomescreenGoldenRobolectricTest 36–104, 132–148, 222–226 vergleicht 19 Android-Goldens exakt. Beim Abendbild 05 prüft der Test Titel, Beschnitt und Farbe, keine Pixelgleichheit mit dem Entwurf.

### DO16 · Kontaktblätter des Editors

- A. README im Referenzordner task-editor 19–29, 62–65, 81–86 und beide Kontaktblätter halten zehn plus fünf freigegebene Ansichten fest. Seit d850d596 nur drei adaptive Goldens (TaskEditorAdaptiveGoldenScenario 10–17). Die Trennung bewahrt die Freigabe ohne doppelte Baselinepflege.
- B. README 5–8 und Golden 08-uebersicht.png zeigen „Löschen“ direkt. Seit 56740c3f führt Fall 08 mit ID ins Aufgabenblatt (DO1). Löschen erscheint erst in Details (TaskSheet 53, 70–73).
- C. TaskEditorGoldenCatalogTest 18–50 prüft Dateinamen. TaskEditorComposeGoldenRobolectricTest 32–40, 56–64 erlaubt 64 Kanalstufen und 25 % abweichende Pixel. Ein grüner Vergleich belegt keine Pixelgleichheit (README 64–65). Den Löschpfad prüft TaskEditorComposeInstrumentationTest 223–230.

### DO17 · Blattregister und Wiederaufnahme

- A. Am 3148153e führen STATUS 7, 36, 58 und COMPONENTS 34 die offene T1-Zählprobe mehrfach. V4 1446–1447 trennt bereits Zeilen und Definitionen. Ein Verweis spart erneute Einordnung.
- B. Seit 320ac00d stehen T1/T2 separat (COMPONENTS 30–39, 76). Die regulären Einträge 78–597 ergeben 292 Blätter und 1.210 Dateien. Erst die Ausnahme in STATUS 16 erklärt 294/1.212 und vermeidet falsche Lücken.
- C. An 3148153e ergeben sich 282 vollständige A/B/C plus beide Piloten, 68 Kettenverweise. STATUS 54 zählt den integrierten Stand 276. Das docs-Profil prüft die Pfadklasse (test_change_scope.py 16–22), keine Abdeckung. Der Abgleich erkennt fehlende Blätter, keine falschen Aussagen.

### DO18 · Spätere Arbeitsphasen

- A. PLANNING 7 nennt für Greenfield nur Anforderungen, 9 präzisiert die Übergabe des rekonstruierten Verhaltensvertrags. Beide Angaben beim Greenfield-Auftrag bündeln, damit die Übergabegrenze sichtbar bleibt.
- B. d7a467df löste die Bindung an Altpläne. TARGET 3 und PACKAGES 3 wiederholen README 7 zu Altplanung und Fremd-PRs. Verweise sparen Doppelpflege. Beide Dateien enthalten noch keine Sachentscheidungen.
- C. IMPLEMENTATION 5 verlangt grünen PR-Head und Merge-Beleg. releasing.md 49–52 verlangt zusätzlich grünes Main-Ergebnis am Squash-Commit. Ein bloßer Commitnachweis übersieht einen roten Folgelauf. Der Releasevertrag bleibt verbindlich.

## 3 · Kettenprüfungen

### K-Y1 · Listen und Verwaltung

- A. Auch bei „Heute“ mit Verwaltungsmodus LIST führt ein geänderter Filter über TaskListControls 139–144, T2 62–66 und TaskManagementViewModel 92–94, 257–263 zur zusätzlichen Sortierung der aktiven Platzierungen (TaskManagementUiState 53–59, 112–118). DashboardRenderer 111–115 benötigt nur Katalog und Sortierwahl, TaskManagementRow 42–44 die zweite Folge erst in SORT. Bedarfsgerechte Berechnung spart Liste und Sortierung. PresentationStateRobolectricTest 1447–1459 liest sie auch in LIST.
- B. „Alles-Tab“ (ADR-021 1, 17–22) bezeichnet die heutige Verwaltung. „Alle“ ergänzt Ausführungen um fehlende Vorlagen und sortiert standardmäßig nach Priorität (T1 107–124, TaskListScope 7–8). Ein Verweis auf produktziele.md 3, 29–35 verhindert Verwechslungen der Reihenfolgen. Das Verschieben in der Prioritätsfolge läuft über TaskListDrop 31–41 und TaskManagementViewModel 134–138 zu K-V2.
- C. TodayPlacementRoomTest 49–61 und DashboardProjectionTest 50–68 trennen Anzeige- und Ursprungsslot. Der ALL-Fall 75–104 übergibt keinen Katalog. Nach Verschieben von morgens auf abends mit beiden Planplätzen im JVM-Test unter Morgenfilter die Ausführung, unter Abendfilter nur die Vorlage erwarten. Das erkennt falsche Zuordnung beim Neuladen (DashboardProjection 88–95, TaskListCatalog 84–85, T1 111–122).

### K-Y2 · Ausführen

- A. Bei mehreren Einträgen berechnen Sammelzeile und Gefäß denselben Tau-Betrag mit Aufgabenkombo getrennt (DashboardSteps 74–91, DashboardProjection 133–165, FlowChainUiModel 45–49). Gemeinsame Vorschau je Lauf spart Doppelarbeit. Beide Bedienwege erhalten (StepActionDispatch 22–23, FlowChainStripView 125–126). Beim erfolgreichen Einsammeln über TodayViewModel 435–437 legt GraphFlowRuntime 132–143 über FlowOccurrences 116–126 ein internes Vorkommen an, aktualisiert den Lauf (RoomFlowGraphRunRepository 131–133, FlowRunDao 140–144), bucht ggf. Tau, schließt das Vorkommen und prüft weitere Läufe (209–222, 164–197). Beleg und Kartenaktualisierung laufen getrennt zurück (TodayViewModel 168–172, 505–511, 581–586). Schritt und Satz siehe U14, Q8, K-R4.
- B. flow-sheet-chain-vessels.md 17–20 schließt zusätzliche Sammelzeilen pauschal aus. Nur beim einzigen Eintrag entfällt die Zeile (DashboardSteps 78, auch nach 90ac2442). Die Fallunterscheidung schützt den zweiten Bedienweg vor versehentlicher Entfernung.
- C. GraphFlowRuntimePersistenceTest 929–951 prüft zwei Lauf-IDs und Aufschub, FlowDeadlineIntegrationTest 94–106 die Einmalzahlung per direktem Befehl. FlowChainStripViewTest 21–38 prüft die Lauf-ID beim Gefäß isoliert. Zwei gleichnamige Läufe mit verschiedenen Beträgen bereitstellen, vor dem Neuladen denselben Lauf über Zeile und Gefäß einsammeln. Gleiche Vorschau, genau eine Buchung und Quittung sowie den verbleibenden Geschwisterlauf prüfen.

### K-Y3 · Schritte verschieben

- A. Bei [a,x,b] mit x auf morgen zeigt Heute [a,b] (TodayQueue 152–154, 250–260). b vor a bestätigt MoveTodayStep 25–32 mit [b,a,x] (ExecutionStepDao 70–72, 96–97, TodayStepOrder 58–70). Erreicht die Antwort den Reducer vor dem Neuladen, endet die Vorschau. canonicalOrder enthält [b,a,x], der Fokus zeigt nach Mengenvergleich wieder [a,b]. Bei vorzeitigem rebind folgt REORDER_INTERRUPTED, die verspätete Antwort wird ignoriert (TodayReducer 81–89, 107–115, 147–153, TodayFocusProjector 27–30). Eine erkennbare Trennung von sichtbaren und offenen IDs vermeidet widersprüchliche Zustände. Sichtbares Flackern nicht nachgewiesen.
- B. 7af12bae trennte den Schreibauftrag, 9deceb7e ergänzte einzelne Wiedervorlagen. today-placement-actions.md 20–25 erklärt die Befehls-ID. Ein Hinweis auf den zweiten Rückweg über DatabaseInvalidationSource 19 und TodayViewModel 581–587 erklärt, wann erst Neuladen die Reihenfolge zeigt.
- C. TodayPlacementRoomTest 578–599 prüft einen sichtbaren Schritt, TodayActionIntegrationRobolectricTest 819–833 verschiebt ohne Wiedervorlage. Den obigen Fall mit Bestätigung vor und nach rebind im JVM-Test vergleichen. Das erfasst den Zwischenzustand ohne weiteren Emulatorlauf.

### K-N · Bereitstellung und Anfrage

- A. inference.cpp 117–128 prüft den Abbruch bis zur Ausgabe. SecretaryConversation 194–207, 228–231, 333–365 entfernt das Abbruchziel vor der Room-Transaktion, lässt aber den Fortschritt stehen. SecretaryComposeHostView 169–172 bietet dann wirkungsloses „Abbrechen“ an. Gemeinsam beendete Anzeige und Abbruchbereitschaft vermeiden diesen Widerspruch, ohne die atomare Speicherung anzutasten.
- B. Seit ce1f473e misst die signierte Probe sichtbaren Fortschritt. assistant.md 54 beschreibt drei Minuten ohne Fortschritt. SignedAssistantProbe 45–60 zählt nur neue Höchstwerte unter 100 %, auch bei erneutem Modellaufruf. Die genaue Bedingung erleichtert die Diagnose vermeintlicher Stillstände.
- C. produktziele.md 54 verlangt den ersten Chat offline. verify.yml 552–564 und run-upgrade-test.sh 86–98 installieren frisch, erzwingen aber keine Netztrennung. Mit AndroidManifest.xml 3 könnte eine neue Netzabhängigkeit die Modellprobe bestehen. Geprüfte Netztrennung beim vorhandenen Durchlauf würde sie ohne zweiten Modellstart sichtbar machen. Vorschlag und Bestätigung siehe K-H2/K-H3.

### K-B · Kartenvergleich

- A. CardPrototypeSession 67–68, 159–192, 233, TaskCardBenchmark 197–211 und compare_task_card.py 13–16, 104–106 pflegen die vier Szenarien dreifach. run_task_card.py 144–145 übernimmt bereits die Parserliste. Ein Abgleich vor dem Gerätebetrieb erkennt fehlende Fälle vor teuren Messläufen. Room-Isolation und Timer siehe L12.
- B. c3438959 (#666) änderte auch TaskCardPrototype und StepRowPrototype unter app/src/main. TaskCardComparisonActivity 293–300 bindet die Karte direkt ein. Reine Änderungen dort lösen entgegen dem pauschalen PR-Hinweis in card-benchmark/README.md 73–77 keinen Vergleich aus (card-benchmark.yml 4–15). Die Pfadgrenze erklärt fehlende Messberichte.
- C. TaskCardBenchmark 62, 85, 193 verlangt fünf Wiederholungen. compare_task_card.py 44–45, 101–102, 159–168 prüft mindestens fünf und Gleichstand nur innerhalb jedes Blocks. Parsergegenprobe im Speicher mit simulierten Dateien und Hashes akzeptierte 6+5 je Renderer, meldete 11 bei weiterhin „Five iterations“ (193). test_compare_task_card.py 122–149 übersieht die ungleiche Gewichtung der Reihenfolgen. Ein Gegenfall genügt ohne Gerät.

### K-U1 · Katalog

- A. M6s unverändertes Vorlagen-UPDATE (RoomStepEditRepository 23–25) kann den gesamten Verwaltungskatalog neu laden. task_steps löst über PresentationInvalidationSource 215–230 und TaskManagementViewModel 95–97 alle drei Abfragen aus (LoadTaskCatalog 31–32). Der Vorlagenvergleich aus M6 spart damit auch den erneuten Katalogaufbau. Änderungen der Ausführung unabhängig prüfen.
- B. 42366fe5 trennt die Schreibrechte für Definitionen und Platzwechsel. Die Folgen unterscheiden sich je nach Einstieg. TaskDefinitions 175 und DefinitionOrder 40–53 ändern die Vorlage, MoveScheduleEntry 62–67 zusätzlich offene Ausführungen. Ein Querverweis bei architecture-map.md 132–134, 159 erklärt die unterschiedlichen Folgen derselben Platzwahl.
- C. StepQuickEditRobolectricTest 149–163 prüft aufgeschobene Mengen, AgentTaskIntegrationRobolectricTest 233–249 Veraltung separat. In einem zusätzlichen Fall bei bereits erfasstem Satz nur die Wiederholungszahl ändern (3×12 → 3×13). Der neu gelesene Katalog muss die neue Vorgabe zeigen, die laufende Ausführung die alte und ein zuvor erstellter Vorschlag STALE liefern. Das erkennt einen Fingerabdruck aus Ausführungsdaten (AgentTaskSnapshot 58–78).

### K-U2 · Tageswechsel

- A. OccurrenceDao 92–94 und OpenWork 16–23 zählen auch alte Flow- und ACCUMULATE-Ausführungen. Deshalb lädt MaterializeDueOccurrences 113–127 selbst bei ausschließlich solchen Rückständen alle geschützten IDs (TodayPlacementDao 59–60). Nur COLLAPSE nutzt sie (OccurrenceRollover 20–29, 61–69). Ohne alte COLLAPSE-Kandidaten entfiele eine Abfrage. Timerprüfung erhalten.
- B. #520 und architecture-map.md 91–94 erklären die gemeinsame Schreibtransaktion. Bei Datumswechsel nach der Abrechnung kehrt MaterializeDueOccurrences 91–98 regulär zurück. RoomTransactionRunner 87–111 bestätigt die Abrechnung samt Timerabgleich. Erst CurrentDayPreparation 67–74 wiederholt die Vorbereitung. Dieser Hinweis verhindert die falsche Annahme eines Rollbacks.
- C. XpComboRobolectricTest 1020–1068, 1131–1148 prüft Planungsfehler und Datumswechsel beim Eintritt. Ein Wechsel unmittelbar nach positiver Abrechnung würde am zweiten Eintritt verlorene Buchungen oder verfrühte Planung erkennen. Anschließend einmalige Ernte, Weckplanung und neues Agendadatum prüfen (CurrentDayPreparation 55–60, 79–82).

### K-U3 · Heute

- A. Im SQL-Altfall aus TaskWritePathTest 503–514 verhindert der offene, nicht übersprungene Schritt ohne Erntebasis die Ernte beim Bedingungsabschluss (OccurrenceCompletionService 225–232, 253–268). Das Vorkommen bleibt SCHEDULED/OPEN ohne neue Buchung (OccurrenceDao 19–21). Task.closeCondition 128–130 archiviert trotzdem. LoadDashboard 110–113 erzeugt eine Archivzeile ohne Vorkommen, DashboardProjection 68–72 blendet sie aus. Auch Agenda und Fokus schließen den Fall aus (OccurrenceDao 96–98, TodayPlacementDao 25–39). Altverhalten erhalten, Änderung ungeklärt.
- B. produktziele.md 13–14 beschreibt Dialog und Undo. bac9bd70 vereinheitlichte Anzeige und Undo und behielt die aufgabenweite Sperre für CONDITION bei (UndoQueueConflict 13–19). Ein Verweis auf architecture-map.md 110–114 grenzt den ungeklärten Altfall ab.
- C. TaskWritePathTest 503–514, 613–620 prüft diesen Fall auf Timerlöschung, Alarmstorno und conditionDone. Vorkommensstatus, Buchungen und sichtbare Historie nach erneutem Lesen zusätzlich erfassen. UseCaseRobolectricTest 933–996 prüft Undo ohne Schritt.

### K-U4 · Ablauf

- A. Beim sofort bezahlten Einzelschritt lädt dieselbe Transaktion die Aufgabe dreimal vollständig über findTask für Start, Kombopflicht und Ernte (GraphFlowRuntime 47–53, 215–222, StepCompletion 39–42, RewardAccounting 48–54, CatalogDao 97). Weitergabe der Startaufgabe spart zwei Abfragen. Separate Abholung benötigt weiter den aktuellen Stand.
- B. Seit f6e72e51 sind offene Starts und laufende Graphen getrennt. architecture-map.md 55 verweist für beides auf GraphFlowRuntimePersistenceTest 972–995, der den nächsten Vorschlag prüft. Ein zusätzlicher Verweis auf FlowGraphEditorPersistenceTest 379–399 macht den Nachweis für eingefrorene Schritte, Wartezeit und Belegung auffindbar.
- C. GraphFlowRuntimePersistenceTest 1239–1260 prüft nach Umwandlung einer Wurzel zum Folgeschritt nur die Startablehnung. Im selben Aufbau nach der Editoränderung vor dem Start in Dashboard, Agenda und Fokus ausschließlich die verbliebene Kandidaten-ID erwarten. Das erkennt übereinstimmend veraltete Angebote aus LoadGraphFlowSheets 106–132, die der Dashboardvergleich 1592–1605 übersieht.

### K-D1 · Reihenfolgen

- A. Der erste Kartentausch speichert auch unberührte Karten (TodayMove 91–99, MoveTodayItem 59–62, TodayPlacementDao 103). Eine spätere Planbewegung ändert Plan- und offene Ausführungsränge (MoveScheduleEntry 62–67, 76–86, CatalogDao 100–101, OccurrenceDao 79–85). TodayQueue 265–297 sortiert nur unplatzierte Karten danach. Die gemeinsame Auswahl für Agenda und Fokus erhält diesen Vorrang ohne Nachsortierung (LoadTodayQueue 33–46, AgendaSelection 29–39, LoadDashboard 62–67). Lokale Vorlagenverschiebungen versuchen auch bei gleichem Besitzer ein Konto-UPDATE (TransferTaskSteps 33, 69–78, RoomRewardRepository 56–63, RewardDao 57–60). Vor Einsparung dieses Aufrufs abweichende Altzuordnungen klären. MoveTodayStep 26–32 schreibt nur Positionen.
- B. 571cf5b4 führte gespeicherte Plätze ein, aee16d88 bündelte die Tagesordnung. Ein Verweis bei architecture-map.md 159 auf today-placement-actions.md 55–65 erklärt, warum geänderte Planränge in der Tagesansicht unsichtbar bleiben können.
- C. TaskManagementFeatureRobolectricTest 217–233 endet bei DB-Rängen, TodayPlacementRoomTest 214–240 zählt Platzschreibvorgänge. Bei vier gleich fälligen Morgenkarten C hinter D ziehen, danach B im Plan vor A setzen. Katalogeinträge weiter A,B,C,D nach catalogOrder (LoadTaskCatalog 51–61), Planplätze und offene Ränge B vor A, nach erneutem Laden Agenda [A,B,D,C] und Fokus A mit Folgetitel B erwarten. Das erkennt, wenn nur die gezogenen Karten verankert werden.

### K-D2 · Fortschritt

- A. Beim letzten bestätigten Satz des einzigen offenen Schritts außerhalb eines Flows mit vesselXp = 0 liest derselbe Schreibvorgang die Aufgabe zweimal vollständig, erst für die Schrittpflicht, dann für den Vorkommensabschluss (DatedCommands 26–27, StepExecutionService 89–113, RewardAccounting 48–56, OccurrenceCompletionService 64–71, CatalogDao 97). Den ersten Stand weiterzugeben spart eine Abfrage. Eine Korrektur auf insgesamt null erfüllt die Schrittpflicht nicht.
- B. ADR-025 20–27 erklärt null XP und Terminpflicht. Auch ohne Buchung schreibt CompletionBatch 66–70, 77–89 über OccurrenceDao 15–16, 141–149 und ScheduleProjector 15–20 die Abschlussdaten (CatalogDao 31–37, seit 94d098f7 nur bei Änderung). Ein Verweis bei architecture-map.md 94 trennt sichtbaren Fortschritt über Neuladen von der ausbleibenden Animation (TodayViewModel 168–172, 493–511, 553–555, 581–586, RewardEffect 17–21).
- C. XpComboRobolectricTest 696–718 prüft den Nullabschluss ohne Timer, TaskWritePathTest 306–318 den Löschfehler beim einfachen Schritt. Dessen Trigger beim letzten Nullsatz eines einzelnen fälligen Mengenschritts mit laufendem DURATION einsetzen (XpComboRobolectricTest 1223–1230, TaskWritePathTest 606–611). Aktive REST sperrt vorher (RoomSetRest 28–32). Nach Abbruch auch unveränderte Abschlussdaten, beide offenen Pflichten und fehlendes Storno im Ersatzplaner prüfen, nach Wiederholung mit entferntem Trigger genau ein Storno (RoomTransactionRunner 87–111, TimerManager 189–196).

### K-A · Update

- A. Nach erteilter Installationsfreigabe quittiert OptionsViewModel 279–287 den alten Auftrag und reiht dieselbe geprüfte APK neu ein. Beide Schritte speichern die gesamte Warteschlange (378–394, SavedRequests 36–46). Erst nach beiden Änderungen veröffentlichen spart einen Bundle-Aufbau und einen gespeicherten Zwischenstand. nextId wird separat geschrieben (SavedRequests 31–35). Neue ID, Reihenfolge und Dublettenprüfung erhalten. replace würde den alten Platz behalten (PendingRequests 30–49).
- B. Seit 3718e38c rückt bei Freigabe ein wartender Systemauftrag vor die Installation. ADR-023 30–41 erklärt stabile IDs und Anzeige des ersten Auftrags. Ein Hinweis auf die neue ID am Ende erklärt, warum MainActivity 102–104, 383–387 nach Rückkehr zunächst eine andere Aktion anzeigen kann (OptionsRequestHost 32–43, 65–75).
- C. OptionsViewModelTest 191–203 vergleicht die APK des ersten Auftrags mit sich selbst. Vor Freigabe die ursprüngliche verified-Referenz sichern und wie in 153–168 eine Ablaufnavigation einreihen. Im selben ViewModel Navigation vor Installation, neue ID und Identität der geprüften APK prüfen. Das erkennt einen Platztausch oder Verlust der geprüften Übergabe ohne zusätzlichen Android-Start.

### K-W · Aktualisieren und antippen

- A. Auch bei 2 × 8 Wiederholungen bietet der Schrittpunkt Umschalten an. Nur Flows erhalten requiresApp (WidgetDashboardMapper 25–32, WidgetRemoteViewsFactory 141–145, 188–196). StepExecutionService 64–68 lehnt bei Satzfortschritt ab. TaskActionHandler 31–35, 50–55 bereitet trotzdem den Tag samt Weckplanung vor (CurrentDayPreparation 64–82). Ein entfallender Broadcast beträfe auch diese Nebenwirkung. Klickziel offen, Verhalten erhalten.
- B. ebdfed8b behielt beim Wechsel auf TodayAgenda.Focus die Unterscheidung nach Flow bei. Bei architecture-map.md 176–177 fehlt die andere Wirkung der Hauptaktion. COMPLETE ergänzt fehlende Planwerte (OccurrenceCompletionService 78–98, CompletionBatch 47–58, 82–84). RoomExecutionStepRepository 120–137 schreibt repetition_results und occurrence_steps.done. Änderungen allein an repetition_results lösen keine Widgetmeldung aus (DatabaseInvalidationSource 10–23, PresentationInvalidationSource 222–229).
- C. WidgetDashboardMapperTest 65–87 prüft Satztext, TaskWritePathTest 158–170 Ablehnung am Dienst, 349–383 den Abschluss eines Dauerschritts per nachgebautem Intent. Mit aktiv beobachtetem WIDE-Widget, 2 × 8 und Pause nach recordSetResult(stepId, new SetResult(6)) (TaskWritePathTest 128) erste Aktualisierung abwarten (WidgetUpdateCoordinator 127–143). Echte DB-Signale und WidgetContentReader über einen Testadapter im Widgetpaket an dieselbe Datenbank binden. Aktion und ID beider PendingIntents prüfen und an den Test-Handler geben, da TaskActionReceiver 21–24 die App-Datenbank nutzt. Schrittpunkt lässt Fortschritt und Pause trotz Weckplanung unverändert, COMPLETE ergibt [6, 8], entfernt die Pause und aktualisiert den Fokus ohne Hostsignal (RoomTransactionRunner 87–110, DayRefresh 30–38, WidgetContentReader 30–47, LoadDashboard 66–68, WidgetUpdateCoordinator 238–242). WidgetObservableUpdateTest 289–315 ersetzt Datenquelle und Vorbereitung.

### K-Z1 · Dauer

- A. Solange die Warnung noch aussteht, liest TodayViewModel 153, 182–192, 460–469, 632–643 bei Start und Fortsetzen unter der Aktionssperre für die Warnung einen vollständigen Snapshot. Gewinnt der Timer-Thread die Sitzungssperre, wartet der Klick auf Room und Alarmplanung (TimerManager 138–155, 292–301, 304–314). Eine frische reine Berechtigungsabfrage spart Kopie, Sortierung und dieses Warten. Weiter nur bei zwei bekannten Berechtigungsständen warnen (TimerManager 39–41, 79–81). Dauer unbekannt.
- B. Seit f1a0960b unterscheidet TimerPlatform 36–43 unbekannte von verweigerten Rechten. Ein Verweis bei architecture-map.md 196 auf den unabhängigen Rückweg verhindert, den Hinweis als Startbeleg zu lesen. TimerSessionTransitions 35–36 → TimerSessionStarter 31–46 → RoomTimerSessionStore 23–28, 54–59 schreibt timer_sessions nur bei zulässigem Start. Danach folgen Alarm und Listener (TimerManager 149–155, 322–327 → TodayViewModel 624–625 → DashboardRenderer 354 bzw. TaskCardPrototype 249–252).
- C. TaskCardPrototypeInstrumentationTest 243–259 setzt vor Ablauf zurück. TaskWritePathTest 342–346 bestätigt von Hand. Je Renderer separat eine unbestätigt beendete Dauer binden, ObserveTimer mit derselben ID und nach Weiterleitung completionObserved in Room und erneutem Snapshot erwarten (FocusStepRowView 299–310, 329–336, StepRowPrototype 138–141 → TodayViewModel 291 → TimerManager 259–260 → TimerSessionTransitions 63–64, 84–105). So fällt ein unterbrochener Rückweg ohne echte Wartezeit auf.

### K-Z2 · Satzpause

- A. Beim Ersatz einer beendeten Pause löscht TimerSessionStarter 33–45 die alte ID. RoomSetRest 37–40 meldet den Ersatz, RoomTransactionRunner 67–72, 93–100 prüft die schon gelöschte ID und löscht sie erneut (TimerSessionDao 44–46, 68). Die alte ID ist schon beim Eintritt erfasst (StepExecutionService 89–91, RoomTransactionRunner 29–31, 49–50). Nur die Ersatzmeldung zu streichen hilft daher nicht. Bereits gelöschte IDs aus der Live-Prüfung auszunehmen erhält die nötige Bereinigung von Alarm und Meldung nach Commit, sofern sie separat vorgemerkt bleiben. Das spart je alter ID eine SQL-Bindung und ein leeres DELETE. Die neue ID vor Commit weiter prüfen.
- B. 509d5d53 und ADR-041 21–22, 34–39 erklären den zeitlichen Abstand zwischen Sperre und Anzeige. StepExecutionService 104–116 sperrt in Room. TimerManager 171–176, 191–201, 217–245, 322–327 räumt Alarm und Meldung nach Commit, übernimmt die neue Pause nach erneutem Lesen und veröffentlicht beide Stände getrennt. TodayViewModel 352–357, 493–500, 624–629 kann daher den Hinweis zu REST_ACTIVE anzeigen, bevor der Snapshot sperrt. Ein Verweis dort auf ADR-041 erklärt den zweiten Schutz.
- C. TodayActionIntegrationRobolectricTest 396–423 schützt Rollback, einmaliges Storno und Neuplanung. Ein zweites DELETE ohne Treffer bleibt unsichtbar. Im vorhandenen Aufbau 1419–1421 RoomTrace wie in TaskWritePathTest 46–50 anschließen. Nur beim erfolgreichen Ersatz 412 über bindings("DELETE FROM timer_sessions") die alte ID zählen. Statisch sind zwei Löschungen zu erwarten, nach Einsparung eine (RoomTrace 40–50, 76–77). Kein weiterer Room-Aufbau.

### K-Z3 · Wiederanlauf

- A. MainActivity 113, 192 reiht den Vollabgleich ein, prüft beim Fortsetzen aber sofort auf offene IDs. Wartet reconcile noch, übersieht refreshCapabilities dessen spätere Fehlschläge. Läuft es schon, kann die UI auf Room und Alarmdienst warten (TimerManager 116–129, 179–181, 272–289). Die IDs erst im seriellen Auftrag zu lesen spart die Vorprüfung, ändert aber den Zeitpunkt der Wiederholung. Verhalten erhalten. Wartezeit ungemessen.
- B. f1a0960b trennt fehlende Boot-ID und fehlgeschlagene Alarmplanung. architecture-map.md 62–70 erklärt den Unterschied, lässt den Auslöser des nächsten Versuchs offen. Verweis auf MainActivity 192 und TimerManager 217–245, 272–289 genügt. Beide Wege prüfen einzelne IDs erneut, nur der erste stoppt den Takt (69–71).
- C. TaskWritePathTest 268–283, 800–836, 893–915 arbeitet mit Runnable::run. Eine laufende, noch nicht fällige Room-Sitzung im kalten Manager mit gesteuerter Warteschlange verwenden. reconcile und refresh vor dem Abarbeiten auslösen. Ersten Alarmauftrag per Ausnahme ablehnen (false bedeutet ungenau, TimerPlatform 19–22, 45–59). Statisch erwartete Versuche/Erfolge nach Abarbeiten 1/0, nach weiterem refresh 2/1, danach unverändert. Listener nach aktuell fälligen Looper-Aufgaben prüfen, da der Takt sich wiederholt. Planer separat zählen, der Snapshot enthält unscheduled nicht (TimerManager 292–301, 322–355).

### K-C · Kalenderzugriff

- A. Nach einer SecurityException liefert CalendarRepository 206–214 trotz zuvor gemeldeter Freigabe PermissionMissing. Heute und Widget erhalten keine Termine (CalendarResult 12–14, TodayViewModel 583, WidgetPresenter 119–131). Optionen kann weiter „Alle sichtbaren Kalender“ anzeigen (strings.xml 202). OptionsScreenState 66–72 aktualisiert Recht und Ergebnis getrennt, OptionsView 250–260 ignoriert PERMISSION_MISSING. Das Zusammenlegen beider Werte für den Hinweis würde die Anzeige verändern. Verhalten erhalten.
- B. Seit a3c96a7b reicht CalendarUiState 41–46 den fehlenden Zugriff ausdrücklich weiter. architecture-map.md 101–103 beschreibt die Gültigkeit. Im Kettenkopf verdeckt der direkte Pfeil zur Activity zwei Nebenwirkungen. OptionsViewModel 178–204 markiert nur die Dialognachfrage in SharedPreferences (UiPreferences 128–133). OptionsRequestHost 44–50 startet Dialog oder Einstellungen und quittiert den Auftrag. Erst Rückruf oder Resume prüft das Recht erneut (MainActivity 93–96, 183–187, 423–428). Kein eigener Room-Zugriff.
- C. CalendarIntegrationRobolectricTest 319–330 prüft Rechteverlust bis zum Repository, OptionsViewModelTest 128–140 die Erholung nach Anbieterausfall. OptionsViewTest 86–89 bindet nur GRANTED mit leerem Status. Bei konstantem GRANTED zeigen PermissionMissing und Erfolg denselben Hinweis und dieselbe Schaltfläche. Dazwischen PROVIDER_UNAVAILABLE binden, damit eine ausgebliebene Aktualisierung auffällt. Im Repositorytest 223 ff. eine SecurityException im Provider bei gleichbleibendem Recht auslösen und die Erholung prüfen.

### K-R1 · Speichern

- A. Auch ein unveränderter Editorentwurf erhält nach dem Feldvergleich einen Beleg (TaskDefinitions 166–175, SaveTaskConfiguration 39–45). Der Beleg allein löst keine drei Katalogabfragen aus. Bei laufender Beobachtung erreichen nur Änderungen an tasks, task_steps oder task_schedule_entries über PresentationInvalidationSource 215–230 die Verwaltung (TaskManagementViewModel 95–97, 243–247, LoadTaskCatalog 31–32). Ein zusätzlicher Leseauftrag nach dem Speichern würde diese Trennung aufheben. Tagesvorbereitung bleibt separat (TaskEditorViewModel 289–300, SecretaryConversation 298–312).
- B. „Wiederholungen nutzen den Beleg“ gilt beim Agenten seit 65cc9ab6 für den Fachbefehl (ApplyAgentTaskChangeSet 44–45, 72–74). Eine zweite Bestätigung im Chat endet schon am fehlenden PENDING (SecretaryConversation 261–264), ohne neue Systemnachricht oder Tagesvorbereitung. K-H3 grenzt die Rückwege ab.
- C. TaskWritePathTest 65–81 verwendet „editor“ und „proposal“. Mit derselben ID für beide Aufträge muss der Agent trotzdem umbenennen. Danach den ersten Editorauftrag wiederholen und über repository.catalog.findTask(id) erneut „Agent“ lesen. Das erkennt einen fehlenden Scope im Belegzugriff (TaskWriteReceiptEntity 6, CatalogDao 11–13) und ein erneutes Zusammenführen trotz Beleg ohne weiteren Room-Aufbau.

### K-R2 · Tag vorbereiten

- A. OccurrencePlanner 171–177 und MaterializeDueOccurrences 150–154 schreiben auch für erstmals heute fällige Aufgaben und Schritte Pflichten. Bei mindestens einem Rückstand lädt NEXT_SCHEDULED_OCCURRENCE deren Termine gleich wieder (RewardDao 194–206, RoomRewardRepository 251–255). ApplyComboDecay 51–55, 103–110 nutzt nur Besitzer mit älterer offener Pflicht. Auf diese begrenzt entfielen ungenutzte Datumsobjekte und Listen. Heutige Folgetermine erhalten, SQL-Kosten ungemessen.
- B. Seit 78f5491e haben die beiden Terminabfragen verschiedene Grenzen. architecture-map.md 91–94, 163 lässt offen, dass bei einem Verfallsfehler die Planung bereits bestätigt und der ggf. nötige Timerabgleich danach aufgerufen ist (RoomTransactionRunner 87–111, ApplyComboDecay 48–49). CurrentDayPreparation 68–82 erreicht dann weder Aktivierung noch Weckplanung. Der Hinweis grenzt den Rollback ein.
- C. ComboDecayRoomTest 173–194 löst den Fehler erst nach separater Planung aus (59–64). Am Tag +2 zusätzlich eine fällige Aufgabe mit Schritt anlegen. Mit demselben Trigger app.currentDay(Zähler).prepareDate() aufrufen. Neue Ausführung, Schritte, Pflichten und Planfortschritt müssen bleiben, Verfallsbeleg und Weckruf ausbleiben. Ohne Trigger wiederholen. Gleiche IDs, ein Weckauftrag, zwei Verfallsbuchungen und nach erneutem Lesen ein statt drei Punkte für den sichtbaren Besitzer im Dashboard (LoadDashboard 78–91, 117–118, DashboardPresenter 22–26). Dieser Fehlerfall nutzt DAILY_OVERDUE. Für A separat in 104–135 unter NEXT_SCHEDULED_OCCURRENCE einen nur heute fälligen Besitzer ergänzen und gelesene Zeilen wie in 220–228 prüfen.

### K-R3 · Verschieben

- A. Der Annahmestatus löst kein Neuladen aus. TodayMove 27–36 liefert für fehlende Anker und unveränderte Ablage dasselbe false. TodayViewModel 208–221, 417–420, 477–481, 505–516 verwirft den Kartenstatus über Runnable. Beide Fälle enden still. Eine pauschale Fehlermeldung träfe auch unveränderte Ablagen. Bei Schritten prüft 520–540 den Status separat (MoveTodayStep 25–32, ExecutionStepDao 96–97). Verhalten erhalten.
- B. Seit e22b01cd bündelt runCommand den Abschluss. Ein Verweis bei today-placement-actions.md 55–61 auf die getrennte Room-Meldung erklärt die Aktualisierung. Nach Auswahl samt Flow-Blättern (LoadTodayQueue 38–53) schreibt MoveTodayItem 34–62 je nach Aktion Plätze, Sichtbarkeit oder Wiedervorlage. Direktes Verschieben auf morgen prüft separat (23–30, LoadTodayQueue 25–30, TodayPlacementDao 46–48, 62–69, 93–103). DatabaseInvalidationSource 19, 31–33 → PresentationInvalidationSource 224–230 meldet Dashboard und Widget. Heute liest über TodayViewModel 139–140, 168–172, 581–587, DashboardPresenter 22–26 und LoadDashboard 117–118 erneut.
- C. TodayPlacementRoomTest 113–131, 534–542 prüft Ablehnung und Rollback am Dienst, TodayActionIntegrationRobolectricTest 664–676 erfolgreiche Bewegung. Im selben Aufbau nur A und B morgens anlegen. ReorderTask direkt auslösen, zuerst A vor fehlendem Anker, dann hinter gültigem B mit fail_placement. Beide Male Reihenfolge unverändert und Auftrag beendet, nur beim SQL-Abbruch ein Fehler. Erwartetes Log zulassen und Zustand vor render prüfen (57–70, 1458–1461). Nach Quittung und Entfernen des Triggers erneut ablegen und B,A prüfen.

### K-R4 · Satz und Abschluss

- A. Beim Undo eines heutigen Nullabschlusses ohne aktive Kopfbuchung lädt die bloße Existenzprüfung sämtliche Schritte und deren Sätze (OccurrenceCompletionService 284–292, RoomExecutionStepRepository 70–71, 158–174, ExecutionStepDao 74–75, 104–106). EXISTS nach occurrenceId spart Ergebnisabfragen und Mapping. Auch erledigte Schritte zählen. Die Warnung bei Satzlücken entfiele hier (183–186).
- B. Der Kettenkopf verallgemeinert die Gegenbuchung. Seit 477c5f4b bündelt RewardAccounting Buchung und Terminauflösung. Beim geplanten Einzelschritt mit letztem bestätigten Nullsatz (ADR-025 27) öffnet Undo ohne Original das Vorkommen mit Terminprojektion wieder und verdichtet ggf. Schrittpositionen. Erfüllte Schritt- und Aufgabenpflicht bleiben bestehen (OccurrenceCompletionService 288–310, RewardAccounting 48–55, 88–100, CompletionBatch 66–69, 77–89). Der leere Beleg erzeugt keinen Effekt. Die Karte kommt über Invalidierung zurück (TodayViewModel 168–172, 455–457, 553–555, 581–586, RewardEffect 17–21).
- C. StepExecutionReadTest 192–215 prüft Undo mit Original, 405–417 endet am Nullabschluss. Im zweiten Fall den Trace (52–61) unmittelbar um undoOccurrence erfassen. OPEN trotz leerem Beleg, fachlich weiterhin erledigte Schritte trotz zurückgesetztem reps.done samt Nullwerten und ausbleibende Gegenbuchung prüfen. Die zusätzliche Satzabfrage lässt sich so vom erneuten Kontrolllesen trennen.

### K-R5 · Schritt ändern

- A. Nach einem Transfer ohne passenden Slot bleibt die alte Ausführung bei der Quelle, ihre Vorlage gehört dem Ziel (StepTransferPlan 75–87, 134–136, TransferTaskSteps 65–80, StepTransferDao 22–24, 37–45, RewardDao 57–60). Ein dort offener Tagesdialog kann nun die Vorlage der anderen Aufgabe umbenennen. EditStep 26–36 liest frisch, StepEditDao 31–35 folgt der unveränderten sourceTemplateId, StepEditPlan 14–28 prüft nur Vorlagen-IDs. EditableStep 20–23 und StepEditDraft 20–24 wählen Titel und Notiz aus der Ausführung und Vorgaben aus der Vorlage. Direkter Aufbau von EditorStepState 45–50, 89–91, 132–143 spart zwei Zwischenstände. definition() würde schon beim Öffnen prüfen und trimmen (TaskStepDefinition 20–35).
- B. ADR-040 82–95 erklärt die Übernahme, architecture-map.md 164, 168–170 trennt Transfer und Bearbeitung. Ein Querverweis erklärt, warum „ab dem nächsten Vorkommen“ (strings.xml 282) nur die Verschiebung betrifft. TaskManagementViewModel 95–97, 171–178, 217–224 meldet sie separat vom Katalog, der Tausch erhält auch ohne Paar keinen Hinweis. TodayStepDialogs 149–166, 196–199 meldet dagegen nur geschützte Vorgaben, nie eine reine Notiz (RoomStepEditRepository 23–31, 50–58).
- C. TaskManagementFeatureRobolectricTest 450–513, 536–538 prüft getrennte Slots bis zum Folgetag, StepQuickEditRobolectricTest 386–394 konkurrierende Felder. In einem eigenen Fall mit dem ersten Aufbau nach Umsortierung (598–605) den Morgenschritt über first.id.equals(step.sourceTemplateId) lesen (522), nach dem Verschieben nur den Titel speichern. Quellausführung und verschobene Zielvorlage tragen den neuen Titel, die bestehende Abendausführung bleibt unverändert. Zusätzlich Ziel-taskId und occurrenceId prüfen, um eine Rückverschiebung zu erkennen. Das prüft den Fachpfad.

### K-R6 · Rückweg

- A. LoadDashboard 58–68, 78–118 liest je Aufruf in eigener Transaktion. Nur execute ergänzt Gesamt- und Verlaufs-XP aus stats und HEAD-Buchungen (RewardDao 34, 92–94 → DashboardProjection 68–74). Agenda und Fokus prüfen bei zurückgestellten Einzelschritten zunächst offene IDs per Ergebniszählung (RoomTodayQueueReader 36–40) (LoadTodayQueue 67–82, TodayPlacementDao 42–44, ExecutionStepDao 27–33), laden dann sichtbare Details (AgendaSelection 29–39, 54–67). Die zweite Auswertung des Satzstands für sichtbare Treffer erhält den korrigierten Erledigtstatus bei altem done=false (RoomExecutionStepRepository 158–174, OccurrenceStep 44–53). Beibehalten, sonst kann der Assistent fertige Sätze als offen nennen.
- B. Seit 7ad28325 teilen Widget und Assistent die Auswahl. „Lesende Antworten“ (assistant.md 13–18) grenzt Vorschläge ab. Ein Verweis auf SecretaryConversation 156–162 und CurrentDayPreparation 55–82 verhindert die Annahme eines schreibfreien Aufrufs. Vor agenda läuft K-R2 samt Weckplanung, nach Datumswechsel ggf. erneut. WidgetContentReader 30–47 trennt bedarfsweise Vorbereitung vom Fokusabruf.
- C. TodayPlacementRoomTest 1216–1288 prüft Heute und Widget nach Teilernte und Wiederöffnung. Im selben Fall über AssistantDay.from(loadDashboard.agenda(date), null) am ersten Tag keine Aufgabe, am Folgetag nur „Routine“ mit openSteps genau [„Verschoben“] erwarten. Ein wieder sichtbarer übersprungener Schritt oder verlorener Aufschub fällt sonst im Assistentenpfad nicht auf (TodayQueue 239–260, TodayAgenda 41–48, AssistantDay 34–41). readCurrent und Chat bleiben separat.

### K-G1 · Editor

- A. Auch bei Wiederholung nach unterbrochener Bestätigung liefert SaveFlowGraph 29–36 die gespeicherte ID. FlowEditorViewModel 87–91, 304–317 → FlowSetupActivity 39–41, 61–70 stößt nach RESULT_OK die Weckplanung an. Deren MIN liest ausschließlich laufende Wartezeiten (GraphFlowRuntime 161, FlowRunDao 76–79). Die Definition ändert keine davon (G1/G3). Ohne diesen Aufruf entfielen Abfrage und REPLACE bzw. Storno (FlowWakeScheduler 44–61). Ob er einen früher ausgefallenen Auftrag reparieren muss, bleibt offen.
- B. Der Abgleich seit 9d245c370 vergleicht mit dem aktuellen Graphen. Am Ist-Einstieg architecture-map.md 171 die Grenze zwischen Wiederholung und konkurrierender Bearbeitung kenntlich machen. Speichert ein älterer Entwurf nur einen neuen Titel, entfernt TaskTemplates 24–46 auch zwischenzeitlich hinzugefügte Schritte samt Wartezeiten und Kanten (SaveFlowGraph 41–46, 75–79, RoomFlowGraphDefinitionRepository 60–69). Der Beleg schützt nur denselben Auftrag (FlowEditorSaveEntity 6–10).
- C. FlowGraphEditorPersistenceTest 54–68, 362–377, 401–420 schützt Erweiterung, einzelne Live-Felder, fehlende Schritte und Wiederholung getrennt. Im ersten Room-Aufbau den Entwurf vor addStep festhalten und nach der Erweiterung unter frischem Schlüssel umbenennen. Nach erneutem Laden Titel, ursprüngliche Schritt-IDs und Wegfall der neuen Kante und Wartezeile prüfen. Letztere per SQL über die hinzugefügte ID, da der JOIN in FlowDefinitionDao 23–24 verwaiste Zeilen ausblendet. Das kennzeichnet das heutige Überschreiben. Gewünschte Konfliktregel offen. Schlüsselübergabe siehe I10.

### K-G2 · Planung

- A. Auch bei ausschließlich wartenden Läufen ohne fällige Starts lädt das Dashboard alle Blattplätze der betroffenen Aufgaben (LoadGraphFlowSheets 32–40, 109–117, FlowOfferDao 82–83). Nur Läufe mit verfügbaren Schritten oder Abholung zu sheetTasks zählen spart dann die Abfrage. Alle Läufe in running und die Plätze gemeinsamer Blätter mit Starts oder Geschwisteraktionen erhalten (M11, U23, LoadGraphFlowSheets 184–207).
- B. architecture-map.md 48 verallgemeinert die Erzeugung von Ausführungen bei Fälligkeit. Für Abläufe seit f6e72e51 auf U10/G2 verweisen. Die Planung schreibt Startangebote und ggf. Plätze (FlowCandidatePlan 42–55). Erst GraphFlowRuntime 47–71 ersetzt das Angebot durch Lauf und Ausführung. Beim gemeinsamen Lesevertrag aus 117944e1 die Frist dem Fokus zuordnen (U12, FlowAgenda 16–20, AgendaSelection 29–39).
- C. GraphFlowRuntimePersistenceTest 224–247 verbraucht eine Quelle durch Start, 338–359 prüft offene Quellen direkt. In einem eigenen Room-Fall nur mit Morgenplatz einen älteren offenen Morgenkandidaten derselben Wurzel stehen lassen. Trotz neuer freier Quelle müssen Dashboard, Agenda und Fokus als einzige Start-ID die alte ID liefern (wie 152–158), nextDueOn muss DATE.plusDays(1) sein. Das trennt den Konflikt am eindeutigen Dreierschlüssel (FlowCandidateEntity 12–13, FlowOfferDao 13–14) vom Fortschritt in MaterializeDueOccurrences 137–147 (U8/G6).

### K-G3 · Start und Abschluss

- A. Beim erneut angebotenen, schon gestarteten Quellschlüssel benötigt U21 nur die vorhandene Lauf-ID (GraphFlowRuntime 49–56). G3 liest Kopf, Schritte, Kanten und Bindungen (FlowRunDao 16–19, RoomFlowGraphRunRepository 26, 47–57). Eine ID-Abfrage statt findBySourceKey (FlowGraphRunRepository 15) spart drei Abfragen und den Graphaufbau beim Treffer. Fehlender Kandidat bleibt NOT_FOUND, belegte Quelle UNCHANGED mit Lauf-ID bzw. STALE_CANDIDATE (StartFlowCandidate 8–16).
- B. Seit e07a03b5 reichen Graphbefehle die Sammelquittung direkt aus der Buchung weiter (U21). Davon den letzten Satz über U14 abgrenzen. Er gibt den Schrittbeleg zurück, obwohl advance auch den Kopf buchen kann (StepExecutionService 106–115, GraphFlowRuntime 102–108, 209–222). Heute zeigt nur wirksame Belege und liest Karten separat über Invalidierung (TodayViewModel 168–172, 423–437, 493–511, 553–555, RewardEffect 17–21, K-R6).
- C. G6 GraphFlowRuntimePersistenceTest 477 schreibt vier Abfragen trotz reinem ID-Vergleich fest. Bei schmaler Abfrage eine erwarten. Im vorhandenen STALE_CANDIDATE-Fall 1255–1260 zusätzlich per readsDuring (463–466) wie 529–533 Zugriffe auf die drei Kindtabellen ausschließen. Der Konkurrenzfall 1171–1174 erreicht nach Verbrauch nur NOT_FOUND.

### K-G4 · Warten

- A. Beim Kürzen auf jetzt kann U20 den Nachfolger sofort freigeben (FlowGraphExecution 71–95, 177–181). Fehlt sein Angebot, lädt G3 denselben Graphen im selben Befehl erneut (GraphFlowRuntime 147–155, 167–175, FlowRunDao 64–74, RoomFlowGraphRunRepository 25, 42–57). Den aktualisierten Lauf für diesen Treffer wiederzuverwenden spart bei einem Einzelkandidaten drei Detailabfragen. Auswahl, Reihenfolge, neue Kapazitätsprüfung und gebündelten Angebotsabgleich U22 erhalten.
- B. architecture-map.md 56, 202–203 auf die Aufrufer eingrenzen. Seit 17ed7d3c aktiviert der Monitor vor LoadFlowRuns. Direkt nach adjustWait plant er wie schon zuvor sofort neu (FlowRunsViewModel 53–57, 148–152, O3/O7). Heute erreicht die Weckplanung nach dem Schreiben über Room und Tagesvorbereitung (TodayViewModel 139, 170–172, 440–442, DayRefresh 22–27, TodayContentReader 40–49). Worker 15–24 und Monitor nutzen nur CurrentDayPreparation 79–82. So bleibt erkennbar, wann zusätzlich K-R2 läuft.
- C. G6 GraphFlowRuntimePersistenceTest 435–455 prüft Rollback bei activateReady, 1307–1353 die Wiederöffnung. Den Fehlertrigger bei zwei gleich fälligen Nachfolgern auch über adjustWait auslösen (einen Lauf später fällig anlegen, auf jetzt kürzen, den anderen regulär fällig lassen). Alte Fristen, Zähler und leere Angebote, danach beim erneuten Kürzen je ein Angebot ohne XP prüfen. So fällt ein separat bestätigtes erstes update vor dem Angebotsfehler auf (GraphFlowRuntime 154–155, 192–195, FlowOccurrences 77–105).

### K-S1 · Start und Upgrade

- A. DatabaseFactory 19–28 registriert S2–S4 und nur den Archivbericht (G7). AutoSecretaryApplication 14–17 stößt ggf. K-W an (WidgetUpdateCoordinator 128–143). MainActivity 113, 122–124 startet K-Z3 und den Tagesabruf auf getrennten Ausführern (TimerManager 116–134, TodayViewModel 139–140, 168–172, 677). K-R2 dort belassen. Im Callback liefe es auch beim bloßen Öffnen für Timer.
- B. 90060001 (#647) vereinheitlicht Szenario und Migrationspfad. „ProductionStartup“ (CurrentUpgradeSmokeRoomTest 53–59, 89–97) überzeichnet den Umfang. S6 ruft nach synchronem Timerabgleich Planung und Aktivierung einzeln auf. Vortagsabrechnung, Verfall und Weckplanung fehlen (MaterializeDueOccurrences 78–98, CurrentDayPreparation 64–82). In releasing.md 230–234 vom Activity-Start in AA14 118–128 abgrenzen. Der prüft DB und Einstellungen, keine angezeigte Karte.
- C. S6 484–543 bricht bereits nach S2 ab. Den bestehenden Fehlerfall zusätzlich mit Ausnahme unmittelbar nach S4 aus Schema 36 ausführen. Vor dem Abbruch verdichtete Positionen und bootCount belegen. Nach Wiederöffnung mit 36 neben den bisherigen Belegen die alten Positionen 6/8 und 8/6 sowie die fehlende Spalte bootCount prüfen (upgrade_scenario.py 30–41), dann regulär auf 39 öffnen. Das erkennt einen Teilcommit zwischen den Migrationen. Logprüfung siehe G7/S1.

### K-S2 · Schritt und Pause

- A. Ist beim Absenden eines neuen Satzes die Pause schon im TimerManager, kehrt TodayViewModel 352–357, 628–629 vor der Reduktion zurück. Wartet die Übernahme noch (K-Z2), setzt RepetitionInputReducer 47–50 den Entwurf auf idle. Erst danach meldet StepExecutionService 104–105 REST_ACTIVE. TodayViewModel 359–376, 493–511 zeigt denselben Hinweis, der eingestellte Wert geht verloren. Gemeinsames Verwerfen nach Erfolg würde diese Abweichung beseitigen, aber Verhalten ändern. Entwurf, neuere Eingaben und Fokuswechsel erhalten (Q8).
- B. Seit 509d5d53 schützt Room die Buchung auch vor der Alarmplanung (ADR-041 34–39, S5/S11). Bei architecture-map.md 85–86, 97–103 die getrennten Rückwege kenntlich machen. repetition_results erreicht über S14, PresentationInvalidationSource 120–126, 224–231 und DashboardInvalidationRouting 45–53 die Tagesansicht (DayRefresh 22–27, TodayContentReader 40–57). timer_sessions fehlt in S14. Die Sperre erscheint per Listener (TimerManager 189–201, 322–327, TodayViewModel 167–172, 581–586, 624–625). Der Beleg läuft separat über 509–511, 553–555.
- C. TodayActionIntegrationRobolectricTest 188–214 prüft den zweiten Versuch direkt am Dienst. Im Aufbau 612–643, 1434–1448 nach erstem Satz und refreshVersionsSync AdjustRepetition(+2) für Wert 14 senden, solange die Timerqueue ruht. Nur in Variante 2 die Queue vor SubmitRepetition abarbeiten, den Main-Looper in beiden bis nach Submit anhalten (FocusStepRowView 149–151, 210, 262–265). Vor/nach Übernahme bei Ablehnung repetitionInput.stepId null bzw. denselben Schritt mit Wert 14 und je ein neues INFO auch hinter einer möglichen Berechtigungsanfrage prüfen (426–449). Neben domainSnapshot() (1528–1532) auch Wiederholungen [13] und dieselbe einzige laufende REST-Sitzung vergleichen. Danach in beiden Fällen Timerqueue und Main-Looper abarbeiten und die Sperre im ScreenState prüfen (TodayScreenState 91–94).

### K-S3 · Chat

- A. Ändert die Duplikatprüfung die Vorschau, liest replaceReview in derselben S5-Transaktion den Vorschlag erneut (SecretaryConversation 261–277, 234–239 → RoomAgentConversationStore 58, 78–80 → AgentDao 46–50). Den bereits geprüften Datensatz an die Ersetzung weitergeben spart SELECT und Dekodierung. Den SQL-Abgleich auf PENDING und bisherigen Inhalt sowie das Einlesen bei separaten Korrekturen erhalten (H3/S12).
- B. Seit d5398278 kann eine Folgeantwort den offenen Entwurf ersetzen (S12 B). „Bei einer erneuten Antwort“ in assistant.md 9 auf Vorschlagsänderungen eingrenzen. Eine reine Auskunft lässt die Revision stehen (13–15, SecretaryConversation 198–214, SecretaryViewModelRobolectricTest 307–315). So unterscheiden sich beide Speicherwege bereits am Einstieg.
- C. SecretaryViewModelRobolectricTest 351–366, 813–814 bricht vor dem Statuswechsel ab. Im selben Aufbau zusätzlich appendMessage für „system“ scheitern lassen (792–794, SecretaryConversation 292–297). PENDING, leeren Katalog und nur die beiden Ausgangsnachrichten in Room und StateFlow prüfen, danach genau eine Anlage und Systemnachricht beim Wiederholen. Das entdeckt eine aus dem gemeinsamen Commit ausgelagerte Systemnachricht (U4 B, S5).

### K-S4 · Einstellungen

- A. Auch Fokuslimit und Pausendauer erreichen aktive Widgets (PresentationInvalidationSource 134–139, 171–173). WidgetPresenter 59–81 nutzt davon nur das Thema und zeigt höchstens drei Schritte. Jeder ausgeführte Zyklus ruft trotzdem calendar.loadToday auf und rendert alle installierten IDs (WidgetContentReader 30–47, WidgetUpdateCoordinator 191–209, 238–242). Nur Themenwechsel weiterzuleiten spart Arbeit, kann aber die Prüfung von Tageswechsel und Frist verschieben. W1/F14, keine verhaltensneutrale Streichung belegt.
- B. Seit b3fa628a können die drei unabhängigen Werte aus ADR-024 30–38, 47–48 fachlich früher gelten als sichtbar werden. UiPreferences 84–120 → RewardCalculator 22–43 bzw. ApplyComboDecay 48–55 liest direkt (Ausnahme M13). PreferenceInvalidationSource 17–21 (S15) unterdrückt die reine Komboänderung. Erst ein neuer Anzeige-, Uhr- oder Startimpuls liest sie für die Optionen nach (OptionsInvalidationRouting 17–22, OptionsViewModel 328–339, MainActivity 383–387, DashboardRenderer 121). Dieser Unterschied fehlt in ADR-023 17–26.
- C. Im bestehenden OptionsViewModelTest 107–140, 432–461 die echte OptionsView an state() binden. Gewinn +, erneut mit dem veröffentlichten Stand binden, Verfall +, jeweils Speicher und Zustand vor und nach minuteTick vergleichen. Ohne Zwischenimpuls ergibt sich statisch aus (2, 1) im Speicher (3, 1) und dann (2, 2), in der Anzeige zunächst (+2, −1). Nach minuteTick.run() erneut binden und (+2, −2) erwarten (F9, S15, OptionsView 271–285, OptionsViewModel 145–146). Das trennt verlorenen Gewinn von verspäteter Anzeige.

### K-H1 · Verlauf

- A. Scheitert beim Erstladen nur der Vorschlagsabruf, zeigt H1 den Fehler über den Nachrichten. Nachladen löscht ihn ohne erneuten Abruf (SecretaryConversation 90–103, 346–366, SecretaryScreenState 62–70, SecretaryComposeHostView 116–126, 154–161). Umgekehrt übernimmt ein neues Fenster den alten Fehler trotz erfolgreichem Lesen (63–70). Ladefehler nur beim zugehörigen Abruf zurückzusetzen würde die Anzeige verändern. Abgrenzung siehe H2 C.
- B. Seit 10ca8d02 lebt das Fenster am ViewModel (MainActivity 310–320, SecretaryViewModel 13–19, AppContainer 149–155, H1 B). Bei assistant.md 11 die Anzeige unterscheiden. Das erste PENDING nach Zeit und ID kann außerhalb der Nachrichtenseite liegen (AgentDao 16–20, 34–35, RoomAgentConversationStore 33–49, 56). Seit d5398278 öffnet review zunächst die Vorschau, der Altvorschlag steht in der Liste (SecretaryComposeHostView 95–97, 112–134).
- C. SecretaryViewModelRobolectricTest 620–665 prüft beide Lesefehler getrennt. Im selben Aufbau seedHistory(45), dann seedStoredCreateProposal() (668–676, 742–748), failNextProposalRead vor startViewModel setzen. Nach startViewModel() 8–47, Fehler und pendingProposal == null prüfen. trace.clear(), owner.loadOlderMessages(), awaitIdle(). Vor der Room-Kontrolle in trace.reads() keinen Zugriff auf agent_proposals erwarten (H2 C). Nun 1–47, Fehler leer, pendingProposal weiterhin null und proposal-1 in Room PENDING. Separat gleich nach dem Erstfehler host.clear(), openHost(), awaitIdle(). Im StateFlow stehen proposal-1 und der alte Fehler gemeinsam. Geräteanker und Wiederöffnung siehe H1 C.

### K-H2 · Senden

- A. H2 hat die neue Vorschau beim Commit, veröffentlicht aber zunächst nur die Antwort (SecretaryConversation 198–209). Scheitert der anschließende SELECT oder das Entpacken (333, 346–366, H8), bleibt sie im Zustand unsichtbar. H1 bietet nach der Assistentenantwort kein Retry (SecretaryComposeHostView 95–98, 119–134). Die gespeicherte, noch offene Vorschau bei eindeutig erstem PENDING direkt mitgeben spart Lesen und Dekodieren, ändert aber den Fehlerpfad. Vorrang nach createdAtEpochMillis und id erhalten (AgentDao 34–35).
- B. „Lesende Antworten“ seit ac5d6c7c (assistant.md 13–18, H5) bezieht sich auf den Vorschlag. Auch eine freie Auskunft bereitet vor der Modellantwort den Tag samt möglicher Buchung und Weckplanung vor (BundledAssistant 68–72, AssistantPrompt 81–82, SecretaryConversation 156–162, CurrentDayPreparation 55–82, K-R2). Ein Verweis dort klärt, warum ein späterer Antwortfehler diese Wirkungen nicht zurücknimmt. Datum ohne Jahr siehe H7 B.
- C. SecretaryViewModelRobolectricTest 642–664 behält einen schon bekannten Altvorschlag und ruft retry direkt. Im Aufbau 275–302 in Zeile 297 new FaultingConversationStore() einsetzen und failNextProposalRead nach awaitIdle() in 300 vor send setzen (796–801). Nach dem Senden stehen Frage und Antwort im StateFlow und in Room, dort genau ein PENDING, im StateFlow Fehler, sending=false und review=null. Nach host.clear(), openHost(), awaitIdle() dieselbe ID und Revision ohne zweite Antwort oder zweiten Vorschlag prüfen. Der alte Fehler bleibt (K-H1).

### K-H3 · Entscheidung

- A. ReviewPanel 44–49, 123–124 und AssistantReview 51–54 begrenzen Freigabe und Auftrag auf gewählte Zeilen. FormInterpreter 170–176 prüft alle Neuanlagen. Schon ein neuer Namenstreffer nur für eine abgewählte Zeile erzwingt deshalb eine weitere Bestätigung (SecretaryConversation 272–281, K-S3 A). Ein Filter auf die Auswahl würde auch Warnungen bei Wiederwahl verändern (ReviewEdit 20–36). Gewollte Reichweite offen.
- B. Seit d5398278 hängt die Tagesvorbereitung am Aufruf. H1 übergibt die Revision bei der Review, bei H9 setzt H2 −1 (SecretaryComposeHostView 119–129, SecretaryScreenBinding 58–63, SecretaryConversation 224–225, 251–256, 298–315). Bei assistant.md 11 neben der Konfliktgrenze aus M7 B auf K-R2 nach dem Commit hinweisen. Ein Fehler dort wird protokolliert, die gespeicherte Entscheidung erscheint trotzdem im Verlauf (333, 346–366, 389–397).
- C. SecretaryViewModelRobolectricTest 318–349 prüft Kollision und Erfolg, 462–478 den Altweg. Die leeren Weckrückrufe (83, 318) durch Zähler ersetzen. Bis zur Freigabe und beim Altweg null, bei Revision 4 einmal. Im Rückruf database.inTransaction(), Vorschlagsstatus und letzte Room-Nachricht erfassen, dann RuntimeException werfen (CurrentDayPreparation 68–82). Nach awaitIdle() (750–752) im Testthread false, APPLIED und dieselbe einzige neue Systemnachricht in Room und StateFlow prüfen, dazu review=null und sending=false. Das trennt Folgefehler vom Rollback in K-S3 C.

### K-V1 · Lesen

- A. Heute und Verwaltung laden getrennt (TodayViewModel 168–172, 581–586, 677, TaskManagementViewModel 90–97, 320, 336–339). Bei vorhandenem Tagesziel ohne offene Review ist „Aufgabe öffnen“ vor dem ersten Katalog möglich (SecretaryScreenBinding 41–47, 65, SecretaryComposeHostView 173–174, MainActivity 314–328). Y2 53–55, 66–76 liefert bereits einen leeren Katalog mit aktivem Filter. Wie T1 111–115 wertet T2 109–118 über Y1 35–38, 84–89 die fehlende Platzierung als Ausschluss. T2 setzt dabei selbst eine passende Suche zurück und speichert sie leer bei gleicher Sortierwahl (62–70, TaskListSavedControls 13–17). V1 243–247 übernimmt beim Nachladen die geänderte Auswahl. Entscheidung am geladenen Bestand erspart diesen Schreibvorgang. Gewünschtes Ladeverhalten offen.
- B. 003cecc6 vereint Umfang und Auswahl, die Filterprüfung bestand schon vorher. Bei architecture-map.md 77 den schreibenden Chat-Einstieg ergänzen. Filter liegt in task_list_controls bei Heute, der Verwaltungsadapter 11–16 schreibt nur Modus, Wochentag und Karten.
- C. PresentationStateRobolectricTest 1601–1633 prüft verdecktes ALL-Ziel mit direktem Katalog (1836–1839). Für die Chat-Gegenprobe sichtbares erstes TODAY-Ziel „Später“ nehmen. Gleiche Suche und order=false, zweimal frisch, nur V1 über ManualExecutor 1926–1935 vor bzw. nach openExecution ausführen. Fokus, Scope, query und task_list_controls über Wiederbindung sowie order vergleichen. Statisch bei frühem Einstieg Suche leer, bei spätem „Später“. Das Ladeflag allein genügt bei wiederholtem Fehler nicht (V1 250–254, 276–285, PendingRequests 30–34). V11 erkennt kleine Abweichungen unter der Bildschwelle nicht. In TaskListProjectionTest 46–56 auch ALL.taskCount=3 für zwei Aufgaben prüfen (T1 33, 81–86, 120–122).

### K-V2 · Ordnen und löschen

- A. Beim Eintritt in SORT oder beim Anwenden des Filters in SORT ersetzt T2 62–76 ARCHIVED durch ACTIVE (V1 120–122, V4 137–144). Der anschließende Wechsel zu „Alle“ lässt den Status bestehen (TaskListControls 96–102). Bei aktiver Prioritätssortierung drei Vorlagen [A,B,C] gleicher Priorität mit je einem Platz, ohne Ausführungen und weitere Filter, nur B archiviert. T1 zeigt [A,C] (TaskListCatalog 46–55, T1 111–124). A hinter C gilt in V5 73–87, 109–111 als Gruppenzug. V1 134–138 → TaskDefinitions 185–188 → CatalogDao 45–48 liest aber alle Ränge. TaskOrdering 30–54 berechnet bei verschiedenen Rängen auch für B eine Änderung (RoomCatalogRepository 61–68), gespeichert [B,C,A], sichtbar [C,A]. Beschränkung auf sichtbare IDs würde die spätere Folge ändern. Gemeinsame Rangberechnung erhalten.
- B. Bei architecture-map.md 200–201 die Quittung vom Commit abgrenzen. V2 sendet die Anfrage-ID, V1 speichert deren Entfernung vor dem Löschauftrag (TaskManagementRequestHost 33–44, TaskManagementViewModel 280–300). Bei Rollback bleibt die Bestätigung verbraucht. Erst die Anzeige des ERROR nimmt auch eine unabhängige Vorschau zurück (181–204, 238–240, Host 21–29, V2).
- C. PresentationStateRobolectricTest 1664–1697 prüft Wiederherstellung und Erfolg. Vor 1693 per BEFORE DELETE ON tasks mit RAISE(ABORT) scheitern lassen (vgl. TaskWritePathTest 309–311). Nach neuer Wiederherstellung nur ERROR mit neuer ID und Aufgabe in Room und Katalog erwarten. Trigger entfernen, alte Bestätigung wiederholen, Aufgabe bleibt. ERROR quittieren, neu anfordern und bestätigen, danach auch im Katalog abwesend. Das prüft die Grenze zwischen gespeicherter Quittung und DB-Rollback ohne Gerät.

### K-V3 · Verschieben

- A. Bei den angenommenen Zeilengrenzen aus C kann V8 nach langem Druck ohne Bewegung das Ziel vor A wählen (TaskManagementComposeDrag 43–59, 83–95, TaskManagementComposeRows 303–305). TaskManagementRow 78–82, 94–99 gibt ihm einen anderen Schlüssel. Dispatcher 55–58 und HostView 144–149 senden A vor A. TaskSchedule 91–99, 118–122, 135–139 entfernt A vor der Suche. So wird aus [A,B] die Folge [B,A] samt offenen Rängen (MoveScheduleEntry 62–68). Für Schritte gilt UNCHANGED (TransferTaskSteps 36–38). Eine gemeinsame Zielprüfung für Markierung und Auftrag (Screen 74–76, 160–164) könnte unbeabsichtigte Schreibvorgänge sparen. Screen 152–164, 193–199 ermittelt beim Loslassen erneut die Grenzen, die Markierung wächst von 0 auf 12 dp. Gerätetreffer und Auslegung des bewussten Ziehens (produktziele.md 34–35) offen.
- B. Bei architecture-map.md 159, 200–204 neben dem Lesen auf den Schreibweg und die getrennten Rückwege verweisen. Nur Plan- oder Vorlagenänderungen dieser Kette erreichen V1 95–97, 243–247. Auch reine Rangkorrekturen erreichen Heute und Widget (PresentationInvalidationSource 215–231). T2 62–76, 84–86 hält Filter und Auswahl. T1 107–124 kann in ALL nach Priorität und Katalograng statt Planrang zeigen. Planfolge deshalb an Y2 112–118 prüfen.
- C. TaskManagementComposeDragTest 20–31 und DispatcherTest 90–104 verbinden Geometrie und Auftrag nicht. Für Morgen A,B (A steht für die ScheduleEntryId des ersten Eintrags) synthetisch die Zielzeilen bei y=100 und 160 mit Höhe 0 und A dazwischen setzen. Bei y=115 den ermittelten Schlüssel an drop geben und A vor A prüfen. Als eigenen Fall in PresentationStateRobolectricTest 1447–1460 zwei Morgenaufgaben wie in TaskManagementFeatureRobolectricTest 217–233 materialisieren, denselben Auftrag mit Optional.of(A) senden und B vor A in Plan, offenen Rängen und content.schedule prüfen. Das hält das Ist ohne Geräteaufbau fest.

### K-F1 · Tageswechsel

- A. Nach erfolgreicher Vorbereitung und Ausnahme beim Lesen steht preparedDate schon auf dem neuen Tag, loadedDate noch auf dem alten (TodayContentReader 40–57, TodayViewModel 567–569, 581–586, 603–608). So löst der nächste Minutentakt auch ohne weitere Meldung erneut K-R2 samt Weckplanung aus (DashboardInvalidationRouting 26–31, 56–60, DayRefresh 22–27). Der Vergleich allein mit preparedDate würde Arbeit sparen, aber diesen Wiederanlauf verlieren. Beide Stände erhalten.
- B. Bei architecture-map.md 91–103 die beiden Weckwege unterscheiden. Wechselt nach executePrepared das Datum erst beim Weckauftrag, wiederholt F2 auch dessen Planung vor dem Lesen (CurrentDayPreparation 53, 64–82, AppContainer 121–124, FlowWakeScheduler 44–61). Erst die Veröffentlichung aktualisiert die Vordergrundfristen (TodayViewModel 93–100, 581–586 → FlowDeadlineScheduler 28–37, 55–62). Ein ersetzter Lesevorgang nimmt den ersten Auftrag nicht zurück (LatestReadPipeline 68–78, F8).
- C. TodayActionIntegrationRobolectricTest 1359–1372 wechselt vor mount bzw. reopen. Mit leerer DB nach mount den injizierten F2-Rückruf zählen (kein WorkManager oder O6), Tag vorrücken und Ticker aus 1442 selbst auslösen. Im ersten Weckrückruf (1445) nochmals den Tag wechseln, in loadToday einmal RuntimeException werfen statt CalendarResult.Error zurückzugeben (1436, erwarteten Log 59–70 zulassen). Vor render() zwei Weckaufrufe und ERROR erwarten (1458–1463). Mit AcknowledgeRequest quittieren (1290–1292). Beim nächsten Takt am selben Tag dritten Aufruf und Termin aus Success erwarten, danach keinen weiteren bei gültigem Kalender. So fällt ein zu früh übernommenes Datum ohne Gerätewartezeit auf.

### K-F2 · Widget

- A. Ein erfolgreicher Schritt kann zweimal die Tagesvorbereitung samt Weckplanung auslösen. Q10 ruft sie nach dem Umschalten auf (TaskActionHandler 31–35, 50–55), der aktive Leser bei der Room-Meldung erneut (PresentationInvalidationSource 222–229, DayRefresh 30–38, WidgetContentReader 30–36). Beide laufen auf widgetSerial (TaskActionReceiver 21–24, AppContainer 121–125). Bei unveränderter Frist kann zweimal REPLACE anfallen (CurrentDayPreparation 64–82, FlowWakeScheduler 44–61). Ohne Zuordnung gebündelter Meldungen zum Auftrag ist keine Streichung sicher. K-W A hat auch Fälle ohne Schrittänderung.
- B. Bei architecture-map.md 176–177 Klickziel und Beschriftung trennen. Auch die Hauptaktion eines Flow-Blatts mit offenem Angebot trägt als Text und contentDescription „Rest erledigen“ (TodayAgenda 51–52, 71–72, WidgetDashboardMapper 25–38, strings.xml 62). SMALL, WIDE und TALL öffnen nur MainActivity (WidgetPresenter 90–100, WidgetRemoteViewsFactory 153–167, 199–201). Den W3/F15-Klickfall um sichtbaren Text und Ansage der Hauptaktion ergänzen. Gewünschter Wortlaut offen.
- C. TaskWritePathTest 139–155 prüft beide Timer mit nachgebautem Intent. Im Aufbau aus K-W C echte Factory nutzen, RemoteViews im Host anwenden und erste DATABASE-Veröffentlichung abwarten (WidgetObservableUpdateTest 313, 339–342, PresentationInvalidationSource 188–204). Für den einfachen Einzelschritt (TaskWritePathTest 613–620) den WIDE-Schrittpunkt an denselben Test-Handler geben. Nach der DB-Meldung ohne Hostsignal dieselbe offene Ausführung, durchgestrichenen Schritt, „Alle erledigen“ und aktive Schrittbuchung prüfen. In der aktualisierten Ansicht erneut tippen. Schritt wieder offen, Gegenbuchung, „Rest erledigen“, beide Timer bleiben entfernt (StepExecutionService 192–199, 206–214, GraphFlowRuntime 103–104, RoomTransactionRunner 87–110, Factory 130–145). Das trennt Umschalten vom Gesamtabschluss.

### K-F3 · Optionen

- A. Auch ein reiner Themenwechsel veröffentlicht in Heute das unveränderte Fokuslimit neu (DashboardInvalidationRouting 40–42, TodayViewModel 173–175, 562–564, 620–621, TodayScreenState 86–89, 120–121). Ein Vergleich beim Veröffentlichen spart die Kopie laufender Aktionen (TodayScreenState 53–54) und ggf. eine Bindung samt Effektprüfung (MainActivity 284–288, 408–420). Die Paletten kommen getrennt über F4 und F10 (DashboardRenderer 110–121). Den gemeinsamen Impuls erhalten, er liest auch die ausstehende Komboregel nach (K-S4, F9/S15).
- B. Bei ADR-023 22–26, 38–40 die Rückkehr aus den App-Einstellungen vom Kalenderimpuls trennen. Auch bei unverändertem Recht sendet MainActivity 183–191 FOREGROUND (ClockInvalidationSource 105–109, 121–123). Anders als CALENDAR kann das am selben Tag K-R2 und Weckplanung anstoßen (DashboardInvalidationRouting 48–60, DayRefresh 22–27, TodayContentReader 40–50, DashboardPresenter 26, CurrentDayPreparation 64–82). Start und Quittung siehe K-C B, externe Wirkungen F11.
- C. Im OptionsViewModelTest 121–126 mit InstallHost 334–346 den Kalenderauftrag anzeigen. Einen Startversuch und leere Warteschlange vor der Antwort prüfen. Danach lässt permissionObserved(false, true) REQUESTABLE und calendarLoads unverändert. Bei (false, false) wegen calendar_asked DENIED_TO_SETTINGS und einen weiteren Abruf erwarten, beim Wiederholen keinen, beim nächsten Klick OPEN_APP_SETTINGS (OptionsViewModel 178–202, UiPreferences 128–133). Ohne Vordergrundsignal zählt der Test nur loadToday im Adapter (432–458). Bei fehlendem Recht bleibt der Provider unberührt (CalendarRepository 69, 102–110).

### K-E1 · Öffnen

- A. Beim Schrittaufruf aus der Verwaltung verbraucht F3 das Ziel vor dem Laden (TaskManagementViewModel 142–147, AppShellViewModel 57–65, MainActivity 331–339, TaskEditorNavigator 28–35). Nur der laufende Auftrag kennt stepId bzw. addStep. E8 sichert bereits loading mit Aufgaben-ID, aber ohne Schrittziel (TaskEditorViewModel 202–205, 222–232, 370–375, 397–414, EditorUiState 65–80, 173–182). Nach Wiederanlauf aus diesem Stand öffnet E2 135 mit null, false. Das Blatt zeigt weder die gewählte Detailzeile noch den neuen Leerschritt (TaskEditorStateReducer 235–243, 273–274, SheetRows 124). Ein gemeinsamer Öffnungsauftrag könnte die abweichenden Argumente vermeiden. Gewünschtes Wiederanlaufziel offen.
- B. Bei architecture-map.md 118–120, 130–133 die Ladegrenze ergänzen. LoadTaskCatalog 35–42 liest Aufgabe, Schritte und Plätze zusammen. Erst danach liest E2 225–232, 251–260 den Rückblick separat (LoadTaskHistory 90–93, RoomRewardRepository 40–46, RewardDao 22–31). Ein Fehler dort verzögert das Blatt bis zum Rücklauf, lässt es aber mit „Rückblick zurzeit nicht verfügbar.“ statt „Keine geplanten Termine in diesem Zeitraum.“ öffnen (E1 82–92, SheetHistory 37–43, task_sheet.xml 24–25). Katalogfehler beim Erstöffnen führt dagegen zu E3 (E2 234–236, 350–356).
- C. PresentationStateRobolectricTest 1700–1724 endet am Ziel, 744–759 schließt direkt. Für A Aufgabe mit drei Vorlagen (628–629) über TaskEditorNavigator mit addStep öffnen. ManualExecutor 1926–1935 einmal vor, einmal nach dem Laden anhalten. Jeweils onCleared und neuen Besitzer mit gleichem Handle, Verzeichnis und DirectExecutor (792–807, 1842–1849, E2 456–471, EditorCheckpointWriter 70–76). Zuerst drei Zeilen ohne Auswahl, danach vier mit aufgeklappter Leerzeile erwarten, in Room beide Male drei. E1 Zurück getrennt prüfen.

### K-E2 · Speichern

- A. Auch nach vollständiger Konfliktwahl prüft TaskEditorStateReducer 41–42, 144, 156–159 vor SAVE alle Schritte. TaskEditorViewModel 169–175, 269–274 wiederholt dies unter derselben Sperre mit neuer Tagesabfrage. Nur Frist und Begrenzung hängen vom Datum ab (TaskEditorValidator 26–44). Bei gleichem Tag reicht das erste Ergebnis. Tageswechsel erhalten, der Schreibtag wird erst in DatedCommands 22–24 bestimmt.
- B. Bei architecture-map.md 118–128 den Geltungsbereich der Quittung abgrenzen. Seit der Sitzungstrennung (E8) entfällt bei belegter Wiederherstellung auch die Tagesvorbereitung. Kehrt createOnce/updateOnce in persistDraft wegen eines Belegs regulär zurück, folgt dennoch prepare (SaveTaskConfiguration 22–28, 39–45, TaskEditorViewModel 97–106, 289–300). Der Beleg bestätigt keine Weckplanung (CurrentDayPreparation 64–82).
- C. PresentationStateRobolectricTest 832–870, 1842–1845 mit Zähler im leeren Weckrückruf ergänzen. Nach erstem Konflikt, unvollständiger Wahl und erneutem Konflikt jeweils null Aufrufe und kein alreadyUpdated für session_id aus 849. Erst nach letzter Wahl ein Aufruf und Beleg. Dieselbe Referenz erneut herstellen, geschlossen, firstRequest()==null (935–936) und gemeinsamer Zähler weiter eins. 890–940 prüft die Fachdaten. E6/E7 und E9 betreffen bereits gültige Speicherwerte (60 s, „Lesen X“, 45/null/15 Minuten), E10 nur die Darstellung der vollständigen Frist (TaskEditorDraft 77–82, EditorStepState 74–86, TaskDefinition 44–45, 98, 120). Eingabeverhalten offen.

### K-E3 · Löschen

- A. Der Editor merkt sich die Öffnung und die Art der Rückfrage (TaskEditorViewModel 169–176, TaskEditorStateReducer 29, 50–60). DELETE abbrechen und neu anfordern lässt innerhalb derselben Öffnung auch eine alte DELETE-Bestätigung wieder passen. K-V2 prüft jede Anfrage-ID einzeln (TaskManagementViewModel 291–300). Eine gemeinsame Bestätigungslogik würde diese Grenze verschieben. Ob die UI einen solchen Rückruf liefert, bleibt offen.
- B. Bei architecture-map.md 118–128 Vergleich und Beleg auf Anlegen bzw. Speichern eingrenzen. Der Löschdialog zeigt Titel und Schrittzahl des Entwurfs (TaskEditorComposeScreen 447–455), gelöscht wird allein nach ID, auch bei inzwischen geänderter Definition (TaskDefinitions 58–65, 72–73, 152–153, CatalogDao 98). Kein erneuter Abgleich und kein direkter Aufruf der Tagesvorbereitung (E2 289–300, 317–338).
- C. PresentationStateRobolectricTest 590–624 prüft Doppelbestätigung und Schließen, 890–943 die Wiederherstellung nach UPDATE. Im ersten Aufbau nach Bestätigung die editor-Referenz kopieren, onCleared vor worker.runAll aufrufen (1926–1935). Der Auftrag löscht weiter, die gewechselte Generation verhindert den Sitzungsabbau (E2 360–366, 431–438, 456–471). Mit der Kopie erneut öffnen. Ohne Updatebeleg bleibt trotz fehlender Aufgabe der Entwurf offen, saving aus, Prompt.NONE und error_change_save (E2 97–112, 119–133, 251–260). Das prüft die Lücke zwischen Commit und Dateibereinigung ohne Gerät. Gewünschte Rückkehr offen.

### K-E4 · Tagesdialog

- A. Auch Speichern und Abbrechen aus E13 tragen kein Ziel (StepEditorComposeHostView 59–63, TodayViewModel 314–316). Beim Notizwechsel A → B würde ein verspäteter Text aus A schon im gesicherten B stehen. Speichern schreibt ihn mit Bs ID, Abbrechen entfernt B (TodayStepDialogs 115–117, 135–156, 227–243, EditStepNote 20–26, RoomStepEditRepository 50–58). Eine gemeinsame Zielprüfung könnte alle drei Rückrufe abdecken. Statisches Risiko, keine verspätete Zustellung nachgewiesen.
- B. Bei architecture-map.md 138–145 Ergebniszustellung und Schreibfreigabe trennen. Seit e4b137b9 prüft nur die Anlage nach dem Beleg im Schreibvorgang auf Schließung (ADR-040 75–80, AddTodayStep 75–81). onCleared ruft shutdown auf. Schon eingereihte Notiz- und Volländerungen können noch schreiben, obwohl die Antwort entfällt (TodayViewModel 650–656, TodayStepDialogs 149–166, 180–181, 207–224, 246–249). Gewünschtes Verhalten offen.
- C. StepQuickEditRobolectricTest 240–264, 457–478 verbinden. Zweite Ausführung derselben Vorlage einsetzen, Vorlage löschen, Notiz A öffnen, abbrechen und B öffnen. Alten Texteingang über die heutige Schnittstelle nachstellen. Vor Bestätigung trägt nur Bs Entwurf samt today.stepDialog → note → id/text den fremden Text, nach Speichern nur Bs Room-Zeile, A und Historie bleiben gleich. Das belegt die Wirkung am Besitzer, keine Fensterreihenfolge. Für B vorhandene zwei ManualExecutor 763–799, 928–935 mit Notiz verwenden, neuen Wert zuerst, alten Auftrag zuletzt ausführen und wieder die alte Notiz erwarten.

### K-I1 · Öffnen

- A. Für bestehende Abläufe liest K-E1 bereits Aufgabe, Vorlagen und Plätze, verwendet davon nur Art und Existenz (LoadTaskCatalog 35–42, TaskEditorViewModel 205–220). I10 13–14 lädt Aufgabe und Vorlagen mit dem Graphen erneut (LoadFlowGraph 22–29, RoomFlowGraphDefinitionRepository 31–49). Eine frühe FLOW-Abzweigung beim ersten Lesen spart zwei SELECTs (StepTemplateDao 18–19, CatalogDao 108–110). Die zweite Prüfung auf gelöschte oder geänderte Aufgaben und die gemeinsame Graphrevision erhalten.
- B. Bei architecture-map.md 171–172 Startquittung und Rückkehr trennen. TaskEditorRequestHost 30–34 quittiert schon den Start (MainActivity 143–144, 380). Abbruch während des Erstladens ist möglich, während der Sitzungswiederherstellung gesperrt (FlowEditorViewModel 31, 70, 286, FlowTileEditorScreen 59). Ohne gespeicherte ID verwirft I1 61–70 nach finish ohne eigenen Weckauftrag. MainActivity 183–191 kann dennoch über FOREGROUND K-F1 samt Weckplanung auslösen (K-F3 B).
- C. FlowEditorPersistenceViewModelTest 139–154, 193–207 prüft Formular und Ladefehler getrennt. Mit QueuedWorker 240–247 vor erstem Laden checkpoint, parcel und clear ausführen. Neuen Besitzer mit gleicher Referenz ohne initialLoadId starten. Nach Dateilesen und idle genau einen Ladeauftrag erwarten (FlowSessionCodec 25–26, 47–53, I7 81–91). Nach runNext vor idle discardSession() aufrufen, dann idle() vor clear. Ein Abruf der ursprünglichen ID, kein Gateway-Speicheraufruf, unveränderter Entwurf, Handle-Eintrag und Sitzungsverzeichnis entfernt (I7 289–294, 389–398, I8 99–109). Das erkennt verlorene Ziel-IDs und verspätete Rückläufe ohne Gerät.

### K-I2 · Bearbeiten

- A. Für die gewählte Position entstehen schon ohne erneute Anzeige drei Graphen. I6 prüft das Angebot, I7 ermittelt beim Vormerken den Startstatus und wendet die Position beim Bestätigen erneut an (FlowStepArrangement 39–46, 50–54, 68–73, FlowTileInteraction 22–30, 43–46, FlowEditorViewModel 145–152, 208–219, FlowEditorDraft 114–122). Die Reihenfolge der Kanten kann abweichen (FlowEditorForm 69–73). Für den unveränderten Ausgangsgraphen reicht beim Vormerken der Startstatus des Vorschlags. Die typisierte Position für den Wiederanlauf erhalten.
- B. Bei ADR-036 42–43, 64–68 zwischen gleichen Voraussetzungen und gleicher Reihenfolge unterscheiden. Im Beispiel aus FlowTileInteractionTest 26–40 ergibt Ablegen unter B+C aus A,B,C,D die Folge A,B,D,C, die Breitenwahl im Dialog lässt A,B,C,D. place fügt D hinter B ein, after behält die Reihenfolge (FlowTileInteraction 105–114, FlowEditorForm 69–73, FlowTileGraph 195, 262–269). Beide haben dieselben Kanten. Die Folge erreicht über FlowEditorDraft 135–140, 80–81 auch die Schrittdefinitionen. Gewünschte Gleichheit offen.
- C. I6 C mit vier gleich breiten Starts A–D und S zunächst nur unter A prüfen (FlowTileLayout 88–95). Mit symmetrischen Rechtecken und positivem Rand im Aufbau von FlowEditorViewModelTest 121–203 B+C als After vormerken, Checkpoint und neuen Besitzer vor Bestätigung einschieben. Zunächst A als einziger Vorgänger, nach Bestätigung nur B+C, ID-Folge A,B,C,D,S. Dagegen im zweiten Durchlauf den STEP-Vorschlag an der gemeinsamen Zielmitte über arrange übernehmen. Alle vier Vorgänger und A,S,B,C,D erwarten, im Hinweis vor dem Loslassen alle vier statt nur des ersten Ziels (FlowTileBoard 70–73, 292–298). Ein Undo stellt jeweils A→S und die alte Folge wieder her. FlowTileInteractionTest 40 vergleicht nur Kanten. Hinweistext bei Bedarf separat am Gerät prüfen.

### K-I3 · Speichern

- A. Bis zum Belegabruf durchläuft jede gültige Bindung bei „Fertig“ viermal reaches. Zu den drei Entwurfsprüfungen aus I7 kommt im Worker FlowGraphEdit 43–50 auf demselben Graphen (FlowEditorDraft 77–85, 174–177, UseCaseFlowEditorGateway 18, SaveFlowGraph 29–33). Bei indirektem Ziel spart das Zusammenlegen der zwei UI-Prüfungen einen Aufbau der erreichbaren Menge (FlowTileGraph 100–120). Wiederholung ohne UI und Prüfung der aufgelösten IDs erhalten (I7 87–91, SaveFlowGraph 104–114, FlowGraphDefinition 30–35).
- B. Beim in architecture-map.md 171–172 verlinkten FlowGraphEditorPersistenceTest 362–377 bedeutet „unberührt“, dass das Formular nicht bestätigt wurde. Auch ohne Eingabe setzt „Speichern“ im Kapazitätsformular changed=true (FlowTileEditorScreen 156–160, I7 125–129, 182–189, FlowEditorCapacities 39–44, 76, 105–107). So kann „Fertig“ nach Wiederanlauf einen neueren Namen und Grenzwert mit den alten Werten überschreiben (FlowCapacityEdit 26–36, 45, RoomCapacityCatalog 48–56, 65–66). Gewünschte Konfliktregel offen.
- C. FlowGraphEditorPersistenceTest 362–377, 432–435 mit FlowEditorPersistenceViewModelTest 52–79, 210–217, 240–249 verbinden. In zwei frischen Room-Datenbanken „Ständer“ mit drei Plätzen über I10 mit initialLoadId laden, im Formular einmal abbrechen, einmal ohne Änderung bestätigen. In Room auf „Live-Name“ mit zwei Plätzen ändern. Danach Trigger 151–163 einschalten. Ohne Umbenennen des Ablaufs save, checkpoint und Besitzerwechsel vor worker.runNext. Über den Trace im ersten Fall keine Fachänderung und Live-Werte, im zweiten bei freiem Altnamen nur capacity_resources UPDATE und „Ständer“ mit drei Plätzen erwarten. In beiden Fällen entspricht savedTaskId der geladenen Aufgabe. So fällt auch ein im Sitzungsformat verlorenes changed auf.

### K-O1 · Aktionen

- A. Nur beim Start übersetzt StartFlowCandidate 8–16 fünf Status und erzeugt ein zweites Ergebnis, bei Ablehnung sogar einen zweiten leeren Beleg (StartFlowCandidateResult 11–23, RewardReceipt 16–19, 49–51). Heute liest wie bei complete und collect nur reward (TodayViewModel 423–437). Direkter Zugriff auf dieselbe runtime.start spart hier die Umwandlung (FlowUseCases 12–17, GraphFlowRuntime 47–71). Statusvertrag für andere Aufrufer erhalten.
- B. Der Heute-Nachweis in teststrategie.md 73–76 betrifft toggleStep mit der Angebots-ID (GraphFlowRuntimePersistenceTest 483–506). Die sichtbare Ablaufzeile sendet die Lauf-Schritt-ID an complete, das Gefäß die Lauf-ID an collect (DashboardSteps 95–108, StepActionDispatch 20–23, FlowChainStripView 125–126, TodayViewModel 275–282). Diese Unterscheidung bei architecture-map.md 173 schützt vor Verwechslung der Schlüssel. Laufänderungen erreichen Heute, Widget und Monitor, reine Buchungen nur Heute (PresentationInvalidationSource 219–231).
- C. FlowDeadlineIntegrationTest 94–135 prüft XP und Anzeige, GraphFlowRuntimePersistenceTest 509–527 den direkten Beleg. In der ersten Fixture Start ohne Wartezeit, letzter Schritt ohne bzw. mit Schlusswartezeit. Über die projizierten Aktionen abschließen, im zweiten Fall erst nach Frist am Gefäß sammeln. Jeweils einen HEAD-Effekt mit Transaktions-ID und XP der Laufbuchung erwarten, Quelle STEP mit Lauf-Schritt-ID bzw. VESSEL mit Lauf-ID (UiCommand 20–31, RewardEffect 17–21). Nach Quittung alte Aktion wiederholen, Queue bleibt leer. So fällt ein falscher Anker trotz korrekter Zahlung auf.

### K-O2 · Wartezeit

- A. Auch bei unverändertem Termin oder inzwischen eingesammeltem Lauf lädt GraphFlowRuntime 147–155, 199–201 für beide Eingänge die Kapazitäten vor der Ablehnung (FlowGraphExecution 136–146). Erst danach laden spart bei einer gebundenen Ressource zwei SELECTs je solchem Versuch (FlowCapacity 31–38, RoomCapacityCatalog 31–32, RoomFlowGraphRunRepository 77–88). Bei Änderung aktuelle Belegung, Übergänge und Aktivierung in derselben Transaktion erhalten (K-G4).
- B. flow-sheet-chain-vessels.md 11–15, 30–34 mit architecture-map.md 203 verknüpfen. Bei 90 s Rest zeigt das Gefäß 1 min, der Monitor bei gleichem Uhrstand 2 min (FlowCountdown 9–17, RemainingDurationFormatter 3–12). Beide Dialoge schlagen 2 min vor. Bestätigung setzt das Ende ab diesem Klick neu, der Aktionszeitpunkt bleibt (FlowDurationDialog 40, 60–69, 91–98, FlowChainStripView 164–167, FlowRunsActivity 69–72, FlowGraphExecution 177–181).
- C. FlowChainStripViewTest 55–68 und GraphFlowRunWaitInstrumentationTest 80–103 überschreiben die Vorgabe. In FlowWaitPersistenceFixture 24–26, 46–53 eigene Variante mit 90 s starten, nach 5 s ohne Eingabe bestätigen. Ab ursprünglicher Aktion 125 s Frist in Room und neuer Projektion, weiter 90 s chosenDelayMillis in flow_run_steps, Restanteil 120/125 und 0 XP prüfen (FlowChainProjectionTest 55–70). Abbruch lässt den Endtermin bei t+90 s. So fallen Rundung, Zeitbezug und zurückgesetzter Start getrennt auf.

### K-O3 · Frist

- A. Gibt bei Fristablauf nur der erste Lauf Kapazität frei, prüft GraphFlowRuntime 167–195 trotzdem alle Läufe zweimal. FlowGraphExecution 57–95, 204–216 gibt vor der eigenen Vergabe frei, FlowCapacity 41–56 übernimmt die Änderung vor dem nächsten Lauf. Ohne spätere Freigabe könnte die zweite Runde samt Schritt- und Bindungskopien entfallen. Bei späterer Freigabe frühere Wartende in Reihenfolge erneut prüfen, Angebotsabgleich je Runde erhalten (FlowOccurrences 66–90, GraphFlowRuntimePersistenceTest 775–806).
- B. Bei architecture-map.md 56, 202 die unterschiedlichen Fristmengen erklären. Heute und Monitor speisen O6 aus sichtbaren Läufen, auch ohne offenes Blatt (TodayViewModel 585, FlowRunsViewModel 90–93, LoadGraphFlowSheets 32–40, LoadFlowRuns 18–19, RoomFlowGraphRunRepository 34–39). Für Aktivierung und MIN zählt auch ein aktiver Lauf zu einer archivierten Aufgabe (FlowRunDao 25–37, 64–79). Die Anzeige kann die persistente Abfrage nicht ersetzen.
- C. GraphFlowRuntimePersistenceTest 123–161 archiviert nur eine Aufgabe mit Startangebot. In Room zwei Schlusswartezeiten starten, die frühere Aufgabe per archiveOnce archivieren. Über app.currentDay(scheduler::reschedule).activateReadyFlows() vor und an den Fristen mit FlowWakeScheduler 33–36 die Folge früh, spät, null erfassen. Bei erster Fälligkeit in Room den frühen Schlussschritt DONE und am Lauf collectionAvailable() ohne neue Ernte erwarten (FlowGraphRun 84–88, 144, GraphFlowRuntimePersistenceTest 1797–1800). Vor der nächsten Vorbereitung mit LoadFlowRuns.execute() nur den späten sehen. So fallen Sichtfilter in MIN oder Aktivierung getrennt auf. Synthetischer DB-Fall. FlowDeadlineProductScenario 95–149 für echte WorkManager-Aufträge erhalten.

### K-Q1 · Lesen

- A. Auch ein einzelner Kalenderimpuls am bereits geladenen Tag verwendet die Karten aus K-R6 weiter, bindet aber den Fokus neu (DayRefresh 22–27, TodayContentReader 40–62, TodayViewModel 581–586, TaskListStateOwner 84–86, 103–106). Bei gleichem geöffnetem Vorkommen bildet TodayReducer 107–115 zweimal die offenen IDs. Eine lokale Liste spart einen Schrittdurchlauf samt Liste je solcher Veröffentlichung (TodayFeatureState 33–38). Auswahlprüfung und Neubindung erhalten.
- B. Bei today-placement-actions.md 20–25 den Abbruch vor dem Ablegen abgrenzen. Seit 380212a5 werden Leseanlässe gebündelt. Schon ein reiner Terminwechsel kann über T2 und TodayCoordinator 39–40 die Schrittvorschau beenden. Ein späteres Drop erzeugt dann keinen Schreibauftrag (TodayReducer 67–78, 107–115). Bei neuem Tag läuft selbst für CALENDAR zuerst K-R2 samt Weckplanung und danach der datierte Room-Abruf (CurrentDayPreparation 64–82, DashboardPresenter 22–26, LoadDashboard 58–59, 78–83). Gewünschtes Abbruchverhalten offen.
- C. TodayReducerTest 123–134 ändert die Schrittfolge, TodayActionIntegrationRobolectricTest 804–833 legt sofort ab. In einem Fall wie 804–824 die Kalenderattrappe (1435–1441) den Runnable aus observeChanges speichern und loadToday veränderliche Testtermine als Success liefern lassen. Nach Preview bei gleichem Tag Termin setzen und Runnable auslösen. Vor Drop denselben openTasks-Verweis, neuen Termin, IDLE und REORDER_INTERRUPTED prüfen. Nach Drop muss die alte Reihenfolge in Room bleiben (ExecutionStepDao 74–78, 96–97). Der bestehende Fall ohne Impuls schützt den erfolgreichen Drop.

### K-Q2 · Ziehen

- A. A morgens mit zwei offenen Schritten, einen auf morgen legen. A in „Heute“ unmittelbar vor B mittags ablegen. Nach dem Speichern zeigt A mittags. „Alle“ ersetzt bei Teilaufschub die Zeile am selben Index durch item.original() mit beiden Schritten und Morgenslot (TodayQueue 121–129, 146–155, 270–273, DashboardProjection 52–59, 85–89, TaskExecutions 31–36). In „Alle“ mit Tagesordnung erzeugt dieselbe Ablage erneut ReorderTask (TodayTaskDrag 330–339, TaskListDrop 78–87, 109–111). TodayViewModel 218–221 → MoveTodayItem 34–37 → LoadTodayQueue 38–46, 73–82 lädt samt Flow und offenen Schritt-IDs, bevor TodayMove 27–36 ablehnt. Nur bei auch in der ungefilterten TODAY-Folge benachbarten Schlüsseln spart der Vergleich mit today.execution(key,TODAY).row.slot diese Transaktion (TodayUiModel 93–95). Ein ausgeblendetes X zwischen A und B erlaubt einen echten Zug hinter X (TaskListProjection 107–117). Vollständige Schritte und Ursprungsdaten erhalten, gewünschte Slotregel für „Alle“ offen.
- B. Bei today-placement-actions.md 46–61 zwischen Anzeigeplatz und Schrittumfang unterscheiden. Der erste Zug schreibt nur today_placements (TodayMove 73–77, 91–99, MoveTodayItem 59–62, RoomTodayPlacementRepository 84–88, TodayPlacementDao 103). S14/F7 227–231 meldet Heute und Widget → K-Q1. Bei false endet MOVE normal ohne neuen Room-Impuls (TodayViewModel 218–221, 477–481, 505–511, 545–550). priorityFor entscheidet über den anderen Schreibweg (TaskListScope 7–9, TaskListControls 119–120, 141–144). Bei „Alle“ mit Standardordnung nur echte Gruppenverschiebungen gleicher Priorität (TaskListDrop 25–28, 78–87, TaskOrdering 33–42) → V5 31–41 → V1 134–138 → TaskDefinitions 185–188 → tasks.catalogOrder → K-V1, auch Heute, Widget und Laufübersicht.
- C. TodayPlacementRoomTest 563–599 prüft Schrittumfang, PresentationStateRobolectricTest 1566–1599 nur commit. Im In-Memory-Aufbau 42–45 wie 563–579 A anlegen und B mittags ergänzen (1317–1323). Ohne Filter oder Termine mit und ohne Aufschub A vor B über Order.drop und commit an mover().drop geben, neu projizieren, in beiden Umfängen explizit priority=false. Erstes Ergebnis true und zwei Platzierungen, Folge A,B. Beim Wiederholen nur in ALL mit Aufschub ein Auftrag, false und keine Platzierungsschreibvorgänge (Trace 122–128, 263–266), sonst kein Auftrag. Die Auftragszahl trennt identische DB-Endstände. Zusätzlich A mit Teilaufschub und Morgenslot in ALL, in TODAY bereits A,X,B mittags. X nur per ALL-Filter ausblenden und A vor B ziehen. Danach X,A,B in TODAY erwarten. Gesten beider Renderer weiter am Gerät prüfen (TodayProductInteractionScenario 185–247).

### K-Q3 · Schritt

- A. Beim normalen Satz bucht RewardAccounting 181–195 auf das Vorkommen. RewardEffect 17–21 übernimmt als Ortsbezug nur Zielart und Schrittanker (UiCommand 26–31). Obwohl TodayOverviewView 499 und TaskHeaderActions 36–39 Gefäße nach itemId registrieren, sucht RewardAnimator 37–40 nur „flow-step:“ + Schritt-ID und dann das erste sichtbare Gefäß (RewardAnchorRegistry 53–58). Bei zwei sichtbaren Aufgaben kann die Anzeige zur anderen führen. Die vorhandene effectiveOccurrenceId (RewardBooking 14–17, 39–40) spart bei sichtbarem Treffer die lineare Suche. Flow-Anker, Rückfall und Buchung erhalten, geändertes Flugziel offen.
- B. Bei architecture-map.md 167–168 die Ziele unterscheiden. „+ Schritt“ nutzt das ausgewählte Vorkommen (TodayDetailControls 79–82, K-E4, AddTodayStep 75–93), „Schritt bearbeiten“ das noteTargetId. „Satz 1 bearbeiten“ (strings.xml 392) sendet Schritt-ID und Index auch kompakt (FocusStepRowView 225–226, 370–375, 395–396, 409–412). Der Reducer akzeptiert nur die aufgeklappte Zeile (TodayFocusProjector 31–39, RepetitionInputReducer 40–46, 54–56). Kompakt bleibt die Wahl wirkungslos. Gewünschte Reaktion offen.
- C. FocusTaskViewTest 200–223 wählt nur den Abschluss, TodayActionIntegrationRobolectricTest 165–173 korrigiert direkt. Im Room-Aufbau 1434–1464 zwei offene Schritte derselben Aufgabe. Bei 3×12 und 30 s Pause über SelectStep(B), AdjustRepetition(B,+1) und SubmitRepetition(B) wie 125–166 den ersten Satz [13] erzeugen. Timer zurücksetzen, Effekt quittieren, A auswählen. Bs Menü-ID 1000 vor und nach SelectStep(B) mit frischer Darstellung wählen. Erst kein Entwurf, dann Index 0 und Wert 13. Über AdjustRepetition(B,−13) und SubmitRepetition(B) korrigieren und neu lesen. Nur B zeigt [0], eine neue negative STEP_ADJUSTMENT, keine neue Pause. AcknowledgeReward mit Buchungs-Transaktions-ID leert bei vorher leerer Queue nur die Anzeige (TodayViewModel 193–194, 378–381, 493–511, 553–559, StepExecutionService 129–153, RoomExecutionStepRepository 120–137, RoomRewardRepository 69–81). In PresentationContractsRobolectricTest 112–133 für dieselbe negative VESSEL-Korrektur zwei sichtbare Gefäße in umgekehrter Folge registrieren. Jeweils frische Registry und Animator, Startpunkt vor dem ersten Frame vergleichen.

### K-Q4 · Widget

- A. LATER bindet die Ausführungs-ID an die sichtbare Auswahl (TaskActionHandler 26–29, MoveTodayItem 41–55). Steht sie nicht am Abschnittsende, steht der Einfügeanker nach dem ersten sectionEnd fest. In der ursprünglichen Liste vor dem Nachfolger des letzten Abschnittseintrags, sonst hinter dem letzten einfügen. Spart sichtbare Listenkopie, Entfernen und zweiten Durchlauf. Die volle Liste mit verborgenen Rängen und den Abschnittswechsel erhalten (TodayMove 47–65, 73–77, TodayQueue 158–166).
- B. Die Sichtbarkeit aus today-placement-actions.md 12–16, 59–61 begrenzt LATER, nicht COMPLETE. Am Ende von LATER schreibt Q10 Rückkehrplatz und Gesamtmarker für morgen (TodayMove 80–88, MoveTodayItem 59–62, TodayPlacementDao 62–69, 103). Ein zuvor gebundener Abschluss derselben offenen Ausführung kann noch heute buchen. Der Dienst liest nur Marker mit Schritt-ID (WidgetRemoteViewsFactory 183–196, OccurrenceCompletionService 83–99, 144–148, 244–269, TodayPlacementDao 56–57). Umgang mit alten Klicks offen.
- C. UpgradePersistenceProbe 157–189 prüft COMPLETE erst am Folgetag. Im Aufbau K-W C mit einem WIDE-Dauerschritt und Timer (TaskWritePathTest 349–383) COMPLETE-Intent sichern. Einmal ganze Morgen-Ausführung über vier explizite LATER-Intents an Q10 zurückstellen, separat nur den Schritt über tomorrow. Beide Male ohne Hostsignal leeres Widget abwarten (DatabaseInvalidationSource 31–33, PresentationInvalidationSource 222–229, WidgetPresenter 104–112). Gesichertes COMPLETE noch heute an denselben Test-Handler geben. Nur im ersten Fall COMPLETED, Buchungen und Alarmabbau, beim Schrittmarker OPEN ohne Buchung mit Timer (CompletionBatch 47–58, TimerSessionDao 18–24, RoomTransactionRunner 87–110). Das optisch gleiche Ergebnis reicht als Nachweis nicht. Kein LATER-Knopf unterstellt.

### K-L1 · Anzeige

- A. Bei geändertem Saldo und zugeklappter Routine bindet auch die sichtbare native Zeile das Gefäß neu (TodayViewModel 581–586, DashboardRenderer 330–345, TodayOverviewView 432–434, 462–483). XpVesselView 150–155, 166–180, 198–206 invalidiert bei laufender Füllung pro Frame, zeichnet aber nur die Zusammenfassung. Bei summary != null nur invalidate() in 176–178 auslassen spart Zeichenanforderungen. displayedFill weiterführen, setSummary 43–48 zeichnet beim Aufklappen neu. Die Vorschau zeigt Zahl und Füllung gemeinsam (TaskCardPrototype 167–171, 211–220, PrototypeGraphicViews 43–47).
- B. Bei architecture-map.md 166–167 die Bedeutung von ready trennen. Bei einem von zwei erledigten Schritten mit Ertrag (DashboardRewardProjectionTest 87–98) zeigt die isolierte Testkarte den erntebereiten Detailring mit Harvest (FocusTaskView 46, 69, FocusCardView 148–165). Im nativen Dashboard und in der Vorschau führt ein kurzer Tipp aufs Kopfgefäß bei gleichem XP-Füllstand zu EndDayHint (DashboardProjection 115–129, TimelineTaskUiModel 51–52, 65–69, TodayOverviewView 239–245, 477–483, TaskCardPrototype 193–206). Der separate Vergleich läuft über eigenes Room (CardPrototypeSession 97–98, 135–137).
- C. GraphFlowRuntimePersistenceTest 972–980, 1028–1039 startet direkt, TodayComposeHostRobolectricTest 124–158 prüft Sammeln. Am Gerät dieselbe Ein-Schritt-Vorlage je frisch nativ und als Preview (ProductActivitySession 38–43, MainActivity 139–142) mit rememberLast(60_000) gegen fixed(60_000) abgrenzen. Vor Tippen auf Schritt-Tau Ansage prüfen (nur nativ beim Nachfragen „danach Wartezeit wählen“, strings.xml 43, 439). Nur rememberLast fragt, Abbruch lässt Kandidat und Laufzahl unverändert. Erneut öffnen und 2 min bestätigen. Nach Room-Rücklauf in today().flowRuns je Aufgabe einen Schritt WAITING_TIME und readyAtEpochMillis − actionAtEpochMillis von 120.000 bzw. 60.000 ms prüfen (FlowDeadlineProductScenario 51–58). Zweiten fälligen Kandidaten derselben Wurzel mit neuer ID und neuem sourceKey bereitstellen (GraphFlowRuntimePersistenceTest 1784–1794). Nach Neuladen 2 min Vorschlag erwarten. Bei fixed direkt 1 min ohne Dialog (DashboardSteps 97–108, FocusStepRowView 237–248, StepRowPrototype 173–179, 480, StepActionDispatch 33–40, TodayViewModel 276–279, 423–432, K-G3, K-Q1).

### K-L2 · Verschieben

- A. Auch bei gleichem Zielindex kopieren FocusStepListLayout 345–347, 394–400 und StepReorderGesture 126–152, 192–196 die Schrittfolge, entfernen die ID und fügen sie wieder ein. Vor dem Kopieren den Index vergleichen spart diese Arbeit je Bewegung. Den Drop erhalten (333, 359–361 bzw. 158–166). Bei [a,x,b] mit x auf morgen zeigt Heute [a,b]. Selbst ohne Vorschauänderung verschiebt a vor b die offene Folge auf [x,a,b] (TodayQueue 152–154, 250–260, TodayReducer 67–78, TodayStepOrder 43–70). Gewünschte Wirkung offen.
- B. Bei Karten bleibt ein Drop mit unverändertem sichtbarem Index und gleichem Abschnitt ohne Schreibzugriff (today-placement-actions.md 55–61, TodayMove 27–36, MoveTodayItem 59–62). Bei 20–25 den sichtbaren Nachfolger von der offenen Schrittfolge unterscheiden. TodayCoordinator 25–35, 53–58 → TodayViewModel 520–540 → MoveTodayStep 25–32 liest auch zurückgestellte Schritte. MOVED und NO_CHANGE melden Erfolg, Ablehnung oder RuntimeException Fehler. Nur die passende ausstehende ID zählt (TodayCoordinator 43–48, TodayReducer 81–97, 107–115). Nur die Positionsänderung in occurrence_steps (ExecutionStepDao 70–72, 96–97) meldet hier zusätzlich Heute und Widget über S14/F7. Kartenwege über TaskRowDrag 221–235 und TaskListDrop 31–41 siehe K-Q2.
- C. TodayActionIntegrationRobolectricTest 774–788, 819–833 mit dem Schreibprotokoll aus TodayStepOrderRoomTest 87–110 verbinden. Für [a,x,b] vor dem Protokoll x einmal erledigen, einmal auf morgen legen. Bei offenen Fokuszeilen [a,b] jeweils BeginReorder(a,[a,b]) und DropReorder(a,b) ohne Preview senden. Vor Wiederöffnung im TEMP-Protokoll null bzw. zwei Positionsupdates prüfen. Danach [a,x,b] bzw. [x,a,b] in Room, beide Male unveränderte Vorlagen und nach Öffnen über title(...) dieselben offenen Fokuszeilen prüfen (1431–1448, 1465–1480). TodayInteractionInstrumentationTest 130–147 wartet ausdrücklich auf Preview. Native Suite und bedingten Soak beibehalten.

### K-L3 · Eingabe

- A. Auch eine reine Notizänderung im offenen Volleditor veröffentlicht den Tageszustand mit unveränderten Kartendaten (StepEditorComposeHostView 59–63, TodayStepDialogs 120–126, 227–232, TodayScreenState 124–127). Für jeden zugestellten Stand bindet F3 284–308 hinter dem Dialog alle offenen Schrittzeilen samt Wischaktionen neu (DashboardRenderer 330–355, TodayOverviewView 242–247, FocusCardView 175, FocusStepListLayout 122–148). Bei unveränderter Liste und gleichen Karteneingängen die Detailbindung auszulassen spart diesen Durchlauf. Dialog, Timeränderungen und Effektquittung erhalten.
- B. Bei architecture-map.md 196–197 und ADR-040 37–48 die Lebensdauer beider Eingaben unterscheiden. Ein unbestätigter Zählerwert schützt die Vorgabe noch nicht (StepEditDao 19–29, StepEditPlan 29–31). Nach Vorgabenwechsel im Dialog bleibt er bei gleicher aufgeklappter Schritt-ID und weiter vorhandener Wiederholungsmenge erhalten (TodayScreenState 65–68, RepetitionInputState 26–29, 50–57). Ein neuer Besitzer stellt Ausführungsauswahl und Dialog wieder her. Ohne selectedStepId klappt der erste offene Schritt auf, der Zähler startet ohne Eingabe (TaskListStateOwner 30–35, TodayViewModel 154–162, TodayFocusProjector 31–39). Gewünschtes Verhalten offen.
- C. StepQuickEditRobolectricTest 426–455, 498–510, 938–947 verbinden. Je frische DB mit 3×12 und geerbter Pause (hier RestPause.NONE, ApplicationUseCaseComposition 64–72, 128–130). Ausführung per SelectTask öffnen, per AdjustRepetition um eins auf 13 erhöhen, im Dialog 3×8 einstellen. Nur im zweiten Durchlauf vor Speichern den Besitzer aus dem Handle neu aufbauen. Ohne erneutes SelectTask nach Speichern den Room-Rücklauf abwarten. Beide Male Vorlage und Ausführung 3×8, noch kein Ergebnis. Erst SubmitRepetition ergibt [13] bzw. [8], STEP_EARNED +6 bzw. +4 XP und je einen Effekt derselben Transaktion. plannedXp allein bleibt 10 (TodayViewModel 352–376, 493–511, 553–555, StepExecutionService 94–116, RoomExecutionStepRepository 120–137, RewardAccounting 175–195, RewardPolicy 19–32, 49–53, 67–69). StepQuickEditInstrumentationTest 77–89, 111–123 prüft schon erfasste Sätze bzw. Activity-Neuanlage und Abbruch. Geräte-, Tastatur- und Animationsprüfungen bleiben erforderlich.

### K-X1 · Darstellung

- A. AUTO mischt von 23:50 bis vor 04:20 zweimal night(96) zu einer neuen Palette (DayPaletteAnchor 5–12, DayPaletteInterpolator 7–16, 38, 45, 82). Über AppAppearance 20–31, AppShellViewModel 50–52, 85–94 und MainActivity 158, 278–281, 296–308 genügt die neue Referenz für neue Journalverläufe und erneute native Listenbindung trotz wiederverwendeter Projektion (ForestArtworkRenderer 51–54, 120–134, DashboardRenderer 330–345, TodayOverviewView 113–123). Dieselbe unveränderliche Nachtpalette spart beides bei sonst gleichen Eingängen. Uhrzeit, Sonnenanimation und Tageswechsel K-F1 weiterreichen.
- B. Die gemeinsame Palette (architecture-map.md 198–199) verbindet zwei getrennt geprüfte Oberflächen. In MANAGEMENT erhalten der Filter (DashboardRenderer 117–120, TaskManagementComposeControls 40–57, X4) und inaktive Fußtabs samt Symbolen (FooterNavigationView 82–96) dasselbe ink2 auf leaf1. AUTO um 06:15 ergibt aus day-palette-anchors.txt 1–2 bei 115/130 und kanalweisem Abschneiden #88927d auf #8c9181, rechnerisch 1,004 zu 1 (DayPaletteInterpolator 19–23, 52, 71, 93–97, 108–121). DesignSystemTest 35–43 trifft diese Minute, lässt das Paar aus. Farbentscheidung offen.
- C. PresentationStateRobolectricTest 494–527 endet am Shell-Zustand, TaskManagementComposeGoldenRobolectricTest 55, 89–98, 127–128 setzt feste Modi ohne Shell-Uhr. Mit Testtakt (1806–1810, 1852–1858) MANAGEMENT in LIST, AUTO 04:18 → 04:19 → 04:20 UTC, einziger wartender Schritt bis 04:21 (FlowChainFixtures 22–42, TestClockSignals 12–14). Nach jedem Takt nur den Journalhintergrund ohne Atembewegung auf Gleichheit prüfen. „Noch 3 min“ → „Noch 2 min“ → „Noch 1 min“, erst um 04:20 „Gute Nacht“ → „Noch früh“ erwarten (HeaderView 91–96, DayPalette 67–70, TaskManagementRunningFlows 56–59, 85–93, RemainingDurationFormatter 8–9). Bei eingefrorener Uhr auf LIGHT wechseln. Neue Tabfläche und Waldtönung bei gleichem Sonnenstand und gleicher Restzeit (OptionsViewModel 138–139, UiPreferences 51–52, DayPaletteInterpolator 25–29). So fällt ein mit der Palette unterdrückter Zeittakt auf.

### K-X2 · Maserung

- A. Beim vollen Header mit 440 × 96 px und Kopfblatt 300 × 69 px, Dichte 1, Ecke (295,5) ergeben 714399 XP noch null Ringe. Trotz leerer Gruppen berechnet der Worker 101 × 24 Distanzen. Die Rückgabe von EMPTY vor dem Raster spart 2424 Auswertungen je solchem Cache-Fehltreffer und erhält das Bereitschaftssignal (HeaderView 31, 44, 77, 86–94, 170–173, LeafSurface 93–103, WoodGrainGeometry 40–54, 68–86, WoodGrainRenderBuilder 13–23, 49–73, WoodGrainView 68–69, 178–181).
- B. Bei tagesliste-compose.md 15–21 die Quellen unterscheiden. In Optionen und Verwaltung steuert der XP-Anteil die Eckringe. Die native Liste schaltet sie am Kopf ab und bindet Kartenmaserung beim Öffnen. In Compose steuert der Anteil den Balken, die Stufe die Ringe der Kalenderzahl. Normale Karten melden das Gefäß auch geschlossen (MainActivity 298–305, HeaderView 170, TodayOverviewView 242–247, 448–475, CalendarSheet 76–96, TaskCardPrototype 102–111, 171, 211–212, ComposeGrainBridge 234–273, 349–360).
- C. WoodGrainRenderPipelineTest 68–110 prüft Versatz und Wiederanbindung. Im nativen Grafikmodus von WoodGrainGoldenRobolectricTest 32–34, 96–100 explizit mdpi setzen, Header aus A ans Fenster hängen und Blattmaß prüfen. 714399 und 714400 XP je kalt, dann in beiden Folgen am selben und einem neuen Header mit warmem Cache prüfen. Vor jedem Kaltbild und jeder Folge Cache leeren. Stufe 120, 399 bzw. 400 von 12000 ergeben bei Maximum 15 null bzw. einen Ring, beide Schlüsselanteil 333 (XpProgress 11–22, WoodGrainRenderRequest 60–66). Nach Worker, Hauptthread und isGeometryReady nur das Maserungskind auf frischem transparentem Canvas mit dem jeweiligen Kaltbild vergleichen. Kalt bei 399 transparent, bei 400 sichtbare Pixel verlangen. Der erste Stand bleibt warm maßgeblich, auch bei korrekter Generation und aktuellen Masken (WoodGrainRenderPipeline 32–44, WoodGrainView 169–205, 221–239). Häufigkeit offen.

### K-X3 · Prüfungen

- A. HomescreenPreviewActivity 140–149 wiederholt für vier Widgetgrößen die dp-Maße aus WidgetForestCache 26–34, 163–168. Dieselbe Maßtabelle für Rahmen und Wald spart vier doppelte Zuordnungen. Die unabhängigen Pixelvorgaben in X10 88–104 und den exakten Vergleich nach Layout, Hauptthread und Maserung beibehalten (X10 178–183, 212–226, X11 129–159).
- B. „Erreichbar“ in HS-23 (golden-risks.tsv 80) reicht weiter als die Aufnahme. DashboardRenderer 110–121, 219–223 montiert den Chat direkt, HomescreenPreviewActivity 107–114 bindet ihn ohne Listener. X10 76–86 schützt die sichtbare Eingabe. Senden prüft SecretaryHostActionsRobolectricTest 61–87. Fokus, Tastatur und Gesten bleiben Gerätepflicht (teststrategie.md 45–47).
- C. X13 1746–1759 prüft nach refreshVersionsSync nur Titel. Eine falsche Aktions-ID bleibt auch im Bild unsichtbar. Am festen Samstag (109, 1955) zuerst eine Montagsaufgabe, dann eine gleichnamige tägliche Aufgabe im selben Slot anlegen. Nach jedem create und refreshDatabase in der Verwaltung erst die erste, dann beide zurückgegebenen IDs erwarten, in Heute erst keine, dann nur die zweite ID als row.actionTarget.taskId = zweiteId.value (TaskDefinitions 141–149, RoomCatalogRepository 39, PresentationInvalidationSource 215–231, TodayViewModel 168–172, 581–587, DashboardProjection 92–95, TaskManagementViewModel 95–96, 243–247).

### K-AA1 · Produktion

- A. Beim WIDE-Flow mit einem Angebot holt WidgetRemoteViewsFactory 56–60, 141–142, 158, 199–201 für Hintergrund samt Titel, Punkt und Hauptaktion dreimal denselben App-Aufruf (WidgetDashboardMapper 25–38, WidgetPresenter 77–94). Den ersten PendingIntent je Bindung weiterreichen spart zwei getActivity-Aufrufe und zwei Intent-Konstruktionen. Editor, Bestätigung und ID-gebundene Broadcasts getrennt halten.
- B. Bei architecture-map.md 176–177 fehlt der Wechsel auf derselben WIDE-Fläche. Bei leerem Widget und geschlossenem Editor führt widget_action über OPEN_EDITOR zur Wahl „Aufgabe“ oder „Ablauf“, der Rand außerhalb über widget_root nur in die App (task_widget_wide 6–24, Factory 58–60, 157–163, 199–209, MainActivity 331–352, 439–441). Nach „Aufgabe“ und K-E2 schließt E2 die eigene Generation. Erst der neu gelesene normale Fokus ohne Bedingung bindet COMPLETE mit Ausführungs-ID (TaskEditorViewModel 289–300, WidgetContentReader 40–47, WidgetPresenter 90–112).
- C. WidgetRemoteViewsFactoryTest 90–104 misst den Rahmen, TaskWritePathTest 371–377 baut den Intent nach. Im Aufbau K-W C ein leeres WIDE 300×160 dp auslegen. Am selben View-Baum bei jedem veröffentlichten Stand reapply und neu auslegen. Per DOWN/UP auf halber Höhe 1 dp innerhalb der linken Aktionskante OPEN_EDITOR, 1 dp außerhalb App ohne Extra prüfen. Über das echte Titelfeld 119 a plus 😀 in einem Eingabeereignis, einen benannten Schritt mit Notiz und StepAmount.none() sowie DAILY mit einem Slot ohne Bedingung bei festem Datum speichern. In Room und widget_title.getText() 119 a, im sichtbaren widget_step_subtitle_1 die getrimmte Notiz prüfen (TaskEditorComposePages 91, Utf16 7–12, TaskTitle 5, StepTextFormatter 15–20). Innen nun COMPLETE mit EXTRA_OCCURRENCE_ID gleich repository.today.openOccurrence(taskId).id an den Test-Handler → COMPLETED, je einmal STEP_EARNED und ROUTINE_HARVEST und ohne Hostsignal wieder OPEN_EDITOR. Launcher-Treffer und API 37 mit Animationen separat belassen (teststrategie.md 47).

### K-AA2 · Diagnose

- A. Beim regulären Ende liefert AA12 69–73 dasselbe Bundle an zwei Treiber. CI12 197–203 akzeptiert nach PID/Token bereits den OK-Text, selbst bei Transportfehler oder abweichender Schluss-PID. diagnostic_probe.py 17–29, 50–57 prüft Protokoll, Bericht, eindeutige PID und Rückgabecode, übersieht dafür „Process killed“ (CI12 25–28). Eine gemeinsame Erfolgsauswertung vermeidet zwei Fehlerlisten. Im Haltefall zusätzlich Ready-, Verified- und Schluss-PID gleichsetzen. Abbruch und explizites unsupported vor App-Start (EarlyDiagnosticInstrumentation 25–37) getrennt lassen.
- B. ADR-038 93–100 belegt einen echten Worker. DiagnosticWitnessProvider 76–87 reicht ihn mit enqueue und eigener UUID ein. FlowWakeScheduler 18, 52–61 ersetzt oder storniert dagegen den benannten Auftrag. SUCCEEDED für die Test-ID nach retry (FlowWakeWorker 15–24, DiagnosticFixtures 120–137) belegt keine Fortsetzung des produktiven Einzelauftrags. Diese Grenze neben der Servicebindung benennen. Physische Diagnose und Pixel-Sichtprüfung bleiben separat (ADR-038 106–109).
- C. test_diagnostic_lifecycle.py 21–26 prüft nur das Zwischensignal, test_diagnostic_probe.py 28–43 erlaubt korrekt eine Nachfolger-PID. Im Treiberdoppel Ready und Verified mit Protokoll 1 und PID 123, nur Verified zusätzlich mit passendem Token. Bericht und OK mit Schluss-PID 456, Rückgabecode 0, danach pidof nur 456. Vor Normalstart ablehnen. Mit Schluss-PID 123 und demselben Nachfolger zulassen. Beim gezielten Abbruch bleibt Verified ohne OK plus Verschwinden von 123 maßgeblich (CI12 181–214, 249–250). Der Hostfall ersetzt weder nativen Snapshot/Room-Sperre noch Timer- und Worker-Nachweis.

### K-AA3 · Upgrade

- A. GraphFlowRuntime 182–195 und FlowOccurrences 93–105 schreiben die Folgeangebote gemeinsam. UpgradePersistenceProbe 143–154 liest beim erfolgreichen Poll denselben Join viermal (zweimal zählen, zwei Einzelabfragen). Je Versuch ein Cursor mit flowRunStepId, o.id und s.id für alle offenen Zeilen des Laufs spart im Erfolgsfall drei Abfragen je Prozess und hält Zahl und Zuordnung im selben Lesestand. Frist, beide erwarteten Schlüssel und Ausschluss weiterer Zeilen erhalten.
- B. Bei releasing.md 101–104 die Messzeitpunkte trennen. Nach force-stop je Phase (current_upgrade_clock.py 34–43) liest AA14 143–175 die Angebots-IDs vor COMPLETE, Buchungen erst danach. Dazwischen stößt auch ein erneutes COMPLETE für die bereits geschlossene Aufgabe die Tagesvorbereitung samt Ablaufaktivierung an (TaskActionHandler 46–55, OccurrenceCompletionService 83–87, CurrentDayPreparation 64–82). Ein Austausch der Angebote gerade beim zweiten Befehl bliebe unbemerkt.
- C. CurrentUpgradeSmokeRoomTest 98–106 prüft die Rückkehr, TaskWritePathTest 349–383 einen laufenden Dauertimer. Im signierten API-37-Lauf je Quelle bei resume vor COMPLETE den pausierten REST mit 8.000 ms am offenen Schritt und keine Buchungen für effectiveOccurrenceId = „upgrade-deferred“ prüfen (scenario.json 455–466, 1071–1088). Danach und bei retry schon vor sowie nach COMPLETE jeweils COMPLETED, done=1, kein Timer am Schritt und dieselben nichtleeren, nach ID sortierten Paare (id, xpDelta) für diese Ausführung erwarten (AA14 157–175, RoomTransactionRunner 87–110). An allen vier Punkten zusätzlich Waschgang DONE, Maschine RELEASED und je AVAILABLE-Zweig dieselben getrennten offenen FLOW_STEP-Paare mit done=0 (FlowGraphExecution 73–94, RoomFlowGraphRunRepository 114–133). So fallen vorzeitiger Timerverlust beim Tageswechsel und stabile IDs bei falschem Laufstatus auf. Alarmabmeldung separat prüfen (TimerManager 171–196).

### K-CI1 · Prüfung

- A. Bei Soak durchläuft class_inventory für dieselbe Klasse fünfmal den gesamten androidTest-Baum (instrumentation-soak.yml 26–33, run-instrumentation-soak.sh 4–16, native_instrumentation_clock.py 20–22, run-instrumentation.sh 22–25, instrumentation_results.py 48–56, 78–86). Ein Klassensoll je unverändertem Checkout spart vier Quellscans. Getrennte Vollsuche und je Versuch saubere Installation, Neulauf und exakter Abgleich frischer XML bleiben nötig (verify.yml 175–179, run-instrumentation.sh 35–40, 73–86).
- B. releasing.md 123–128 nennt auch alte Kopierpfade. Der PR-Diff fordert nur Rename-Erkennung an (verify.yml 59–64, change_scope.py 154–171, 186–194). Bleibt TouchGestureDriver.java unverändert und kommt nur eine Kopie unter docs/ hinzu, zählt A als docs, das künstliche C100 dagegen als full mit Soak (134–145, test_change_scope.py 134–144). Parserfähigkeit und tatsächlich gelieferte Pfade unterscheiden.
- C. test_workflow_contract.py 530, 567–601 prüft Text, test_instrumentation_runner.py 358–390 einen Klassendurchlauf, test_verification_gate.py 17–31, 60–77 vorgegebene Ergebnisse. Eine auf vier verkürzte Schleife kann das Gate so grün lassen. Für einen PR nur am Touch-Treiber (full, kein Release, Soak) die echte Schleife mit simuliertem adb, Uhr und Gradle ausführen. Erst im fünften XML eine der 16 Pflichtmethoden weglassen. release_required=false aus dem echten Profil übernehmen. Bei grüner Vollsuite und quality müssen Exit 45, rotes Instrumentierungs- und PR-Gate folgen, bei fünf vollständigen XML beide grün (verify.yml 269–316, verification_gate.py 89–102).

### K-CI2 · Release

- A. CI14 belegt den jüngsten Produktionscommit bereits im vollständigen Checkout als Vorfahren (verify.yml 338–357, release_tool.py 218–231). CI16 ruft dafür erneut rekursiven Git-Baum und Export ab (current_upgrade_smoke.py 69–79, 105–107, test_current_upgrade_smoke.py 206–226). Lesen desselben Exports am lokalen Quellcommit spart zwei API-Aufrufe und die Abhängigkeit von einem ungekürzten API-Baum. Für eine abweichende Basis ist die Abstammung nicht geprüft (current_upgrade_smoke.py 85–95, release_tool.py 218–231). Tag-, Schema- und APK-Bindung erhalten.
- B. Bei releasing.md 108–113, 189–193, 299–301 drei Auswahlen trennen. Nach dem ersten PATCH kann trotz offenem Latest (CI3) derselbe stabile Build bereits nächste Upgradequelle und Updateangebot sein. CI14 liest alle Seiten, A3 die höchsten passenden stabilen Tags der ersten 30 Einträge (verify.yml 354, 654–665, release_tool.py 192–215, GitHubUpdateRepository 67–68, 82–97, 140–170). Beide lesen keine Latest-Markierung.
- C. Selbst bei richtiger Matrix bliebe ein festes UPGRADE_SOURCE=baseline-production in beiden Jobs in test_workflow_contract.py 290–292, 356–372 unbemerkt. APK und Fixture passen jeweils zusammen, AA14 prüft nur diese Paarung, der Modellnachweis entfiele und CI5 sähe nur das Sammelergebnis (verify.yml 472–481, 502–525, UpgradePersistenceProbe 48–56, 106–113, run-upgrade-test.sh 88–115, verification_gate.py 80–81). Mit test_current_upgrade_smoke.py 162–179 und test_upgrade_runner.py 117–146, 178–181 Pfad und Probe-Argumente je Matrixwert bis zum Aufruf prüfen. Die simulierten APK-Bytes sind gleich (test_current_upgrade_smoke.py 145–151, verify.yml 540–543, 564). Je ID genau einmal seed, verify, resume und retry, bei Gleichheit nur current, assistant nur einmal für current (current_upgrade_clock.py 36–42, 51–52). Signierte API-37-Läufe erhalten.

### K-DO1 · Chat

- A. Bei gebundenem DELETE setzt FormInterpreter 154–159 denselben Entwurf als draft und original. ReviewCodec 20–33 baut dafür vor dem Room-Schreiben zweimal Bundle und JSON samt Schritten auf (SecretaryConversation 198–208, 242–246). Bei Objektidentität das erste JSON wiederverwenden spart die zweite Umwandlung. Beide Schlüssel, Größenprüfung und Altleser erhalten. Keine Halbierung der komprimierten Größe unterstellt.
- B. Bei der Zielwahl aus assistant.md 9–11 beginnt der Konfliktschutz erst mit der Bindung. In Room steht zunächst der alte Anzeigetext samt ID. Choose lädt unter dieser ID die aktuelle Definition samt Fingerabdruck und setzt DELETE wieder auf abgewählt (FormInterpreter 132–138, 154–167, ReviewCodec 24–27, ReviewPanel 84–106). Ein Hinweis trennt eine Umbenennung vor der Wahl von STALE danach (AgentTaskSnapshot 40–45, ApplyAgentTaskChangeSet 62–64).
- C. AssistantPromptTest 48–71 endet bei der Wahl, AgentTaskIntegrationRobolectricTest 233–249 beginnt mit gebundenem Ziel. Im Aufbau SecretaryViewModelRobolectricTest 275–325 choose an interpreter.choose delegieren und nur „Lösche Alt“ mit `[{"löschen":"Alt"}]` verwenden. Das zusätzliche unvollständige „Yoga“ würde die Bestätigung vorher sperren (AssistantReview 31–35, 51–54). Bei zwei „Alt“ dieselbe angebotene ID einmal vor, einmal nach Choose umbenennen. Nach Choose (Revision 1) wieder öffnen, jeweils Toggle und Revision 2 bestätigen. Im ersten Fall nur die umbenannte Aufgabe gelöscht, APPLIED, Beleg und eine Systemnachricht. Im zweiten beide erhalten, kein Beleg, gleiche offene Revision und Fehler im StateFlow, keine Systemnachricht (SecretaryConversation 261–315, 346–366). Signierte Geräteprobe bleibt separat (SignedAssistantProbe 26–39).

### K-DO2 · Referenzen

- A. E16 markiert beide Bildreihen über compareReadOnly (TaskEditorComposeGoldenRobolectricTest 32–39, 56–63, GoldenAssertions 38–42, 91–99). golden_review.py 30, 366–368, 473–474 verknüpft das Kennzeichen und die Pfadsperre für Galerie und Übernahme zweimal. Dieselbe Regel an beiden Stellen auswerten spart doppelte Pflege. Die unabhängige Pfadsperre auch bei irrtümlichem true und die CI-Sperre 441–442 erhalten (test_golden_review.py 186–196, 219–223).
- B. DO16 README 26–29, 86–90 verspricht für jeden Lauf aktuelle Bilder in den Quality-Artefakten. Auch bei matched verlinkt review/index.html über ../ auf Soll und Ist (golden_review.py 381–385, 423–424). verify.yml 140–165 nimmt bei Erfolg nur review/ aus dem Bildordner mit. Bei 13 bestandenen Editorvergleichen fehlen im Download damit 26 verlinkte PNG. Nur der Fehlerpfad umfasst den ganzen Ordner. Ein vollständiger Galerieordner kostet zusätzlichen Upload, lässt sich aber ohne neuen Renderlauf prüfen.
- C. test_golden_review_gradle.py 28–34 prüft den Upload nur im Fehlerzweig, test_workflow_contract.py 541 nur den Erfolgsnamen. Mit test_golden_review.py 86–131 je einen schreibgeschützten Editorfall als matched und mismatch nach den jeweiligen Uploadpfaden isoliert kopieren. Vom kopierten Index müssen zwei bzw. drei Bildziele erreichbar sein und zum Manifest passen (GoldenAssertions 99, 113, 143–155, 222–225). So fällt nur der grüne Download durch. Kein Ersatz für Gerätefälle oder Designfreigabe (teststrategie.md 47, 248–252).

### K-DO3 · Upgrade

- A. upgrade_scenario.py 7, 57–65 erzeugt für den Room-Test acht Varianten, CurrentUpgradeSmokeRoomTest 45–66, 920–922 liest und parst pro Abruf alle acht. Für 2031-06-18 nutzt nur Schema 39 die Kalenderprobe, 36–38 nur 2026-09-12 (155, 217, 316, 487, 554, 681, 819). Nur diese fünf Kombinationen ausgeben spart drei vollständige Szenarien je Parse. Signierte Quellen mit gemeinsamem UTC-Tag unberührt (current_upgrade_smoke.py 126–132).
- B. Bei releasing.md 93–108, 157–165 Eingabe und Prüfergebnis unterscheiden. Das Artefakt upgrade-evidence entsteht bereits vor der Installation (verify.yml 435–465). Es bindet Probe und Fixture, belegt keinen Archivvergleich (upgrade_fixture_tool.py 165–185). Den macht erst AA14 118–126, 237–297 am Planungstag. G7 11–15 meldet je Quellschema und Tabelle die Zahl archivierter Zeilen. Publish verlangt das erfolgreiche Matrixergebnis und prüft den zurückgeladenen Kandidaten (verification_gate.py 80–81, verify.yml 566–584, 636–645).
- C. In einer Testkopie von scenario.json 1049–1062 nur values.payload entfernen, Seed 424–434 samt reason und Schlüssel unverändert lassen. test_current_upgrade_smoke.py 313–343, S6 112–138 und AA14 237–297 vergleichen nur verbliebene Felder. Auch bytegleiche externe und eingebettete Fixture könnten so eine Payload-Änderung übersehen. Im bestehenden Python-Fall 138–171 je gepackter Quelle für (24, flow_run_steps, diagnostic-archived-step) genau eine positive Erwartung mit reason und ungekürztem Originalpayload gegen den Seed prüfen. Ein Wegfall von values.payload in der gepackten Erwartung scheitert so vor dem Gerät. Neuinstallation und signiertes Upgrade auf API 37 ab 0.2.226/36 und jüngstem stabilen Offline-Release (bei Gleichheit einmal), resume/retry bleiben Pflicht.

## 3 · Elternprüfungen

### P-Y · today-core

- A. Beim Umfangswechsel und beim Ziehbeginn erhalten canonicalOrder und previewOrder dieselbe Liste, kopieren sie aber getrennt (T2 79–81, 103–106, TodayViewModel 164–166, TodayReducer 43–45, 107–115, TodayFeatureState 50–66, 74–76). Ein gemeinsamer unveränderlicher Stand spart jeweils eine Kopie. Abweichende Vorschau und Schutz vor Änderungen am Eingabewert erhalten (TodayAction 255–266, 280–284, TodayFocusProjector 27–30).
- B. Bei architecture-map.md 194–200 fehlt die lokale Schrittauswahl. Bei geladener Übersicht behält T2 den Kartenschlüssel nur, wenn die Ausführung im neuen Umfang vorkommt (T2 102–106, TodayUiModel 123–125, TaskExecutions 52–55). TodayCoordinator 25–40 und TodayReducer 107–115 prüfen den Schritt im neuen Umfang. Diese Unterscheidung erklärt, warum eine Karte offen bleiben kann, obwohl die Schrittauswahl entfällt. T1-Testzuordnung und ALL-Zähler siehe V4 und K-V1.
- C. DashboardRewardProjectionTest 157–191 prüft die Köpfe, TodayReducerTest 64–85 die Auswahl getrennt. Im ersten JVM-Fall dieselbe Ablaufkarte in ALL mit gewähltem „Morgen“ über TodayCoordinator an TODAY und zurück binden. selectedStepId bleibt danach leer, „Jetzt“ ist aufgeklappt. Bei gewähltem „Jetzt“ bleibt die ID erhalten. In TODAY muss die aufgeklappte Aktion dieselbe wie header.singleFlowAction sein, in ALL fehlt die Einzelaktion. So fällt auch ein pauschales Zurücksetzen trotz gleicher sichtbarer Zeile auf.

### P-N · assistant-runtime

- A. N1 fixiert Gewichte, N2 llama.cpp (model.properties 1–5, CMakeLists.txt 29–35). Für N3 bestimmt der letzte `<|im_start|>user` die Obergrenze des in ganzen 256er-Blöcken wiederverwendbaren Präfixes (inference.cpp 27–28, 98, 109–122). FormPrompt 76–77, 100–101 und AssistantPrompt 105–106 schützen variable Texte dreimal per `<|` → `‹|` und setzen dasselbe Ende. Ein gemeinsamer Abschluss spart dreifache Pflege, Beispiele unverändert lassen.
- B. assistant.md 24–32, 52 trennt Modellwechsel und Prüfung. Die Abhängigkeit der Cachegrenze vom Promptformat fehlt. 86886bfe führte FormPrompt.header und rfind gemeinsam ein. Ein Querverweis genügt.
- C. AssistantPromptTest 122–131 und FormInterpreterTest 22–27, 140–150 sichern diese Grenze nicht. Je Promptvariante einschließlich Zusatzbeispielen zwei Eingaben vergleichen, eine mit wörtlichem Nutzer-Marker hinter eindeutigem Text, auch im Vorschaukontext. Präfix bis zum letzten echten Marker muss gleich bleiben, die Nutzermarke dahinter entschärft. Der JVM-Test schützt nur den Textvertrag. Echte Inferenz und signierte Geräteprobe bleiben nötig.

### P-B · card-benchmark

- A. app/build.gradle.kts 60–65, 147–154 bildet die Ziel-ID mit .benchmark. Treibermanifest 3–5, TaskCardBenchmark.kt 119–120, 187–192, run_task_card.py 90 und compare_task_card.py 124 schreiben sie separat fest. Ein gemeinsamer Wert für Paketsichtbarkeit, Start und UI-Suche vermeidet abweichende Ziele. Der Klassenname bleibt im ursprünglichen Namespace.
- B. README.md 57–61 verspricht Geräte-, Anzeige- und Akkudaten vor und nach jedem Block. run_task_card.py 111–120, 138–146 erfasst nur den Akku je Block zweimal, die übrigen Angaben einmal vor dem Build. Der Treiber fixiert die natürliche Ausrichtung je Test und gibt sie danach frei (TaskCardBenchmark.kt 48–54). Die Erfassungszeitpunkte begrenzen, welche Änderungen im Vergleich erkennbar sind.
- C. test_compare_task_card.py 19–31, 176–184 prüft Hashes synthetischer APKs. verify-instrumentation-identity.sh 9–24 prüft die reguläre Variante. Gegenfall für die gebauten Benchmark-APKs ohne Gerät wäre eine abweichende `<queries>`-Paket-ID bei korrektem Ziel und unverändertem Treibercode. Der Manifestabgleich muss die Abweichung erkennen. Messläufe und physischer Gerätenachweis bleiben erforderlich.

### P-M · Fachmodelle

- A. TaskCatalog.Item.definition 39–47 übernimmt auch den Rest aus TaskCalendar 64–74. Bei unverändertem N_TIMES-Limit kombiniert TaskDefinitionMerge 20–29, 64–65, 91–96 einen neuen Platz mit dem aktuellen Rest. AgentTaskSnapshot 24–29, 51–54 bindet dagegen die Restzahl, ApplyAgentTaskChangeSet 44–45, 62–64 weist eine erstmalige Bestätigung mit altem Stand zurück. Getrennte Prüfungen erhalten.
- B. Seit bb8dc8e3 ist Verbrauch beim Editor berücksichtigt. Ein Querverweis architecture-map.md 124–133 ↔ assistant.md 11 klärt, dass bereits Planung ohne manuelle Bearbeitung einen Vorschlag veralten lassen kann.
- C. TaskEditorWriteOwnershipTest 47–60, 106–131 prüft Titel, neues Limit und erschöpften Stand. AgentTaskIntegrationRobolectricTest 218–225 ersetzt den Fingerabdruck vor der Bestätigung. JVM-Gegenprobe mit identischer Basis und einzigem Live-Unterschied Rest 1→0. Entwurf ändert nur Morgen auf Abend. Merge muss Abend und 0 ohne Konflikt liefern, Fingerabdruck muss wechseln. Nur nextDueOn geändert als Negativkontrolle ergibt denselben Fingerabdruck.

### P-U · Fachbefehle und Speicherverträge

- A. Der letzte Satz und der Graphbefehl nutzen denselben Laufübergang advance. Nur perform prüft danach auch andere fällige Läufe (StepExecutionService 106–113, GraphFlowRuntime 92–108, 167–175). Die Aktivierung in advance zu ziehen würde auch beim Satz die Kandidaten abfragen und fremde Läufe früher ändern. Keine weitere Änderung.
- B. Bei architecture-map.md 91–94, 105–108 den Unterschied zwischen laufinterner Freigabe (FlowGraphExecution 126) und der laufübergreifenden Aktivierung bei Graphbefehlen bzw. Tagesvorbereitung (CurrentDayPreparation 68–82) kenntlich machen.
- C. GraphFlowRuntimePersistenceTest 89–110, 1420–1437 prüft die Einstiege getrennt. In beiden Trainingsfällen einen zweiten Lauf mit 100 ms Schlusswartezeit vorab starten und direkt vor dem Abschluss die Uhr um 100 ms vorstellen. Ohne Tagesvorbereitung muss dieser Lauf nach letztem Satz noch WAITING_TIME sein, nach runtime.complete bereits einsammelbar. activateReady muss nur im ersten Fall noch etwas ändern (FlowGraphRun 84–88). Geräteprüfung der Weckaufträge bleibt.

### P-D · Reihenfolge und Fortschritt

- A. Ein übernommener Teilsatz rückt an den ersten offenen Platz, erledigte Plätze bleiben fest (StepExecutionService 179–188, 217–220, TodayStepOrder 38–40, 58–70). Eine echte lokale Vorlagenverschiebung ordnet dagegen alle Schritte offener normaler Ausführungen neu, auch erledigte (StepTransferDao 37–45, StepTransferPlan 68–81, 166–175). Getrennte Regeln erhalten. Dabei kopieren TodayStepMoveResult 28 und AdvanceTodayStepResult 30 nacheinander dieselben offenen IDs. Eine interne Übernahme des bereits geschützten Ergebnisses spart die zweite Kopie, fremde Listen weiter kopieren.
- B. Umsortieren in Heute ändert nur die gewählte Ausführung (today-placement-actions.md 23–25). Bei architecture-map.md 164 ergänzen, dass ein lokaler Vorlagenzug auch erledigte Schritte offener normaler Ausführungen erfasst.
- C. TodayStepExecutionTest 44–77 prüft den Teilsatz, TaskManagementFeatureRobolectricTest 380–394 nur einen lokalen Tausch ohne erledigte Schritte. Mit erstem Aufbau nach einem Planwert für sets [sets,done,first,last] prüfen, dann template-first vor template-sets derselben Aufgabe bewegen. Nach Neulesen [done,first,sets,last], done weiterhin erledigt, sets mit [12] und unveränderter Buchung. Das entlarvt eine fälschliche Fixierung erledigter Plätze beim Vorlagenzugriff.

### P-A · Update

- A. GitHubUpdateRepository 191–207 und AndroidPackageEvidenceReader 71–80 formatieren für APK und Zertifikate jeweils 32 Digestbytes separat mit String.format. Eine gemeinsame Hexausgabe in infrastructure spart Doppelpflege. Dateilesen und Signaturermittlung getrennt lassen, führende Nullen und Kleinbuchstaben erhalten.
- B. „Jederzeit manuell“ in releasing.md 258–261 verdeckt die Belegung der Taste. Nach Aufschub bleibt AVAILABLE, ein Klick lädt das vorhandene Angebot. Bei READY startet er die Installationsanfrage erneut. Beides ohne neue Feedabfrage (OptionsView 326–336, OptionsViewModel 163–167, 213–219, 273–276).
- C. GitHubUpdateRepositoryTest 119–132, 233–259 liefert stets dieselbe Installation. Mit einem veränderlichen Testdoppel erst beim Fortschritt 99 den installierten Code von 2 auf die angebotene Version 1 000 201 setzen, Archiv, Signierer und Bytes gleich lassen. PACKAGE_MISMATCH, weder 100 noch Cachedatei erwarten. Das erkennt eine vorgezogene oder entfallene erneute Abfrage nach dem Transfer (GitHubUpdateRepository 80, 118–136, UpdateRules 33–38). Signierte Geräteprüfungen bleiben eigenständig.

### P-W · Widget

- A. Auch bei leerem Fokus wählt CycleData aus allen Terminen den nächsten aus. present verwirft ihn für jede Größe (WidgetContentReader 40–47, WidgetDashboardMapper 22–24, WidgetPresenter 27–31, 74–76, 104–112, 119–131). Hier nur die Suche sparen. loadToday prüft weiterhin Gültigkeit und Provider-Wiederanlauf (CalendarRepository 102–115, 147–160).
- B. TodayAgenda 76–87 erklärt die Tagesfrist auch ohne sichtbare Arbeit. AgendaSelection 34–39 liefert sie, W1 hält sie unabhängig vom leeren W2-Modell. Keine weitere Änderung.
- C. WidgetContentReaderTest 47–67 zählt Abrufe bei durchgehend leerem Fokus, WidgetCalendarRecoveryTest 59–88 hält die Aufgabe konstant. Im zweiten Aufbau mit erfolgreichem Provider zuerst leeren Fokus mit Frist 09:06 liefern, danach Aufgabe „Aufgabe“ mit Ausführungs-ID today. Um 09:05 TALL ohne Termin mit OPEN_EDITOR, allein durch CLOCK um 09:06 COMPLETE_OCCURRENCE für today und „Mittag“ statt „Früh“ prüfen. Zwei Fokusabrufe, provider.queries um 09:05 und 09:06 jeweils 1. Das trennt verlorene Frist, veraltete Aktion und wiederverwendete Terminauswahl. Launcher und API 37 mit Animationen separat belassen (teststrategie.md 47).

### P-Z · Timer

- A. Bei paralleler Dauer und Satzpause je Schritt suchen beide Renderer zweimal im selben Snapshot, einmal nach Bedienziel und einmal nach Sperre (FocusStepRowView 148–152, TaskCardPrototype 249–252, TimerManager 55–76). Ein gemeinsamer Durchlauf spart die zweite Suche. Die Sperre aus dem gewählten Timer abzuleiten wäre falsch.
- B. Bei architecture-map.md 62–70 die Auswahl abgrenzen. Nur eine aktive REST mit offener Bootprüfung hat Vorrang. Nach erfolgreicher Wiederherstellung entscheidet wieder die kleinere notificationId (TimerManager 217–239, 292–301, TimerSessionStarter 33–44), obwohl REST weiter sperrt. Die Paarung ist im Manager belegt, Entstehung über normale Eingabe offen (StepPrescription 19–24).
- C. TaskWritePathTest 735–785 überspringt vor dem Wiederanlauf, 800–836 prüft REST allein. Im ersten Aufbau vor cold.reconcile beide Room-Zeilen mit festen Melde-IDs DURATION < REST einsetzen. millis bleibt 100_000. Boot unbekannt → Skip-Ziel REST nur aufzeichnen, dann Boot 7 vor Ablauf und refreshCapabilities → Reset für DURATION, Eingabe weiter gesperrt. DURATION zurücksetzen → nur REST mit Skip, erst deren Reset entsperrt. Jeweils neu binden (FocusStepRowView 261–265, 313–326). So fallen Verlust der Sperre und falsche Ziel-ID getrennt auf. Gewünschter Vorrang offen.

### P-C · Kalender und Protokollierung

- A. CalendarRepository 135–160, 206–220 protokolliert die Ausnahme des einzelnen Versuchs vor dem erneuten Schlüsselvergleich. Ein Wechsel zu GOOGLE_ONLY verwirft dessen Ergebnis, der Log bleibt. Aus dem veröffentlichten CalendarResult lässt sich die Diagnose nicht ableiten. Keine weitere Änderung.
- B. Bei K-C den Hinweis auf C3 präzisieren. Auch die Beobachteranmeldung loggt (169–183). Danach kann die Abfrage erfolgreich sein, der Erfolg gilt dann nur für diese Minute (159, architecture-map.md 101–103).
- C. CalendarIntegrationRobolectricTest 347–357, 380–392 als Variante mit erster IllegalStateException und aufzeichnendem Logger. RecordingCalendarProvider 50–61 hält die Ausnahme vor afterSnapshot fest. Im Rückruf provider.rows.clear() wie in 352 beibehalten, zusätzlich provider.failure = null setzen und auf GOOGLE_ONLY wechseln. Genau ein Log mit derselben Ursache, zwei Abfragen, zweiter Filter com.google, leeres Success auch beim Folgeabruf. events().isEmpty() allein akzeptiert Error (CalendarResult 12–14). Trennt verlorene Diagnose von fälschlich veröffentlichtem Altfehler ohne zusätzlichen Geräteaufbau.

### P-R · Aufgaben, Ausführungen und Konten

- A. Ein am Fälligkeitstag erledigter Schritt kann nach Transfer unter beiden Aufgaben aus der Erledigtzahl fallen. R6 versetzt den Schritt, R8 Konto und wirksame Buchung. Die erfüllte R3-Pflicht bleibt an der Quelle. Dort findet der Rückblick weder Text noch erledigten Schritt, am Ziel fehlt dessen Planzeile (RewardAccounting 48–55, TransferTaskSteps 71–79, StepTransferDao 44–45, RewardDao 22–31, 57–60). RESOLVED allein würde auch Teilergebnisse zählen. Keine Vereinfachung ohne geklärte Zuordnung.
- B. produktziele.md 32–33, 46–49 beschreibt Transfer und Fälligkeit getrennt. Der Rückblick seit 56740c3f7e verknüpft die ursprüngliche Pflicht mit der nach Transfer veränderlichen Schrittzuordnung (45235fb368, caa42de31c). Bei architecture-map.md 164 den Bezug zur ursprünglichen Pflicht und die offene Zählfrage kenntlich machen.
- C. TaskEditorSheetTest 123–139 liefert fertige Zeilen. In TaskManagementFeatureRobolectricTest 54, 236–284 vor und nach dem Zug LoadTaskHistory mit repository.rewards::taskHistory für 24.08.2026 aufrufen, ohne weitere Materialisierung. lastWeek.steps der Quelle wechselt im Ist von 1/2 auf 0/2, Ziel bleibt 0/1. Gleichzeitig bleibt die Quellpflicht für snapshot.comboOwnerId und TODAY erfüllt und movedSnapshot.done wahr. Trennt verlorenen Treffer von Storno oder umgehängter Pflicht, ohne neuen Room-Aufbau (RoomRewardRepository 40–46, LoadTaskHistory 90–114). Charakterisierung, keine Sollfestlegung.

### P-G · Ablaufdefinition und Laufzustand

- A. Beim Start liegt die Aufgabenart bereits vor (GraphFlowRuntime 49–54, CatalogDao 97, TaskEntityMapper 40–47). G1 fragt sie in derselben Transaktion erneut ab (RoomFlowGraphDefinitionRepository 27–28, FlowDefinitionDao 14–15). Die bekannte Art wie beim Öffnen und Speichern nutzen spart ein SELECT je Startversuch mit aktiver Aufgabe. FLOW- und Wurzelprüfung erhalten (LoadFlowGraph 25–28, SaveFlowGraph 41–46).
- B. Bei architecture-map.md 55, 105–108 den Snapshot von der Anzeige abgrenzen. G3 hält Ressourcenname und Grenze beim Start fest. Der Monitor liest aktuellen Aufgaben- und Ressourcennamen, aber den eingefrorenen Starttext (FlowRunDao 34–37, 60–62, 113–121). Für neue Starts gilt die aktuelle Grenze (FlowCapacity 20–38).
- C. GraphFlowRuntimePersistenceTest 719–741 prüft erneute Zulassung nach Freigabe, GraphPersistenceContractTest 147–159 historische Werte. Vor Freigabe über K-G1 bei gleichen Schritt- und Ressourcen-IDs Aufgabe, Start und „Bank“ umbenennen und die Grenze auf zwei erhöhen (SaveFlowGraph 75–79, FlowCapacityEdit 26–35). Eine zuvor gesperrte Kandidaten-ID muss nun starten, eine weitere weiterhin CAPACITY_UNAVAILABLE melden. Im Monitor beide neuen Aufgaben- und Ressourcennamen, je Lauf alten bzw. neuen Starttext prüfen. Per SQL je Lauf alten bzw. neuen Ressourcennamen und Grenze 1 bzw. 2 erwarten. Trennt überschriebenen Snapshot, veraltete Anzeige und falsche Zulassung.

### P-S · Datenbank, Einstellungen und Änderungssignale

- A. Beim Zwischensatz liest RoomSetRest 34–40 die Vorgabe direkt aus forest_ui (AppContainer 101–107, UiPreferences 69–76). Danach gilt die gespeicherte Frist, auch bei verzögerter Übernahme (TimerSessionStarter 41–45, RoomTransactionRunner 108–110, TimerManager 197–202). Die Einstellung an den Anzeigestrom S15 zu koppeln oder beim Wiederanlauf erneut auszuwerten würde den Bezugszeitpunkt ändern. Keine weitere Änderung.
- B. Bei ADR-041 12–14 die seit 509d5d53 beschriebene aktuelle Vorgabe auf INHERIT eingrenzen. CUSTOM und OFF bleiben auch bei neu angelegten Schritten unabhängig (RestTimerPolicy 47–51, RestTimerPolicyTest 12–15).
- C. TodayActionIntegrationRobolectricTest 232–260, 624–643 öffnet mit CUSTOM erneut, 533–594 ändert einen Ersatzzähler erst nach Reset. Im ersten Aufbau mit INHERIT und echter UiPreferences wie in AppContainer 107 auf beiden Seiten der Wiederöffnung testen. Vor dem ersten Satz 25 s einstellen. Erst nach erneuter Verdrahtung (250) vor reconcile (256) auf 45 s wechseln. Nach reconcile bei festem Boot 7 dieselbe ID mit Ziel 125 000 ms und Sperre prüfen. Nach Reset und zweitem Satz neue ID mit Ziel 145 000 ms (elapsedRealtime 100 000). Trennt rückwirkende Änderung von eingefrorener Vorgabe.

### P-H · Lokaler Assistent

- A. SecretaryConversation 163–169, 198–205, 346–365 nutzt allein die Review im StateFlow als Korrekturkontext, auch bei geöffnetem Verlauf (SecretaryComposeHostView 96–97, 112–124). Solange ein Altvorschlag vorne steht, erzeugt jeder weitere Entwurfsauftrag eine eigene ID mit Revision 0 (FormInterpreter 150–151, AgentDao 34–35). Die jüngste Vorschau direkt zu übernehmen würde den Bezug der nächsten Antwort ändern. Keine weitere Änderung.
- B. Bei assistant.md 9–11 die seit d5398278 bestehende Grenze verdeutlichen. Erst nach Entscheidung über den älteren Vorschlag wird die nachrückende Vorschau zum Kontext für Korrekturen. Der Nachrichtentext kann bereits vorher zur Prüfung auffordern (AssistantReview 57–62, SecretaryComposeHostView 119–134, 180).
- C. SecretaryViewModelRobolectricTest 151–183 prüft den Altvorschlag mit Textantwort. In einer Variante von 275–325 vor openHost() zusätzlich seedStoredCreateProposal() (668–676) aufrufen. Nach „Yoga täglich und lösche Alt“ zwei PENDING in Room, sichtbar nur proposal-1. Neue ID aus database.agent().proposals() festhalten. Nach reject("proposal-1") dieselbe neue ID mit Revision 0, nach „Abends“ Revision 1, weiterhin insgesamt zwei Vorschlagszeilen und nur „Alt“ im Katalog. Das trennt vorzeitigen Wechsel, verlorenen Entwurf und versehentliche Neuanlage. Signierte Geräteprobe bleibt erforderlich.

### P-V · Verwaltung und gemeinsame Listen

- A. Beim Zurücksetzen in SORT mit Wochentag und Slotfilter berechnet V1 erst den Plan ohne Wochentag mit altem Slot, dann über T2 den Plan ohne beides (TaskManagementViewModel 92–94, 123–125, 257–263, T2 62–70, TaskManagementUiState 53–59, 112–118). Eine gemeinsame Ableitung spart eine Plansortierung und eine Sicherung von all_tasks_filter. Sichtbarkeit des Zwischenstands offen.
- B. Bei architecture-map.md 200–201 die Reichweite von „zurücksetzen“ unterscheiden. Dieselbe Ressource löscht in Heute/Alle Suche und Sortiervorgabe, behält den lokalen Wochentag. In SORT bleibt es genau umgekehrt (TaskListControls 136, TaskManagementComposeControls 228–234, TaskListFilter 51–54, TaskManagementPresentationState 59–60). V10 71 berechnet direkt den Endstand.
- C. PresentationStateRobolectricTest 1427–1432 prüft nur den Wochentag, UiComponentRobolectricTest 461–491 übergeht den neutralen Knopf. Mit getrennten Handles wie 1608–1611 zweimal von SORT, Donnerstag, MORNING, „Gym“, order=false ausgehen. T1 in ALL ohne Ausführungen mit drei täglichen Vorlagen Gym morgens, Gym abends, Büro abends. Nach Verwaltungsreset und Neubindung beide Gym, weekday=0, order=false. Nach neutralem Listenknopf alle drei, weekday=4, order=null (TaskListScope 7–8). Beide Male Slotfilter leer, ALL.priorityFor(order) erst false, im zweiten Fall true. Das trennt verlorene Suche, falschen Sortierrückfall und lokale Rücksetzung.

### P-F · Start, Navigation und Optionen

- A. Auch bei TASK_LIST löst jeder zugestellte Downloadfortschritt render() einschließlich Fußleiste und ggf. neuem Fokusmodell aus (OptionsViewModel 253–259, 359–363, MainActivity 291–308, 383–387, DashboardRenderer 353–355). Nur OPTIONS bindet optionsState (110–121). Bei den übrigen Zielen genügt für diese Meldungen, den Stand nachzuführen und den Host weiter zu bedienen. Keine Zahl der Zustellungen unterstellen (LegacyStateFlowBinder 11–12).
- B. K-I1 hat zwei Wege zur Neuanlage. Header/Widget verbraucht das flüchtige Editorziel vor startActivity (AppShellViewModel 36, 59–64, MainActivity 342–351, 439–441), Optionen quittieren den speicherbaren Auftrag danach (OptionsView 161–163, OptionsViewModel 151–152, 392–395, OptionsRequestSavedStateAdapter 45–50, OptionsRequestHost 51–53). Nur E3 übergibt TASK_ID (TaskEditorRequestHost 30–33, FlowSetupActivity 31–32). Ein Verweis bei architecture-map.md 171, 179, 198 schützt diese unterschiedlichen Wiederanlaufgrenzen.
- C. OptionsViewModelTest 153–168 endet am Auftrag. FlowProductEditorInstrumentationTest 149, 164, 177–178 prüft Typwahl, Verwaltung und Direktstart mit ID. In OptionsActivityRecreationRobolectricTest 32–58 bei TASK_LIST hinter dem offenen Fehler gezielt openFlowSetupSelected einreihen. Bis zum Abbruch nach recreate kein Start, dann genau ein Intent an FlowSetupActivity ohne TASK_ID, leere Warteschlange und nach erneuter Neuanlage kein zweiter Start. Das erkennt an den sichtbaren Tab gebundene Hostarbeit und falsches Ziel. Synthetische Warteschlange, kein Prozess- oder Gerätenachweis.

### P-E · Aufgaben- und Schritteditor

- A. TaskSheet 154–158 und TaskEditorStateReducer 207–217 bestimmen die zulässigen Wochentage des Blatts doppelt. Eine Ableitung aus dem Entwurf genügt für Detail und Zelle. Sie ist keine allgemeine Schrittregel. Bei Aufgabe Do/Fr setzt „feste Tage“ aus ALWAYS im Bestand Do, bei Neuanlage und im Tagesdialog Mo (Reducer 106–121, EditorStepState 104–107, TodayStepDialogs 120–131). Unterschied erhalten, gewünschte Angleichung offen.
- B. Bei architecture-map.md 130–146 die Reichweite der gemeinsamen Felder abgrenzen. Neuanlage und Heute übernehmen bei sichtbarem Rhythmus alle sieben Schaltflächen (TaskEditorComposeSteps 204–208, 213–224, 336–344, StepEditorComposeHostView 118–131). Nur das Blatt sperrt fremde Tage. Die Auswahl bleibt dabei unabhängig von der Sperre (TaskEditorComposeScreen 104–119, TaskEditorComposePages 461–467). Ein Wechsel der Aufgabentage ändert keine Schrittmaske (Reducer 285–286).
- C. TaskEditorSheetTest 79–89 prüft die Erstwahl im Blatt, EditorStepChangeTest 62–70 nur die freie Wahl. Im JVM-Aufbau 15–28 dieselbe gültige Vorlage mit ALWAYS und Aufgabentagen Do/Fr einmal mit und einmal ohne taskId auf feste Tage stellen. Schrittmaske 8 bzw. 1, je zwei Termine bei einem Slot, Wochensumme 1 bzw. 0, beide liefern Effect.SAVE (TaskWeek 32–59, TaskEditorStateReducer 144, 156–159, TaskEditorValidator 41–44, StepEditorValidator 8–17). Das erkennt eine pauschale Einschränkung wie auch ihren Wegfall. TaskEditorComposeInstrumentationTest 102–120 bleibt für die Geste nötig.

### P-I · Ablaufeditor

- A. Bei Überbuchung öffnet I7 dieselbe Zuordnung über zwei Verzweigungen. Im Fehlerzweig entstehen lokal drei publish-Aufrufe, nach Ablehnung im Fachbefehl vier einschließlich Auftragsfreigabe (FlowEditorViewModel 131–142, 253–266, 323–333, 355, 370–374). Ein gemeinsam gebildeter Zustand aus Seite, Formular und Fehler spart Zwischenstände beim Sichern. EditorCheckpointWriter 22–45 bündelt nur noch wartende Aufträge. Bei ungewissem Ausgang Schlüssel behalten.
- B. Bei architecture-map.md 171–172 fehlt, warum dieselbe Meldung vor oder im Schreibversuch auftritt. Der Entwurf summiert gegen den geladenen Grenzwert, SaveFlowGraph gegen den aktuellen einer unveränderten Ressource (FlowEditorDraft 173–183, FlowCapacityEdit 20–33, SaveFlowGraph 99–109). Der Dialog zeigt weiterhin Entwurfswerte (I7 133–142).
- C. FlowEditorViewModelTest 299–306 prüft Ablehnung und Formulartyp ohne Zuordnungsschlüssel, FlowEditorPersistenceViewModelTest 174–189 einen simulierten Namenskonflikt. In zwei Room-Fällen über I10 mit load(null) zwei Zuordnungen 1+2 am selben Schritt zur selben vorher gespeicherten Ressource anlegen. Die Ressource im Editor nicht bestätigen. Grenze 2 schon beim Öffnen bzw. erst danach von 3 auf 2 gesenkt. Null bzw. ein Gateway-Speicheraufruf, keine neue Aufgabe. Nach Checkpoint und Besitzerwechsel jeweils Seite 2, Fehler und Schlüssel der zweiten Zuordnung mit Menge 2, kein automatischer Auftrag. Auf 1 korrigieren, einmal speichern, genau ein Ablauf mit beiden Zuordnungen. Erfasst falschen Schlüssel und irrtümliche Wiederholung.

### P-O · Laufübersicht und Wecken

- A. Heute und Monitor übergeben auch einsammelbare Läufe an O6 (TodayViewModel 585, FlowRunsViewModel 90–93). FlowRunSummary 82–93 hat die Mindestfrist bereits ermittelt. Bei null spart Überspringen in FlowDeadlineScheduler 28–36 die Schrittsuche auf dem Hauptthread. Sonst alle Zweigfristen behalten, auch neben ausführbaren Schritten.
- B. flow-sheet-chain-vessels.md 17–21, 30–40 verbindet Langdruck und Wecken nur indirekt. Auch im Monitor bleibt die abgelaufene Schlusswartezeit neben dem Sammelhinweis editierbar (FlowRunCard 44–71). Erfolgreiches Verlängern nimmt dem Lauf die Sammelbereitschaft. War Sammeln die einzige Aktion des Blatts, verschwindet es bis zur erneuten Aktivierung (FlowGraphRun 84–88, 124–136, FlowGraphExecution 168–188, LoadGraphFlowSheets 181–207).
- C. FlowChainStripViewTest 103–119 endet beim erneuten Countdown, FlowDeadlineIntegrationTest 94–107 sammelt sofort. Im zweiten Aufbau READY → AdjustFlowWait derselben Warte-ID auf now+1000 → altes CollectFlow. Nach 999 ms Blatt verborgen, 0 XP und weiterhin ein Weckruf, nach 1 ms zweiter Weckruf, erneut READY und 0 XP. Erst jetzt einmal auszahlen, erneutes Verstellen bleibt wirkungslos (GraphFlowRuntime 132–155, FlowGraphExecution 139). Trennt veraltetes Sammeln von verlorener Wiederaktivierung. Gerätegesten und echte WorkManager-Prüfung erhalten (TodayInteractionInstrumentationTest 351 ff., FlowDeadlineProductScenario 95–149).

### P-Q · Tageszustand und Aktionen

- A. Beim neuen TodayViewModel ist die wiederhergestellte Tagesende-Anfrage vor der Übersicht verfügbar (150–172, 581–586, T2 84–86, 103–106). TodayDialogHost 50–71, 129–137 wertet einen fehlenden ALL-Eintrag wie „kein Aufschub“ und lässt das geöffnete Fenster auch nach dem Laden unverändert. Bei einem von zwei auf morgen gelegten Schritten fehlt dann der Fortsetzungshinweis (DashboardProjection 52–59, 85–89, strings.xml 10, 550). Textwahl am geladenen Ziel erspart die falsche Vorentscheidung. Verhalten bei Ladefehler oder entfallenem Ziel offen.
- B. Bei architecture-map.md 136–143 Anfrage und Entwurf abgrenzen. Q3 sichert Ziel und Tag (TodayRequestSavedStateAdapter 27–39, 54–62). Auch Abbrechen quittiert die ID (TodayDialogHost 134–137, 153–155, TodayViewModel 248, 331–332). Nur Bestätigen startet endForToday mit erneuter Prüfung von Tag und Aufschub in der Transaktion. Bei Teilaufschub bleibt die Ausführung offen (TodayViewModel 245–247, 411–415, OccurrenceCompletionService 167–200). Der Text steuert die Buchung nicht.
- C. StepEditorHostRobolectricTest 144–174 behält dasselbe ViewModel, TodayActionIntegrationRobolectricTest 1285–1308 öffnet erst nach Bestätigung neu. Im Hostaufbau 187–196, 261–274, 300–307 mit zwei offenen Schritten, einem auf morgen, RequestEndDay sichern (TodayPlacementRoomTest 563–588 ohne Ergebnis aus 574). Neues ViewModel mit demselben SavedStateHandle, ManualExecutor einmal vor, einmal nach Hoststart abarbeiten. Bei gleicher ID und hasDeferredSteps in ALL danach Fenstertext vergleichen (früh geladen continue, spät message). Bestätigen, ManualExecutor erneut leeren. Erster Schritt jetzt übersprungen (isSkippedStep), zweiter weiter auf morgen, Ziel in TODAY verschwunden, in ALL erhalten (TaskResumption 30–34, TodayQueue 250–260). Queue leer, Vorkommen OPEN, ohne Ertrag keine Buchung.

### P-L · Tagesansicht und Kartenvergleich

- A. Nach „weitere“ blendet die native Karte außerhalb des Umordnens beim erneuten Binden alle Schritte jenseits des festen Limits aus und bei der Messung wieder ein (TodayOverviewView 245, FocusCardView 175, FocusStepListLayout 164–173, 244–247, 296–312). expandedAll schon beim Binden wie beim Messen berücksichtigen spart die Sichtbarkeitswechsel. Ein sichtbares Flackern ist nicht belegt.
- B. Bei architecture-map.md 194–200 fehlt der lokale Aufklappzustand. Beim Schließen bleibt die native Detailkarte samt „weitere“ und Erledigt-Gruppe für dieselbe Ausführung erhalten (TodayOverviewView 227–245, FocusStepListLayout 87–94, 182–207). Die einzelne Compose-Vergleichskarte nimmt TaskSteps aus der Komposition (TaskCardComparisonActivity 293–300, TaskCardPrototype 106–112, 233–242, 256–269). Gewünschte Angleichung offen.
- C. TaskCardPrototypeInstrumentationTest 48–58 prüft Auswahl und Fingerabdruck. Je frisch nativ und Compose mit routine und Limit ONE (CardPrototypeSession 108, 185–188, 248–252, UiPreferences 65–66) „9 weitere“ und Erledigt öffnen, „Fenster schließen“ und „✓   Zähne putzen“ prüfen. Über den Vergleichsschalter die Karte zu- und wieder aufklappen, jeweils auf den gezeichneten Zustand warten (TaskCardComparisonActivity 181–183, TaskCardComparisonInstrumentationTest 274–279). Nach Scrollen nativ „Fenster schließen“ über a11y_today_step_row und „✓   Zähne putzen“ als sichtbaren Text in doneDetails prüfen (FocusStepRowView 79, 437–438, FocusStepListLayout 193–197). In Compose erneut „9 weitere“ und geschlossene Erledigt-Gruppe erwarten. Fingerabdruck beide Male unverändert. API 37 mit Animationen bleibt erforderlich.

### P-X · Gestaltung und Bildvergleiche

- A. Wechselt bei gleicher Dichte und aufgelöster Geometrie nur die Ringfarbe, invalidiert WoodGrainView.setInk bereits alle Streifen (73–77, 169–172, 197–198). ComposeGrainBridge 349–360 bindet trotzdem Anker und Masken neu. Bei bereits vorliegenden Konturen entfallen durch reinen Tintenwechsel Kopien und Schlüsselbildung vor dem Gleichheitstest (View 83–89, 208–224, 257–267, RenderRequest 60–73). Maskenänderungen weiter binden, Zeitgewinn ungemessen.
- B. compose-task-card-prototype.md 184–185 trennt card.grain.bind und Worker korrekt. Der Bind betrifft auch die Tagesliste (tagesliste-compose.md 15, 21). Ein unveränderter Buildzähler sagt nichts über UI-Kopien oder tatsächlich gezeichnete Farbe.
- C. ComposeGrainBridgeRobolectricTest 156–179 bei festem Tick um LIGHT → DARK → LIGHT ergänzen. Im nativen Grafikmodus (X9 31–34) nach settle und isGeometryReady nur das Maserungskind auf jeweils frischem transparentem Bitmap zeichnen. Bei identischen Masken und Ankern gleiche, nichtleere Alphafläche, andere RGB-Werte am stärksten gedeckten Pixel und exaktes Ausgangsbild nach Rückkehr verlangen, Buildzahl konstant (DayPalette 35, 88–89, 110–111). So fällt eingefrorene Tinte trotz grünem Zähler auf.

### P-AA · App-Build und Geräteprüfungen

- A. DiagnosticProbeInstrumentation 25–34 und DiagnosticFixtures 28–39, 94, 121 pflegen dieselbe Freigabe für Testziel und ranchu/goldfish. Ein gemeinsames Prädikat nur mit Paket und Hardware im androidTest-Code spart die zweite Liste, ohne die signierte Probe an Room/WorkManager zu binden (Probe 49–55). Schutz am Schreibort und unabhängige Hostprüfung erhalten.
- B. ADR-038 55–61, 77–85 und teststrategie.md 113 lassen den Rollenwechsel von .test offen. Regulär ist .test das Ziel von .test.test, signiert der Helfer für das Basispaket (app/build.gradle.kts 65–78, 132–135, verify-instrumentation-identity.sh 17–24, verify.yml 425–430). Das erklärt, warum nur getTargetContext() für die Freigabe zählt.
- C. test_diagnostic_lifecycle.py 28–34 prüft nur den Host. Ein Wegfall der Java-Paketprüfung bliebe auf den normalen API-37-Pfaden grün, da der signierte Aufruf keinen Token setzt (diagnostic_probe.py 41–50). Im regulären androidTest ohne Datenzugriff die Freigabe mit .test/ranchu und .test/goldfish bestätigen, mit Basispaket/ranchu, .test.test/ranchu oder .test/anderer Hardware ablehnen. Bei Ablehnung keine Fixture-Schreibzugriffe. Ein isolierter Prädikatstest belegt die Einbindung am Schreibort noch nicht. Native Diagnose, signierte Upgrades und physische Diagnose samt Pixel-Sichtprüfung bleiben separat.

### P-CI · Infrastruktur

- A. Bei Release ist full und damit quality Pflicht (change_scope.py 45–59). Auch bei übernommenem PR-Nachweis verlangt das Android-Gate grünes quality, nur die Einzeljobs entfallen (verification_gate.py 86–98). Im Paketjob ist damit die Alternative reuse neben quality wirkungslos (verify.yml 269–280, 292–303, 318–324). Beide grünen Gates direkt verlangen spart eine zweite Reuse-Regel.
- B. Unter e530f4c6 entfiel quality selbst bei Wiederverwendung. Schon 074a3ad2 führt das Aggregat auch dann aus. Die Unterscheidung zwischen übernommenen Einzelprüfungen und erneut laufenden Gates erklärt die Main-Ergebnisse bei releasing.md 129–135. always() bei übersprungenen Jobs bleibt eigenständig.
- C. Gegenprobe am Bedingungstext (verify.yml 322–323). Die schließende Klammer hinter den Gate-Vergleich verschoben erhält alle drei Teiltexte aus test_workflow_contract.py 343–345, erlaubt aber bei Reuse trotz rotem Android-Gate das Paket. test_verification_gate.py 50–77 prüft nur bis zum Gate. Für releasewirksamen Main-Push mit gültigem PR-Beleg, übersprungenen Einzeljobs und grünem quality allein das Gate-Ergebnis wechseln. Nur bei Erfolg darf package starten. Kein zusätzlicher Gerätelauf, beide signierten Upgradequellen bleiben nachgelagert.

### P-DO · Dokumentation und Arbeitsunterlagen

- A. README 72–91 und teststrategie.md 99–113 pflegen dieselben lokalen Profile, CI-Aufteilung und Test-ID. Beim Einstieg genügen Standardbefehl und Verweis auf „Lokal prüfen“ (check-changes.sh 21–48, verify.yml 114–139, 196).
- B. „Signierte Upgradepflicht“ in README 55–56 springt direkt zu ADR-037 82–89 und übergeht dessen historischen Hinweis 3. Dort steht noch editor-ui/Policy 2. Wie architecture/README 4, 8, 44 direkt zu releasing.md 77–96 verweisen. Aktuell Policy 5, Editor-Produktdatei full (change_scope.py 13–15, test_change_scope.py 52–60).
- C. test_workflow_contract.py 238–241, 580 schützt Host-/Build-Aufrufe und Soak-Kennung, test_verification_gate.py 17–31, 50–58 setzt grünes verification-policy voraus. Ändert sich nur verify.yml 115 von docs auf host, erreicht ein reiner Doku-PR das grüne Gate ohne die Python-Vertragstests aus check-changes.sh 36–38 (verification_gate.py 48–49, 83–102). Am tatsächlichen Policy-Schritt Bedingung samt Aufruf prüfen. Genau einmal --profile docs bei docs ohne Reuse, sonst dort nie. Entfall oder falsche Bedingung müssen bereits im Hosttest des Workflow-PR scheitern. API 37 mit Animationen, Neuinstallation und beide signierten Upgradequellen bei Verschiedenheit beibehalten.

## 3 · Inventurbereiche und Gesamtsystem

### Android-App · 794

- A. Der Chatknopf nimmt die aufgeklappte Ausführung auch aus ALL, ersatzweise die erste aus Heute. Senden und Retry übergeben nur die aktuelle Auswahl. Der freie Prompt setzt „Im Fokus“ nur bei gleichem Schlüssel in der frisch vorbereiteten Tagesfolge, das Widget nimmt deren Spitze. Ein gemeinsamer Fokus würde eine verborgene Ausführung verlieren oder eine Auswahl erfinden. Bei null die zweite Schleife auslassen spart einen Durchlauf je freiem Prompt. Bei gesetztem Schlüssel auch jenseits des begrenzten Auszugs weitersuchen (MainActivity 314–328, SecretaryScreenBinding 41–56, SecretaryConversation 156–162, AssistantPrompt 81–94, AgendaSelection 29–39).
- B. Bei architecture-map.md 176, 182, 194–200 „Aufgabe öffnen“ als Navigationsziel vom Modellkontext abgrenzen. T2 109–118 bevorzugt TODAY beim Öffnen, auch wenn ALL gewählt war. Direkte Tagesantworten verwenden keine Fokuszeile (BundledAssistant 68–72, AssistantPrompt 120–133).
- C. PresentationStateRobolectricTest 1601–1629 beginnt am Öffnen, SecretaryHostActionsRobolectricTest 32–48 ersetzt die Bindung. In einem Room-Fall zwei gleichnamige Ausführungen A sichtbar, B nur ALL. Ohne Review am echten Binding nacheinander B, keine, A wählen. Per onOpenTask Knopf-ID B/A/A, an das Inferenzdoppel übergebener selectedKey B/null/A, freier Prompt ohne/ohne/mit Fokuszeile, Widget-ID stets A. Chat mit Ausführungsschlüssel, Widget mit roher Ausführungs-ID prüfen (WidgetDashboardMapper 37–41). Den Prompt im agent-Paket mit dem jeweiligen AssistantDay prüfen. So fallen Titelabgleich und implizite Erstauswahl getrennt auf. API 37 mit Animationen, Launcher, signierte Offline- und Upgradeproben bleiben.

### Fachlogik · 220

- A. TaskSchedule.slots 58–61 erstellt je Aufruf Liste und Hülle. DueDatePlanner 22–23, 50–52 hält sie schon fest. OccurrencePlanner 79–84 baut bei COLLAPSE aus demselben Planstand erneut die Liste (MaterializeDueOccurrences 103–107, 130–140). Die erste Liste als Anfang der geordneten Vereinigung zu verwenden spart den zweiten Aufbau je Aufgabe. Frühere Plätze aus dem Übertrag müssen angehängt bleiben.
- B. Bei architecture-map.md 159–160 den Platzwechsel mit dem Übertrag verknüpfen. DefinitionOrder 47–53 löscht den Planplatz. Offene Arbeit kann dort erneut erscheinen, ohne einen weiteren Termin zu verbrauchen oder neue Pflichten zu erzeugen (TaskCalendar 64–68, OccurrenceRollover 61–78, OccurrencePlanner 86–90, 107–113).
- C. DuePlanningTest 17–64 prüft feste Plätze, UseCaseRobolectricTest 608–630 Übertrag ohne Fälligkeit. JVM-Gegenfall mit COLLAPSE, N_TIMES Rest 1, nextDueOn heute. Gestern offene Morgenausführung (sortOrder 7, nicht gehalten) mit einem unerledigten Schritt. Heute nur Abend mit derselben täglich geltenden Vorlage. Alter Morgen MISSED, neuer Morgen mit Herkunft und Rang 7, Abend mit frischem Schritt und Planrang 1. Nur Abend erhält beide neuen Pflichten, count=1, danach Rest 0. Das erkennt verlorene Altplätze und versehentliche Doppelzählung trotz gleicher Schrittzahl.

### Drei deckungsgleiche Bereiche · 51

Für Tagesansicht und Listen (42 einschließlich T1), Assistent (5) und Messung (4) gelten jeweils A/B/C aus P-Y, P-N und P-B. Die Bereiche umfassen dieselben Dateien wie ihre Gruppen.

### Infrastruktur · 60

- A. Der lokale Parser-Test scripts/benchmark/test_compare_task_card.py 15–31, 80–94 fällt durch die getrennten Pfadlisten. change_scope.py 102–119, 134–146 ergibt allein full mit Release, check-changes.sh 36–40 führt ihn selbst bei full nie aus. Eine konsistente Zuordnung von Hosttest und Aufruf vermeidet unnötige Releasevorbereitung.
- B. releasing.md 64–73 grenzt reine Hosttests aus und fasst PR-Prüfungen im Gate zusammen. Den Parser prüft allein card-benchmark.yml 4–15, 42–45. verify.yml 71–80, 305–316 und reuse_pr_verification.py 110–124, 159–170 sehen nur Verify.
- C. Isoliert Originalklassifizierer, validate und EvidenceApi(1) im Speicher geprüft. Bei nur diesem Pfad alle vier Verify-Stufen grün und Reuse möglich ohne Parserbeleg, rotes quality-host stoppt. Gegenfall nur diesen Parser scheitern lassen, Fehler getrennt am Benchmarkjob und Verify nachverfolgen. Kontrollpfad test_release_tool.py host/kein Release, eigener Mischdiff mit gradle/wrapper/gradle-wrapper.properties full/Release (test_change_scope.py 24–36, 75–93). Keine Aussage über tatsächlichen Merge.

### Dokumentation · 69

- A. Die Inhaltsprüfungen in check-assistant-apk.py 18–27 und BundledModel 44–80 betreffen Paket und private Altdatei. Erstere erkennt keine fehlerhafte Altkopie. Cachetreffer lesen kein Asset, passende Altkopien werden verschoben. Keine weitere Änderung.
- B. releasing.md 293–297 nennt den zusätzlichen Platz beim ersten Aufruf pauschal. Für Updates aus produktziele.md 54, 60–62 genügt der Verweis auf assistant.md 34–44. Bei passender Kopie entfällt die zweite Modelldatei, beim Inhaltswechsel bleibt die alte bis zum Erfolg (BundledModel 55–80, 122–131).
- C. Die signierte Modellprobe läuft vor der Deinstallation, die Upgradeprobe startet separat (run-upgrade-test.sh 88–115, test_upgrade_runner.py 117–131). BundledModelTest 199–247 prüft zwei unpassende oder eine passende Altkopie. Mit den vier Testbytes (34–35) unter beiden LEGACY-Namen zuerst SECOND, danach FIRST ablegen und FIRST anfordern. Jede Assetöffnung muss scheitern, danach korrekter Cacheinhalt und beide Altnamen weg. Ein Abbruch der Suche nach dem ersten fehlgeschlagenen Inhaltsvergleich bliebe bisher grün. API 37 und beide signierten Pfade bleiben Pflicht.

### Arbeitsunterlagen · 8

- A. Beim Wechsel 343df5a3 → dc7bb86c ersetzt der Diff für 3ae/3af die gesamte STATUS-Zeile 12 (1.851 Zeichen mit 31 Integrationen). Die Gruppen von 3ad/3ae stehen auch in 82–88. Den laufenden Eintrag von den abgeschlossenen Belegen trennen und dort nur auf die Kontrolle verweisen. So bleiben Branch, Basis, Lauf und UTC-Start einzeln prüfbar (README 13–14).
- B. IMPLEMENTATION 8 verlangt die Kennzeichnung vor dem Entfernen. Nur README 11 nennt „AutoSecretary Refactor FINAL“. Bei der Kennzeichnung direkt auf die Wiederaufnahmeregel verweisen. Nach Entfernen aller acht Dateien muss der PR selbst Kennung und Belege tragen.
- C. Der frische Pilot prüft den Einstieg über vorhandenen Status (ANALYSIS 3, STATUS 8). Gegenprobe mit zwei Remote-Ständen ohne Arbeitsdateien auf main, jeweils identischer FINAL-Kennung. Bestätigter Squash auf main verhindert Neustart, geschlossen ohne Merge beweist keinen Abschluss. Bei offenem PR mit Lösch-Diff und laufender CI vorhandene Arbeit bewahren und keinen zweiten PR eröffnen (README 11–14, IMPLEMENTATION 5–8).

### Wurzel · 10

- A. .gitignore 3–4 schließt mit build/ bereits app/build/ ein. Die zweite Regel ist entbehrlich. Der lokale Vorabcheck übernimmt die Git-Ausschlüsse direkt (check-changes.sh 29, change_scope.py 191–194).
- B. README 72 nennt unversionierte Dateien. Präziser wäre „neue, von Git nicht ignorierte Dateien“. So erklärt sich, warum die APK aus README 68–69 das Prüfprofil nicht ändert, eine neue Java-Quelldatei dagegen schon.
- C. In test_change_scope.py 179–201 erzwingt bereits die geänderte TodayCoordinator.java das volle Profil. Isolierte Gegenprobe am Originaltest 179–184 mit simuliertem Git blieb auch ohne Erfassung neuer Dateien grün. Bei geändertem README und neuer app/src/main/java/New.java kippt das Ergebnis dann von full mit Release auf docs ohne Release. Im vorhandenen Git-Test die echte .gitignore mit einchecken und nur README ändern. Mit neuer app/build/outputs/apk/debug/app-debug.apk weiterhin docs, erst mit neuer Java-Datei full und Release verlangen.

### Gesamtsystem · 1.212

- A. Der offene DELETE in scenario.json 718–728, 1176–1187 kommt ohne definition aus. Die Aufzeichnung 0.2.226/delete.json 1 und der heutige Testschreiber setzen explizit null. AgentJsonCodec 28–40, 53–61 liest beides. Den unabhängigen Sollwert nicht aus dem Seed ableiten (upgrade_scenario.py 27–29, 54). Für die Verhaltensprobe genügt die bereits migrierte DB, ohne dritte JSON-Kopie oder Modellstart.
- B. releasing.md 88–100 mit assistant.md 11 verbinden. Die signierte Neuinstallation erzeugt eine neue Vorschau, die Upgradeprobe vergleicht Zeilen (UpgradePersistenceProbe 118–128, 237–297). Bytegleicher Erhalt belegt keine Lesbarkeit. Ein ungültiger Altvorschlag bleibt als erstes PENDING gespeichert und verschwindet aus der Anzeige (AgentDao 34–35, SecretaryConversation 346–376).
- C. SecretaryViewModelRobolectricTest 516–566 verwendet aktuelle Room-Tabellen, CurrentUpgradeSmokeRoomTest 657–667 erzeugt seinen UPDATE neu. Dort in verifyOn für Schema 36 nach dem Zeilenvergleich bei pass 1 (74–138) per SecretaryViewModel am echten Room-Store öffnen. smoke-proposal sichtbar, Fingerabdruck vom aktuellen current-smoke-task verschieden. Nach Laden und nach jeder Bestätigung den Worker abwarten. Dieselbe ID erneut über SecretaryConversation.confirm bestätigen, Fehler „Der Vorschlag ist nicht mehr offen.“ erwarten. Nach beiden Schritten genau eine zusätzliche Systemnachricht, STALE, kein AGENT_PROPOSAL-Beleg, Aufgabe im Katalog und current-smoke-open in frisch geladener TodayQueue (SecretaryConversation 259–296, 318–334, ApplyAgentTaskChangeSet 44–73). Eine zusätzliche Pflichtprüfung has("definition") beim DELETE träfe nur die synthetische Variante der beiden Eingaben. Kein realer Upgradefehler behauptet. API 37 mit Animationen, signierte Offline-Neuinstallation sowie Upgrades ab 0.2.226/36 und letztem stabilem Offline-Release (gleich einmal), resume/retry bleiben Pflicht.


## V2-Nachtrag am integrierten `main` `fcfbd988502fe96aa83e32b77adc2f7c3067fcd0`

Y6 ist als Blattplanung mit Entwurf B dokumentiert: ein lokaler Ein-Pass-Projektionsschritt, der unveränderte `FlowRunSummary`-Werte wiederverwendet; `FlowCountdown`, `FlowWaitUiModel`, Reward-Ledger, Room, Timer/Wake und angrenzende Runs-/Compose-Projektionen bleiben getrennt. Vor Umsetzung ist die Elternverantwortung für die Reihenfolge von `TodayViewModel.publishContent()` und `publishRewards()` unabhängig zu entscheiden. Der Race-Fall „älterer Dashboard-Read nach neuerer Reward-/UI-Veröffentlichung“ gehört nicht in Y6 selbst.

Y10 bleibt als eigenständige Modul-/Test-Fixture-Einheit abgegrenzt. `:today-core` kompiliert Java 17, exportiert `:core-domain` als API und veröffentlicht `FocusTaskFixtures` ausschließlich als Test-Fixture für `app`. Die Gegenprüfung fand keine Nutzerwirkung, aber mögliche Informationsverluste der Fixture-Rekonstruktion; konkrete Consumer sowie Build-/Fixture-Nachweise sind offen. Keine heutige Klassengrenze darf aus Y10 allein in Produktionscode verschoben werden.