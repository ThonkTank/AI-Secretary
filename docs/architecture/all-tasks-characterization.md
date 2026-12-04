# Visuelle Verträge der Aufgabenverwaltung

Die Aufgabenverwaltung verwendet die 13 Referenzbilder des früheren Alles-Tabs. Der
Compose-Test rendert Suche, Status- und Zeitfilter, Sortiermodus, Leerzustände, mehrere
Breiten und Schriftgrößen sowie die Nachtpalette. Er vergleicht jeden Zustand mit dem
zugehörigen Bild unter `app/src/test/resources/golden/all-tasks`. Bei einem Unterschied
liegen die Diagnosebilder unter `app/build/reports/goldens/all-tasks-compose`.
[Golden-Test der Verwaltung](../../app/src/test/kotlin/de/thonktank/autosecretary/TaskManagementComposeGoldenRobolectricTest.kt)

```bash
./gradlew :app:testInstrumentationUnitTest --tests '*TaskManagementComposeGoldenRobolectricTest'
```

Die gemeinsame Ausführungsliste von „Heute“ und „Alle“ hat einen eigenen nativen
Verhaltenstest. Er prüft Filtern, Scrollen, Öffnen und Wischen mit 1.200 Einträgen.
[Nativer Listentest](../../app/src/androidTest/java/de/thonktank/autosecretary/TaskListViewportTest.java)

Das ursprüngliche Handoff, die Charakterisierung vom August 2026 und die Herkunft der
Referenzbilder sind im [damaligen Dokument](https://github.com/ThonkTank/AI-Secretary/blob/74ba48ad/docs/architecture/all-tasks-characterization.md) festgehalten.
