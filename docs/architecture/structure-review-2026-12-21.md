# Strukturrunde vom 21. Dezember 2026

Ausgangspunkt: `4c6b4a3ce495fc13a1bba6a19e9ee346c7c6e519`.
Geprüft wurden Fachcode, Persistenz, Projektionen, Plattformdienste, Editoren,
Assistent, Build, Auslieferung, Tests und Dokumentation. Drei unabhängige
Bestandsaufnahmen ergänzten die Prüfung. Die offenen PRs #491, #502, #545,
#630, #640 und #641 wurden nicht verändert.

## Ziel und Auswahl

Das ideale System entscheidet fachliches Verhalten einmal, speichert es an einer
klaren Transaktionsgrenze und leitet Anzeigen daraus ab. Unveränderliche Werte
brauchen keine zweite Feldsammlung, um als Ausgangsstand erhalten zu bleiben.
Diese Runde vereinfacht deshalb den semantischen Ausgangsstand des Aufgabeneditors.
Die Entscheidung folgt dem Nutzen **nach** Berücksichtigung der neuen Kosten:

| Kandidat | Häufigkeit und Reichweite | Nutzen und Gegenposition | Entscheidung |
| --- | --- | --- | --- |
| Tagesvorbereitung zwischen App, Widget und Assistent teilen | Jede relevante Datenänderung und jeder neu lesende Verbraucher; höchste Laufzeitreichweite | Vermeidet wiederholte Planung. Ein Tagescache oder eine Tabellenliste übersieht jedoch Überträge, Teilabschlüsse, Ankerprüfung und zeitgesteuerte Ablaufbereitschaft. Ein vollständiger Revisionsvertrag müsste alle Schreiber, Uhr und Termine erfassen. Gemeinsames Warten verändert außerdem die belegte Nebenläufigkeit. | Größter theoretischer Hebel, aber kein belegter Gewinn an Einfachheit bei Verhaltensgleichstand. |
| Nur fällige Aufgaben für die Planung lesen | Jede Tagesvorbereitung | Bereits schmale, gebündelte Leseverträge. Ein neuer SQL-Fälligkeitsentscheid dupliziert Fachregeln und übersieht alte offene Arbeit ohne neue Fälligkeit. | Bestehende autoritative Planung erhalten. |
| Kartendetails erst beim Aufklappen projizieren | Jede Dashboardprojektion, einschließlich großer Listen | Weniger Detailallokationen möglich. Die eingeklappte Karte benötigt bereits Schrittzustände, nächste Aktion und XP; eine zweite Zusammenfassung würde dieselben Entscheidungen wiederholen oder Arbeit auf die Interaktion verlagern. | Keine zweite Projektion oder verzögerte Zustandsquelle. |
| Ein gemeinsamer voller App-/Widget-Snapshot | App und alle Widgets | Spart möglicherweise Reads, zwingt aber XP-, Historien- und Detaildaten in den bewusst schmalen Widgetpfad. Die Reihenfolge ist bereits in `TodayQueue` gemeinsam entschieden. | Payloads bleiben verbraucherspezifisch. |
| Ereignisspeicher statt Room-Use-Cases | Gesamte Produktlebensdauer | Einheitliche Wiederholung denkbar, aber neue Replay-, Versions- und Migrationsverträge für bestehende Daten. Transaktionen, Quittungen und Timerfolgen haben bereits eindeutige Besitzer. | Kein belegter Vorteil für einen grundlegenden Speicherwechsel. |
| Hosttests von Modellassets trennen | Jeder Host-/Voll-PR | Ein Gradle-Dry-Run bestätigt Modellvorbereitung im Hosttestgraphen; das Modell umfasst 639.029.504 Bytes. Host und Gerät teilen jedoch denselben Instrumentation-Variant. Aufrufabhängige Assets gefährden gemischte Builds; ein neuer Variant verlangt einen zweiten Paritätsvertrag. | Reale Kopplung, aber keine gemessene Nettoersparnis und zusätzliche Buildkomplexität. |
| Workflowtests semantisch statt textuell prüfen | Jede Änderung an der Auslieferung | 662 Zeilen im Workflowvertrag, 259 Text-/Regex-Prüfstellen. Ein YAML-Parser allein beweist weder Signier- noch Ausführungssemantik; unabhängige Schutzbedingungen bleiben nötig. | Kein pauschaler Ersatz. |
| Architekturkarte aufteilen | Jede Orientierung im Projekt | 974 Zeilen, davon ein großer Heute-Abschnitt. Aufgabenbezogene Einstiege existieren bereits. Aufteilung verbessert Navigation, beseitigt aber keine produktive Zustandsübersetzung. | Nicht die wertvollste eigenständige Runde. |
| Semantischen Editor-Ausgangsstand auf unveränderlichen Entwurf stützen | Jede Editoraktion, Änderungsprüfung, Undo und Assistentenprüfung | Entfernt die zweite Sammlung aller Entwurfsfelder, erneute Schrittkopien und Rückübersetzung. Keine neue Persistenz, kein zusätzlicher Prozessbesitzer und kein zweiter Buildpfad. | Umsetzen und gegen den Ausgangsstand messen. |

