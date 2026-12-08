# ADR-037: Risikobasierte Verifikation und aktuelles signiertes Upgrade

Die hier dokumentierten Prüfprofile der Policy 2 sind historisch. Die neue Prüfauswahl und das persönliche Zielprofil stehen in [ADR-042](adr-042-persoenliches-android-zielprofil.md). Die historischen Release- und Datenrisiken bleiben relevant.

- Status: angenommen. Die unterstützte Datenbasis ist in den [Produktzielen](../produktziele.md#bestehende-installation) festgelegt.
- Datum: 2026-09-12
- Ergänzt: ADR-005 und ADR-035 bezüglich Prüfauswahl und Wiederverwendung

## Entscheidung und Grenze

Die Titel-Absturzregression lag in der plattformfreien Aktionsweiterleitung. Weder historische
Schema-Upgrades noch zusätzliche Android-Versionen ersetzen einen Test dieses Bedienwegs.
P1 prüft deshalb echte Renderer-/ViewModel-/Room-Wirkung auf API 26/35, Persistenz nach Neuöffnung
und einen nativen Touch-/Accessibility-Fall. Gegenproben erkennen den historischen Kontrollfluss,
falsche Ziel-ID und fehlende Speicherung. Auf dieser Grundlage ersetzt eine enge Positivliste
die pauschale Vollprüfung für genau diese Aktionsweiterleitung. Das ist keine Aussage, dass
Plattform- oder historische Upgradeprüfungen allgemein unnötig wären.

[`scripts/ci/change_scope.py`](../../scripts/ci/change_scope.py) ist die gemeinsame Quelle
für fünf Profile. Richtlinienversion 2 ergänzt `editor-ui`:

| Profil | Zulässige Änderungen | Lokaler Vorabcheck | Obligatorischer PR-Gate |
| --- | --- | --- | --- |
| `docs` | ausschließlich Dokumentation | Python-Dokument-/Repositoryverträge | Policy-Zeuge und Dokumentverträge |
| `host` | ausschließlich Hosttests | komplette Hostsuite einschließlich Goldens und Python-Verträge | gleiche Hostsuite |
| `today` | Änderungen an der bestehenden `TodayCoordinator.java` und den in `change_scope.py` aufgeführten Hosttests | schnelle Contracts einschließlich P1 | Contracts, Lint, Builds, Identität, Größe und native Today-Suite auf API 35 mit Animationen |
| `editor-ui` | ausschließlich Änderungen (`M`) an den unten genannten Editor-Primitives und ihren drei zugelassenen Testbegleitern | komplette Hostsuite einschließlich Goldens und Python-Verträge über `check-host.sh` | vollständige Contracts, Goldens, Lint, Builds, Identität und Größe sowie drei API-26/35/37-Lanes mit Animationen |
| `full` | Speicherung, Migrationen, weitere Produktdateien, Android-Harness, Plattform/Lifecycle, Manifest, Abhängigkeiten, Build, Signierung, CI/Freigabe sowie unbekannte/gemischte Änderungen | vollständiger `check-all.sh` | vollständige Contracts/Goldens/Builds und sechs normale/animierte API-26/35/37-Lanes |

Die genaue Today-Dateiliste liegt im Classifier. Neue Produktionsdateien und strukturelle
Änderungen wie Umbenennung, Löschung oder Typwechsel fallen auf `full` zurück. Reine neue
Hosttests bleiben `host`; gemischte Today- und nicht zugehörige Teständerungen werden `full`.
Git-Status und lokale unversionierte Dateien werden berücksichtigt. Fehlende Diffgrundlage
führt zur Vollprüfung. Fehler bei Klassifikation oder Gate blockieren den Abschluss.

`./scripts/ci/check-changes.sh [BASIS]` klassifiziert den lokalen Arbeitsstand gegen die angegebene
Basis, standardmäßig `origin/main`. `--all` erzwingt die Vollprüfung; `check-all.sh` bleibt direkt
nutzbar. Der lokale Today-Vorabcheck enthält keinen behaupteten lokalen Lint-/APK-/Gerätelauf;
diese zusätzlichen Nachweise erbringt der obligatorische PR-Gate. Das gilt ebenfalls für den
lokalen `editor-ui`-Check: Die Hostsuite ist kein APK- oder Gerätetestnachweis.

## Editor-Darstellung ab Richtlinienversion 2

Die einzige freigegebene Produktionsdatei ist
[`TaskEditorComposePrimitives.kt`](../../app/src/main/kotlin/de/thonktank/autosecretary/presentation/editor/TaskEditorComposePrimitives.kt).
Gemeinsam damit dürfen ausschließlich diese bestehenden Testdateien geändert werden:

- [`TaskEditorComposeGoldenRobolectricTest.kt`](../../app/src/test/kotlin/de/thonktank/autosecretary/TaskEditorComposeGoldenRobolectricTest.kt)
- [`StepQuickEditorGoldenRobolectricTest.kt`](../../app/src/test/kotlin/de/thonktank/autosecretary/StepQuickEditorGoldenRobolectricTest.kt)
- [`FlowTileEditorRenderTest.kt`](../../app/src/test/kotlin/de/thonktank/autosecretary/FlowTileEditorRenderTest.kt)

Jede beteiligte Datei dieser Positivliste muss Git-Status `M` haben. Begleitende Dokumentation ist zulässig;
reine Hostteständerungen folgen weiterhin `host`. Änderungen an den Primitives zusammen mit
anderen Tests, Bildreferenzen, globalen Ressourcen, weiteren Produktdateien oder neu angelegten
Testbegleitern ergeben `full`. Die Freigabe gilt nicht für ein ganzes Editorverzeichnis.

`EditorInput`, `NumberInput` und `LocalEditorFocusedInputTag` liegen mit unveränderten
Signaturen und Verhalten in
[`TaskEditorComposeInputs.kt`](../../app/src/main/kotlin/de/thonktank/autosecretary/presentation/editor/TaskEditorComposeInputs.kt).
Damit bleiben Fokuswiederherstellung, Fensterfokus, Tastatur und Lifecycle außerhalb der
freigegebenen Primitives. Änderungen an dieser Eingabedatei benötigen `full`.
Der [Architekturtest](../../app/src/test/java/de/thonktank/autosecretary/ArchitectureBoundaryTest.java)
prüft die Primitives auf direkte Plattform-, Eingabe-, Zustandsbesitzer- und Speicherzugriffe,
einschließlich vollqualifizierter Verwendung und umbenannter Imports. Die bisherige
Room-Grenze bleibt bestehen. Dieser Quelltextcheck ist keine allgemeine Reinheitsgarantie
für beliebige Hilfsfunktionen oder übergebene Callbacks.

In CI behält `editor-ui` die vollständigen Hostverträge, Goldens und Paketprüfungen. Die
animationsaktiven Geräteläufe verwenden API 26 (`default`, `x86_64`, `stable`), API 35
(`google_apis`, `x86_64`, `stable`) und API 37.0 (`google_apis`, `x86_64`, `canary`). Die
API-abhängige Auswahl in `animation_test_classes` umfasst die betroffenen Editor-, Verwaltungs-
und Today-Bedienwege; auf API 35 gehört auch die Palettenprüfung des Ablaufmonitors dazu.
Die normalen drei Instrumentierungsläufe sind weiterhin `full` vorbehalten. Die
[Auswertung der nativen Ergebnisse](teststrategie.md#native-testergebnisse-auswerten) verlangt
für jeden ausgewählten Klassen- oder Methodeneintrag einen tatsächlich bestandenen Test.

Der Einführungs-PR mit Input-Auslagerung, Richtlinien-, Workflow- und Ergebnisprüferänderungen
ist selbst `full` und releasewirksam. Er darf sich nicht durch die neue Positivliste
herunterstufen. Das Profil beschreibt die erforderlichen Nachweise; eine Zeitersparnis wird
ohne vergleichbare Messungen nicht behauptet.

## Wiederverwendung und Veröffentlichung

Main darf Prüfungen eines gemergten PR übernehmen, wenn Git-Baum, Prüfrichtlinie und Profil übereinstimmen und alle zugehörigen Jobs erfolgreich waren. Die [Release-Anleitung](../releasing.md) beschreibt die Prüfung der signierten Quelle und des bytegleich veröffentlichten Kandidaten. Der Upgradevertrag bezieht sich auf die persönliche Installation ab 0.2.226.

`editor-ui` bleibt releasewirksam. Die signierten Upgrade- und Veröffentlichungsprüfungen
werden dadurch nicht reduziert. Gate und Wiederverwendung beziehen ihre erforderlichen Jobs
aus derselben Richtlinie; ein Nachweis einer älteren Richtlinienversion ersetzt keinen
Nachweis für Version 2.
