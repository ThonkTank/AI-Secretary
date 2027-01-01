# V2 · Vom Verhalten zur Struktur

## 6 · Von unten nach oben

Die IDs in [COMPONENTS](COMPONENTS.md) und die Nachträge in [STATUS](STATUS.md) einschließlich S6b bilden die Prüfliste. Zuerst T1 und T2 sowie alle Überschriften der Blattprüfungen, dann Ketten, Gruppen und Inventurbereiche mit Änderungen am aktuellen main abgleichen. Zu große Einheiten nachvollziehbar teilen. Fehlende V2-Einträge sind offen. Keine historische A/B/C-Prüfung zählt als neuer Entwurf.

Jede Einheit auch aus Nutzersicht prüfen, rückwirkend bei neuen Vorgaben. Gleiche oder ähnlich wirkende Aktionen über alle Bedienwege hinweg verknüpfen. Auch einzelne umständliche Abläufe untersuchen. Ausgangslage konstant halten und Ziel, Erwartung, tatsächliches Ergebnis, Aufwand, Rückmeldung, Fehler und Rücknahme vor und nach dem Entwurf vergleichen. Beobachtung, statische Ableitung und offene Geräteprobe unterscheiden. Bei belegtem Vorteil Verhalten und nötige UI-Details angleichen. Sinnvolle Unterschiede durch Kontext, Ziel oder Schutz verständlich machen. Reine Codeersparnis genügt dafür nicht.

Für jedes Blatt alle zugehörigen Dateien lesen. Benenne reale Abnehmer, nötige Entscheidungen, erzwungene Arbeit, einfachsten vollständigen Ablauf und die übergeordnete Änderung, die das Blatt entbehrlich machen könnte. Belege am Quelltext und Gegenproben mit IDs in [TARGET](TARGET.md) bündeln. Offen gebliebene Konflikte zum zuständigen Elternteil tragen.

Je Kette, Gruppe und Bereich aus den konkreten Kindbefunden unabhängig konkurrierende Zuschnitte entwickeln. Verfolge Ereignis, Zustand, Speicherung, Gerätewirkung und Rückweg soweit zutreffend. Vergleiche, welche Verantwortung samt alten Aufrufern wirklich entfällt und welche Kosten anderswo entstehen. Begründe Auswahl oder Kombination. Überschneidungen explizit auflösen, gegenteilige Befunde zurückspielen. Vor Phase 7 ID-Mengen und Pfadabdeckung unabhängig gegen den aktuellen Baum prüfen.

### Aktueller Blatt-Schnitt

Auf `main` `3979e750` werden als nächstes Y5, Y7, Y8, Q2, Q7 und Q8 vollständig verfolgt. Die Befunde stehen in [TARGET](TARGET.md#6--phase-6-blattbefunde-auf-3979e750) und bleiben bis zum Elternvergleich Arbeitsunterlage. Y5/Y8 dürfen nur defensive Kopien und doppelte Projektion entfernen; die Auswahlregel für „Alle“, Flow-/Vorlagenidentitäten und kompakte Aktionen sind beobachtbares Verhalten. Y7 bleibt eine stabile typisierte Grenze, bis V1 die Aufrufer tatsächlich vereinigt. Q2 vergleicht Commit-/Veröffentlichungskanal gegen Versionsschutz; Q7 erhält Receipt-, Restore- und Zielschutz; Q8 trennt neue Sätze von Korrekturen und führt die Satzpausenentscheidung erst nach dem Bearbeitungsindex aus. Die Vorgaben aus [#504](https://github.com/ThonkTank/AI-Secretary/issues/504) und [#519](https://github.com/ThonkTank/AI-Secretary/issues/519) gelten für die Rückwege mit.

Vor einer Kettenauswahl sind für diesen Schnitt mindestens folgende Wege mit gleicher Ausgangslage zu vergleichen: Heute/Alle und Flow-Projektion, Dashboard/Prototyp/Widget/Dialog-Aktion, A→B mit Quittung zwischen beiden Zuständen, Schritt-Neuanlage nach verlorener Antwort sowie neuer Satz gegen Korrektur bei laufender Pause. Statische Ableitung, isolierte JVM-/SQLite-Probe, Room/Robolectric, Geräte-, Offline- und Upgrade-Nachweis getrennt ausweisen.

## 7 · Vergleich

Mehrere Gesamtentwürfe aus den Einzelentscheidungen zusammensetzen und unabhängig angreifen. Zuerst Wartbarkeit, Verständlichkeit, Effizienz, Kopplung, KISS, DRY und YAGNI vergleichen. Migration gesondert kalkulieren. Für Bestand und Kandidaten dieselbe mehrteilige UI-Änderung, persistentes Aufgabenfeld, Sortierung und Wiederanlauf durchspielen. Eingriffsdateien von bloßen Prüfstellen trennen. Entscheidungen, Zustandsquellen, Übergaben und doppelte Berechnung ausweisen. Schätzungen markieren. Bei ähnlichem Aufwand neu entwerfen oder konkret belegen, weshalb weitere Vereinfachung schadet.

## 8 und 9 · Rückweg

Von Bereich bis Blatt jede ID mit Zielort, Abnehmern, Begründung und Nachweis verknüpfen. Behalten, vereinfachen, zusammenlegen, teilen, ersetzen oder entfernen. Widersprüche iterativ lösen. Erst dann [Umbauten](PACKAGES.md) nach messbarem Nutzen und echten Abhängigkeiten planen. Je Umbau Quellen, betroffene Bedienwege und erwartete Ergebnisse bis zu Regressionstests und Rückfall verfolgen. Vollständigkeit, technischen und nutzerseitigen Nutzen, Schutz und Rückfall unabhängig prüfen und Lücken vor der Umsetzung schließen.
