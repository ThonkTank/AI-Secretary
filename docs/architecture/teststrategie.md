# Teststrategie

Die [Architekturkarte](architecture-map.md#featurepfade) ordnet fachlichen Vorgängen gezielte Testbefehle zu. Für Änderungen am bestehenden Bestand ist der signierte Übergang von der unterstützten Installation Teil des Releasevertrags.

## Schrittregeln prüfen

Ändert sich der Ist-Wert eines schon erfassten Satzes, prüft der erste Fall die XP-Differenz
gegen den eingefrorenen Planwert. Der zweite Fall prüft die Bearbeitung bei zwischenzeitlichem
Fortschritt: Die Vorlage erhält die neuen Vorgaben und die begonnene Ausführung behält ihre Historie.

```bash
./gradlew :app:testInstrumentationUnitTest \
  --tests '*XpComboRobolectricTest.repetitionXpTracksActualRatioAndCorrectionsAgainstFrozenPlan*' \
  --tests '*StepQuickEditRobolectricTest.progressArrivingAfterOpenDefersPrescriptionAndKeepsEarnedHistory*'
```

## Testschichten

| Risiko | Ausführbarer Nachweis |
| --- | --- |
| Falsche Fachregel, Identität oder Buchung | JVM-Tests im verantwortlichen Kernmodul. Beim Korrigieren, Ernten und Undo zählen Ergebnisse und Ledgerbuchungen. |
| Inkonsistente Daten oder Wachstum einer Abfrage | Room-Integration mit realen DAOs und Transaktionen. Tests variieren Datenmenge, prüfen gelesene Reihen, Rollback und das Wiederholen desselben Auftrags. |
| Fehler im Bildschirmzustand | Robolectric prüft Aktion, Speichern, Fehler und Wiederherstellung über den öffentlichen Einstieg. Eine kompilierbare Modulgrenze schützt den Android-freien Kern. |
| Abweichung in Layout oder Darstellung | Goldens prüfen die gerenderte Oberfläche. Die abgedeckten visuellen Risiken stehen im [Golden-Register](../../app/src/test/resources/golden-risks.tsv). Die Sollbilder sind versioniert. |
| Unterschiede zwischen Android-Versionen | Native Tests prüfen Gesten, Fokus, Tastatur, Accessibility und Lifecycle im installierten Testpaket. Reguläre und animationsaktive Läufe verwenden im vollständigen Profil API 26, 35 und 37. |
| Ausfall der gebündelten Inferenz im Release | Der signierte Releasekandidat muss über seine Chat-Oberfläche auf API 35 x86_64 einen bestätigbaren Erstellvorschlag ausgeben. Der APK-Inhalt wird für alle vier ABIs geprüft. |
| Verlust bestehender Daten beim Update | Der [Releasevertrag](../releasing.md) bindet Quell-APK, Schema und Kandidat. Neuinstallation und Update prüfen verschiedene Einstiegspfade. |

## Lokal prüfen

`./scripts/ci/check-changes.sh` wählt das Profil für die Arbeitskopie. `./scripts/ci/check-fast.sh` startet die schnelle Vertragssuite, `./scripts/ci/check-goldens.sh` die visuelle Suite. `./scripts/ci/check-all.sh` führt die vollständige lokale Quality-Prüfung mit Lint und Paketbau aus. Native Instrumentierung und signierte Upgrades haben eigene CI-Jobs. Ein Gerätetest verwendet die isolierte App-ID `de.thonktank.autosecretary.test`.

Messverfahren und Historie des Renderers stehen im [Wood-Grain-Benchmark](wood-grain-benchmark.md). Für geräteabhängige Aussagen den getesteten Build, die Plattform und das beobachtete Ergebnis angeben.
