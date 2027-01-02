# V2 · Umsetzung und Abschluss

Für alle Phasen gilt [AGENTS.md](../../AGENTS.md). Pro zusammenhängender Änderung eigener Themenbranch mit PR gegen main. Endgültigen Diff unabhängig prüfen. Nur bei grünen erforderlichen Checks einschließlich PR-Gate am letzten Head per Squash integrieren. Fehlende, abgebrochene oder veraltete Nachweise ersetzen. Merge-Commit und Ergebnis auf Remote-main prüfen. Keine direkten main-Pushes oder erzwungenen Updates.

## Verbindliche Laufregeln für Umsetzung und Abnahme

Jeder Lauf prüft zuerst den aktuellen Remote-`main`, eigene V2-PRs und `refactor/v2-*`-Branches gegen den letzten gesicherten Stand. Nur PRs mit Titelpräfix „AutoSecretary V2“ werden bearbeitet. Konkrete Aufgaben, Fehlerfälle, fachliche Entscheidungen und Abnahmeszenarien stehen in den verknüpften Projektunterlagen; fremde Backlog-Arbeit bleibt unverändert.

Umsetzung und Endabnahme verwenden dieselben appweiten Vorher-Nachher-Szenarien über alle betroffenen Bedienwege und weisen Fehler, Rücknahme, Neustart, Offline, Upgrade und Gerätewirkung getrennt nach. Keine Prüfung wird abgeschwächt, keine manuelle Zwischenfreigabe eingeführt und kein Funktions-, Daten-, Schutz- oder Gerätevertrag entfernt. Nach dem integrierten, unabhängig verifizierten „AutoSecretary V2 FINAL“ wird ausschließlich die V2-Automation pausiert.

## 10 · Umbau

Nach unabhängiger Abnahme der Planung mit der größten belegten Entlastung und ihren Voraussetzungen beginnen. Ist-Verhalten vorab reproduzieren. Bei begründeten Änderungen aus Abschnitt 5 das Ziel in Regressionstests festhalten, bestehende Schutzfälle und unveränderte Zusagen weiter prüfen. Abweichungen zwischen Ziel und Tests ausdrücklich auflösen. Fachliche Einheit einschließlich Aufrufern, Wiederherstellung, Tests und Dokumentation umstellen. Ersetzte Pfade entfernen. Reale Aktivierung, Gesamtgewinn und Gegenfälle am endgültigen Diff prüfen. Keine Prüfung abschwächen. Bei widerlegter Annahme betroffene Entscheidung erneut öffnen. Fehler selbst beheben und nachprüfen. Nur konkrete unlösbare Hindernisse lokal blockieren und regelmäßig neu prüfen.

## 11 und 12 · Endabnahme

Am integrierten main unabhängig Inventar, alle Zielentscheidungen, Verträge, UI, CI, Geräte-, Offline-, Installations- und Upgradenachweise prüfen. Jede Bedienentscheidung unabhängig auf allen betroffenen Wegen mit gleicher Ausgangslage einschließlich Fehler und Rücknahme prüfen. Quellvorgaben erneut abgleichen. Änderungsszenarien mit gleicher Methode wiederholen, nach Möglichkeit isolierte echte Diffs erproben. Verfehlte Ziele und fehlende Belege nacharbeiten. Temporäre Unterlagen erst nach belegtem Abschluss über AutoSecretary V2 FINAL entfernen. Abschlussbelege im PR erhalten. Integrierten Endstand verifizieren, Abschluss melden und nur die V2-Automation pausieren.


## Phase-6-Folgepflichten aus dem appweiten Vergleich

Die Umsetzung muss die vier dokumentierten Vergleichsszenarien über alle jeweils betroffenen Bedienwege wiederholen. Insbesondere dürfen ein Einzelaufschub und eine geänderte Satzdarstellung keine anderen fälligen Schritte unterdrücken; eine Definition wird entweder vollständig oder gar nicht gespeichert; ein Flow-Schritt wird mit gleicher Topologie, Undo- und Recovery-Semantik angehängt. Der konkrete #504-Fall bleibt verbindlich: A wird auf morgen verschoben, B–D bleiben am Folgetag erneut ausführbar, A erscheint bei COLLAPSE genau einmal; B–D dürfen nicht pauschal als übersprungen gelten. Für #519 ist die heutige Zuordnung zum ältesten offenen Ziel nur Ist-Verhalten: vor Umsetzung müssen Paarungsschlüssel, 1:1-Belegung, ungepaarte Fälle und Auswirkungen auf Teilwerte, Pflichten, XP, Timer, Reihenfolge und Undo entschieden und geprüft werden. Korrektur, Fehler, Rücknahme, Neustart, Offlinebetrieb, Upgrade und Gerätewirkung werden als eigene Prüfpunkte ausgewiesen.

Strukturelle Vereinfachungen aus M8–U3 werden erst nach dem Elternvergleich umgesetzt. Tests dürfen keine Schutz- oder Verhaltenspflicht abschwächen. Für jede Änderung sind Zustandsquelle, Übergabe, Rückweg und entfallene Doppelberechnung im PR zu benennen; die unabhängige Endabnahme prüft dieselben Szenarien erneut am integrierten SHA. 

## Laufender Umbau P-Y6-R1

- Themenbranch: `refactor/v2-07-p-y6-atomic-queue`, Basis `main@a94ee9ea4fe1f73a9a7590eb089f2739a0fd16da`.
- Produktänderung: `app/src/main/java/de/thonktank/autosecretary/presentation/today/TodayViewModel.java`; Acknowledge und Enqueue mutieren die Queue, erzeugen den Snapshot und veröffentlichen `TodayScreenState.withRewards(...)` jeweils innerhalb desselben `stateLock`-Abschnitts. Der ungenutzte Zwischenpfad `publishRewards(Snapshot)` entfällt.
- Unverändert: öffentliche Screen-State-Struktur, Reward-IDs/FIFO, Aktionstypen, Renderer, Room/Reward-Ledger, Timer/Wake, Widget, Kalender, Offline-, Prozess-, Installations- und Upgradeverträge.
- Pflichtnachweise vor Merge: deterministischer Interleaving-Test für [A,B]→Acknowledge/Enqueue, bestehende Reward-/Today-/Room-/Lifecycle-Suite, Fehler-/Offline-/Rebind-/Neustart-Probe, Native/Compose/Prototype-Parität, Geräte-/API-37-, Installations-/Upgrade- und CI-Gates. Keine Prüfung wird abgeschwächt.
- Falls der Interleaving-Nachweis eine weitere Zustandsquelle oder einen sichtbaren Unterschied zeigt, wird der Themenumbau zurückgenommen bzw. neu zugeschnitten; kein pauschaler Generation-Vertrag wird daraus abgeleitet.
