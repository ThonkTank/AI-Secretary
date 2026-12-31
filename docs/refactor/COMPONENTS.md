# Bestand am c3438959

Erste Zuordnung nach oberstem Pfad im vollständigen Git-Baum. Blattzerlegung und fachliche Querbezüge offen. Arbeitsunterlagen ab dem nächsten Baum separat zählen.

| Bereich | Pfad und Einträge |
| --- | --- |
| Android-App | app 794 |
| Fachlogik | core-domain 220 |
| Tagesansicht und Listen | today-core 42 |
| Assistent | assistant-runtime 5 |
| Messung | card-benchmark 4 |
| Infrastruktur | .github 4, scripts 50, gradle 3, release 3 |
| Dokumentation | docs 69 |
| Wurzel | 10 Dateien direkt im Projekt |
| Gesamt | 1.204 |

Dateigrößen laut Git Trees, nur .java und .kt unter /src/{main,test,androidTest}/. main 623 Dateien mit 2.546.044 Bytes, test 203 mit 2.255.613, androidTest 37 mit 369.603. Keine Laufzeitwerte.

## T Aufgabenliste (OPEN)

T1 · today-core/src/main/java/de/thonktank/autosecretary/presentation/tasklist/TaskListProjection.java (1–127). Eingänge aus TodayUiModel und TaskExecutions, Abnehmer u. a. TodayOverviewView und TaskListDrop.

- A. Cache und Kalenderzusammenführung plausibel. Z. 33 zählt per zusätzlichem Durchlauf über Schlüssel. Ohne belegten Engpass beibehalten.
- B. Architekturkarte, Featurepfade und #633 erklären die typisierte Projektion. #666 betrifft die isolierte Vorschau und den Vergleich.
- C. DashboardProjectionTest 85–137 schützt u. a. Reihenfolge und Cache. TaskListProjectionTest unter app/src/test prüft Filter und Vorlagen ohne Android-Import. Zuordnung zu today-core und Abdeckung von taskCount bei ALL prüfen. Statische Sichtung, keine Testausführung.

T2 · app/src/main/java/de/thonktank/autosecretary/presentation/tasklist/TaskListStateOwner.java. Auswahl, Ansicht, Sortierung und Filter.
- A. Z. 62–76 normalisiert ACTIVE beim Wechsel auf aktive Aufgaben wiederholt. TaskListFilter.withStatus kopiert den Filter. Einmalige Normalisierung prüfen, kein gemessener Engpass.
- B. #642 und Architekturkarte erklären die geteilte Nutzung durch TodayViewModel und TaskManagementViewModel. Legacy-Wochentag vor Überschreiben des alten Checkpoints lesen.
- C. PresentationStateRobolectricTest 1368–1524 und 1601–1634 prüft unter anderem verzögertes Laden, Wiederherstellung und Auswahl. #667 separat gegen main prüfen. Statische Prüfung.

Gesamtkette einschließlich Laden, DB, Projektion, beider Darstellungen, Aktionen und Rückweg bleibt offen.
