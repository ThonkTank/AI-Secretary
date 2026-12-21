# Architekturentscheidungen

Die [Architekturkarte](architecture-map.md) führt zu Modulgrenzen, Zustandsbesitzern und
Persistenz im Code. Die Karte nennt die heutigen Besitzer; die verlinkten Verhaltenstests prüfen ihre Verträge. Die datierten Entscheidungen erklären seine Entstehung. Für Daten- und Releasegrenzen gilt der [aktuelle Vertrag](../releasing.md).

- [Schrittregeln für Mengen, XP und Tageswechsel](adr-025-mengenbasierte-schritt-rewards.md)
- [Dialogzustand in Heute](architecture-map.md#dialogzustand-in-heute)
- [Persönliches Android-Zielprofil und signierte Upgradepflicht](adr-042-persoenliches-android-zielprofil.md)

## Entscheidungen

- [ADR-001: XP, Gefäß und Kombo-Maserung](adr-001-jahresring.md)
- [ADR-002: Dashboard-Reihenfolge und „später“](adr-002-dashboard-reihenfolge.md)
- [ADR-003: Occurrences und fortlaufende Vorhaben](adr-003-occurrences.md)
- [ADR-004: Widget-Funktionsumfang](adr-004-widget-umfang.md)
- [ADR-005: Release- und Updatevertrag](adr-005-release-und-updatevertrag.md)
- [ADR-006: Update-Schichten und typisierte Fehler](adr-006-update-schichten-und-fehler.md)
- [ADR-007: Update-Präsentation und Android-Systemnavigation](adr-007-update-praesentation-und-systemnavigation.md)
- [ADR-008: Deterministische Update-Abhängigkeiten und Konfiguration](adr-008-deterministische-update-abhaengigkeiten.md)
- [ADR-009: Vertrauensgrenze für Update-Transport und Download](adr-009-update-transport-und-download-vertrauen.md)
- [ADR-010: Unveränderliches Reward-Ledger und Gegenbuchungen](adr-010-reward-ledger-und-gegenbuchungen.md)
- [ADR-011: Verbraucherspezifische Today-Präsentationsmodelle](adr-011-verbraucherspezifische-praesentationsmodelle.md)
- [ADR-012: Unidirektionaler Dashboard-Zustand](adr-012-unidirektionaler-dashboard-zustand.md)
- [ADR-013: Beobachtbare Präferenzen und vollständiger Renderzustand](adr-013-beobachtbare-renderpraeferenzen.md)
- [ADR-014: Fokuskarte mit explizitem Höhenbudget](adr-014-focuskarte-und-hoehenbudget.md)
- [ADR-015: Virtuelle Accessibility-Knoten für Satzkorrekturen](adr-015-virtuelle-satzaktionen.md)
- [ADR-016: Normalisierte Persistenz von Wiederholungsergebnissen](adr-016-normalisierte-wiederholungsergebnisse.md)
- [ADR-017: Aufgabenverwaltung, Zeitplatzierungen und Schritttransfers](adr-017-aufgabenverwaltung.md)
- [ADR-018: Gemeinsame Blattoberfläche und lokale Grain-Geometrie](adr-018-leaf-surface-und-grain-geometrie.md)
- [ADR-019: Eindeutige Today-Projektion, Rewards und Interaktionszustände](adr-019-today-zustand-rewards-und-aktionen.md)
- [ADR-020: Compilergrenzen für Domain und Today-Kern](adr-020-compilergrenzen.md)
- [ADR-021: Platzierungskarten und Archivbearbeitung im Alles-Tab](adr-021-alles-tab-platzierungskarten.md)
- [ADR-022: schrittweise Compose-Präsentationsarchitektur](adr-022-compose-presentation.md)
- [ADR-023: Ein State-Owner für Optionen, Berechtigung und Updater](adr-023-optionen-state-owner.md)
- [ADR-024: Terminbewusste Kombos und echte Verpflichtungen](adr-024-terminbewusste-kombos.md)
- [ADR-025: Mengenbasierte Schritt-Rewards und Tagesabschluss](adr-025-mengenbasierte-schritt-rewards.md)
- [ADR-026: Getrennte State-Owner für Today und App-Shell](adr-026-today-und-shell-state-owner.md)
- [ADR-031: Fokusprojektion, Zeilenidentität und Grain-Geometrie](adr-031-fokusprojektion-zeilenidentitaet-und-grain-geometrie.md)
- [ADR-032: Satzpunkte und Editorverlauf](adr-032-satzpunkte-und-editorverlauf.md), Trainingsanteile durch ADR-039 ersetzt
- [ADR-033: Ablaufkandidaten und gemeinsame Today-Blätter](adr-033-ablaufkandidaten-und-gemeinsame-today-blaetter.md)
- [ADR-034: Mobile Aufgabenverwaltung und kompakter Ablaufmonitor](adr-034-mobile-aufgabenverwaltung-und-ablaufmonitor.md)
- [ADR-035: Physische Migrationshistorie und frühere Upgrade-Fixtures](adr-035-physische-migrationshistorie-und-upgrade-fixtures.md)
- [ADR-036: Kachel-Editor und parallele Abläufe](adr-036-kachel-editor-und-parallele-ablaeufe.md)
- [ADR-037: Risikobasierte Verifikation und aktuelles signiertes Upgrade](adr-037-risikobasierte-verifikation-und-aktuelles-upgrade.md), Prüfauswahl durch ADR-042 ersetzt
- [ADR-038: Früher Diagnosezugang und geschützte Android-Einstiege](adr-038-frueher-diagnose-bootstrap.md)
- [ADR-039: Schrittnotizen ohne Trainingsassistent](adr-039-schrittnotizen-ohne-trainingsassistent.md)
- [ADR-040: Schritte direkt in Heute bearbeiten](adr-040-schritte-direkt-bearbeiten.md)
- [ADR-041: Dauer-Schritte und Satzpausen](adr-041-schritt-timer-und-satzpausen.md)
- [ADR-042: Persönliches Android-Zielprofil und vereinfachte Verifikation](adr-042-persoenliches-android-zielprofil.md)

## Einstieg nach Leseanlass

- Eine Funktion ändern oder einen Defekt untersuchen: [Architekturkarte und Einstiegstests](architecture-map.md#featurepfade).
- Verhalten, Darstellung oder Bedienung prüfen: [Teststrategie](teststrategie.md), [Homescreen](../reference/homescreen/README.md), [Aufgabeneditor](../reference/task-editor/README.md) und [Ablaufeditor](../reference/flow-editor/README.md).
- Eine APK veröffentlichen oder die Installation wiederherstellen: [Release-Anleitung](../releasing.md) und [Signatur und Recovery](../signing-and-recovery.md).
- Die UI-Technik für eine Änderung einordnen: [Wahl der Oberfläche](architecture-map.md#wahl-der-oberfläche).

[Frühere Geräteabnahmen und Messungen](https://github.com/ThonkTank/AI-Secretary/tree/7a677c7ee729de8b889d517699f1681bafc06604/docs) gehören zum jeweiligen Quellstand.

Einmalige Strukturmessungen bleiben beim geprüften Quellstand:
[Ablaufübergänge (#654)](https://github.com/ThonkTank/AI-Secretary/blob/9bada1771ea9055ffab53bc9fd725b82a7dfb766/docs/architecture/flow-transition-working-state.md),
[Kandidatenvergleich und Editor (#658)](https://github.com/ThonkTank/AI-Secretary/blob/c2fb8519752dfc1dc7ba38ddcc32e008d4756c7a/docs/architecture/structure-review-2026-12-21.md),
[Editor-Messung (#658)](https://github.com/ThonkTank/AI-Secretary/blob/c2fb8519752dfc1dc7ba38ddcc32e008d4756c7a/docs/architecture/task-draft-snapshot-measurement.md),
[Assistentenantworten (#660)](https://github.com/ThonkTank/AI-Secretary/blob/ac5d6c7c76b021af4ffa2a47aa9467e1a4eaaca4/docs/architecture/assistant-answer-contract-review.md).
Die dort referenzierten Versuchsprogramme gehören jeweils zu diesem Stand.
