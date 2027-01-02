# ADR-010: Unveränderliches Reward-Ledger und Gegenbuchungen

- Status: angenommen
- Datum: 2026-08-21

## Kontext

Bis Schema 6 lagen die tatsächlich angewandten XP- und Kombodeltas als veränderliche Felder
direkt auf `Occurrence` und `OccurrenceStep`. Dadurch waren Zustandsautomat, Anzeigeprojektion
und Abrechnungsbeleg gekoppelt. Ein Undo löschte diese Felder und transportierte seine Richtung
zusätzlich über ein boolesches `reversed`. Atomare Aktionen mit mehreren Schrittbuchungen und
einer Ernte ließen sich nicht als eine Transaktion beschreiben.

## Entscheidung

Schema 7 führt `reward_bookings` als append-only Ledger ein. Jede Buchung besitzt eine eindeutige
Buchungs- und Transaktions-ID, Occurrence, optionalen Schritt, Owner, Art, Ziel (`VESSEL` oder
`HEAD`), vorzeichenbehaftete XP- und Kombodeltas, Buchungsdatum sowie optional die Referenz auf
die stornierte Originalbuchung.

Undo verändert oder löscht keine Originalbuchung. Es fügt genau eine `REVERSAL`-Buchung mit den
exakt negierten Deltas hinzu. Ein eindeutiger Index auf `reversesBookingId` verhindert eine zweite
Gegenbuchung für dasselbe Original auch bei einem Retry, solange der vorhandene
Gegenbeleg besteht. Ein späterer erneuter Abschluss erzeugt
eine neue Originalbuchung und eine neue Transaktions-ID.

`stats.xp` und `combo_progress` bleiben materialisierte Projektionen für schnelle Lesezugriffe.
Sie werden innerhalb derselben Room-Transaktion wie Ledger und Zustandswechsel aktualisiert; das
Ledger ist die Quelle der exakten Undo-Deltas. Nur `HEAD`-XP verändern `stats.xp`. `VESSEL`-XP
bilden den eingesammelten Schrittwert und werden beim Ernten durch die Routine-Regel bewertet.

Die Migration 6→7 überführt vorhandene Schritt- und Occurrence-Rewards in `LEGACY_STEP`- und
`LEGACY_COMPLETION`-Buchungen, ohne Statistiken oder Komboprojektionen erneut zu erhöhen.
Anschließend entfernt sie die Rewardfelder aus den aktiven Tabellen und Domänenmodellen.
Dashboard und UI lesen eingesammelte beziehungsweise vergebene XP aus gebündelten
Ledger-Projektionen.

Schema 14 ergänzte `reward_assignments` als veränderliche Zuordnungsprojektion außerhalb des
Ledgers. Sie ordnete eine bestehende Buchung optional einem anderen Vorkommen zu. Fehlte
eine Zeile, blieb `reward_bookings.occurrenceId` wirksam. Die Reward-Abfragen projizierten die
effektive Occurrence mit `COALESCE(reward_assignments.occurrenceId,
reward_bookings.occurrenceId)`. Ein Schritttransfer änderte ausschließlich diese Zuordnung und
niemals Buchungs-ID, Transaktions-ID, Deltas, Owner oder ursprüngliche Occurrence der Ledgerzeile.

Die historische Zuordnung aus Schema 14 wird mit Schema 37 abgelöst: `occurrenceId`
bleibt der unveränderliche Entstehungsort ohne löschenden Fremdschlüssel.
`effectiveOccurrenceId` ist der einzige Occurrence-Lebensdaueranker mit CASCADE-FK und Index;
der Schritt-FK bleibt erhalten. Domänenleser erhalten beide Identitäten explizit und unverändert.
Ein Transfer aktualisiert in derselben Snapshot-Transaktion ausschließlich den wirksamen
Anker aller Schrittbuchungen einschließlich Stornos. Eine nach Transfer neu erstellte Gegenbuchung
entsteht am dann wirksamen Ort. Die bisherige Zuordnungstabelle und ihre Projektion entfallen.
Schrittlose Buchungen behalten ihren wirksamen Anker; Löschen einer früheren Quelle entfernt
keinen transferierten Beleg. Tatsächliche Besitzer- oder Schrittlöschung bleibt zulässig.
Die Migration 36→37 übernimmt auch FK-gültige widersprüchliche historische Zuordnungen
unverändert nach der bisherigen COALESCE-Regel. Abweichende Schritt- oder Stornobesitzer
sind keine Start-Gates; sie werden weder normalisiert noch als neue fachliche Wahrheit
interpretiert. Fehlende Originale und negative Rohsalden bleiben erhalten. Nur die
verlustfreie, strukturell gültige Kopie ist Migrationsvoraussetzung. Reguläre neue
Transfers müssen weiterhin Snapshot und Schrittbuchungen atomar gemeinsam zuordnen.
Reguläre Original-/Stornopaare eines Schritts teilen damit ihre Lebensdauer. Bei bereits
getrennten Altzuordnungen gilt auch nach dem Upgrade der tatsächliche Löschvertrag:
Die autorisierte Löschung des wirksamen Besitzers entfernt dessen Beleg ohne Rückfall auf
die historische Herkunft. Wird so ein getrenntes Storno gelöscht, kann sich der Saldo des
verbleibenden Besitzers ändern und der Unique-Index schützt nicht mehr vor einer weiteren
Gegenbuchung des Originals. Das Upgrade selbst erhält beide Belege; es korrigiert keine
widersprüchliche Historie.

