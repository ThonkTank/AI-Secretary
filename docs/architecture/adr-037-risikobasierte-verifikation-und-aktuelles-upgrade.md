# ADR-037: Risikobasierte Verifikation und aktuelles signiertes Upgrade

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

`scripts/ci/change_scope.py` ist die gemeinsame, versionierte Quelle für vier Profile:

| Profil | Zulässige Änderungen | Lokaler Vorabcheck | Obligatorischer PR-Gate |
| --- | --- | --- | --- |
| `docs` | ausschließlich Dokumentation | Python-Dokument-/Repositoryverträge | Policy-Zeuge und Dokumentverträge |
| `host` | ausschließlich Hosttests | komplette Hostsuite einschließlich Goldens und Python-Verträge | gleiche Hostsuite |
| `today` | Änderungen an der bestehenden `TodayCoordinator.java` und den in `change_scope.py` aufgeführten Hosttests | schnelle Contracts einschließlich P1 | Contracts, Lint, Builds, Identität, Größe und native Today-Suite auf API 35 mit Animationen |
| `full` | Speicherung, Migrationen, weitere Produktdateien, Android-Harness, Plattform/Lifecycle, Manifest, Abhängigkeiten, Build, Signierung, CI/Freigabe sowie unbekannte/gemischte Änderungen | vollständiger `check-all.sh` | vollständige Contracts/Goldens/Builds und sechs normale/animierte API-26/35/37-Lanes |

Die genaue Today-Dateiliste liegt im Classifier. Neue Produktionsdateien und strukturelle
Änderungen wie Umbenennung, Löschung oder Typwechsel fallen auf `full` zurück. Reine neue
Hosttests bleiben `host`; gemischte Today- und nicht zugehörige Teständerungen werden `full`.
Git-Status und lokale unversionierte Dateien werden berücksichtigt. Fehlende Diffgrundlage
führt zur Vollprüfung. Fehler bei Klassifikation oder Gate blockieren den Abschluss.

`./scripts/ci/check-changes.sh [BASIS]` klassifiziert den lokalen Arbeitsstand gegen die angegebene
Basis, standardmäßig `origin/main`. `--all` erzwingt die Vollprüfung; `check-all.sh` bleibt direkt
nutzbar. Der lokale Today-Vorabcheck enthält keinen behaupteten lokalen Lint-/APK-/Gerätelauf;
diese zusätzlichen Nachweise erbringt der obligatorische PR-Gate. P2 selbst ist eine vollständige,
releasewirksame Änderung und darf sich nicht durch die eingeführte Regel herunterstufen.

## Wiederverwendung und Veröffentlichung

Main darf Prüfungen eines gemergten PR übernehmen, wenn Git-Baum, Prüfrichtlinie und Profil übereinstimmen und alle zugehörigen Jobs erfolgreich waren. Die [Release-Anleitung](../releasing.md) beschreibt die Prüfung der signierten Quelle und des bytegleich veröffentlichten Kandidaten. Der Upgradevertrag bezieht sich auf die persönliche Installation ab 0.2.226.
