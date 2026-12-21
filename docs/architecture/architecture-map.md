# Architekturkarte

## Einstieg nach Aufgabe

- Ändern: [Featurepfade](#featurepfade) · [Schreibgrenzen](#änderungsrechte-und-hintergrundarbeit) · [Zustandsbesitzer](#zustandsbesitz-der-oberflächen).
- Umbauen: [Soll](#sollarchitektur) · [Offene Umbauten](https://github.com/ThonkTank/AI-Secretary/issues/485).
- Verträge: [Produkt](../produktziele.md) · [Tests](teststrategie.md) · [Release](../releasing.md) · [ADR/Historie](README.md).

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

Die Navigation öffnet die Aufgabenliste über ein einziges Ziel `TASK_LIST`.
[TaskListStateOwner](../../app/src/main/java/de/thonktank/autosecretary/presentation/tasklist/TaskListStateOwner.java)
veröffentlicht den Umfang „Heute“ oder „Alle“ zusammen mit dem geöffneten Blatt in
`TodayUiModel`. Zeilen, Menü und Gesten verwenden diesen Stand. Beim Wechsel bleibt
die Liste eingebaut und stellt die Scrollposition des jeweiligen Umfangs wieder her.
Ohne explizite Sortierung gilt in „Heute“ die Tagesfolge und in „Alle“ die Priorität.
[Wechsel und Menü](../../app/src/test/java/de/thonktank/autosecretary/DashboardCharacterizationTest.java) ·
[Großer Katalog und Chat](../../app/src/androidTest/java/de/thonktank/autosecretary/TaskListViewportTest.java)

Fokusblatt und Liste nutzen Android-Views,
Verwaltung und Editoren nutzen Compose, das Widget nutzt RemoteViews. Ein Wechsel der
Darstellungstechnik braucht einen konkreten Anlass am betroffenen Bedienpfad. Der jeweilige
Zustandsbesitzer liefert weiterhin Aktionen und Bildschirmzustand. Für Umbauten gelten die
[visuellen und nativen Nachweise](teststrategie.md).

Die Liste verwendet Art und ID der Ausführung auch beim Öffnen aus dem Chat. In der
Tagesreihenfolge verschiebt ein Drop diese Ausführung. In der Prioritätsreihenfolge
verschiebt er die Definition mit ihren Platzierungen innerhalb derselben Priorität.
Der View hält Scrollposition, angehobene Zeile und Drop-Vorschau. [Listenprojektion](../../today-core/src/main/java/de/thonktank/autosecretary/presentation/tasklist/TaskListProjection.java) · [Drop-Vertrag](../../app/src/main/java/de/thonktank/autosecretary/presentation/tasklist/TaskListDrop.java)

[TaskListCatalog](../../today-core/src/main/java/de/thonktank/autosecretary/presentation/tasklist/TaskListCatalog.java)
filtert den Katalog für Heute, Alle und Verwaltung gemeinsam. Die Zuordnung einer
Ausführung zu einer Karte braucht Aufgabe und Tagesabschnitt. Die Priorität gilt
weiterhin je Aufgabe, auch wenn ihre Ausführung noch im früheren Abschnitt liegt.
Ein neuer Katalogstand oder geänderte Filter ersetzen die Auswahl. Das Aufklappen
einer Karte und ein Wechsel der Listenreihenfolge behalten sie bei. Der Wochentag
schränkt ausschließlich die Sortieransicht der Verwaltung ein.
[Auswahl und Wiederverwendung](../../today-core/src/test/java/de/thonktank/autosecretary/presentation/management/TaskManagementUiStateTest.java)

[TaskExecutions](../../today-core/src/main/java/de/thonktank/autosecretary/presentation/today/TaskExecutions.java)
ordnet jeder Ausführung über Art und ID einmal pro Tagesstand ihre Position zu.
„Alle“ ersetzt teilweise zurückgestellte Einträge an derselben Position und hängt
weitere Ausführungen in ihrer bisherigen Reihenfolge an. Nur Einträge der Tagesfolge
lassen sich in der Tagesreihenfolge verschieben. Für die Datumsangabe zählt jede
Ausführung je Umfang vor dem Filtern einmal. Liste, Menü und Blattauswahl verwenden
dieselbe Fassung, auch nach einem Wechsel von Suche oder Sortierung.
[Reihenfolge und Auswahl](../../today-core/src/test/java/de/thonktank/autosecretary/DashboardProjectionTest.java)

[DashboardProjection](../../today-core/src/main/java/de/thonktank/autosecretary/presentation/today/DashboardProjection.java)
liefert Kopfzeile und Detail je Ausführung. Bei teilweise zurückgestellten Schritten
entstehen beide Fassungen gemeinsam. Nur beim Ergänzen dieser einen Ausführung
braucht die Projektion einen Index der bereits formatierten Schritte. Eine Auswahl
klappt das Detail an seiner Position auf. Die eigenständige Hülle `FocusTaskView`
dient nur noch als Testaufbau für Komponenten und Bildvergleiche.

[TodayUiModel.OpenTask](../../today-core/src/main/java/de/thonktank/autosecretary/presentation/today/TodayUiModel.java)
leitet den [Kartenkopf](../../today-core/src/main/java/de/thonktank/autosecretary/presentation/today/TimelineTaskUiModel.java)
aus dem Detail der jeweiligen Liste ab. Der Kopf übernimmt Aktionsziel, XP und sichtbaren
Fortschritt. Er führt keine zweite Schrittliste. Ein verschobener Anzeigeabschnitt ändert
das ursprüngliche Ziel nicht. Ausgeblendete Zeilen brauchen nur Titel, Abschnitt und
Wiederherstellungsziel. In „Alle“ bleibt die vollständige Ausführung verfügbar.

Die Teilernte im Blatt kann bereits möglich sein, während der Kopf noch offene Schritte
zeigt. Eine Aufgabe ohne Schritte ist direkt abschließbar. Bei Abläufen führt ein Wisch
die einzige Aktion aus, auch wenn nur das Einsammeln in der Laufleiste übrig ist.
Bei mehreren Aktionen öffnet er das Blatt. Im bereits offenen Blatt entfällt dieser Wisch.
[TaskHeaderActions](../../app/src/main/java/de/thonktank/autosecretary/ui/today/TaskHeaderActions.java)
bindet Beschriftung und Ausführung für Wischen, Bedienungshilfen und Menü.
Das Menü findet sein Ziel über den Ausführungsschlüssel und den aktuellen Katalogfilter,
auch außerhalb des sichtbaren Ausschnitts. Der Compose-Versuch verwendet dieselbe Bindung.
[Teilernte und Ablaufaktionen](../../app/src/test/java/de/thonktank/autosecretary/DashboardRewardProjectionTest.java)

`TaskListProjection` erzeugt die Zeilen für Darstellung und Gesten. Ausführungen
tragen ihr Verschieberecht, Vorlagen ihre Katalogplatzierung. Kalendertermine
erscheinen nur in der ungefilterten Tagesreihenfolge von „Heute“, jeweils vor
dem ersten passenden oder späteren Tagesabschnitt. Die manuelle Reihenfolge
bleibt dabei erhalten. Eine neue Auswahl behält Zeilen und Positionsindex bei.
Kalenderänderungen ersetzen die Zeilen nur dort, wo Termine sichtbar sind.
[Kalender und manuelle Reihenfolge](../../today-core/src/test/java/de/thonktank/autosecretary/DashboardProjectionTest.java) ·
[Auswahl bei 1.200 Einträgen](../../app/src/test/java/de/thonktank/autosecretary/DashboardCharacterizationTest.java)
und [Scrollanker und Positionsindex](../../app/src/test/java/de/thonktank/autosecretary/ui/today/ViewportColumnTest.java)

Die Verwaltung verwendet dieselben Zeilen für Darstellung, Gesten und
Bedienungshilfen. Ein Suchtreffer behält seine Position unter allen Schritten
der Vorlage. Beim Umsortieren einer Zeitplatzierung zählen die sichtbaren Nachbarn
im selben Abschnitt. [Verschieberegeln](../../app/src/test/kotlin/de/thonktank/autosecretary/presentation/management/TaskManagementComposeDispatcherTest.kt)

Beim Wiederherstellen hat `task_list_scope_all` Vorrang. Fehlt der Schlüssel,
übernimmt die Liste vor dem ersten Datenabruf die frühere Auswahl aus
`shell_navigation` oder beim Start in einem anderen Bereich aus `shell_task_list`.
Erst die geladenen Ausführungen entscheiden, ob das gespeicherte Blatt noch existiert.
Filter und Sortierung lassen sich weiterhin aus dem alten Verwaltungsstand lesen. Der Schlüssel
`today_selected_item` benennt weiterhin die geöffnete Ausführung. Der Android-Registry-Schlüssel
der umbenannten Verwaltung bleibt erhalten, damit ausstehende Bestätigungen und ihre
Anfragennummer wiedergefunden werden. [Prozesswiederherstellung](../../app/src/test/java/de/thonktank/autosecretary/UiComponentRobolectricTest.java)

Heute, Verwaltung, Aufgabeneditor und Optionen halten ihre offenen Dialoge und Systemanfragen
jeweils im Bildschirmzustand. [PendingRequests](../../app/src/main/java/de/thonktank/autosecretary/presentation/PendingRequests.java)
behält ihre Reihenfolge. Eine Bestätigung ersetzt ihr Menü am selben Platz. Gleiche Arbeit
wird beim Einreihen zusammengefasst, die Quittung gilt nur für die konkrete ID. Was als
gleiche Arbeit zählt und welche Antwort eine Aktion auslösen darf, entscheidet der jeweilige Screen.

[SavedRequests](../../app/src/main/java/de/thonktank/autosecretary/presentation/SavedRequests.java)
schreibt die Liste nur bei Änderungen ins `SavedStateHandle`. Die Adapter behalten die bisherigen
Schlüssel, ID-Präfixe und Nutzdaten. Beim Wiederherstellen wird eine höhere offene Nummer
sofort gesichert. Auch nach Quittierung und erneutem Prozessstart kann eine verspätete
Antwort dadurch keine neue Anfrage mit derselben Nummer treffen.
[Wiederherstellungsfälle](../../app/src/test/java/de/thonktank/autosecretary/PresentationStateRobolectricTest.java)

## Today-Datenfluss

Die [Verdrahtung](../../app/src/main/java/de/thonktank/autosecretary/ApplicationUseCaseComposition.java)
trennt die Schreibrechte innerhalb derselben Room-Datenbank. Ein Abschluss oder Undo
verwendet für Ausführung, Konten und Buchungen weiterhin eine gemeinsame Transaktion.
Ein Fehler beim letzten Schreibzugriff rollt auch die vorherigen Änderungen zurück.
[Überlauf und erneuter Abschluss](../../app/src/test/java/de/thonktank/autosecretary/XpComboRobolectricTest.java)

| Auftrag | Fachlicher Zugriff |
| --- | --- |
| Aufgabe bearbeiten, Schritt ergänzen oder umsortieren | `OccurrenceReader` liest den letzten geplanten Termin oder die betroffene Ausführung. |
| Tag planen und Ausführung fortschreiben | [OccurrenceRepository](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/repository/OccurrenceRepository.java) legt auch die ursprünglichen Terminverpflichtungen an. |
| Abschluss, Korrektur und Undo | `RewardAccounting` bucht über [RewardRepository](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/repository/RewardRepository.java) und löst die zugehörigen Termine auf oder öffnet sie wieder. Aufrufer lesen Salden über `RewardReader`. |
| Komboverfall | `ComboDecayRepository` gleicht offene Termine und Tagesbelege ab und speichert Abzüge und Kontostände. |
| Schritt übertragen | [StepRewardTransfer](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/repository/StepRewardTransfer.java) darf nur die Kontozuordnung und die wirksame Ausführung der Schrittbuchungen ändern. |

`CurrentDayPreparation` besitzt app-weit die Reihenfolge Vortagsabrechnung → Materialisierung →
Komboverfall → Flow-Aktivierung → Wakeup. Vortagsabrechnung (einschließlich Kandidatenauswahl)
und irreversible Materialisierung verwenden dieselbe Room-Schreibtransaktion; Fortschritt kann
nicht dazwischen committed werden. Der Planungstag wird innerhalb der Grenze geprüft; bei
Datumswechsel bereitet sie den neuen Tag mit begrenzten Wiederholungen vor. Timer werden erst
nach erfolgreichem Commit benachrichtigt; Verfall, Flow-Aktivierung und Wakeup bleiben außerhalb
dieser Schreibtransaktion. Today und Widget verwenden den vorbereiteten Tag für ihren Lesezyklus,
der Editor dieselbe Vorbereitung nach quittiertem Speichern. Explizit datierte
`LoadDashboard`-Abfragen bleiben lesend.

Für den Tageswechsel liest die Planung nur die IDs offener Ausführungen mit
Zurückstellungen. Diese bleiben auch nach dem Rückkehrdatum erhalten.
Beim Abschluss liest `OccurrenceCompletionService` die Schrittmarkierungen der
betroffenen Ausführung einmal. „Für heute beenden“ speichert neu übersprungene
Schritte zusammen mit der Teilernte in einer Transaktion. Eine Wiederholung lässt
vorhandene Markierungen unverändert.
[Abschluss, Rollback und Wiederanlauf](../../app/src/test/java/de/thonktank/autosecretary/TodayPlacementRoomTest.java)

Für die Vortagsabrechnung liefert Room ältere offene Ausführungen außerhalb von Abläufen,
wenn Buchungen am wirksamen Besitzer, Satzergebnisse oder Timer vorliegen. Jede Zeile
enthält auch den Schutz durch eine Zurückstellung der Ausführung oder eines Schritts.
Der Transaktionsbesitzer erfasst die Timer aller Kandidaten gemeinsam. Für ungeschützte
Ausführungen lädt die Abrechnung Aufgaben und Schrittsalden gebündelt. Bei `ACCUMULATE`
bleiben Rückstände mit aktiver Schrittbuchung am Planungstag offen. Erst für die übrigen
Kandidaten lädt sie Schritte und Ergebnisse.

[CompletionBatch](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/CompletionBatch.java)
verarbeitet alle Kandidaten in ihrer ursprünglichen Reihenfolge. Der manuelle Abschluss
verwendet denselben Pfad für eine Ausführung. Innerhalb der Schreibtransaktion lädt
`RewardAccounting.Batch` die beteiligten Konten und die Ursprünge fortgesetzter
Ausführungen in Gruppen. Die erste Kopfbuchung liest den Gesamtstand. Jede weitere
Buchung verwendet die bereits fortgeschriebenen XP und Kombopunkte. Die einzelnen
Buchungen und ihre Kennungen bleiben erhalten.

Für Tageswechsel, Abschluss, Ablauf und Undo schreibt
[Room](../../app/src/main/java/de/thonktank/autosecretary/data/local/OccurrenceDao.java)
am Vorkommen nur Zustand und Abschlussdatum. Der Abschluss einer Bedingung darf zusätzlich
Art und Herkunftsschlüssel auf die Bedingung umstellen. Undo öffnet dieselbe Ausführung
mit dieser Identität wieder. Platzierung und Rang bleiben bei beiden Vorgängen erhalten.

Erst nach den Abschlüssen erhält der `ScheduleProjector` je betroffener Aufgabe
den Offenstatus und das Datumspaar der letzten Ernte. Bei gleichem Abschlussdatum
zählt der spätere geplante Termin. Ablaufschritte zählen für beide Angaben nicht.
Room schreibt die fünf Abschlussfelder nur, wenn sich mindestens ein gespeicherter Wert
ändert. Undo und erneuter Abschluss einer täglichen Ausführung am selben Tag lösen so
keinen vollständigen Katalogread und keine Monitoraktualisierung für unveränderte Aufgaben aus.
Ausführung und Buchungen aktualisieren Heute und Widget weiterhin über ihre eigenen
Room-Änderungsmeldungen. [Schreibgrenze und Zustandsübergänge](../../app/src/test/java/de/thonktank/autosecretary/CompletionRoomTest.java)
prüfen auch Einmalaufgaben und Bedingungen. Der Planungsfortschritt bleibt unverändert.
Ein Fehler bis zum letzten Update rollt den gesamten
Durchlauf zurück. Beim Wiederholen beginnen die Berechnungen mit dem gespeicherten Stand.

Die Zahl der Leseabfragen wächst an den SQLite-Parametergrenzen. SQLite verarbeitet
weiterhin die zugehörigen Historien und Vorgängerketten. Die Zahl der Buchungen
wächst mit der tatsächlich abgerechneten Arbeit.
[Abfragegrenzen, Reihenfolge und Rollback](../../app/src/test/java/de/thonktank/autosecretary/UseCaseRobolectricTest.java)

Beim Rückgängigmachen von „Für heute beenden“ im Modus
`COLLAPSE` zählt jede offene Ausführung derselben Aufgabe im selben Tagesabschnitt,
einschließlich Ablaufschritten. [Abfrage- und Konflikttests](../../app/src/test/java/de/thonktank/autosecretary/UseCaseRobolectricTest.java)

`DashboardSelection` unterscheidet für die vollständige Liste zwischen erster Ausführung
und weiteren Rückständen. Für Verschieben, Widget und Assistent liest
[LoadTodayQueue](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/LoadTodayQueue.java)
zunächst nur die Felder für die Reihenfolge, die fortlaufenden Bedingungen und die
Ziele der Ablaufblätter. Bei `ACCUMULATE` liefert Room für diese Tagesfolge nur die
Kandidaten des ältesten offenen Tages je Aufgabe und Abschnitt. Bei Gleichstand
entscheiden Sortierwert und Java-ID-Reihenfolge. Beide Wege verwenden
`TodayQueue.AccumulatedSlots` für die älteste Ausführung pro Abschnitt und
`TodayQueue` für Platzierungen und Sichtbarkeit. Wird die erste Ausführung
ausgeblendet, rückt am selben Tag kein späterer Rückstand nach.
[Vergleich mit der vollständigen Liste](../../app/src/test/java/de/thonktank/autosecretary/TodayPlacementRoomTest.java)

[DayResumptions](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/today/DayResumptions.java)
wertet die gespeicherten Zurückstellungen je Lesestand oder Abschluss einmal für den
jeweiligen Tag aus. Art und ID trennen Vorkommen und Ablaufblätter. Am Rückkehrtag
ist ein verschobener Schritt wieder verfügbar. Übersprungene Schritte bleiben
ausgeblendet, verhindern aber allein keine Ernte. Der Abschluss liest dafür nur die
Schrittmarkierungen des betroffenen Vorkommens. Die Planung berücksichtigt weiterhin
auch zurückgekehrte Markierungen.

Die Tagesfolge liest offene Schritt-IDs nur für ausgewählte Vorkommen mit aktiven
Schrittmarkierungen. Ausgeblendete und als Ganzes zurückgestellte Vorkommen sowie
weitere Rückstände derselben Platzierung brauchen diese Abfrage nicht.
Für normale Schritte gilt dabei wie beim Zurückstellen selbst `ExecutionStepDao.IS_OPEN`.
Ein vollständig erfasster Satzplan zählt auch bei einem alten offenen Flag als erledigt.

Die Karten und die Tagesfolge verwenden dieselbe Art und ID (`TodayPlacement.key`).
Gespeicherte Positionen werden nach Rang und Schlüssel sortiert. Vor dem jeweils
nächsten Rang steht die Reihenfolge fest. Bei Ranggleichheit kommt der nächste
Eintrag vor den bisherigen, bei Lücken höchstens ans aktuelle Ende. Rückkehrer
folgen am Ende ihres Abschnitts. [Vergleich mit einzelnem Einfügen](../../core-domain/src/test/java/de/thonktank/autosecretary/domain/today/TodayQueueTest.java)

[TodayMove](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/today/TodayMove.java)
berechnet `drop`, `first` und `later` aus derselben unveränderlichen Auswahl.
Sichtbare Nachbarn bestimmen das Ziel, ausgeblendete und zurückgestellte Einträge
zählen beim Vergeben der Positionen mit. `MoveTodayItem` speichert die geänderten
Positionen als Liste und gegebenenfalls die Wiederaufnahme in derselben Transaktion.

Für den Assistenten liefert `agenda(day)` die sichtbare Tagesfolge. Das Widget erhält
über `focus(day)` die erste Karte, den nächsten Titel und die früheste Wartefrist
aller angezeigten Läufe, auch wenn gerade keine Karte sichtbar ist. `AgendaSelection`
lädt die Aufgabendetails und Schritte der ausgewählten Karten in derselben Transaktion.
Für das Widget braucht nur die erste Karte Schrittdetails. Die beiden kompakten
Abfragen lesen keine XP-, Buchungs- oder Kombodaten.

Für Verschiebungen, Widget und Assistent liefert Room je gestartetem Lauf die
verfügbaren Schritte und laufenden Wartezeiten in der gespeicherten Reihenfolge.
Ein vollständig erledigter Lauf liefert eine Sammelaktion. Wer nur auf eine freie
Kapazität wartet, hat noch keine Aktion. `FlowAgenda` behält die früheste Frist
auch ohne sichtbare Karte. Nur ausgewählte offene Angebote brauchen Menge und Notiz.
Der Titel stammt aus dem eingefrorenen Lauf. Kanten und vollständige Laufsnapshots
braucht die Tagesfolge dabei nicht.

Karten und Tagesfolge beziehen ihre Ablaufdaten über den lesenden
[FlowSheetReader](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/repository/FlowSheetReader.java).
Für beide wählt Room aktive Ablaufdefinitionen mit mindestens einem bis zum
angefragten Tag fälligen Startangebot oder einem aktiven Lauf aus. Eine laufende
Wartezeit bleibt auch ohne neues Startangebot relevant.
`dueCandidates(day)` liefert nur fällige Angebote aktiver Abläufe in der gespeicherten
Reihenfolge. Spätere Angebote bleiben in der Datenbank, auch bei derselben Aufgabe.
`LoadGraphFlowSheets` prüft die aktuellen Startschritte und die Kapazität. Die Belegung wird je benötigter Startressource summiert.
Auch ein ausgeblendeter aktiver Lauf belegt weiter Kapazität.
[Vergleich mit der Kartenansicht und 1.000 Folgeschritten](../../app/src/test/java/de/thonktank/autosecretary/GraphFlowRuntimePersistenceTest.java) ·
[Abfrageumfang und Tagesfolge](../../app/src/test/java/de/thonktank/autosecretary/TodayPlacementRoomTest.java)
und [Ablauffristen](../../app/src/test/java/de/thonktank/autosecretary/StepFlowRuntimeRobolectricTest.java)

`execute(day)` liest für „Heute“ und „Alle“ die Aufgaben der offenen und am angefragten Tag abgeschlossenen
Ausführungen sowie aktive Abläufe, fortlaufende Bedingungen und am Tag archivierte
Abschlüsse. Nur Karten ohne Ausführung brauchen die primäre Zeitplanplatzierung.
[DashboardSelection](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/DashboardSelection.java)
trennt die offenen Karten und Rückstände von der Tageshistorie, bevor Details geladen werden.
Nur offene Karten benötigen Schritte, Satzergebnisse, Gefäßsalden und Kombo-Konten.
Die Komboauswahl folgt den Konto-IDs der offenen Aufgaben, Schritte und Ablauf-Snapshots.
Ein übertragener Schritt kann ein Konto einer anderen Aufgabe verwenden.
Für Ablaufblätter kommen Platzierungen der beteiligten Aufgaben und Ressourcen
der sichtbaren Läufe und angefragten Startdefinitionen hinzu.
`LoadGraphFlowSheets` lädt die offenen Angebote über die Zuordnung zum eingefrorenen Lauf.
`LoadDashboard` liest die Ausführungen über `OccurrenceReader`. Beide Projektionen
lesen die Buchungssalden über `RewardReader` in derselben Transaktion. Für gewöhnliche Karten liefert
Room pro wirksamer Ausführung und Schritt eine Saldozeile. Buchungen ohne Schritt bilden
eine eigene Gruppe. Der letzte gesetzte Planwert folgt Buchungstag und ID, auch bei einer
Gegenbuchung. `RewardLedger.Display` zieht die Teilernte vom gesamten Gefäß ab, bevor es
die Anzeige auf den Ganzzahlbereich begrenzt. Gefilterte Karten teilen diese Werte.

Für die Historie summiert `RewardReader.historyXp` die signierten Kopfbuchungen je
wirksamer Ausführung einschließlich Teilernte und Gegenbuchungen. Erst die fertige Summe
wird für die Anzeige begrenzt. Room liest dafür die Buchungen der ausgewählten IDs
in Gruppen von höchstens 999. Die Arbeit in SQLite wächst mit diesen Buchungen,
die Zahl der zurückgegebenen Salden höchstens mit der Anzahl der Abschlüsse.
[DashboardRow](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/model/DashboardRow.java)
ordnet offene Karten und Historie nach denselben Kriterien. Ein archivierter Altbestand
ohne Ausführung behält seine Platzierung und erzeugt keine sichtbare Undo-Aktion.
Für reale Abschlüsse prüfen Anzeige und Schreibvorgang denselben Konfliktbereich
über `UndoQueueConflict`. Der Schreibvorgang prüft den dann aktuellen Stand erneut.
[Salden, Abfrageplan und 1.001 Abschlüsse](../../app/src/test/java/de/thonktank/autosecretary/StepExecutionReadTest.java)
· [Rückgängig nach Wiederöffnung](../../app/src/test/java/de/thonktank/autosecretary/TodayActionIntegrationRobolectricTest.java)

Nur unmittelbar abschließbare Ablaufangebote benötigen zusätzlich zum Saldo des Laufs
den eigenen Schrittsaldo. Die Vorschau verwendet dafür ausschließlich Gefäßbuchungen
beim wirksamen Besitzer. Bei einfachen Schritten zählt, ob noch ein Original ohne
Gegenbuchung vorliegt. Die [Room-Tests](../../app/src/test/java/de/thonktank/autosecretary/StepExecutionReadTest.java)
vergleichen beide Projektionen mit der geordneten Historie und prüfen Abfragepläne,
lange Korrekturfolgen und die SQLite-Parametergrenze.

Der [Aufgabenkalender](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/model/TaskCalendar.java)
enthält Rhythmus, Bezugsdatum, Grenzen, Restkontingent, nächsten Termin und Übertragsmodus.
Aufgabe und Ablauf verwenden denselben Kalender. Für die Tagesplanung liest
[PlanningCatalog](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/repository/PlanningCatalog.java)
die aktiven Kalender in Katalogreihenfolge und alle aktiven Platzierungen in zwei Abfragen.
Auch eine heute nicht fällige Aufgabe zählt für den Rang im Abschnitt. Room bestimmt die
aktiven IDs in SQLite. Titel, Notizen und Abschlussdaten bleiben bei diesen Abfragen in
der Datenbank. Die Datenmenge wächst mit den aktiven Kalendern und Platzierungen.

Der [Room-Adapter](../../app/src/main/java/de/thonktank/autosecretary/data/local/RoomCatalogRepository.java)
implementiert getrennte Katalogzugriffe. Der jeweilige Konstruktor legt die Rechte fest.
`TaskReader` liest gezielt einzelne Aufgaben, Gruppen von IDs und die Platzierungen
einer Aufgabe. `CatalogReader` ergänzt Bestandsabfragen für Verwaltung und Tagesansicht.
`CompletionCatalog` schreibt den Abschlussstand, `PlanningCatalog` den Planungsfortschritt.
`DefinitionCatalog` verwaltet Definitionen und fügt Platzierungen hinzu oder entfernt sie.
`ScheduleCatalog` verschiebt bestehende Platzierungen. Alle verwenden dieselbe Room-Transaktion
des jeweiligen Auftrags.

| Auftrag | Änderungen an der Aufgabenzeile |
| --- | --- |
| Planung | Nächster Termin und Restkontingent. Beim Archivieren einer verbrauchten Einzelaufgabe nur Archivstatus und nächster Termin. |
| Abschluss, Bedingung und Rückgängig | Archivstatus, Bedingungsstatus und Abschlusshistorie. Der Kalender bleibt erhalten. |
| Priorität, Katalogreihenfolge oder Ablaufname | Jeweils nur das betroffene Feld. Zum Ordnen liest Room ID, Priorität und Rang aller Aufgaben, einschließlich archivierter Einträge. |
| Definition bearbeiten | Titel, Notiz und geschätzte Dauer jeweils nur bei Änderung. Rhythmus, Grenzen, Restkontingent, nächster Termin, Frist und Übertragsmodus bilden eine gemeinsame Kalenderänderung. Das Bezugsdatum bleibt erhalten. |
| Nur Schritte oder Zeitplatzierungen ändern, unveränderten Entwurf bestätigen | Kein Update der Aufgabenzeile. Die Speicherquittung gehört zur selben Transaktion wie die Änderung. |

Die [Room-Tests](../../app/src/test/java/de/thonktank/autosecretary/UseCaseRobolectricTest.java)
prüfen den Rang mit 1.001 aktiven Aufgaben. SQLite-Trigger erkennen auch Schreibzugriffe,
die einen geschützten Wert unverändert zurückschreiben.

Bei der Tagesvorbereitung liest [OpenWork](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/model/OpenWork.java)
je Aufgabe und Abschnitt das früheste offene Datum und den höchsten Sortierwert.
Damit bleiben offene Einzelaufgaben aktiv, der Timerabgleich erkennt ältere Arbeit
und neue Einträge berücksichtigen auch frühere Platzierungen und Ablaufschritte.
In derselben Transaktion lädt Room die einzelnen Ausführungen für Terminkollisionen,
heutige Tagesabschlüsse und Überträge. Bei `COLLAPSE` können die jüngste offene
Ausführung und die jüngste Ausführung insgesamt verschieden sein. Unter gleich
datierten offenen Ausführungen entscheidet die Speicherreihenfolge.

`DueDatePlanner` zählt freie Termine je Aufgabe über alle
Tagesabschnitte. Belegte Termine verbrauchen kein Restkontingent. Die Planung merkt sich
Kollisionen, betroffene Abschnitte, Anzahl und nächsten Termin. Aus denselben Eingaben
kann sie die Termine in Kalenderreihenfolge erneut durchlaufen, ohne die gesamte Folge
zu speichern oder Room erneut zu fragen. Sie lädt Vorlagen gebündelt für fällige Aufgaben
und prüft bei fehlendem Bezugsdatum auch ohne neuen Termin auf Schrittintervalle.
[Terminkollisionen und Mengenbegrenzung](../../core-domain/src/test/java/de/thonktank/autosecretary/domain/usecase/DuePlanningTest.java)

`OccurrenceRollover` bestimmt je Aufgabe und Tagesabschnitt einmal, welche Ausführung
bestehen bleibt und welche als Übertragsquelle infrage kommt. Room liefert offene Schritte
mit ihren Satzergebnissen. Eine leere Schrittliste kennzeichnet eine Ausführung ohne Schritte.
Sind alle Schritte erledigt, entfällt die Quelle. Bei einer zurückgestellten Ausführung
braucht die Planung nur für neue Termine die Vorlagen-IDs und Positionen aller vorhandenen
Schritte, auch der erledigten.

Bei `ACCUMULATE` erstellt `OccurrencePlanner` pro Termin eine Ausführung. Bei `COLLAPSE`
bestimmt der erste passende Termin die Reihenfolge neuer Schritte je Abschnitt. Danach
erzeugt ein weiterer Durchlauf die Kombo-Verpflichtungen aller echten Termine für die
gemeinsame Ausführung. Überträge erzeugen keine neuen Verpflichtungen.

Eine Schreibgruppe umfasst mehrere Aufgaben in Katalogreihenfolge. Ab 512 Änderungen
beginnt mit dem nächsten Abschnitt, Termin oder Übertrag eine neue Gruppe. Eine einzelne
Ausführung mit ihren Schritten darf größer sein. Die Ausführung wird spätestens in
derselben Gruppe wie ihre Verpflichtungen gespeichert. Ob eine Einmalaufgabe offen
bleibt, entscheidet sich je Aufgabe unabhängig von der Gruppengrenze.

`MaterializeDueOccurrences` schreibt alle Gruppen und den Planungsfortschritt in
derselben Transaktion. Room markiert abgelaufene Ausführungen und archiviert verbrauchte
Einmalaufgaben jeweils gemeinsam. Vor der Archivierung erfasst die Transaktion die Timer
der betroffenen Aufgaben. Zuletzt setzt Room für Aufgaben und Abläufe mit identischem
`nextDueOn` und `remainingCount` nur diese beiden Felder zusammen. Pro Anweisung bleiben
neben den beiden Werten bis zu 997 IDs. Ein Fehler verwirft auch die vorherigen Gruppen.
[Abfrageumfang, Rangfolge und Rollback](../../app/src/test/java/de/thonktank/autosecretary/UseCaseRobolectricTest.java)

Pro Aufgabe, Startschritt und Abschnitt kann genau ein Ablaufangebot warten.
`FlowCandidatePlan` prüft bis zu 512 Startschlüssel zusammen gegen wartende Kandidaten
und alle bereits gestarteten Läufe. Der erste freie Termin gewinnt. Ein bereits wartendes
Angebot behält seinen Platz. Auch ausgelassene Starts zählen für den Planungsfortschritt.

Die Planung lädt bei Abläufen die Vorlagen ohne eingehende Kante. Fehlt das Bezugsdatum
für ein Intervall, erreicht auch ein betroffener Folgeschritt die Ankerprüfung.
Für Tageskarten, Verschieben, Widget und Assistent liest Room je angebotener Start-ID
die aktuelle Wurzel samt Wartezeit, prüft auf direkte Nachfolger und lädt die am Start
benötigten Kapazitätsbindungen. Mehrere Tagesabschnitte teilen sich diese Daten.
`LoadGraphFlowSheets` prüft die Aufgabe und die freie Kapazität, ohne etwas zu reservieren.
Eine verschobene Kachel mit neuer Vorgängerkante scheidet als Start aus.
Editor und tatsächlicher Start lesen weiterhin die vollständige Definition in ihrer
jeweiligen Transaktion. Erst der Start friert den Graphen ein und reserviert Ressourcen.
[Startauswahl und Abfragen](../../app/src/test/java/de/thonktank/autosecretary/GraphFlowRuntimePersistenceTest.java)

Tagesansicht und Monitor lesen über [FlowRunReader](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/repository/FlowRunReader.java)
dieselbe `FlowRunSummary`. Room wählt aktive Läufe mit ausgeführtem Start und
offener Aufgabe in Warteschlangenreihenfolge aus. Je 999 Lauf-IDs folgen zwei
Abfragen für Schrittzustände und Ressourcen. Der Aufgabentitel und die Ressourcennamen
sind aktuell, die Schritte und ihre Wartezeiten stammen aus dem eingefrorenen Lauf.
Für abgelaufene Wartezeiten genügt die Auskunft, ob ein direkter Nachfolger gehandelt
hat. Kantenlisten, Notizen und Trainingsvorgaben bleiben für diese Anzeige in Room.
[Vergleich mit der Ausführung über 1.000 Läufe](../../app/src/test/java/de/thonktank/autosecretary/data/local/GraphPersistenceContractTest.java)

[RoomFlowGraphRunRepository](../../app/src/main/java/de/thonktank/autosecretary/data/local/RoomFlowGraphRunRepository.java)
verwendet für eingefrorene Läufe den [FlowRunDao](../../app/src/main/java/de/thonktank/autosecretary/data/local/FlowRunDao.java)
in der Transaktion des Aufrufers. Lauf-ID, Quellschlüssel und Laufschritt führen direkt
zum Laufkopf. Die Reihenfolge der Köpfe bestimmt die Reihenfolge der fertigen Graphen.
Der Start speichert Schritte und Kanten gruppiert und übernimmt Name und Grenze jeder
Ressource beim Reservieren. Spätere Übergänge prüfen den erwarteten Vorzustand der
geänderten Schritte, Bindungen und des Laufkopfs. Ein Konflikt bricht die gemeinsame
Transaktion mit Angeboten und Buchung ab. Das Umsortieren ändert nur Rang und Zeitstempel
eines aktiven Laufs und lädt keinen Graphen.
[Speichervertrag und Rollback](../../app/src/test/java/de/thonktank/autosecretary/data/local/GraphPersistenceContractTest.java)

Beim Start übergibt Room den gerade eingefrorenen Lauf an `GraphFlowRuntime`.
Bei einer Folgeaktion liest der Dienst den Lauf über die Lauf-Schritt-ID. Beide Wege
und der letzte direkt erfasste Satz verwenden denselben Graphübergang. `FlowOccurrences`
ordnet jedem verfügbaren Laufschritt sein Angebot zu, behält erfasste Sätze und legt
fehlende Angebote aus dem eingefrorenen Schritt an. Die Auszahlung liefert die vorhandene
oder gerade erzeugte Buchung als Quittung.

Für die Aktivierung bindet `GraphFlowRuntime` einen Zeitpunkt in der Schreibtransaktion.
`activationCandidates` wählt Läufe mit fälligen Wartezeiten, Ressourcenwartenden,
bereits erfüllten Voraussetzungen eines blockierten Schritts oder fehlenden bzw.
mehrdeutigen Angeboten aus. Bei leerer Auswahl genügt eine Abfrage. Sonst lädt Room
Schritte, Kanten und Bindungen für jeweils bis zu 999 ausgewählte Lauf-IDs.
Die Fachlogik entscheidet in Warteschlangenreihenfolge über die Übergänge. Auch
ausgelassene Läufe belegen weiterhin Kapazität. Nur eine Freigabe kann eine weitere
Runde für frühere Wartende nötig machen. Später fällige Wartezeiten bleiben für
den nächsten Wecktermin gespeichert. Der Angebotsabgleich repariert fehlende
Angebote und bricht bei doppelten Angeboten die Transaktion ab.

Für fehlende Angebote reserviert `FlowExecutionAllocator` die Ausführungsnummern
gemeinsam. Pro Lauf zählen die gespeicherte Platzierung, der nächste Zähler und die
höchste historische Ausführungsnummer. Bereits belegte Quellschlüssel bleiben auch
bei abweichenden alten Nummern geschützt. Nur für Kollisionen werden Ersatznummern
gesucht. Pro Runde wird der Zähler jedes betroffenen Laufs einmal fortgeschrieben.
Die Vorkommen und ihre eingefrorenen Schritte folgen in derselben Transaktion in
Lauf- und Graphreihenfolge. Start, Reparatur und Einsammeln verwenden denselben
Reservierungsvertrag.
Die [Room-Tests](../../app/src/test/java/de/thonktank/autosecretary/GraphFlowRuntimePersistenceTest.java)
prüfen Abfragezahlen, Wiederanlauf, die SQLite-Parametergrenze und den Erhalt gespeicherter Platzierungen.

`FlowStepDemand` summiert alle Bindungen eines Schritts pro Ressource, auch bei
verschiedenen Freigabezeitpunkten. Der Editor prüft die Entwurfswerte. Beim Speichern
gelten die in der Transaktion aufgelösten Kapazitäten einschließlich der eigenen Änderungen.
Der Abgleich braucht höchstens eine Katalogabfrage für alle Bindungen.

In einem neuen Lauf kann zunächst nur der gewählte Start handeln. Tageskarten und
Verschiebeziele prüfen deshalb je angebotener Wurzel nur deren Bedarf gegen dieselbe
Kapazitätsregel wie die Ausführung. `FlowCapacity` zählt reservierte und aktive Einheiten
auch unsichtbarer Läufe. Die Vorschau erzeugt keine Lauf-IDs und reserviert nichts.
Nur eine Wurzel ohne Nachfolger mit fester Wartezeit null zeigt die sofortige Ernte.
Jedes Angebot behält seine eigene ID.
Der tatsächliche Start prüft die Belegung in seiner Schreibtransaktion erneut.
Start, Abschluss, Wartezeitänderung und Aktivierung lesen nur die Ressourcen der
betroffenen Läufe. Je Aktivierungsrunde sieht jeder Lauf die Freigaben und Reservierungen
seiner Vorgänger. Im Lauf bekommt ein Schritt alle benötigten Einheiten zusammen oder
bleibt wartend. Eine spätere Freigabe kann in der nächsten Runde einen früheren Lauf
entsperren. [Fachtests](../../core-domain/src/test/java/de/thonktank/autosecretary/FlowGraphExecutionTest.java)
und [Speichervertrag](../../app/src/test/java/de/thonktank/autosecretary/data/local/GraphPersistenceContractTest.java)

Ein Lauf lässt eine Aktion erst nach Abschluss aller direkten Vorgänger zu.
Für die Änderbarkeit einer abgelaufenen Wartezeit genügen daher die direkten
Nachfolger. Beim erneuten Verlängern bestimmt `FlowTileGraph.reachableIds` alle
betroffenen Schritte. Auch der Editor prüft beim Verschieben die verbleibenden
Verbindungen direkt und bezieht jede neu geschlossene Lücke in die nächste Prüfung ein.
[Graph und Verschieben](../../core-domain/src/test/java/de/thonktank/autosecretary/FlowTileGraphTest.java)

Schrittaktionen wie Erfassen und Korrigieren folgen diesem Pfad.

```text
Today-Oberfläche → TodayAction → TodayViewModel → Use Case → Repository-Port → lokaler Adapter
  → DashboardPresenter → DashboardProjection → TodayScreenState → DashboardRenderer
```

[TodayAction](../../today-core/src/main/java/de/thonktank/autosecretary/presentation/today/TodayAction.java)
beschreibt jede Eingabe als eigenen unveränderlichen Wert. Der Konstruktor prüft die
Eingabe. Das ViewModel verarbeitet sie seriell und prüft den aktuellen Zustand.
Bei einer Wartezeit bedeutet ein fehlender Wert, dass die Vorgabe gilt. Eine
ausdrücklich gewählte Null startet ohne Wartezeit. Eine Änderung der laufenden
Wartezeit nennt Lauf, Warte-ID und absoluten Zielzeitpunkt.
[Grenzfälle der Eingaben](../../today-core/src/test/java/de/thonktank/autosecretary/TodayActionTest.java)

Die Auswahl in der Übersicht öffnet das Detail anhand von Art und ID des Today-Eintrags.
Für die Schrittauswahl und das direkte Umsortieren in der Karte veröffentlicht der
`TodayCoordinator` den Zustand des Reducers. Drag-and-drop und barrierefreie Verschiebeaktionen
verwenden denselben Ablauf aus Beginn, Vorschau und Drop. Beim Drop übergibt der Coordinator
dem ViewModel einen Schreibauftrag mit Command-ID, Schritt-ID und Zielposition.
[Today-Aktionen und Persistenz](../implementation/today-placement-actions.md)

[MainActivity](../../app/src/main/java/de/thonktank/autosecretary/MainActivity.java) bindet
die Eingaben an das ViewModel und rendert den Screen State. Die Projektionen für Fokus,
Tagesfolge und Historie liegen im [Today-Kern](../../today-core/src/main/java/de/thonktank/autosecretary/presentation/today).
Der Widgetpfad verwendet seine [eigene Projektion](../../app/src/main/java/de/thonktank/autosecretary/widget).

Heute und Widget sammeln nach der Verteilung der Änderungsmeldungen jeweils einen
offenen [Aktualisierungsauftrag](../../app/src/main/kotlin/de/thonktank/autosecretary/presentation/observable/DayRefresh.kt).
Er enthält die Uhrdaten des jüngsten Impulses und behält jeden noch ausstehenden
Ladebedarf für Aufgaben und Kalender. So bleibt eine Datenbankänderung auch dann
wirksam, wenn gleich danach das Widget seine Größe ändert. Eine einzelne
Datenbankänderung lässt den gültigen Kalender in Heute bestehen.

Wenn die Vorbereitung beginnt, übernimmt sie den Auftrag. Spätere Änderungen
bilden den nächsten Auftrag. Die laufende Vorbereitung darf abschließen, ein
überholter Lesevorgang darf abbrechen. Fachbefehle und Widget-Quittungen
bleiben einzeln erhalten. [Test mit überlappenden Änderungen](../../app/src/test/kotlin/de/thonktank/autosecretary/presentation/observable/DayRefreshTest.kt)

Die Uhr liefert aus einem Zeitpunkt der gemeinsamen `MomentSource` auch das lokale Datum
und die Uhrzeit. `PresentationInvalidationSource` ergänzt fehlende Uhrdaten vor der
Widget-Vorbereitung einmal je Impuls. Vorbereitung, Palette und alle Widgetgrößen
verwenden dieselbe Aufnahme. `WidgetPresenter` wählt aus dem vollständigen Tageskalender
den nächsten Start ab der aktuellen Minute nach absoluter Zeit. Ein führender ganztägiger
Eintrag bleibt sichtbar. Die lokale Sortierung in Heute bleibt davon unabhängig.

[StepExecutionService](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/StepExecutionService.java)
führt Schritte aus und erfasst oder korrigiert Ergebnisse.
[OccurrenceCompletionService](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/OccurrenceCompletionService.java)
entscheidet über Abschluss, Ernte und Undo.

[DatedCommands](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/DatedCommands.java)
liest den lokalen Kalendertag nach Eintritt in die Schreibtransaktion einmal je Auftrag.
Bei einem Abschluss gilt er für Ausführung, XP, Kombo, Folgeangebote und eine sofortige
Ablaufernte. Beim Rückgängigmachen gilt derselbe Tag für Zulassung und Gegenbuchung.
Eine bestätigte Chat-Änderung verwendet ihn für alle neuen Aufgaben und Rhythmuswechsel.
Der nächste Auftrag liest den Tag neu, auch eine spätere manuelle Ablaufernte.
Wartefristen verwenden weiterhin Zeitstempel. Die Tagesvorbereitung prüft den Datumswechsel
weiterhin ausdrücklich vor der Planung.

[StepCompletion](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/StepCompletion.java)
schließt einen einzelnen Schritt innerhalb des laufenden Auftrags ab. Heute und der
Ablaufdienst verwenden den zurückgegebenen Schritt für den Graphübergang. Auch ein
Abschluss ohne XP kann den Graphen fortsetzen. Die [Room-Tests zum Tageswechsel](../../app/src/test/java/de/thonktank/autosecretary/GraphFlowRuntimePersistenceTest.java)
prüfen direkte Abschlüsse, letzte Sätze und die spätere Ernte.

Für einen einzelnen Schritt liest Room am wirksamen Vorkommen entweder das letzte
aktive Original oder den vorzeichenbehafteten XP- und Kombosaldo mit dem letzten
gespeicherten Planwert. Der Schrittindex begrenzt beide Abfragen auf die Buchungen
dieses Schritts. Die Menge seiner eigenen Korrekturen bleibt für den Aufwand relevant.
`RewardPolicy` verwendet denselben `RewardLedger.StepBalance` für Einzelbuchung,
Sammelabschluss und Ablaufvorschau. Zum automatischen Nullabschluss prüft der
Schrittdienst erst auf offene Schritte und nur beim letzten Abschluss die rohe
Gefäßsumme der Ausführung vor Abzug der Teilernten.

Manuelles Verschieben und automatisches Vorziehen nach einem Plansatz verwenden
`TodayStepOrder` mit Kennung, Position und Abschlussstatus. Vollständig belegte
Satzfolgen gelten auch bei altem offenem Status als erledigt. Eine Lücke bleibt offen.
Der Auftrag gibt die berechnete Reihenfolge nach dem Schreiben direkt zurück.
Die [Room-Vergleichstests](../../app/src/test/java/de/thonktank/autosecretary/StepExecutionReadTest.java)
prüfen Buchungen gegen die vollständige Historie, Abfragepläne und die gespeicherte Reihenfolge.

Bei einem Sammelabschluss hält `CompletionSnapshot.Before` Aufgabe, Ausführung, Tag, Schritte
und `RewardLedger` innerhalb der Transaktion zusammen. Room liefert je wirksamer Ausführung
und Schritt die vorzeichenbehafteten XP und Kombopunkte, den letzten gesetzten Gefäßplan
und den Tag des letzten aktiven Originals. Eine Gegenbuchung zählt dafür nur beim selben
wirksamen Besitzer. Auch die Gruppe ohne Schritt trägt zu Gefäß, Teilernten und Tagesprüfung bei.

Reine Ernte und Undo brauchen nur `HarvestBalance` mit Gefäßsaldo, bisheriger Erntebasis
und der Kennung des letzten aktiven Abschlusses nach Buchungstag und ID. Teilernte und
Komboverfall gelten nie als Abschluss. Nur Undo lädt das konkrete Original zur Gegenbuchung.
Die vollständige Historie dient als [Testreferenz](../../core-domain/src/testFixtures/java/de/thonktank/autosecretary/testing/ReferenceLedger.java).
Die Zahl der von Room gelieferten Zeilen wächst mit den beteiligten Schritten, während
SQLite weiterhin die zugehörigen Buchungen für die Summen liest.

„Rest erledigen“ und der vollständige
Abschluss ergänzen fehlende Planwerte. „Für heute beenden“ und die Vortagsabrechnung
schließen nur Schritte mit positiven Teilergebnissen ab. Zurückstellungen bleiben wirksam.
Ablaufschritte behalten ihren eigenen Übergang im Graphen.

Room schreibt Ergebnisänderungen anhand des vorherigen und des neuen Schrittstands.
`RewardAccounting` lädt die beteiligten Kombo-Konten gemeinsam und führt jedes Konto
in Schrittreihenfolge fort. Mehrere Schritte können dasselbe Konto haben.
`CompletionSnapshot.Result` verbindet die abgeschlossenen Schritte mit den neuen
Schrittbuchungen. `RewardLedger` addiert deren vorzeichenbehaftete XP zum Ausgangssaldo
und zieht frühere Teilernten vor der Begrenzung auf den buchbaren Wertebereich ab.
Die Ernte verwendet den fortgeschriebenen Saldo direkt. Die [Room-Tests](../../app/src/test/java/de/thonktank/autosecretary/UseCaseRobolectricTest.java)
prüfen die Lesezugriffe, die SQLite-Parametergrenze und die getrennten Buchungskennungen
der Vortagsabrechnung.

[RewardAccounting](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/RewardAccounting.java)
verbucht einfache Schritte, Mengenergebnisse, Ernten und Gegenbuchungen für diese Dienste und
den Ablaufgraphen. Der Graph bestimmt weiterhin den Sammelzeitpunkt und den wiederholbaren
Buchungsschlüssel. `RewardLedger` ermittelt die Restbasis nach Abzug aller Teilernten.
[RewardSettlement](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/model/RewardSettlement.java)
bewahrt alle Einzelbuchungen in Reihenfolge. Nur Kopfbuchungen und ihre Gegenbuchungen
verändern die Gesamt-XP. Jede Änderung prüft Überlauf und Untergrenze einzeln.
Room schreibt je Abrechnung den Endstand jedes betroffenen Kontos und die Gesamt-XP
höchstens einmal. Ein bestätigtes Nullergebnis kann ein neues Konto ohne Buchung anlegen.
Bei bestehenden Konten ändern Abschluss und Verfall nur Punkte und Abrechnungsdatum.
Die Aufgabenzuordnung gehört dem Schritttransfer. Der
[Room-Test mit 40 Ausführungen](../../app/src/test/java/de/thonktank/autosecretary/UseCaseRobolectricTest.java)
prüft 80 getrennte Buchungen und drei Schreibvorgänge für die beiden gemeinsamen Konten
und die Gesamt-XP. Alle Änderungen teilen die laufende Fachtransaktion. Ein Fehler am
letzten Eintrag rollt auch Schrittänderungen und Terminauflösungen zurück.

[ApplyComboDecay](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/ApplyComboDecay.java)
wählt die Buchungsquelle aus den offenen Verpflichtungen des jeweils ältesten
überfälligen Tages. Bei Gleichstand entscheiden Tagesabschnitt und ID. Für täglichen
Verfall genügt dieser Tag. Nur für die beiden terminabhängigen Regeln liefert Room
zusätzlich die unterschiedlichen offenen Fälligkeitstage je Konto bis zur relevanten
Datumsgrenze. Die Domäne plant daraus zusammenhängende Verfallstage.

[RoomDecayPeriods](../../app/src/main/java/de/thonktank/autosecretary/data/local/RoomDecayPeriods.java)
gleicht die Zeiträume kontenübergreifend mit den Tagesbelegen ab. SQLite prüft die
Belege innerhalb der angefragten Bereiche. Bei lückenloser Folge genügen Anfang und
Ende, bei Lücken zählen die einzelnen Belegtage. Auch ein Beleg über null Punkte
schließt seinen Tag ab. Nur für Lücken und bei positivem Verfall lädt die Domäne die
betroffenen Konten gebündelt. Sie verbucht die Tage
chronologisch je Konto, auch bei null Punkten, und schreibt den Endstand höchstens einmal.
Abgleich und Buchungen teilen sich eine Transaktion.
[Langzeitbestand, Regelwechsel und Wiederholung](../../app/src/test/java/de/thonktank/autosecretary/ComboDecayRoomTest.java)

`ComboObligationResolver` unterscheidet den geplanten Termin von der aktuellen Platzierung.
Bei „Einzeln nachholen“ gilt die gespeicherte Ausführungs-ID, bei einer Fortsetzung die
explizite Kette ihrer Vorgänger mit gleicher Aufgabe und gleichem Termin. Eine Korrektur
kann damit keinen anderen offenen Tag erfüllen. „Zusammenfassen“ berücksichtigt zusätzlich
den bisherigen Rückstand der ursprünglichen Tageszeit. Später direkt derselben Ausführung
zugeordnete Termine bleiben auch nach einem Wechsel der Tageszeit erreichbar.

Room folgt den Vorgängerketten einer Gruppe in einer rekursiven Abfrage. Fehlende, zyklische oder
fachlich fremde Vorgänger liefern keinen Ursprung und lösen keinen Termin auf.
In derselben Transaktion wie die XP-Buchung wechselt Room den Zustand aller
passenden offenen Termine je Kontengruppe mit einem Update. Rückgängig öffnet
ausschließlich direkt gebundene Termine desselben Kontos und Buchungstags.
Die Zahl der betroffenen Zeilen wächst mit dem Rückstand. Die Zahl der Updates
hängt von der Zahl der Konten und der SQLite-Parametergrenze ab.
Der [Grenztest](../../app/src/test/java/de/thonktank/autosecretary/UseCaseRobolectricTest.java)
prüft beide Seiten der Batchgrenze. Das
[Room-Szenario](../../app/src/test/java/de/thonktank/autosecretary/XpComboRobolectricTest.java)
prüft Verschieben, Zurückstellen, Abschluss, Undo und erneuten Abschluss. Die Produktfrage
zu bereits erledigten, erneut fälligen Vorlagen und die Lebensdauer bei Aufgabenwechsel
bleiben in [#504](https://github.com/ThonkTank/AI-Secretary/issues/504) offen.

[ADR-025](adr-025-mengenbasierte-schritt-rewards.md) hält die
Regeln für Mengen, XP und Tageswechsel fest. [ADR-010](adr-010-reward-ledger-und-gegenbuchungen.md)
trennt die unveränderliche Buchungsherkunft vom wirksamen Lebensdaueranker in `reward_bookings`.

[StepTransferRepository](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/repository/StepTransferRepository.java)
beschränkt Vorlagenänderungen auf Aufgabe, Position und Rhythmus. Bei einer einmaligen
Zielaufgabe entfällt der Rhythmus. Text, Notiz, Mengen, Pausen und Aktivierungsart bleiben
beim Transfer in der Datenbank. Die Ausführung kann nur Vorkommen und Position wechseln.
Beim Verschieben und Tauschen von Schritten liest `TransferTaskSteps` die offenen Ausführungen
beider Aufgaben über `StepTransferDao.openStepOrders` in einer Abfrage. Auch ein leeres Ziel zählt.
`StepTransferPlan` prüft die Positionen, wählt je Tageszeit das älteste offene Ziel und
berechnet die endgültige Reihenfolge. Beim Tausch steht jeder Gegenschritt nur einmal zur
Verfügung. Ausführungen ohne Zuordnung behalten beim Aufgabenwechsel ihre Reihenfolge.
Für das bestehende Schrittkonto ändert [Room](../../app/src/main/java/de/thonktank/autosecretary/data/local/RewardDao.java)
direkt die Aufgaben-ID, sofern sie abweicht. Punkte, Abrechnungsdatum und Buchungsherkunft
bleiben erhalten. Ein fehlendes Konto bleibt auch nach dem Transfer unangelegt.
Die [Verwaltungstests](../../app/src/test/java/de/thonktank/autosecretary/TaskManagementFeatureRobolectricTest.java)
prüfen diese Schreibgrenze, Rückstände und den Abbruch während der Buchungszuordnung. Die Bündelung mehrerer
Rückstandstermine im ältesten Ziel beim Verschieben ist heutiges Verhalten, kein beschlossenes
Soll: Die Paarungsregel und der Mehrfachtermin-Gegenfall bleiben in
[#519](https://github.com/ThonkTank/AI-Secretary/issues/519) offen.

Dieselbe Transaktion umfasst die Snapshot-Verschiebung und das gemeinsame
Update des effektiven Ankers aller Schrittbuchungen; eine frühere Quelllöschung entfernt sie
nicht mehr. Einzel-, Sammel- und Flow-Abfragen verwenden denselben indizierten Anker. Die
Invalidierung folgt der Buchungstabelle, nicht einer separaten Zuordnungstabelle. Der
[Room-Upgrade-Test](../../app/src/test/java/de/thonktank/autosecretary/CurrentUpgradeSmokeRoomTest.java)
öffnet alle unterstützten Quellschemata über die produktive Migrationskette. Er nutzt
[dasselbe Szenario wie die signierten Upgrades](../releasing.md#datenerhalt-bei-einem-schemawechsel)
und prüft zusätzlich Altzuordnung, Löschgrenzen und Ernte/Undo auch bei fehlenden historischen
Originalen. Die [Ablaufkandidaten und gemeinsamen Today-Blätter](adr-033-ablaufkandidaten-und-gemeinsame-today-blaetter.md)
trennen fällige Kandidaten vom nutzergestarteten Lauf. [ADR-036](adr-036-kachel-editor-und-parallele-ablaeufe.md)
beschreibt Kachelgraph und parallele Ausführung.

Der [Room-Test für den Tagesabschluss](../../app/src/test/java/de/thonktank/autosecretary/CompletionRoomTest.java)
prüft Null-XP, Teilarbeit, Undo und den erneuten Planungslauf am Folgetag.
`./gradlew :app:testInstrumentationUnitTest --tests '*CompletionRoomTest.endDay*'` führt diese Fälle aus.

## Aufgabenentwurf und Planungsfortschritt

`EditorUiState` veröffentlicht die Aufgabenfelder ausschließlich über `draft`, die Wizardposition
über `navigation` und Rückmeldungen über `feedback`. `TaskEditorDraft.copy` übernimmt nur die
benannten Änderungen; explizites `null` leert optionale Felder. Die Schrittliste bleibt defensiv
kopiert und unveränderbar. Der Reducer erhält die bisherigen Rücksetzregeln für Validierung,
Navigation und Konflikte. Das gespeicherte Bundleformat 4 und der semantische Ausgangsvergleich
über `TaskDraftSnapshot` bleiben erhalten.

Der Snapshot hält den unveränderlichen Entwurf direkt; nur der normalisierte Titel und
der historische Unterschiedsmarker sind zusätzliche Werte. Der Snapshotvergleich für
Änderungsprüfung und Undo braucht damit keine erneute Kopie der Schrittliste. Der nächste Entwurfszähler bleibt
vom semantischen Vergleich ausgeschlossen. Das Ausgangs-Bundle schreibt weiterhin den
normalisierten Titel und `next_id=1`. [Auswahl und Gegenpositionen](structure-review-2026-12-21.md)
und [Messung](task-draft-snapshot-measurement.md) dokumentieren Nutzen und verbleibende Kosten.

Die Oberfläche sendet einzelne `TaskEditorAction`-Eingaben an den Besitzer. Der gemeinsame
`TaskEditorStateReducer` bestimmt Entwurfsänderungen, Validierung, logische Navigation,
Rückfragen und bestätigte Speicher-/Löschabsichten. Der Besitzer verarbeitet sie atomar am
aktuellen Zustand; Speichern erhält keinen Bildschirm-Snapshot als Eingabe.
`TaskEditorScreenState.inputGeneration` bindet die Eingaben an eine Öffnung des Editors.
Sie bleibt bei weiteren Eingaben und Renderings stabil. Nach erneutem Öffnen darf auch eine
noch ausstehende native Datumsauswahl die neue Sitzung nicht verändern. Diese transiente
Kennung verändert das gespeicherte Bundleformat nicht. Fokus, Scrollposition, Fenster und
Animationen gehören weiter zur Darstellung.

Für bestehende Normalaufgaben bündelt `TaskSheet` die Felder, Schrittliste und Wochenvorschau.
Neuanlage und Assistentenvorschau behalten den Wizard. `TaskWeek` zählt je fälligem Termin
die passenden Schritte. Das Intervall einer Vorlage folgt auch nach Änderungen dem gespeicherten
Kalenderanker. Die Mehrfacheingabe bleibt bis zur Übernahme als ein aufklappbarer Entwurf
erhalten. `TaskEditorEdits` merkt sich bis zu 40 Änderungen in der laufenden Sitzung.
Der Rückblick liest beim Öffnen die echten Plantermine aus `combo_obligations` für die vier
vorangegangenen Montag-bis-Sonntag-Wochen. `LoadTaskHistory` zählt am Fälligkeitstag erledigte
Schritte und für schrittlose Termine den Aufgabenabschluss. Die Auswertung bleibt beim Bearbeiten
gleich und wird beim erneuten Öffnen frisch geladen.

Schrittfelder melden `EditorStepChange` mit der tatsächlich geänderten Eigenschaft. Mengen,
Pausen und Wochentage werden aus dem aktuellen Schritt zusammengesetzt; verspätete Eingaben
einer abgewählten Mengenart wirken nicht. Aufgaben-Schrittaktionen adressieren stabile IDs
einschließlich des Nachbarschritts beim Verschieben. [Eingabe- und Speicherfälle](../../app/src/test/java/de/thonktank/autosecretary/PresentationStateRobolectricTest.java)
prüfen mehrere Eingaben ohne erneutes Binden, alte Sitzungen und entfernte Schritte.
[Host und nativer Picker](../../app/src/test/kotlin/de/thonktank/autosecretary/TaskEditorHostActionsRobolectricTest.kt)
prüfen zusätzlich die tatsächlich gebundene Rückmeldung.

Verwaltung, Aufgabeneditor und Assistent lesen über `LoadTaskCatalog` denselben
`TaskCatalog.Item` aus Aufgabe, geordneten Vorlagen und Zeitplatzierungen. Der Editor
lädt eine Aufgabe, die Verwaltung den Bestand. Bei einer Bestätigung lädt der Assistent
alle betroffenen Einträge gemeinsam in der Schreibtransaktion. Er prüft sämtliche
Fingerabdrücke vor dem ersten Schreiben und verwendet die geprüften Einträge für die
Änderungen in Vorschlagsreihenfolge. Jede Aufgabe kommt höchstens einmal im Vorschlag vor.

[TaskDefinitions](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/TaskDefinitions.java)
bindet den Planungstag beim Eintritt in die Schreibtransaktion. Einzeländerungen und
bestätigte Vorschläge verwenden dieselben Operationen für Anlegen, Ändern und Löschen.
Der Ablaufeditor nutzt die gemeinsame Anlage und Umbenennung und speichert den Graphen im selben Commit.
Der Editor vergleicht den zusammengeführten Entwurf mit dem aktuellen Stand, der Assistent
seine bestätigte Änderung mit der geprüften Fassung. Schlägt die Quittung fehl, rollt Room
auch alle Teiländerungen zurück. Eine Wiederholung mit bereits gespeicherter Quittung
lässt spätere Änderungen unangetastet.
[Schreibumfang und Wiederholung](../../app/src/test/java/de/thonktank/autosecretary/TaskEditorSaveBoundaryRobolectricTest.java)

Beim Verlängern ausgeschöpfter Reihen mit gleichem Rhythmus liest Room die letzten echten
Planungstermine gemeinsam je Aufgabe. Vor dem Löschen erfasst Room die zugehörigen Timer
in einer Abfrage. Erst der äußere Commit gibt die Änderungen an den Timerdienst weiter.

[DefinitionOrder](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/schedule/DefinitionOrder.java)
liest den höchsten Rang im Katalog und je Tagesabschnitt erst beim ersten Anhängen.
So zählt eine vorherige Löschung bereits mit. Eine spätere Änderung kann die neue
Platzierung wegen der eindeutigen Ziele im Auftrag nicht entfernen. Der nächste Auftrag
liest die Ränge erneut.
[Bestätigung und Wiederholung mit 100 Aufgaben](../../app/src/test/java/de/thonktank/autosecretary/AgentTaskIntegrationRobolectricTest.java)

[MoveScheduleEntry](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/schedule/MoveScheduleEntry.java)
ändert Tagesabschnitt und Rang über die bestehende Platzierungs- und Aufgaben-ID und gleicht
die offenen Ausführungen in derselben Transaktion ab. Eine neue Platzierung mit belegter ID
oder belegtem Abschnitt derselben Aufgabe bricht die Transaktion ab.
[Identität und Rollback](../../app/src/test/java/de/thonktank/autosecretary/TaskManagementFeatureRobolectricTest.java)

Beim Abschnittswechsel folgt die älteste offene Ausführung der Aufgabe außer Ablaufschritten.
Eine belegte Zielzeit am selben Plandatum verhindert den Wechsel auch bei einem bereits
abgeschlossenen Vorkommen. Der ursprüngliche Planungsschlüssel bleibt erhalten.

`TaskSchedule` bestimmt die Zielränge. Über
[ScheduleExecutions](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/repository/ScheduleExecutions.java)
liest der Befehl für jeden betroffenen Abschnitt den kleinsten und größten offenen Rang je
platzierter Aufgabe. Bei Abweichung korrigiert ein Update alle abweichenden offenen Zeilen
dieser Gruppe. SQLite verarbeitet weiterhin die einzelnen Zeilen. Ausführungen ohne aktuelle
Platzierung erhalten einzeln die nachfolgenden Ränge in Reihenfolge von altem Rang,
Plandatum und ID. Auch eine wiederholte Verschiebung gleicht veraltete Ränge ab.
[Rückstände, Schreibgrenzen und Rollback](../../app/src/test/java/de/thonktank/autosecretary/TaskManagementFeatureRobolectricTest.java)

Katalog und Graph lesen Vorlagen über `StepTemplateReader`. Die Tagesplanung erhält
die benötigten Vorlagen über `PlanningCatalog`. Der Tagesblick liest gespeicherte
Ausführungen über `ExecutionStepReader`. Nur `ExecutionStepRepository` schreibt
den Fortschritt und die zugehörigen Satzergebnisse. Die Vorlagen bleiben davon
unabhängig. Beim Hinzufügen und Entfernen in Heute koordiniert der jeweilige
Anwendungsfall beide Speicher in derselben Transaktion.

`OccurrenceStep.ProgressChange` beschränkt Einzelaktionen und Sammelabschlüsse auf
Erledigung und die lückenlose Folge bestätigter Sätze. `CompletionBatch` bewertet die
Schritte in ihrer bisherigen Reihenfolge und übergibt die Änderungen einmal je Befehl
oder Vortagsabrechnung. Die Ernte verwendet den berechneten Endstand. Direkte Aktionen
schreiben vor der Prüfung weiterer offener Schritte und vor dem Graphübergang.

Room gruppiert Statusänderungen nach Zielwert und bereinigt alte Ergebnisse hinter
dem bestätigten Bereich je Präfixlänge. Nur geänderte oder neue Satzwerte werden
eingetragen. Der Vergleich mit dem gespeicherten Status spart unveränderte Updates
und repariert beim Schreiben ein altes offenes Kennzeichen bei vollständiger Satzfolge.
`RoomIdQueries.write` teilt ID-Listen innerhalb derselben Transaktion auf und reserviert
die übrigen Bindungen der jeweiligen SQL-Anweisung.
[Abrechnung, Bindungsgrenzen und Rollback](../../app/src/test/java/de/thonktank/autosecretary/UseCaseRobolectricTest.java) ·
[Einzelkorrektur und Altbestand](../../app/src/test/java/de/thonktank/autosecretary/StepExecutionReadTest.java)

`TaskTemplates` gleicht die Schrittvorlagen für Aufgaben und Abläufe nach ID und
vollständigem Schrittwert einschließlich Position ab. Neue Vorlagen werden eingefügt,
geänderte aktualisiert und entfernte in Gruppen von bis zu 999 IDs gelöscht. Alle
Gruppen gehören zur selben Transaktion. Bestehende Ausführungen behalten ihre Schritte.

`SaveFlowGraph` liest vor der Vorlagenänderung die aktuelle Ablaufdefinition. Der
[Room-Adapter](../../app/src/main/java/de/thonktank/autosecretary/data/local/RoomFlowGraphDefinitionRepository.java)
vergleicht sie mit dem Entwurf nach Vergabe der endgültigen IDs. Er ordnet Wartezeiten
über die Schritt-ID zu, Kanten über das gerichtete Schrittpaar und Kapazitätszuordnungen
über ihre eigene ID. Beim Löschen einer Vorlage entfernt SQLite auch ihre abhängigen
Zeilen. Eine auf andere Schritte umgelegte Zuordnung erhält in diesem Fall ihre
bisherige ID zurück. Eine reine Umbenennung schreibt nur Titel und Quittung.
[Rollback und Wiederholung](../../app/src/test/java/de/thonktank/autosecretary/UseCaseRobolectricTest.java)
und [Graphbearbeitung](../../app/src/test/java/de/thonktank/autosecretary/FlowGraphEditorPersistenceTest.java)

Der Ablaufeditor lädt beim Öffnen alle gemeinsamen Kapazitäten zur Auswahl.
Beim Speichern liest [FlowCapacityEdit](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/FlowCapacityEdit.java)
nur die verwendeten oder bearbeiteten IDs und prüft neu beanspruchte Namen am
aktuellen Bestand. Unveränderte Zuordnungen verwenden das aktuelle Limit.
Für den Entwurf bleibt ein Durchlauf über die mitgegebenen Ressourcen nötig.
Der [Room-Katalog](../../app/src/main/java/de/thonktank/autosecretary/data/local/RoomCapacityCatalog.java)
schreibt nur neue und geänderte Kapazitäten. Übernimmt eine andere Kapazität
denselben Namen, gibt er den eindeutigen Namensschlüssel innerhalb der Transaktion
vorübergehend frei. Auch bei einem Tausch bleiben die IDs und Bindungen erhalten.
Bei einem Fehler werden Graph, Katalog und Speicherquittung zusammen zurückgerollt.

Planung und Laufstart schreiben Startangebote und Blattpositionen über `FlowOfferRepository`.
Laufzeit und Startvorschau lesen aktuelle Grenzen über `CapacityReader`.
Der Monitor erhält die Namen mit den Bindungen des Laufs. Die Belegung stammt
aus den eingefrorenen Läufen. [Abfrageumfang und aktuelle Limits](../../app/src/test/java/de/thonktank/autosecretary/GraphFlowRuntimePersistenceTest.java)

Der normale Aufgabeneditor speichert den beim Öffnen gelesenen Ausgangsstand zusammen mit dem
Entwurf in seiner privaten Sitzungsdatei. Beim Speichern vergleicht `SaveTaskConfiguration`
Ausgangsstand, Entwurf und aktuelle Aufgabe innerhalb der Schreibtransaktion. Ein neuer Titel
bewahrt deshalb später ergänzte Schritte und den aktuellen Stand der Tagesplanung. Bereits
verbrauchte Termine bleiben verbraucht. Die Restzahl null bezeichnet einen erschöpften Plan.
Erst das ausdrückliche Setzen eines neuen positiven Kontingents verlängert ihn.

Haben zwei Bearbeitungen denselben Wert unterschiedlich geändert, wählt der Nutzer im Editor
zwischen dem aktuellen und dem eigenen Wert. Bei Schritten umfasst diese Wahl die geordnete
Vorlagenliste. Die erneute Bestätigung prüft die inzwischen gespeicherten Werte noch einmal.
Eine erfolgreiche Änderung und ihre Sitzungsquittung werden gemeinsam gespeichert.
Der [Room-Test zum Titelspeichern](../../app/src/test/java/de/thonktank/autosecretary/TaskEditorSaveBoundaryRobolectricTest.java)
prüft diesen Weg mit einer zwischenzeitlich bestätigten Assistentenaktion und gesperrten
Schreibzugriffen auf Schrittvorlagen und Zeitplatzierungen.

## Dialogzustand in Heute

Das Today-ViewModel delegiert Hinzufügen und direkte Schrittbearbeitung an `TodayStepDialogs`. Der Besitzer
lädt den gewählten Schritt auf dem Worker und veröffentlicht genau einen typisierten Entwurf
im Screen State. Auf dem Hauptthread übernimmt er Lade- und Speicherergebnisse, solange sie
zur aktiven Sitzung gehören. Das Verlassen von Heute verwirft einen ausstehenden Ladevorgang.
Ein bereits offener Entwurf bleibt für die Rückkehr erhalten. Der [TodayDialogHost](../../app/src/main/java/de/thonktank/autosecretary/ui/today/TodayDialogHost.java) bindet den gemeinsamen Compose-Dialog an den aktuellen Entwurf und zeigt danach die nächste bestätigbare Anfrage. `StepEditDraft` liefert das vollständige Formular, `StepNoteDraft` dasselbe Notizfeld ohne erforderliche Vorlagendaten. Speichern und Abbrechen verwenden jeweils einen Einstieg. [Dialogbesitzer](../../app/src/main/java/de/thonktank/autosecretary/presentation/today/TodayStepDialogs.java) · [Screen State](../../app/src/main/java/de/thonktank/autosecretary/presentation/today/TodayScreenState.java) · [Activity](../../app/src/main/java/de/thonktank/autosecretary/MainActivity.java)

`StepCreateDraft` ergänzt die vollständigen Eingaben um eine feste Zielausführung und
Auftrags-ID. „+ Schritt“ öffnet diesen Entwurf über denselben Host. `AddTodayStep.executeOnce` schreibt Vorlage,
ausgewählten Snapshot und Wiederholungsbeleg gemeinsam. Die nächste Position folgt
jeweils auf die höchste Position der eigenen Gruppe. Auch bei Lücken und abweichender
Reihenfolge genügen [zwei Maxima ohne Satzergebnisse](../../app/src/test/java/de/thonktank/autosecretary/StepExecutionReadTest.java).
Bei vorhandenem Beleg entfallen beide Abfragen. Der Wizard verwendet dieselben Felder
innerhalb seines atomar gespeicherten Aufgabenentwurfs.

Beide Editoren verwenden dieselben `EditorStepChange`-Feldaktionen. `TodayStepDialogs` prüft
Dialog- und Schrittidentität und wendet sie auf seinen aktuellen Erstellungs- oder
Bearbeitungsentwurf an. Der Ausgangsstand für den späteren fachlichen Vergleich bleibt
erhalten. Die geteilten Eingaben ändern weder den Speicherzeitpunkt noch den unterschiedlichen
Speicherumfang des Aufgabenentwurfs und der direkten Schrittbearbeitung.

`SavedStateHandle` speichert den Entwurf unter `today.stepDialog`. Bei einem Erstellungsentwurf
wird vor erneuten Eingaben der dauerhafte Beleg abgeglichen. Ein bereits ausgeführter Auftrag
schließt den Entwurf; ein noch nicht gespeicherter Auftrag muss ausdrücklich bestätigt werden.
Die Wiederherstellung schreibt nichts. Frühere `note`-Entwürfe bleiben auch bei vorhandener
Vorlage reine Notizentwürfe; die bestehenden gespeicherten Formate bleiben lesbar.
`StepEditRepository` löst für `EditStep` und `EditStepNote` das gewählte Ziel samt Vorlage auf.
Laufende Abläufe prüfen alle Ausführungen desselben Laufschritts. Beim Bearbeiten und Entfernen
schützen Erledigung, vorhandene Satzergebnisse und Timer die bisherigen Vorgaben.
`StepEditPlan` leitet aus Entwurf und aktuellem Stand die Änderungen je Ziel ab.
`StoredPrescription` übersetzt Mengen und Pausen für Vorlagen, Ausführungen und Ablauf-Snapshots. [Notizvertrag](adr-039-schrittnotizen-ohne-trainingsassistent.md) · [Schrittbearbeitung](adr-040-schritte-direkt-bearbeiten.md)

## Featurepfade

Die Befehle starten im Repository-Stamm. Wähle den Test für das Verhalten, das sich ändern soll.

| Änderung | Zuständiger Code und Datenpfad | Gezielter Test |
| --- | --- | --- |
| Zwischen „Heute“ und „Alle“ wechseln und filtern | `TaskListStateOwner` besitzt Umfang, Filter, Sortierung und geöffnete Ausführung. Er prüft Chat-Verweise mit demselben Ausführungsschlüssel und Katalogfilter wie die sichtbare Liste. `TaskListProjection.rows` führt Tagesausführungen mit ihren Katalogplatzierungen zusammen. | `./gradlew :app:testInstrumentationUnitTest --tests "*TaskListProjectionTest.allIncludesFutureTemplatesAndSortsByPriorityBeforeCatalogOrder"` · [Nativer Listenpfad](../../app/src/androidTest/java/de/thonktank/autosecretary/TaskListViewportTest.java) für Filter, Scrollposition, geöffnetes Blatt und Wischen bei 1.200 Aufgaben. |
| Tagesreihenfolge ändern | `MoveTodayItem` liest über `LoadTodayQueue` die heutigen Ausführungen und Ablaufangebote. `TodayQueue` ordnet die gemeinsame Grundmenge vor dem Hide-/Hold-Filter; sichtbare Einträge sind die Anker für die Bewegung. Positionen gelten in der Grundmenge, auch für ausgeblendete und gehaltene Einträge. Der Befehl schreibt nur neue und geänderte Positionen. | `./gradlew :app:testInstrumentationUnitTest --tests '*TodayPlacementRoomTest.largeQueueMoveReadsOnlyQueueDataAndWritesChangedOrMissingPositions*'` |
| Schritte in „Heute“, „Alle“ und im offenen Blatt darstellen | `DashboardProjection` und `DashboardSteps` in `:today-core` bereiten Zeile und Blatt mit gemeinsamen Schrittwerten vor. `DashboardTexts` löst die Android-Texte auf. `TodayQueue` filtert sichtbare Schritte über `DashboardTask.withVisibleSteps`, ohne den vollständigen fachlichen Ledgerwert oder die Klassifikation zu verändern. Ein teilweise auf morgen verschobener Eintrag behält in „Alle“ seine vollständige Schrittliste. | `./gradlew :today-core:test --tests '*DashboardProjectionTest' :app:testInstrumentationUnitTest --tests '*DashboardRewardProjectionTest' --tests '*TodayPlacementRoomTest.deferredSetResumesWithSameIdentityAfterPartialHarvestAndReopen'` |
| Normalen Schritttitel umbrechen | [FocusStepRowView](../../app/src/main/java/de/thonktank/autosecretary/ui/today/FocusStepRowView.java) (Produkt); `StepRowPrototype` (Versuch [#491](https://github.com/ThonkTank/AI-Secretary/pull/491)). | `FocusTaskViewTest`, `FocusTaskViewGoldenRobolectricTest`, `TodayInteractionInstrumentationTest`; [Golden-Register FT-01–03](../../app/src/test/resources/golden-risks.tsv). |
| Erntebasis, Mengen-Korrektur und Undo auswerten | `RewardLedger` bündelt die Salden und aktiven Buchungstage des wirksamen Vorkommens. Einzelaktionen lesen gezielt Schrittsaldo oder aktives Original. `OccurrenceCompletionService`, `StepExecutionService`, `SettlePreviousPartialOccurrences` und `LoadDashboard` benutzen den gemeinsamen Vertrag für Rohsalden, Teilerntebasis, Planwerte bzw. aktive Originale. Fokus und Timeline verwenden dieselbe verbleibende Basis; sichtbarer Füllstand und Aktionsbindung bleiben getrennt. | `./gradlew :core-domain:test --tests '*RewardLedgerTest' :app:testInstrumentationUnitTest --tests '*XpComboRobolectricTest'` |
| Countdown im offenen Aufgabenblatt | `TodayViewModel` veröffentlicht den Timerstand. `DashboardRenderer` aktualisiert das Detail. Tagesmodell, Katalog und Palette bestimmen, wann die Liste erneut gebunden wird. | `./gradlew :app:testInstrumentationUnitTest --tests '*DashboardCharacterizationTest.tenTimerTicksUpdateTheOpenStepWithoutRebuildingTheLargeList'` |
| Nachricht senden und Vorschlag übernehmen | [`SecretaryConversation`](../../app/src/main/java/de/thonktank/autosecretary/presentation/secretary/SecretaryConversation.java) im `AppContainer` serialisiert Anfragen, Wiederholungen und Vorschlagsentscheidungen bis zur Veröffentlichung. Das Activity-ViewModel hält nur das Verlaufsfenster über Konfigurationswechsel. Nach dem letzten Fenster bleiben höchstens 40 Nachrichten im Speicher, der Modellkontext umfasst höchstens 20. Eine direkte Heute-Frage nutzt den datierten Snapshot von `CurrentDayPreparation.readCurrent` und wird lokal beantwortet. Für freie Modellprompts liest der Assistent den vorbereiteten Tagesstand einmal bei Bedarf; eindeutige Änderungsbefehle bereiten ihn nicht vor und lesen ihn nicht. Aufgabennamen und die Definition der gewählten Aufgabe lädt der Assistent bei Bedarf. `BundledAssistant` führt das Sprachmodell mit llama.cpp auf dem Gerät aus. [Freie Aufträge, Vorschau und Vergleichstest](../assistant.md) verwenden den Entwurf und die Validierung des Editors. Bei Bestätigung führt `ApplyAgentTaskChangeSet` die Änderungen in der Gesprächstransaktion aus. | `./gradlew :app:testInstrumentationUnitTest --tests "*SecretaryViewModelRobolectricTest" --tests "*AgentTaskIntegrationRobolectricTest"` |
| Normalaufgabe anlegen oder bearbeiten | [TaskEditorViewModel](../../app/src/main/java/de/thonktank/autosecretary/TaskEditorViewModel.java) hält den Wizardzustand. `TaskEditorSessionStore` sichert Entwurf und Ausgangsstand app-privat. Android hält die Sitzungskennung und bei neuen Aufgaben den Erstellbeleg. `SaveTaskConfiguration` speichert Aufgabe, Schrittvorlagen und den Beleg für die Erstellung bzw. Änderung gemeinsam. | `./gradlew :app:testInstrumentationUnitTest --tests '*TaskEditorHostRestorationTest' --tests '*PresentationStateRobolectricTest.committed*'` |
| Lauf starten, Schritt abschließen oder Tau einsammeln | `GraphFlowRuntime` nimmt die Kandidaten-ID zum Start, die Lauf-Schritt-ID zum Abschließen und die Lauf-ID zum Einsammeln. Graphzustand, Ressourcen und Buchungen teilen eine Room-Transaktion. Die Aktivierung liest die betroffenen Läufe einmal und führt Freigaben und Reservierungen in Warteschlangenreihenfolge bis zum stabilen Zustand fort. `FlowGraphExecution` führt jede Aktion auf einem lokalen Arbeitsstand bis zum endgültigen, vollständig validierten Lauf aus; Abschluss und Warteänderung erzeugen keine Zwischen-Snapshots für die anschließende Aktivierung. [Messung und Regelgrenzen](flow-transition-working-state.md). `FlowRunTransition` schützt den eingefrorenen Graphen und die Auszahlungshistorie. Room prüft den vorherigen Zustand der betroffenen Zeilen beim Schreiben und aktualisiert nur den Laufkopf und geänderte Schritte und Bindungen. Ein erneut gestarteter, bereits verbrauchter Kandidat liefert `NOT_FOUND`. | `./gradlew :app:testInstrumentationUnitTest --tests '*GraphFlowRuntimePersistenceTest'` prüft konkurrierende Kommandos, Kapazitätsgrenzen, Abbruch und Wiederanlauf. |
| Wartezeit im Ablaufmonitor ändern | `LoadFlowRuns` liest die sichtbaren Läufe über `FlowRunReader` in einer Transaktion. Nur `LoadGraphFlowSheets` prüft mögliche Starts für die Tagesliste. Der Dialog übergibt Lauf-ID und Warte-ID an `GraphFlowRuntime.adjustWait`. | Die native Probe `de.thonktank.autosecretary.GraphFlowRunWaitInstrumentationTest` führt Abbrechen, Bestätigen und erneutes Öffnen durch. |
| Schritt, Kapazität oder Zuordnung im Ablaufeditor bearbeiten | [FlowEditorForm](../../app/src/main/kotlin/de/thonktank/autosecretary/FlowEditorForm.kt) beschreibt die drei Formulararten und die vorgemerkte Anordnung. Zahlen bleiben bis zur Bestätigung Rohtext; `FlowWaitInput` hält zusätzlich Einheit und Nachfrage. [FlowEditorViewModel](../../app/src/main/kotlin/de/thonktank/autosecretary/FlowEditorViewModel.kt) verarbeitet gezielte Eingaben und übernimmt Name, Wartezeit, Position und Rhythmus gemeinsam als einen Undo-Schritt. | `./gradlew :app:testInstrumentationUnitTest --tests '*FlowEditorFormTest' --tests '*FlowWaitInputTest' --tests '*FlowEditorViewModelTest'` · [Native Produktprobe](../../app/src/androidTest/kotlin/de/thonktank/autosecretary/FlowProductEditorInstrumentationTest.kt) für die tatsächlichen Kapazitäts- und Zuordnungseingaben. |
| Ablauf bearbeiten oder wiederherstellen | `FlowSetupActivity` öffnet den Kacheleditor. [FlowEditorSessionStore](../../app/src/main/kotlin/de/thonktank/autosecretary/FlowEditorSessionStore.kt) erhält Formular und Undo. Nach erfolgreicher Prüfung übernimmt der wiederhergestellte Editor die Sitzung durch atomaren Austausch der Kopfdatei. Damit kann eine ältere Instanz schon vor der ersten Eingabe den Entwurf weder ersetzen noch löschen. [FlowSessionCodec](../../app/src/main/kotlin/de/thonktank/autosecretary/FlowSessionCodec.kt) übersetzt das v1-Dateiformat einschließlich historischer Schritt-/Cadencewerte unmittelbar in vollständige typisierte Formulare. `SaveFlowGraph` speichert den Graphen samt Quittung für denselben Auftragsschlüssel. | `./gradlew :app:testInstrumentationUnitTest --tests '*FlowEditorSessionStoreTest' --tests '*FlowEditorPersistenceViewModelTest' --tests '*FlowEditorHostRestorationTest' --tests '*FlowGraphEditorPersistenceTest'` |
| Aktion in Heute | [TodayViewModel](../../app/src/main/java/de/thonktank/autosecretary/presentation/today/TodayViewModel.java) leitet die `TodayAction` an den Use Case. `runCommand` bündelt laufende Kommandoidentitäten, Workerstart, Abschluss und Fehler-/Reward-Verarbeitung; Advance behält die allgemeine Fehlermeldung. `TodayCoordinator` und `TodayReducer` besitzen die Schrittauswahl und laufende Umsortierung mit eigener Rückabwicklung im geöffneten Blatt. | `./gradlew :app:testInstrumentationUnitTest --tests '*TodayActionIntegrationRobolectricTest' --tests '*PresentationStateRobolectricTest.todayCommand*'` |
| Schrittentfernung und Schutz in Heute | `TodayAction.RemoveTodayStep` → `RemoveTodayStep`; [Today-Speichervertrag](../implementation/today-placement-actions.md#ownership-and-persistence). | `TodayActionIntegrationRobolectricTest.removingUntouchedStepDeletesTemplateAndSelectedExecutionOnly` und `removingStartedStepPreservesResultsAndTemplate`. |
| Schritt erfassen, abschließen oder rückgängig machen | [StepExecutionService](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/StepExecutionService.java) erfasst und korrigiert Ergebnisse. [OccurrenceCompletionService](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/OccurrenceCompletionService.java) prüft Abschluss, Ernte und Undo. Beide delegieren die Buchung an `RewardAccounting`. | `./gradlew :app:testInstrumentationUnitTest --tests '*TodayStepExecutionTest' --tests '*CompletionRoomTest'` |
| Aufgaben im Katalog laden | [LoadTaskCatalog](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/LoadTaskCatalog.java) liest Aufgaben, Vorlagen und Zeitplatzierungen in einer Transaktion. `TaskManagementViewModel` stellt das Ergebnis für die Verwaltung und die gemeinsame Liste bereit. | `./gradlew :app:testInstrumentationUnitTest --tests '*UseCaseRobolectricTest.editorCatalogAndTodayReadTheSameCanonicalSchedule*'` |
| Gefilterte Room-Abfragen mit vielen IDs | [RoomIdQueries](../../app/src/main/java/de/thonktank/autosecretary/data/local/RoomIdQueries.java) teilt die ID-Liste für die Room-Adapter in SQLite-kompatible Gruppen. Der Dashboardtest prüft Zuordnung, Reihenfolge und Abfragezahl bei 0, 999, 1.000 und 2.001 Schritten. | `./gradlew :app:testInstrumentationUnitTest --tests '*UseCaseRobolectricTest.dashboardReadsRepetitionsAcrossSqliteBindBoundaries*'` |
| Widget aktualisieren | `WidgetUpdateCoordinator` lädt einen Stand für alle installierten Größen. Ab dem ersten Leseimpuls nimmt die Beobachtung Größenänderungen direkt entgegen. Nach der Ausgabe oder einem Fehler quittiert sie die bis zum Beginn der Vorbereitung eingegangenen Anfragen. Ein abgebrochener Leseversuch überlässt seine Anfragen dem nächsten Durchlauf. Beim Abmelden schließt die Beobachtung nur ihre eigenen offenen Anfragen ab. | `./gradlew :app:testInstrumentationUnitTest --tests "*WidgetObservableUpdateTest" --tests "*PresentationInvalidationSourceTest"` |
| Widget-Aktion ausführen | `TaskActionReceiver` nimmt die Aktion entgegen. `TaskActionHandler` löst sie für die übergebene Ausführungs- oder Schritt-ID aus und ruft danach für gültige materialisierungsrelevante Aktionen die gemeinsame Tagesvorbereitung auf. Beim Umschalten eines Schritts entfernt derselbe Schreibauftrag wie in Heute die zugehörigen Timer. `WidgetContentReader` verwendet die Aufgaben bei Größen-, Paletten- und Countdownänderungen weiter und liest den gemeinsamen Kalenderstand einmal pro Zyklus. | `./gradlew :app:testInstrumentationUnitTest --tests "*TaskWritePathTest.coldWidgetToggleClearsBothStoredTimersAndCancelsTheirAlarms" --tests "*WidgetContentReaderTest"` |
| Kalendereinträge anzeigen | `CalendarRepository` prüft Tag, Zone, Richtlinie und Berechtigung auch nach der Abfrage. Beobachtete Erfolge gelten bis zur Änderung. Fehler und Ergebnisse ohne ContentObserver gelten nur für die laufende Minute. Beim nächsten Leseimpuls teilen sich Heute, Widget und Optionen den erneuten Versuch. | `./gradlew :app:testInstrumentationUnitTest --tests '*CalendarIntegrationRobolectricTest' --tests '*WidgetCalendarRecoveryTest'` |
| Darstellung und Kalenderfreigabe in den Optionen ändern | `OptionsViewModel` besitzt Auswahl und offene Systemanfrage. `OptionsRequestHost` startet den Android-Dialog. Beim Wiederöffnen gelten die gespeicherten Anzeigeeinstellungen und die aktuelle Kalenderfreigabe. Uhrsignale aktualisieren einen abgelaufenen Kalenderstatus auch bei unveränderter Freigabe. | `./gradlew :app:testInstrumentationUnitTest --tests '*OptionsActivityRecreationRobolectricTest' --tests '*OptionsViewModelTest'` |
| Fälligen Timer nach Prozessneustart zustellen | Der Alarm enthält die Sitzungs-ID und die erwartete Zielzeit. `TimerManager` prüft die gespeicherte Sitzung vor der Zustellung. | `./gradlew :app:testInstrumentationUnitTest --tests '*TaskWritePathTest.lateAlarmCannotFinishPausedResumedOrReplacementSessions*' --tests '*TimerSessionTest'` |
| Gebündeltes Sprachmodell ausliefern | Die APK bindet GGUF-Modell und native Bibliotheken. Auf dem API-37-x86_64-Emulator muss der Chat der signierten Kandidaten-APK über JNI einen bestätigbaren Erstellvorschlag erzeugen. | [Modellprobe über die Produktoberfläche](../../app/src/androidTest/java/de/thonktank/autosecretary/SignedAssistantProbe.java) und [signierter Upgrade-Lauf](../releasing.md) |
| App aktualisieren | Das Releasewerkzeug bindet Paket, Signatur und Kandidat. Der Updater prüft den Download und übergibt die APK an den Systeminstaller. | [Signierte Upgradeprüfung](../releasing.md) |

Auf einem angeschlossenen Android-Testgerät prüfen diese beiden Klassen den Weg vom Typwähler über Speichern und Bearbeiten aus der Verwaltung sowie das Laden von 1.200 Katalogeinträgen mit drei SELECTs.

```bash
./gradlew :app:connectedInstrumentationAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=de.thonktank.autosecretary.FlowProductEditorInstrumentationTest,de.thonktank.autosecretary.TaskCatalogScaleTest
```

Die native Monitorprobe öffnet den Ablaufmonitor über die Verwaltung. Sie bricht die Änderung einer Wartezeit ab, bestätigt anschließend einen neuen Termin und prüft beim erneuten Öffnen der Datenbank den betroffenen Schritt, seine Geschwister und die bestehende Kapazitätsbindung.

```bash
./gradlew :app:connectedInstrumentationAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=de.thonktank.autosecretary.GraphFlowRunWaitInstrumentationTest
```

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
