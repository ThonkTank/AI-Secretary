# Architekturkarte

## Modulgrenzen

| Modul | Verantwortlich für | Abhängigkeiten im Projekt |
| --- | --- | --- |
| [core-domain](../../core-domain/build.gradle.kts) | Aufgabendefinitionen, Zeitplanung, Ausführungen, Ergebnisse, XP-Buchungen und Ablaufgraphen. Use Cases legen Transaktionsgrenzen fest und verwenden Repository-Ports. | Keine |
| [today-core](../../today-core/build.gradle.kts) | Projektionen, Aktionen und Zustandsübergänge für den Tagesblick. | core-domain |
| [assistant-runtime](../../assistant-runtime/src/main/cpp/CMakeLists.txt) | Lokale Inferenz mit JNI und einer festgeschriebenen llama.cpp-Version. Der App-Build stellt die geprüften Modellgewichte bereit. | Keine |
| [app](../../app/build.gradle.kts) | Room, Android-Einstiege, Kalender, Timer, Widget, Updater, Gesprächsspeicher sowie Views und Compose. `AppContainer` verdrahtet die Module und Plattformdienste. | core-domain, today-core, assistant-runtime |

Eine Aufgabe besitzt ihre Definition und ihren Zeitplan. Bei Fälligkeit entstehen konkrete Vorkommen mit eigenen Schritten und Ergebnissen. Ein gestarteter Ablauf erhält einen Snapshot seines Graphen. Änderungen an Vorlagen müssen vorhandene Ausführungen, Buchungen und Laufidentitäten erhalten.

## Today-Datenfluss

Schrittaktionen wie Erfassen und Korrigieren folgen diesem Pfad.

```text
Today-Oberfläche → TodayAction → TodayViewModel → Use Case → Repository-Port → lokaler Adapter
  → DashboardPresenter / DashboardUiMapper → TodayScreenState → DashboardRenderer
```

Die Auswahl in der Übersicht öffnet das Detail anhand von Art und ID des Today-Eintrags.
Für die Schrittauswahl und das direkte Umsortieren in der Karte veröffentlicht der
`TodayCoordinator` den Zustand des Reducers. Beim Drop übergibt er dem ViewModel
einen Schreibauftrag mit Command-ID, Schritt-ID und Zielposition. Der Sortierdialog
übergibt beim Bestätigen die vollständige Reihenfolge der offenen Schritte. [Today-Aktionen und Persistenz](../implementation/today-placement-actions.md)

[MainActivity](../../app/src/main/java/de/thonktank/autosecretary/MainActivity.java) bindet
die Eingaben an das ViewModel und rendert den Screen State. Die Projektionen für Fokus,
Tagesfolge und Historie liegen im [Today-Kern](../../today-core/src/main/java/de/thonktank/autosecretary/presentation/today).
Der Widgetpfad verwendet seine [eigene Projektion](../../app/src/main/java/de/thonktank/autosecretary/widget).

[StepExecutionService](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/StepExecutionService.java)
führt Schritte aus und erfasst oder korrigiert Ergebnisse.
[OccurrenceCompletionService](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/OccurrenceCompletionService.java)
besitzt Abschluss, Ernte und Undo. [ADR-025](adr-025-mengenbasierte-schritt-rewards.md) hält die
Regeln für Mengen, XP und Tageswechsel fest. Die [Ablaufkandidaten und gemeinsamen Today-Blätter](adr-033-ablaufkandidaten-und-gemeinsame-today-blaetter.md)
trennen fällige Kandidaten vom nutzergestarteten Lauf. [ADR-036](adr-036-kachel-editor-und-parallele-ablaeufe.md)
beschreibt Kachelgraph und parallele Ausführung.

Der [Fachtest für den Tagesabschluss](../../core-domain/src/test/java/de/thonktank/autosecretary/CompletionInMemoryTest.java)
prüft Null-XP, Teilarbeit, Undo und den erneuten Planungslauf am Folgetag.
`./gradlew :core-domain:test --tests '*CompletionInMemoryTest.endDay*'` führt diese Fälle aus.