Die Auswahl behauptet weder, dass der Editor die meiste Laufzeit verbraucht, noch
dass alle größeren Umbauten unmöglich wären. Sie beseitigt eine nachweisbare
Doppelrepräsentation, ohne deren Aufwand durch einen neuen Synchronisationsvertrag
zu ersetzen. Ein bloßer Cache des bisherigen Snapshots wäre zwar schneller, ließe
aber die Feldkopie und Rückübersetzung als Wartungskosten bestehen.

## Häufiger Ablauf und bestehende Autoritäten

Beim Erfassen eines Schritts lässt `TodayViewModel` den Fachbefehl ausführen.
`DatedCommands` bestimmt den Tag innerhalb der Transaktion. `StepExecutionService`
liest den aktuellen Schritt und sein Vorkommen, schreibt Fortschritt und Buchung
und führt gegebenenfalls den Ablauf weiter. `RoomTransactionRunner` gleicht Timer
gegen den endgültigen Zustand ab; Plattformeffekte folgen erst nach dem Commit.
Room-Invalidierung löst Vorbereitung, datierten Dashboardread und Projektion aus.
Ein Neustart liest dieselben gespeicherten Werte. Ein zweiter späterer Toggle ist
bewusst Undo und darf nicht als doppelte Zustellung unterdrückt werden.

Die bestehende Nebenläufigkeitsprobe
`XpComboRobolectricTest.concurrentCurrentDayConsumersAcrossMidnightPreserveHarvestAndQueue`
hält zwei Leser vor dem Writer an, während der Assistent seine Vorbereitung
abschließt. Ein globaler In-flight-Cache dürfte diese Unabhängigkeit nicht verlieren.
Die vorhandenen Planungstests decken 1.003 Aufgaben, Historienwachstum von 100 auf
500 Einträge und 1.001 auflaufende Vorkommen in einer `OpenWork`-Zeile ab. Diese
Zahlen beschreiben vorhandene Testfälle, keine in dieser Bestandsaufnahme gemessenen
Laufzeitwerte.

Im gewählten Editorpfad erzeugt eine Eingabe einen unveränderlichen
`TaskEditorDraft`. `EditorUiState` vergleicht ihn mit dem semantischen Ausgangsstand;
`TaskEditorEdits` hält bis zu 40 Undo-Entwürfe. Der Sitzungsspeicher schreibt einen
revisionierten Checkpoint. Wiederherstellung übernimmt die Revision, damit ein alter
Host nicht nachträglich überschreibt. Speichern verwendet die Sitzungsquittung und
Ausgangs-/Zieldefinition in `SaveTaskConfiguration`, prüft konkurrierende Änderungen
und bereitet anschließend den Tag vor. Die neue Anzeige entsteht wieder aus Room.
Die Änderung betrifft nur die Repräsentation des semantischen Ausgangsstands.
Titel-Normalisierung, Ignorieren des nächsten Entwurfszählers, alte Bundlefelder,
Konfliktprüfung und alle Schreibgrenzen bleiben verbindlich.

## Nachweise

Der [Vorher-/Nachher-Vergleich](task-draft-snapshot-measurement.md) beschreibt
Messprogramm, Lastfälle, Werte und Grenzen. Host-, Wiederherstellungs-, Room- und
native Tests laufen über den unveränderten PR-Prüfvertrag auf GitHub Actions.
Ein synthetischer Allokationsvergleich ist kein gemessener Gerätegeschwindigkeitsgewinn.
