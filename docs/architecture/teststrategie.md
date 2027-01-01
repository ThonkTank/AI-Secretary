# Teststrategie

Die [Architekturkarte](architecture-map.md#featurepfade) ordnet fachlichen Vorgängen Verhaltenstests als Einstieg zu. Für Änderungen am bestehenden Bestand ist der signierte Übergang von der unterstützten Installation Teil des Releasevertrags.

## Schrittregeln prüfen

Ändert sich der Ist-Wert eines schon erfassten Satzes, prüft der erste Fall die XP-Differenz
gegen den eingefrorenen Planwert. Der zweite Fall prüft die Bearbeitung bei zwischenzeitlichem
Fortschritt: Die Vorlage erhält die neuen Vorgaben und die begonnene Ausführung behält ihre Historie.

```bash
./gradlew :app:testInstrumentationUnitTest \
  --tests '*XpComboRobolectricTest.repetitionXpTracksActualRatioAndCorrectionsAgainstFrozenPlan*' \
  --tests '*StepQuickEditRobolectricTest.progressArrivingAfterOpenDefersPrescriptionAndKeepsEarnedHistory*'
```

## Prozesswiederherstellung prüfen

Bei einer ausstehenden Löschbestätigung kann der gespeicherte Zähler hinter der
Anfragenummer liegen. Dieser Test stellt die Verwaltung zweimal wieder her und quittiert
die alte Anfrage dazwischen. Die verspätete Bestätigung muss die nächste Aufgabe und
ihren Dialog unverändert lassen.

```bash
./gradlew :app:testInstrumentationUnitTest \
  --tests '*PresentationStateRobolectricTest.acknowledgedRestoredRequestCannotConfirmAnotherDeletionAfterSecondRestore'
```

## Zuständigkeit der Prüfungen

Runnerverhalten wird durch Ausführung der echten Skripte mit kontrollierten externen
Werkzeugen geprüft: `test_quality_runners.py`, `test_instrumentation_runner.py` und
`test_upgrade_runner.py` besitzen Aufgabenwahl, Ergebnisnachweise und Fehlerweitergabe.
`test_workflow_contract.py` sichert deren Verdrahtung in GitHub Actions sowie noch nicht
ausführbar ersetzte Paket-, SDK-, Probe- und Soak-Verträge. Für die drei ausgeführten Runner
führt er keine zweite Prüfung ihrer Quelltextform. Ein neuer Schutz gehört an die Grenze,
an der ein falsches Verhalten beobachtbar wird. Fake-ADB-Nachweise ersetzen keinen Gerätelauf.

## Testschichten

| Risiko | Ausführbarer Nachweis |
| --- | --- |
| Falsche Fachregel, Identität oder Berechnung | JVM-Tests im Kernmodul prüfen etwa Zustandsübergänge, Planungsregeln und Buchungssalden. |
| Inkonsistente Daten oder Wachstum einer Abfrage | Room-Integration mit realen DAOs und Transaktionen. Tests variieren Datenmenge, prüfen gelesene Reihen, Rollback und das Wiederholen desselben Auftrags. |
| Fehler im Bildschirmzustand | Robolectric prüft Aktion, Speichern, Fehler und Wiederherstellung über den öffentlichen Einstieg. Eine kompilierbare Modulgrenze schützt den Android-freien Kern. |
| Abweichung in Layout oder Darstellung | Goldens prüfen die gerenderte Oberfläche. Die abgedeckten visuellen Risiken stehen im [Golden-Register](../../app/src/test/resources/golden-risks.tsv). Die Sollbilder sind versioniert. |
| Fehler auf dem persönlichen Zielgerät | Native Tests prüfen Gesten, Fokus, Tastatur, Accessibility und Lifecycle im installierten Testpaket. Die vollständige Gerätesuite läuft auf API 37.0 mit Animationen. |
| Ausfall der gebündelten Inferenz im Release | Der signierte Releasekandidat muss über seine Chat-Oberfläche auf API 37 x86_64 einen bestätigbaren Erstellvorschlag ausgeben. Der APK-Inhalt wird für alle vier ABIs geprüft. |
| Verlust bestehender Daten beim Update | Der [Releasevertrag](../releasing.md) bindet Quell-APK, Schema und Kandidat. Neuinstallation und Update prüfen verschiedene Einstiegspfade. |

### Fachbefehle mit Room prüfen

Für Abläufe über mehrere Befehle öffnet die JUnit-Regel
[ExecutionDatabase](../../app/src/test/java/de/thonktank/autosecretary/ExecutionDatabase.java)
pro Test eine leere Room-Datenbank im Arbeitsspeicher. So prüfen Planung,
Schrittfortschritt, Ernte und Undo die tatsächlich gespeicherten Werte, auch
nach einem Rollback. Für einzelne Regeln ohne Datenbank bleibt der schnelle
JVM-Test im Kernmodul der Einstieg.

```bash
./gradlew :core-domain:test --tests '*CompletionArchitectureTest' --tests '*RewardLedgerTest' --tests '*LoadTaskCatalogTest'
./gradlew :app:testInstrumentationUnitTest --tests '*CompletionRoomTest' --tests '*TodayStepExecutionTest' \
  --tests '*ScheduleAwareComboDecayTest' --tests '*TaskEditorWriteOwnershipTest' --tests '*GymRoutineAcceptanceRobolectricTest'
```

Die Tests beziehen Katalog, Tagesansicht und Abläufe aus derselben
[ApplicationUseCaseComposition](../../app/src/main/java/de/thonktank/autosecretary/ApplicationUseCaseComposition.java)
wie die App. Nach dem Öffnen einer anderen Datenbank die Verdrahtung neu aufbauen.
Uhr, IDs, Kombo-Regeln und bei Bedarf Timer am Einstieg übergeben.
[RoomRepositoryFixture](../../app/src/test/java/de/thonktank/autosecretary/RoomRepositoryFixture.java)
legt Ausgangsdaten an und prüft unabhängig die gespeicherten Zeilen.

Beim letzten Schritt eines Ablaufs muss auch ein direkter Befehl aus „Heute“ den
Lauf abschließen und die XP genau einmal buchen. Eine Ausführung ohne Ablaufsteuerung
würde nur den Schritt ändern. Das prüft
[`todayToggleSettlesTheFlowOnceEvenWhenRetriedWithFreshUseCases`](../../app/src/test/java/de/thonktank/autosecretary/GraphFlowRuntimePersistenceTest.java).
Für konkurrierende Tageswechsel hält [`preparationAt`](../../app/src/test/java/de/thonktank/autosecretary/XpComboRobolectricTest.java)
gezielt den Eintritt in die Planung an. Die App behält dabei ihre gemeinsame
Room-Transaktion für Abrechnung und Timer.

### Room-Zugriffe messen

[RoomTrace](../../app/src/test/java/de/thonktank/autosecretary/RoomTrace.java) zeichnet SQL und
Bindewerte gemeinsam auf. Den Callback mit `setQueryCallback(trace, Runnable::run)` am
Room-Builder einhängen. Für einen synchronen Befehl erfasst `RoomTrace.scoped()` je
`trace.measure(...)` oder `trace.run(...)` nur den aufrufenden Thread. Die nächste Messung
ersetzt die vorige. Für Hintergrundarbeit mit `RoomTrace.allThreads()` vor dem Auslöser
`trace.clear()` aufrufen und vor dem Auswerten den Abschluss des Workers abwarten.

`snapshot()` enthält auch Transaktionsbefehle. `reads()` liefert die Leseabfragen der DAOs
einschließlich `WITH` ohne Rooms Invalidierungsprotokoll. `writesTo("tasks")` prüft die
Zieltabelle eines Schreibbefehls. Für die Indexprüfung verwendet `statement.plan(database)`
die aufgezeichneten Parameter. Ein Callback belegt einen Versuch. Ob die Änderung übernommen
wurde, prüft der Test am gespeicherten Zustand. Die fachlichen Obergrenzen gehören zum
jeweiligen Szenario.

## Lokal prüfen

Ein Einstieg wählt anhand des Git-Diffs die drei Profile: `./scripts/ci/check-changes.sh`
(gegen origin/main), `--all` oder ausdrücklich `--profile docs|host|full`.
Docs führt die Python-Verträge aus. Host ergänzt alle JVM-/Robolectric-Tasks inklusive
Goldens. Full ergänzt Lint und APK-Build; der CI-Produktjob führt auf demselben Runner
die vollständige native Gerätesuite aus. Lokale Vorabchecks allein sind kein Gerätetestnachweis.
Gezielte JVM- oder Screenshot-Prüfungen bleiben über Gradle `--tests` erreichbar.
Der CI-Buildteil verwendet `--profile full --build-only`, weil der parallele Hostjob
die Hostverträge bereits vollständig ausführt.

Die drei Profile und das Zielprofil stehen in
[ADR-042](adr-042-persoenliches-android-zielprofil.md); die aktuelle bedingte Soak-Pflicht
im [Releasevertrag](../releasing.md). Unbekannte oder gemischte
Produktänderungen bleiben full, reine Hosttest-Änderungen einschließlich Rename/Löschung
innerhalb der Host-Testgrenze bleiben host. Der Releasebedarf ist eine getrennte Entscheidung.
Der Parser-Test `scripts/benchmark/test_compare_task_card.py` läuft auch in Verify.
Allein wählt er host ohne Release. Der separate Benchmark-Workflow bleibt unverändert.
Die native Suite benutzt die isolierte App-ID `de.thonktank.autosecretary.test`.

Messverfahren und Historie des Renderers stehen im [Wood-Grain-Benchmark](wood-grain-benchmark.md). Für geräteabhängige Aussagen den getesteten Build, die Plattform und das beobachtete Ergebnis angeben.

### Entscheidung zum Gradle-Build-Cache

Der [begrenzte Versuch vom 7. Dezember 2026](https://github.com/ThonkTank/AI-Secretary/actions/runs/47723716655/job/146317033371)
am Produktstand [`9009b27a`](https://github.com/ThonkTank/AI-Secretary/commit/9009b27a29ceb0f6745045480ea228aa89b3352a)
führte zu keiner globalen Aktivierung. Ein unsignierter, paketähnlicher Producer mit echten
Versions- und Upgrade-Eingaben befüllte einen lokalen Cache für die normalen
Instrumentierungs-APKs. Drei Paare mit frischen Quellverzeichnissen, warmen Abhängigkeiten
und unverändertem, schreibgeschütztem Cache sparten lokal 3,31 bis 5,89 Sekunden,
im Median 4,73 Sekunden. Beide APKs waren in jedem Vergleichspaar bytegleich.

Die zentrale App- und Testkompilierung lief weiterhin. Der vollständige Cachebestand
umfasste 618,29 MiB; 582,44 MiB davon entfielen auf `:app:compressReleaseAssets`, dessen
Ergebnis diese Verbraucher nicht verwendeten. Der belegte Nutzen dieses Übergabepfads
ist für eine ungefilterte globale Aktivierung zu gering. Deshalb endet der Versuch ohne
Übernahme. Tatsächlicher Actions-Netztransfer, zusätzliche Cache-Schreibzeit des Paketjobs
und eine Nettoänderung der vollständigen CI-Laufzeit wurden nicht gemessen.

## Native Testergebnisse auswerten

Die native CI-Suite startet über
[`native_instrumentation_clock.py`](../../scripts/ci/native_instrumentation_clock.py).
Der Wrapper prüft Emulatoridentität und ausgewählte API, deaktiviert die automatische
Zeitübernahme und beginnt am aktuellen Gerätetag um 12:00 UTC. Die Uhr läuft während der
Tests normal weiter; der erwartete Tagesbereich wird vor und nach dem Runner geprüft.
Damit hängt ein Editor-Test mit bereits erfasster Teilarbeit nicht davon ab, ob der
CI-Lauf zufällig Mitternacht überschreitet und die fachlich vorgesehene Tagesabrechnung
den Schritt abschließt. Notiz-, Fortschritts- und Erledigt-Assertions bleiben erhalten.

Die gemeinsame [Emulator-Zeit-Fixture](../../scripts/ci/emulator_clock.py) stellt beim
Verlassen auch nach Fehlern die ursprüngliche Uhrzeit zuzüglich der verstrichenen Dauer,
die Einstellungen zur automatischen Zeit und den anfänglichen Root-Zustand wieder her.
Vorbereitungs-, Zeitprüfungs- oder Wiederherstellungsfehler lassen den Job scheitern;
ein fehlgeschlagener Testrunner wird nicht erfolgreich umgedeutet. Der direkte lokale
Aufruf von `run-instrumentation.sh` und die Performance-Benchmarks ändern ihre Uhr nicht.
Die signierte Upgrade-Fixture verlangt API 37 und ihren vorgegebenen Testtag.
Die getrennten Prüfungen für Wiederaufnahme und Wiederholung am Folgetag bleiben
für jede ausgewählte Quelle verpflichtend. Die
Tagesabrechnung selbst wird weiterhin mit kontrolliert fortgeschalteter Fachuhr geprüft,
unter anderem in `XpComboRobolectricTest.nextDayAutoHarvestsPositivePartialWorkExactlyOnce`.

[`run-instrumentation.sh`](../../scripts/ci/run-instrumentation.sh) bindet
[`instrumentation_results.py`](../../scripts/ci/instrumentation_results.py) vor und nach
dem Gradle-Aufruf ein. Die Vorbereitung entfernt ausschließlich generierte JUnit-XML-Dateien
im verbundenen Instrumentierungs-Ergebnisverzeichnis. Gerätelogs und andere Diagnose bleiben
erhalten. `connectedInstrumentationAndroidTest --rerun` erzwingt die tatsächliche Ausführung
dieses Testtasks; seine Kompilierungs- und Paketierungsabhängigkeiten bleiben inkrementell.
Damit können auch aus einem Build-Cache restaurierte XML-Dateien keinen Geräteerfolg ersetzen.
Ohne neu erzeugte XML-Dateien scheitert der Lauf.

Nach einem erfolgreichen Gradle-Aufruf verlangt der Prüfer mindestens einen tatsächlich
ausgeführten Test, gültige und eindeutige Testidentitäten, widerspruchsfreie angegebene
JUnit-Zähler und keine Fehler. Die vollständige CI-Suite leitet ihre exakte Methodenmenge
direkt aus den Android-Testquellen ab. Alle ausgewählten Methoden müssen bestanden sein;
fehlende, zusätzliche oder übersprungene Methoden blockieren. Die eigenständige signierte
Upgrade-Probe ist nicht Bestandteil dieses JUnit-Inventars. Für lokale Teilprüfungen können
weiterhin Klassen und Methoden ausdrücklich gewählt werden.

Die übersprungenen Tests werden aus den einzelnen `testcase`-Einträgen ermittelt. Beim
äußeren `testsuites`-Zähler darf die Skip-Zahl geringer sein: Der Android-Writer in ddmlib 32.2
zählt dort nur ignorierte Tests, in den inneren Suiten hingegen zusätzlich nicht erfüllte
Annahmen. Die inneren Suite-Zähler bleiben strikt geprüft; beide Arten von `skipped` zählen
niemals als Ausführung eines Pflichttests. Test-, Fehler- und Fehlerereigniszähler behalten
ihre vollständige Konsistenzprüfung.

Bei erfolgreicher Prüfung entsteht
`build/reports/instrumentation/api-<API>/attempt-<Versuch>/test-results.json`. Der Bericht
enthält `api_level`, die erforderlichen Selektoren (`required`), die Anzahl ausgeführter und
übersprungener Tests (`executed`, `skipped`), die bestandenen Klassen-/Methodenidentitäten
(`tests`) und SHA-256-Prüfsummen der zugrunde liegenden XML-Dateien (`sources`). Die Konsole
gibt API, Testzahlen und Zahl der erforderlichen Selektoren aus. Ein Fehler der Auswertung
lässt den Instrumentierungslauf scheitern und schreibt die Begründung in
`test-results-error.txt`; eine alte Erfolgsdatei wird vor dem Lauf entfernt. Eine feste
Gesamtzahl von Tests ist kein Ersatz für die Nachweise der tatsächlich gewählten Einstiegspfade.
Die CI bewahrt Erfolgsbericht, APK-Paar-Hash und zugehörige XML-Dateien je vollständigem Gerätelauf
14 Tage als Artefakt auf; Fehler behalten die bestehende zusätzliche Gerätediagnose.

Ein zusätzlicher Fall im vorhandenen Gradle-/JUnit-Integrationstest prüft den echten Runner
gegen eine kleine JVM-Testaufgabe: erst einen Cachetreffer nachweisen, anschließend die
erneute Testausführung erzwingen, einen tatsächlichen Assertion-Fehler bis zum PR-Gate
weitergeben und nach Wiederherstellung wieder bestehen. Diese Probe benötigt keinen Emulator;
die Android-spezifische Ausführung wird durch die obligatorischen nativen CI-Läufe belegt.

## Bildabweichungen prüfen und einzeln übernehmen

Jede tatsächliche Ausführung von `:app:testInstrumentationUnitTest` beginnt einen neuen
Bildvergleichslauf. Das gilt für gezielte `--tests` und den gemeinsamen `check-changes.sh`-Einstieg. Der Einstieg liegt einmalig in
[`golden-review.gradle.kts`](../../scripts/ci/golden-review.gradle.kts). Er sichert den
Quellstand und leert ausschließlich `app/build/reports/goldens/`. Die Tests verändern
keine Sollbilder; Toleranzen und die Reihenfolge der Bildprüfungen bleiben erhalten.

Der Gradle-Abschlusstask erstellt auch nach einem fehlgeschlagenen Test diese Dateien:

- `app/build/reports/goldens/review/index.html`: lokale Übersicht mit Vorher-, Nachher-
  und Differenzbild, Bildmaßen, Pixelabweichung, Testklasse und Risiko aus dem Register.
- `app/build/reports/goldens/review/manifest.json`: dieselben Vergleiche mit Laufkennung,
  Quellfingerabdruck, Prüfsummen, JUnit-Ergebnis und Übernahmeregeln.
- `app/build/reports/goldens/review/run.json`: Herkunft und Beginn des tatsächlichen Laufs.

Eine erfolgreiche Berichtserstellung macht einen fehlgeschlagenen Test nicht erfolgreich.
`UP-TO-DATE` und `FROM-CACHE` beginnen keinen neuen Vergleich; der Bericht kennzeichnet sie
als `skipped` und lässt daraus keine Referenzübernahme zu. Ein erfolgreich abgeschlossener
gezielter Test ohne Bilder heißt `no-goldens`, nicht „Bildprüfung bestanden“. Fehlende
aktuelle Testdaten ergeben `incomplete`, widersprüchliche Metadaten `invalid`. Scheitert
bereits eine Kompilierungsabhängigkeit, kann Gradle den Test samt Abschlusstask auslassen:
Es entsteht dann kein neuer Vergleichslauf, und der Build bleibt fehlgeschlagen. Ein
vorhandener Bericht behält seine bisherige Laufkennung und Herkunft.

Der übliche Ablauf ist:

```bash
./gradlew :app:testInstrumentationUnitTest --tests '*Golden*' --tests '*DesignSystemTest'
# app/build/reports/goldens/review/index.html öffnen und die Abweichungen prüfen.

# Nur ausdrücklich geprüfte, schreibbare Kandidaten auswählen:
python3 scripts/ci/golden_review.py apply \
  --manifest app/build/reports/goldens/review/manifest.json \
  --accept flow-runs/graph-parallel-320.png

# Die übernommenen Referenzen anschließend wieder regulär vergleichen:
./gradlew :app:testInstrumentationUnitTest --tests '*Golden*' --tests '*DesignSystemTest'
```

`--accept` lässt sich für mehrere einzeln geprüfte Pfade wiederholen. Es gibt keinen
„alles übernehmen“-Schalter. Vor der ersten Änderung prüft das Werkzeug die vollständige
Auswahl: aktuelle Quellen, ursprüngliche Sollbild-Prüfsummen, Kandidaten und
Vergleichsmetadaten müssen noch genau zum Bericht passen. Unbekannte oder nicht im
Golden-Register enthaltene Pfade, manipulierte Daten, unvollständige Läufe und eine
Übernahme innerhalb der CI werden abgewiesen. Aus einem Fehlerbericht dürfen geprüfte
Bildkandidaten übernommen werden; andere Testfehler bleiben davon unberührt und müssen
weiterhin behoben werden.

`task-editor/`, `all-tasks/` und `step-editor/` bleiben auch in diesem Werkzeug
schreibgeschützte Bildverträge. Änderungen der Wizard- und adaptiven Editorreferenzen
erfordern nach dem [bestehenden Referenzvertrag](../reference/task-editor/README.md)
weiterhin einen gesonderten, menschlich geprüften Design-Handoff. Die automatisierten
Goldens und die Prüfung durch Codex ersetzen diese Freigabe nicht. Für die anderen
schreibgeschützten Bildverträge bleiben ihre bisherigen gezielten visuellen Prüfungen
maßgeblich. Die früheren pauschalen Schreibschalter der Golden-Tests sind kein
Aktualisierungsweg mehr.

Die Quellenbindung erfasst Git-Stand und aktuelle Arbeitskopie einschließlich neuer
Quelldateien. Generierte Build-Verzeichnisse und die separat über Prüfsummen geschützten
Sollbilder gehören nicht zum Quellfingerabdruck. Deshalb kann eine geprüfte Bildauswahl
übernommen werden, ohne den Bericht durch diese Bildübernahme selbst ungültig zu machen.
Andere Änderungen nach dem Test verlangen einen neuen Lauf. Bei einem aus CI heruntergeladenen
Diagnoseverzeichnis kann `apply --reports <Verzeichnis>` dessen unveränderte Daten verwenden;
der lokale Quellstand muss weiterhin exakt passen.

Die CI lädt die Bilddiagnose bei Fehlern aus `quality-host` hoch. Die
Quality-, Instrumentierungs- und PR-Gates behalten ihre bisherigen Anforderungen.
Ein kleiner echter Gradle-/JUnit-Test prüft zusätzlich die gemeinsame Einbindung:
Testfehler erreichen trotz Berichtserstellung die Quality- und PR-Gates; übersprungene,
gecachte und vorzeitig abgebrochene Läufe erhalten keinen frischen Erfolg. Dieser Test
ist in `quality-host` verbindlich aktiviert. Lokal lässt er sich mit
`GOLDEN_REVIEW_GRADLE_TESTS=true python3 -m unittest discover -s scripts/ci -p 'test_golden_review_gradle.py' -v`
starten; ohne diese Auswahl lädt die Python-Vertragssuite keine Gradle-Laufzeit nach.