## Dialogzustand in Heute

Das Today-ViewModel delegiert beide Bearbeitungsdialoge an `TodayStepDialogs`. Der Besitzer
lädt den gewählten Schritt auf dem Worker und veröffentlicht genau einen typisierten Entwurf
im Screen State. Auf dem Hauptthread übernimmt er Lade- und Speicherergebnisse, solange sie
zur aktiven Sitzung gehören. Das Verlassen von Heute verwirft einen ausstehenden Ladevorgang.
Ein bereits offener Entwurf bleibt für die Rückkehr erhalten. Die Activity zeigt weitere
Today-Anfragen nach dem Schließen des sichtbaren Entwurfs. [Dialogbesitzer](../../app/src/main/java/de/thonktank/autosecretary/presentation/today/TodayStepDialogs.java) · [Screen State](../../app/src/main/java/de/thonktank/autosecretary/presentation/today/TodayScreenState.java) · [Activity](../../app/src/main/java/de/thonktank/autosecretary/MainActivity.java)

`SavedStateHandle` speichert den Entwurf unter `today.stepDialog`. Der Besitzer übernimmt
auch die früheren Schlüssel `today.stepNote` und `today.stepEdit`. Ein unterbrochener
Speicherversuch hinterlässt nach der Wiederherstellung einen editierbaren Entwurf, dessen
Speichern erneut bestätigt werden muss. `EditStepNote` und `EditStep` regeln Vorlagenbezug
und Fortschrittsschutz. [Notizvertrag](adr-039-schrittnotizen-ohne-trainingsassistent.md) · [Schrittbearbeitung](adr-040-schritte-direkt-bearbeiten.md)

## Featurepfade

Die Befehle starten im Repository-Stamm. Wähle den Test für das Verhalten, das sich ändern soll.