Schema 18 ergänzt `COMBO_DECAY` als unveränderliche Ledgerart. Sie enthält nur das tatsächlich
angewandte negative Kombodelta; die zugehörige Owner-/Datums-Auswertung liegt unabhängig davon
in `combo_decay_events`, damit auch eine Auswertung bei bereits null Punkten idempotent bleibt.
Welche echten Termine eine Auswertung erlauben, definiert
[ADR-024](adr-024-terminbewusste-kombos.md).

Schema 19 ergänzt den optionalen eingefrorenen vollen Planwert `plannedXp` und die Buchungsart
`STEP_ADJUSTMENT`. Mengen- und Korrektureingaben hängen damit vorzeichenbehaftete Differenzen an,
ohne frühere Buchungen oder nachträglich geänderte Komborichtlinien neu zu bewerten.

`RewardReceipt` enthält eine Transaktions-ID und die zugehörigen Buchungen. Seine XP- und
Kombowerte sind vorzeichenbehaftet; Animation und Darstellung leiten die Richtung aus dem
Vorzeichen ab. Ein separates Reverse-Flag existiert nicht mehr.

## Konsequenzen

Historie, Undo, Re-Completion, Schritttransfers und Restart sind nachvollziehbar, ohne fachliche
Belege zu überschreiben. Eine Widget-Komplettaktion kann mehrere Schrittbuchungen und die
Kopf-Buchung mit derselben Transaktions-ID atomar ausführen. Die gebündelten Lesewege für offene Karten und abgeschlossene Tageshistorie beschreibt die
[Architekturkarte](architecture-map.md#today-datenfluss). Tests prüfen sowohl den effektiven neuen Besitzer als
auch die Byte-für-Byte unveränderten fachlichen Felder der ursprünglichen Ledgerbuchung.

`RewardLedger` unterscheidet den vorzeichenbehafteten Netto-VESSEL-Saldo von der
verbleibenden Erntebasis (Netto-VESSEL abzüglich der in
`PARTIAL_HARVEST.plannedXp` belegten Basis, erst danach auf null begrenzt).
Den Netto-HEAD-Saldo für die Tageshistorie liefert `RewardReader.historyXp` getrennt davon.
Tageswechsel und Nullabschluss behalten ihre Rohsaldo-Prädikate. Der letzte eingefrorene
VESSEL-Plan für Mengen-Korrekturen wird unabhängig von der Auswahl aktiver Originale
gelesen; die bisherige Anzeige-Leseordnung bleibt erhalten. Abschluss- und Schritt-Undo
verwenden dieselbe Storno-Erkennung mit ihren unterschiedlichen Originalfiltern.
`DashboardTask` transportiert die vollständige Erntebasis und Routineklassifikation auch
bei gefilterten Schrittzeilen; Fokus und Timeline übernehmen sie, während sichtbarer
Füllstand und Aktionsbindung getrennte Präsentationswerte bleiben.

[TodayExecution](../../core-domain/src/main/java/de/thonktank/autosecretary/domain/usecase/TodayExecution.java)
verbindet Schrittaktionen, Abschluss und Vortagsabrechnung mit denselben Transaktionen,
Komboregeln und Ablaufprüfungen. App und Widget rufen die fachlichen Methoden von
`StepExecutionService` und `OccurrenceCompletionService` auf. Der explizite
Bedingungsabschluss verwendet weiterhin den Standard-Kombogewinn.

Beim Sammelabschluss verarbeitet die Transaktion jede offene Schritt-ID höchstens einmal.
Die Ernte verwendet den aus der gemeinsamen Auswertung fortgeschriebenen Saldo einschließlich
aller neuen Schrittbuchungen. Den aktuellen Abfragepfad beschreibt die
[Architekturkarte](architecture-map.md#today-datenfluss); die
[Room-Gegenprobe](../../app/src/test/java/de/thonktank/autosecretary/XpComboRobolectricTest.java)
`bulkCompletionHarvestsFromOneLedgerAndItsOwnPostings` prüft ihn zusammen mit Gegenbuchung,
Teilmenge, XP und gemeinsamer Transaktions-ID.

Ausführungszustand, Gesamt-XP und Kombos bleiben gespeicherte Projektionen. Ein späteres
Reparaturwerkzeug müsste sie explizit aus dem Ledger validieren oder neu aufbauen.
