# V2 · Umsetzung und Abschluss

Für alle Phasen gilt [AGENTS.md](../../AGENTS.md). Pro zusammenhängender Änderung eigener Themenbranch mit PR gegen main. Endgültigen Diff unabhängig prüfen. Nur bei grünen erforderlichen Checks einschließlich PR-Gate am letzten Head per Squash integrieren. Fehlende, abgebrochene oder veraltete Nachweise ersetzen. Merge-Commit und Ergebnis auf Remote-main prüfen. Keine direkten main-Pushes oder erzwungenen Updates.

## 10 · Umbau

Nach unabhängiger Abnahme der Planung mit der größten belegten Entlastung und ihren Voraussetzungen beginnen. Ist-Verhalten vorab reproduzieren. Bei begründeten Änderungen aus Abschnitt 5 das Ziel in Regressionstests festhalten, bestehende Schutzfälle und unveränderte Zusagen weiter prüfen. Abweichungen zwischen Ziel und Tests ausdrücklich auflösen. Fachliche Einheit einschließlich Aufrufern, Wiederherstellung, Tests und Dokumentation umstellen. Ersetzte Pfade entfernen. Reale Aktivierung, Gesamtgewinn und Gegenfälle am endgültigen Diff prüfen. Keine Prüfung abschwächen. Bei widerlegter Annahme betroffene Entscheidung erneut öffnen. Fehler selbst beheben und nachprüfen. Nur konkrete unlösbare Hindernisse lokal blockieren und regelmäßig neu prüfen.

## 11 und 12 · Endabnahme

Am integrierten main unabhängig Inventar, alle Zielentscheidungen, Verträge, UI, CI, Geräte-, Offline-, Installations- und Upgradenachweise prüfen. Jede Bedienentscheidung unabhängig auf allen betroffenen Wegen mit gleicher Ausgangslage einschließlich Fehler und Rücknahme prüfen. Quellvorgaben erneut abgleichen. Änderungsszenarien mit gleicher Methode wiederholen, nach Möglichkeit isolierte echte Diffs erproben. Verfehlte Ziele und fehlende Belege nacharbeiten. Temporäre Unterlagen erst nach belegtem Abschluss über AutoSecretary V2 FINAL entfernen. Abschlussbelege im PR erhalten. Integrierten Endstand verifizieren, Abschluss melden und nur die V2-Automation pausieren.


## Phase-6-Folgepflichten aus dem appweiten Vergleich

Die Umsetzung muss die vier dokumentierten Vergleichsszenarien über alle jeweils betroffenen Bedienwege wiederholen. Insbesondere dürfen ein Einzelaufschub und eine geänderte Satzdarstellung keine anderen fälligen Schritte unterdrücken; eine Definition wird entweder vollständig oder gar nicht gespeichert; ein Flow-Schritt wird mit gleicher Topologie, Undo- und Recovery-Semantik angehängt. Korrektur, Fehler, Rücknahme, Neustart, Offlinebetrieb, Upgrade und Gerätewirkung werden als eigene Prüfpunkte ausgewiesen.

Strukturelle Vereinfachungen aus M8–U3 werden erst nach dem Elternvergleich umgesetzt. Tests dürfen keine Schutz- oder Verhaltenspflicht abschwächen. Für jede Änderung sind Zustandsquelle, Übergabe, Rückweg und entfallene Doppelberechnung im PR zu benennen; die unabhängige Endabnahme prüft dieselben Szenarien erneut am integrierten SHA.