| Änderung | Zuständiger Code und Datenpfad | Gezielter Test |
| --- | --- | --- |
| Zwischen „Heute“ und „Alle“ wechseln und filtern | Die Shell wählt den Umfang, `AllTasksViewModel` besitzt die Filter. `TaskListProjection.rows` führt Tagesausführungen mit ihren Katalogplatzierungen zusammen. | `./gradlew :app:testInstrumentationUnitTest --tests "*AllTasksUiStateTest.allIncludesFutureTemplatesAndSortsByPriorityBeforeCatalogOrder"` · [Nativer Listenpfad](../../app/src/androidTest/java/de/thonktank/autosecretary/TaskListViewportTest.java) für Filter, Scrollposition, geöffnetes Blatt und Wischen bei 1.200 Aufgaben. |
| Countdown im offenen Aufgabenblatt | `TodayViewModel` veröffentlicht den Timerstand. `DashboardRenderer` aktualisiert das Detail. Tagesmodell, Katalog und Palette bestimmen, wann die Liste erneut gebunden wird. | `./gradlew :app:testInstrumentationUnitTest --tests '*DashboardCharacterizationTest.tenTimerTicksUpdateTheOpenStepWithoutRebuildingTheLargeList'` |
| Nachricht senden und Vorschlag übernehmen | `SecretaryViewModel` liest Gespräch und Katalog, `AgentJsonCodec` baut den Tageskontext. `BundledAssistant` erzeugt die Modellantwort mit llama.cpp auf dem Gerät. Bei Bestätigung führt `ApplyAgentTaskChangeSet` die Änderungen in der Gesprächstransaktion aus. | `./gradlew :app:testInstrumentationUnitTest --tests "*SecretaryViewModelRobolectricTest"` |
| Normalaufgabe anlegen oder bearbeiten | [TaskEditorViewModel](../../app/src/main/java/de/thonktank/autosecretary/TaskEditorViewModel.java) hält den Wizardzustand, `TaskEditorStateReducer` ändert den Entwurf. `SaveTaskConfiguration` speichert Aufgabe und Schrittvorlagen. | `./gradlew :app:testInstrumentationUnitTest --tests '*TaskEditorFeatureRobolectricTest.templateUpdateKeepsIdentityAndDoesNotMutateOpenSnapshot*'` |
| Ablauf bearbeiten oder wiederherstellen | `FlowSetupActivity` öffnet den Kacheleditor. [FlowEditorViewModel](../../app/src/main/kotlin/de/thonktank/autosecretary/FlowEditorViewModel.kt) und [FlowEditorSessionStore](../../app/src/main/kotlin/de/thonktank/autosecretary/FlowEditorSessionStore.kt) erhalten Formular und Undo. `SaveFlowGraph` speichert den Graphen samt Quittung für denselben Auftragsschlüssel. | `./gradlew :app:testInstrumentationUnitTest --tests '*FlowEditorHostRestorationTest' --tests '*FlowGraphEditorPersistenceTest'` |
| Aktion in Heute | [TodayViewModel](../../app/src/main/java/de/thonktank/autosecretary/presentation/today/TodayViewModel.java) leitet die `TodayAction` an den Use Case. `TodayCoordinator` und `TodayReducer` besitzen Auswahl und laufende Umsortierung. | `./gradlew :app:testInstrumentationUnitTest --tests '*TodayActionIntegrationRobolectricTest'` |
| Schritt erfassen, abschließen oder rückgängig machen | [StepExecutionService](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/StepExecutionService.java) erfasst und korrigiert Ergebnisse. [OccurrenceCompletionService](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/OccurrenceCompletionService.java) verbucht Abschluss, Ernte und Undo. | `./gradlew :core-domain:test --tests '*TodayStepExecutionTest' --tests '*CompletionInMemoryTest'` |
| Aufgaben im Katalog laden | [LoadTaskCatalog](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/LoadTaskCatalog.java) liest Aufgaben, Vorlagen und Zeitplatzierungen in einer Transaktion. `AllTasksViewModel` stellt das Ergebnis für „Alles“ bereit. | `./gradlew :app:testInstrumentationUnitTest --tests '*UseCaseRobolectricTest.editorCatalogAndTodayReadTheSameCanonicalSchedule*'` |
| Gefilterte Room-Abfragen mit vielen IDs | [RoomIdQueries](../../app/src/main/java/de/thonktank/autosecretary/data/local/RoomIdQueries.java) teilt die ID-Liste für die Room-Adapter in SQLite-kompatible Gruppen. Der Dashboardtest prüft Zuordnung, Reihenfolge und Abfragezahl bei 0, 999, 1.000 und 2.001 Schritten. | `./gradlew :app:testInstrumentationUnitTest --tests '*UseCaseRobolectricTest.dashboardReadsRepetitionsAcrossSqliteBindBoundaries*'` |
| Widget-Aktion ausführen | `TaskActionReceiver` nimmt die Aktion entgegen. `TaskActionHandler` löst sie für die übergebene Ausführungs- oder Schritt-ID aus. Die Widget-Projektion liest das aktualisierte Dashboard. | `./gradlew :app:testInstrumentationUnitTest --tests '*WidgetPresenterTest'` prüft die Präsentation. |
| Kalendereinträge anzeigen | `CalendarRepository` liest den Android-Provider mit der gewählten Berechtigung und Tagesgrenze. Ein ContentObserver meldet Änderungen. | `./gradlew :app:testInstrumentationUnitTest --tests '*CalendarIntegrationRobolectricTest'` |
| App aktualisieren | Das Releasewerkzeug bindet Paket, Signatur und Kandidat. Der Updater prüft den Download und übergibt die APK an den Systeminstaller. | [Signierte Upgradeprüfung](../releasing.md) |

Auf einem angeschlossenen Android-Testgerät prüfen diese beiden Klassen den Weg vom Typwähler über Speichern und Bearbeiten aus „Alles“ sowie das Laden von 1.200 Katalogeinträgen mit drei SELECTs.

