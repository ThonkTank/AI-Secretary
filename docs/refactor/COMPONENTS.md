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

## T Aufgabenliste (OPEN)

T1 · today-core/src/main/java/de/thonktank/autosecretary/presentation/tasklist/TaskListProjection.java (1–127). Eingänge aus TodayUiModel und TaskExecutions, Abnehmer u. a. TodayOverviewView und TaskListDrop.

- A. Cache und Kalenderzusammenführung plausibel. Z. 33 zählt per zusätzlichem Durchlauf über Schlüssel. Ohne belegten Engpass beibehalten.
- B. Architekturkarte, Featurepfade und #633 erklären die typisierte Projektion. #666 betrifft die isolierte Vorschau und den Vergleich.
- C. DashboardProjectionTest 85–137 schützt u. a. Reihenfolge und Cache. TaskListProjectionTest unter app/src/test prüft Filter und Vorlagen ohne Android-Import. Zuordnung zu today-core und Abdeckung von taskCount bei ALL prüfen. Statische Sichtung, keine Testausführung.

T2 · app/src/main/java/de/thonktank/autosecretary/presentation/tasklist/TaskListStateOwner.java. Auswahl, Ansicht, Sortierung und Filter.
- A. Z. 62–76 normalisiert ACTIVE beim Wechsel auf aktive Aufgaben wiederholt. TaskListFilter.withStatus kopiert den Filter. Einmalige Normalisierung prüfen, kein gemessener Engpass.
- B. #642 und Architekturkarte erklären die geteilte Nutzung durch TodayViewModel und TaskManagementViewModel. Legacy-Wochentag vor Überschreiben des alten Checkpoints lesen.
- C. PresentationStateRobolectricTest 1368–1524 und 1601–1634 prüft unter anderem verzögertes Laden, Wiederherstellung und Auswahl. Statische Prüfung.

Gesamtkette einschließlich Laden, DB, Projektion, beider Darstellungen, Aktionen und Rückweg bleibt offen.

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

## 2 · Blattzuordnung ab ef146914a90baf32ff0a307b56dd246068c8c38a

Nur die Pfade am Anfang eines Blatts weisen Besitz zu. Ketten (K) und Nachbarn sind Querverweise. Klammern {a,b} bezeichnen Alternativen. Java-Klassen ohne Endung stehen für die gleichnamige .java-Datei. J steht für `java/de/thonktank/autosecretary` unter der angegebenen Quellgruppe.

### Y · today-core/ (42)

Relativ zu today-core/src gilt P = main/J/presentation, D = P/today, U = test/J, F = testFixtures/J. T1 oben besitzt TaskListProjection (1), T2 liegt in app.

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

**K-Y1 Listen und Verwaltung.** LoadTaskCatalog → TaskManagementViewModel.publishCatalog → Y2/Y1 → TaskManagementComposeScreen 63 oder DashboardRenderer 113,344 → T1. DashboardPresenter.loadOverview → LoadDashboard → Y3/Y5/Y6 → TodayViewModel 581–587 ergänzt Kalender und aktualisiert Flow-Fristen → T2/Y4 → Y9/Y8 und T1 → TodayOverviewView 114,164–176. Auswahl über Y7 und TodayViewModel.updateList zurück an T2, Verschieben der ganzen Karte an MoveTodayItem.

**K-Y2 Ausführen.** Y5 → Y8 → FocusStepRowView 350 → StepActionDispatch 15–49 → Y7 → TodayViewModel.reduce 187–199 verzweigt zu Schritt, Wiederholung oder Flow. Y6 → FlowChainStripView 120–145 kann direkt CollectFlow auslösen. Rückweg über DashboardInvalidationRouting, TodayContentReader und Tageskarten.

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
