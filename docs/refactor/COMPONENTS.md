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