```bash
./gradlew :app:connectedInstrumentationAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=de.thonktank.autosecretary.FlowProductEditorInstrumentationTest,de.thonktank.autosecretary.TaskCatalogScaleTest
```

## Zustandsbesitz der Oberflächen

| Zustand | Owner |
| --- | --- |
| Today-Fokus, Tagesfolge und Historie | `TodayUiModel` als Projektion |
| Laufender Today-Reorder | `TodayCoordinator`; bestätigte Positionsänderungen werden transaktional gespeichert |
| Wiederholungsentwurf, Timer, Rewards und Hostanfragen in Heute | `TodayScreenState` im `TodayViewModel` |
| Notiz- oder Schrittentwurf in Heute | `TodayStepDialogs` besitzt die Sitzung und veröffentlicht den Entwurf im `TodayScreenState` |
| Navigation auf oberster Ebene und globale Palette | `AppShellViewModel` |
| Alles-Filter, Modus, Karten und Filterbereich | `AllTasksViewModel` |
| Alles-Dropdown, Swap-Auswahl und aktiver Drag | `AllTasksComposeScreen` |
| Aufgabenentwurf, Wizardnavigation, Feedback und Prompt | `EditorUiState` im `TaskEditorViewModel` |
| Blattform, Clip, Transformation und lokale Anker | `LeafSurface` |

Der [Compose-Aufgabeneditor](adr-022-compose-presentation.md) erhält den veröffentlichten
Editorzustand über seinen Host. [ADR-026](adr-026-today-und-shell-state-owner.md) beschreibt
die Zuständigkeiten von Today und App-Shell. Die
[Frontend-Modernisierung](frontend-modernization-progress.md) dokumentiert die umgesetzten
Umstellungen und ihre Prüfungen.

## Persistenz

- Die aktuelle Schemaversion steht in
  [DatabaseContract](../../app/src/main/java/de/thonktank/autosecretary/DatabaseContract.java).
  [DatabaseMigrations](../../app/src/main/java/de/thonktank/autosecretary/data/local/DatabaseMigrations.java)
  registriert die Migrationsschritte.
- [AppDatabase](../../app/src/main/java/de/thonktank/autosecretary/AppDatabase.java) deklariert
  Entities und DAOs. Die [Ports der Domain](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/repository)
  und [ApplicationUseCaseComposition](../../app/src/main/java/de/thonktank/autosecretary/ApplicationUseCaseComposition.java)
  zeigen die Fachgrenzen und die konkrete Verdrahtung von Use Cases, Room- und SQL-Adaptern.
- Die [Transaktionsgrenze](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/transaction/TransactionRunner.java)
  ist ein eigener Port. Mehrere zusammengehörige Schreibschritte teilen sich diese Grenze.
  Schritt-Reorder ändert beispielsweise nur die betroffenen Positionen innerhalb einer Transaktion.
- [ADR-035](adr-035-physische-migrationshistorie-und-upgrade-fixtures.md) dokumentiert reale
  Datenhistorien und Fixtures. [ADR-037](adr-037-risikobasierte-verifikation-und-aktuelles-upgrade.md)
  regelt die Prüfauswahl und signierte Upgrades.

## Prüfungen und Nachweise

Die [Teststrategie](phase-7-teststrategie.md) beschreibt Architektur-, Golden-,
Accessibility- und Migrationstests. Die [risikobasierte Prüfauswahl](adr-037-risikobasierte-verifikation-und-aktuelles-upgrade.md)
bestimmt den Nachweis je Änderung. Produktreleases benötigen einen aktuellen signierten
In-place-Smoke. Im vollständigen Profil kommen die historischen Upgrades mit demselben
Kandidaten hinzu. Die [Release-Anleitung](../releasing.md) beschreibt die Durchführung.

Messwerte, freigegebene visuelle Referenzen und phasenweise Abnahmen stehen im
[Architekturindex](README.md#referenzen-und-abgeschlossene-nachweise).
