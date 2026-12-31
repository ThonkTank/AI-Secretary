# Arbeitsstand

Basis c3438959e659647c208fe7643bc40a7109910bb1. Vor Einstieg [Ablauf](README.md) lesen. Nur Analyse, keine Produktänderungen. Pilotbasis oben. Aktuelle Messbasis 320ac00d6ef81eef12f1a854357dd6f5b708ba9a.

| ID | Zustand | Ergebnis und nächster Schritt |
| --- | --- | --- |
| Pilot P1 | DONE | Frischer Prüfer bestätigte T1 in [Komponenten](COMPONENTS.md), alle Dateizahlen und Bytes. Direkter ALL-Zähltest mit Vorlagen in den geprüften Tests nicht gefunden. |
| Pilot P2 | DONE | Frischer Agent fand T2 über Remote-Status. Unabhängiger Review bestätigte Kopien, Zuständigkeit und Testbelege. #668 integriert am 320ac00d. |
| 0 | REVIEW | Messung und vier Änderungspfade in COMPONENTS.md. Nach unabhängiger Kontrolle und bestätigtem Squash von refactor/auto-baseline Phase 1 beginnen. |
| 1 | OPEN | Git-Baum gegen die aktualisierten Bereiche in beide Richtungen prüfen. Danach Phasen 2–12 gemäß Ablauf. |

## Bereits laufende Arbeiten

#485, #487–489 mit aktuellem Code abgleichen. #642 und #664–666 sind integriert. Der offene Entwurf #491 ist keine zweite Implementierungsvorgabe. Die [Compose-Vorschau](../implementation/tagesliste-compose.md) bleibt isoliert. Für produktive Umschaltung und Rückbau fehlen physischer Bedienvergleich und Paritätsnachweis. 64 Ausführungen im A/B-Vergleich und 1.200 Einträge im Funktionstest unterscheiden. Offene Arbeiten wie #667 (Messung und Filter) und #663 (Editor) vor jeder Überschneidung neu prüfen. Keine fremden PRs übernehmen.
