# ADR-003: Occurrences und fortlaufende Vorhaben

- Status: angenommen
- Datum: 2026-08-15

## Kontext

Aufgaben können einmalig, wiederkehrend oder fortlaufend sein. Verpasste Termine sollen
nicht zu einem überwältigenden Rückstand anwachsen.

## Entscheidung

- Im Rückstandsmodus `COLLAPSE` darf pro aktiver Aufgabe und Tageszeit höchstens eine
  offene Occurrence existieren. Die getrennte Terminqueue für `ACCUMULATE` regelt
  [ADR-024](adr-024-terminbewusste-kombos.md).
- Beim regulären COLLAPSE-Tageswechsel wird die nicht durch Wiederaufnahme erhaltene offene
  Occurrence als `MISSED` historisiert. Nur unerledigte Schritte werden in eine heutige
  Occurrence übernommen; ungeerntete Gefäß-XP verfallen.
- Eine Teilernte wird als `HARVESTED_WITH_MISSED_STEPS` historisiert, wenn mindestens ein
  Schritt offen bleibt. Eine vollständig geerntete Occurrence bleibt `COMPLETED`.
- Verpasste Schritte werden am nächsten Kalendertag nachgeplant. Regulär fällige Schritte
  werden zusätzlich gemäß ihrem festen Rhythmus ergänzt und je Occurrence dedupliziert.
  Bei einer zurückgestellten offenen COLLAPSE-Ausführung werden fehlende regulär fällige
  Vorlagen in derselben Ausführung angehängt. Vorhandene Snapshots (auch erledigte),
  Identitäten, Reihenfolge, Fortschritt und Wiederaufnahmezeitpunkte bleiben erhalten.
- Tägliche, Intervall- und Wochentagswiederholungen werden vom geplanten Termin aus
  weitergerechnet, unabhängig vom tatsächlichen Abschluss. `Task.nextDueOn` ist dabei
  ausschließlich der persistierte Planungscursor; Completion und Undo dürfen ihn nicht
  zurücksetzen.
- Wochentagswiederholungen bleiben an den ausgewählten Kalendertagen verankert.
- Abgeschlossene Occurrences bleiben als Historie bestehen.
- Das Dashboard zeigt pro Task und Tageszeit höchstens einen offenen Eintrag. Eine offene
  Occurrence hat Vorrang vor einer heute abgeschlossenen Occurrence desselben Tasks.
- Undo einer regulären `SCHEDULED`-Ernte von heute wird in beiden Rückstandsmodi
  abgelehnt, wenn eine andere offene Nicht-Flow-Occurrence desselben Tasks im selben
  persistierten Slot existiert. Andere Slots blockieren nicht. Bei `COLLAPSE` schützt
  dies die Ein-Offene-Occurrence-Invariante; bei `ACCUMULATE` bleibt der Konfliktschutz
  innerhalb der Terminqueue erhalten. Condition-Undo prüft offene Nicht-Flow-Occurrences
  taskweit, Flow-Undo bleibt beim Flow-Vertrag. `ENDED_FOR_TODAY` hat einen eigenen
  Konfliktvertrag: `COLLAPSE` prüft alle offenen Occurrences im selben Slot,
  `ACCUMULATE` erlaubt den Rücksprung trotz Rückstand. Die Historie zeigt bekannte
  Queuekonflikte an, die Schreibtransaktion prüft die gesamte Undo-Zulässigkeit erneut.
- Ein einmaliger Task wird nach Abschluss archiviert.
- Ein fortlaufendes Vorhaben bleibt offen, bis seine ausdrücklich benannte Bedingung erfüllt
  wird. Der Abschluss der Bedingung archiviert das Vorhaben und vergibt höchstens einmal XP.
- Das Erzeugen fälliger Occurrences ist ein expliziter Schreibvorgang. Eine reine
  Dashboard-Abfrage darf keine Occurrence materialisieren.
- Die aktive Domäne unterscheidet `SCHEDULED` und `CONDITION` über `OccurrenceKind`.
  Condition-Abschlüsse werden im Reward-Ledger zusätzlich als `CONDITION_COMPLETION`
  klassifiziert. Der Data-Layer erkennt bestehende Schema-7-IDs mit `condition:` einmalig als
  Kompatibilitätsadapter; Fachlogik und Rewardberechnung prüfen kein Stringpräfix mehr.

## Konsequenzen

Die Datenbank muss die Ein-Offene-Occurrence-Regel durch Transaktionen und möglichst durch
eine überprüfbare Invariante schützen. Refresh und Query werden als getrennte Use Cases
modelliert.

Abschluss, Teilernte, Undo und Condition-Close laufen über einen transaktionalen
`CompletionService`. Eine Ernte darf vorhandene Gefäß-XP auch bei offenen Schritten
gutgeschreiben; die offenen Schritte werden danach als verpasst nachgeplant.
Übertragene Schritte tragen fachlich ihre Ursprungs-Occurrence und den Grund
`UNFINISHED_STEP`; die persistente Speicherung dieser Provenienz ist Bestandteil der nächsten
Schema-Migration.
Ein reiner Zustandsautomat führt Occurrence-/Schrittübergänge aus, ein reiner
`RewardCalculator` berechnet Rewards, und ein `ScheduleProjector` projiziert Archivstatus und
Folgetermine aus einem typisierten Occurrence-Snapshot. Die Projektion verändert den
Planungscursor nicht. Dafür lädt das Repository gezielt nur das früheste offene und das letzte
abgeschlossene Vorkommen statt der vollständigen Historie.
