# Messung des Aufgabenentwurfs-Snapshots

Ausgangsstand: `4c6b4a3ce495fc13a1bba6a19e9ee346c7c6e519`.
Ergebnisstand: `TaskDraftSnapshot` in diesem Commit. Gemessen am 21.12.2026 mit
OpenJDK 25.0.5.1 und dem vorhandenen Kotlin-Compiler 2.3.21 unter Linux.

## Reproduktion

```bash
python3 scripts/diagnostics/editor-snapshot/compare.py 4c6b4a3ce495fc13a1bba6a19e9ee346c7c6e519
```

`JAVA_HOME` kann einen anderen installierten JDK auswählen. Der Compiler und seine
Abhängigkeiten müssen bereits im normalen Gradle-Cache vorhanden sein. Das Skript
lädt nichts herunter und startet weder Gradle noch Android-Builds. Es kompiliert
für beide Stände denselben Probe-Code gegen die echte Kotlin-Klasse
`TaskEditorDraft`, die echten Java-Snapshots, Schrittcodecs und Domainklassen.
Temporäre Quellen und Klassen entstehen neben dem Worktree und werden auch bei
Fehlern durch `TemporaryDirectory` entfernt.

Der einzige Ersatz ist ein kleiner `android.os.Bundle`-Wertecontainer. Damit
werden Schlüssel, Werte und verschachtelte Listen der Produktionscodecs geprüft,
keine Android-Parcel-, Activity- oder Prozesswiederherstellung. Diese Grenze
bleibt bei den Robolectric- und nativen PR-Prüfungen.

## Messweg

Jeder Stand läuft nach einmaliger Kompilierung in drei eigenen JVMs mit 128–512 MiB
Heap, `-Xbatch`, deaktivierter Tiered Compilation und CompileThreshold 100. Nach
vier Aufwärmungen wird jeweils der Median von sieben Durchläufen berichtet.
`ThreadMXBean` misst die im laufenden Thread allokierten Bytes; `nanoTime` die
verstrichene Zeit. Ein flüchtiger Sink verhindert, dass das beobachtete Ergebnis
als unbenutzt entfernt wird. Berichtet werden Median und Spannweite dieser drei
JVM-Mediane, keine statistischen Konfidenzintervalle.

Der Snapshot-/Dirty-Fall erzeugt wiederholt Snapshots desselben unveränderlichen
Entwurfs und vergleicht sie mit der Baseline. Er misst keinen vollständigen
`EditorUiState`-Navigationsablauf. Titeländerungen erzeugen jeweils weiterhin
einen neuen `TaskEditorDraft`, einschließlich dessen defensiver Schrittliste.
Es gibt weder Snapshot-Memoisierung noch einen neuen Cache.

## Ergebnis

Alle 55 Beobachtungen stimmten zwischen beiden Ständen und allen sechs JVMs
überein. Nach dem Lauf waren keine temporären Compile-Verzeichnisse mehr vorhanden.

Allokierte Bytes für **1.000 Operationen**, links vorher, rechts nachher.
Die Werte waren in allen drei JVMs identisch.

| Schritte | Snapshot und Dirty-Vergleich | Titeländerung und Dirty-Vergleich |
| ---: | ---: | ---: |
| 0 | 192.000 → 72.000 | 336.000 → 216.000 |
| 1 | 224.000 → 72.000 | 400.000 → 248.000 |
| 10 | 288.000 → 72.000 | 528.000 → 312.000 |
| 20 | 368.000 → 72.000 | 688.000 → 392.000 |
| 1.000 | 8.208.000 → 72.000 | 16.368.000 → 8.232.000 |

Die Snapshot-Allokation wächst im gemessenen Wiederverwendungsfall nicht mehr
mit der Schrittzahl. Schon bei zehn Schritten sinkt sie um 75 %, bei null
Schritten um 62,5 %. Der große Fall zeigt die entfernte zweite Listenkopie,
keine Aussage über die typische Größe einer echten Aufgabe.

Folgekosten und Zeitmessung: Median (Minimum–Maximum der drei JVM-Mediane),
Zeit in Millisekunden. Speichern/Wiederlesen und Definition jeweils 100 Operationen;
Snapshot-/Dirty-Vergleich jeweils 1.000.

| Schritte / Operation | Bytes vorher → nachher | Zeit vorher → nachher |
| --- | ---: | --- |
| 0 / Snapshot/Dirty | 192.000 → 72.000 | 0.145 (0.133–0.165) → 0.081 (0.076–0.114) |
| 20 / Snapshot/Dirty | 368.000 → 72.000 | 0.158 (0.157–0.168) → 0.110 (0.065–0.117) |
| 1.000 / Snapshot/Dirty | 8.208.000 → 72.000 | 4.455 (4.419–4.853) → 0.045 (0.043–0.051) |
| 0 / Speichern/Wiederlesen | 161.600 → 135.200 | 0.118 (0.114–0.143) → 0.130 (0.125–0.134) |
| 20 / Speichern/Wiederlesen | 1.774.400 → 1.712.800 | 0.673 (0.647–0.699) → 0.666 (0.634–0.724) |
| 1.000 / Speichern/Wiederlesen | 80.866.400 → 79.238.400 | 38.101 (32.141–44.174) → 31.845 (31.146–35.289) |
| 0 / Definition | 28.800 → 19.200 | 0.024 (0.024–0.033) → 0.020 (0.019–0.031) |
| 20 / Definition | 224.000 → 196.800 | 0.109 (0.105–0.114) → 0.116 (0.102–0.131) |
| 1.000 / Definition | 9.932.000 → 9.120.800 | 5.947 (5.266–6.905) → 5.373 (5.298–5.515) |

Ein vorangegangener einzelner JVM-Vergleich zeigte bei 1.000 Schritten trotz
weniger Allokation langsamere Serialisierung und Definition. Deshalb wurde mit
drei frischen JVMs je Stand nachgemessen. Die obigen Bereiche legen die
Streuung offen; es gibt keinen Laufzeit-Schwellwert. Host-Zeiten hängen von JIT,
GC und Systemlast ab und sind keine Android-Latenzgarantie. Belastbar ist hier
der entfallende Kopieraufwand; tatsächliche Bedienlatenz wurde nicht gemessen.

## Verhalten und Gegenposition

55 vollständige Beobachtungen aus fünf Listengrößen und elf Varianten müssen
zwischen beiden Ständen und allen JVMs bytegleich sein: Dirty-Entscheidung,
erschöpftes Kontingent, Snapshot-Bundle und alle öffentlichen Definitionsfelder
einschließlich Schritten. Geprüft werden auch normalisierter Titel, reine neue
Entwurfsidentität, Nullwerte, geänderte Felder, Reihenfolge, Schrittinhalt,
Wiederherstellung, Legacy-Different und Schutz gegen nachträgliche Mutation der
übergebenen Liste. Gleiche wiederhergestellte Snapshots müssen gleiche Hashcodes
haben. Numerische Hashcodes verschiedener JVMs werden wegen Enum-Identität nicht
verglichen.

Die neue Baseline hält den unveränderlichen Entwurf selbst am Leben, einschließlich
`nextDraftIdentity` und gegebenenfalls ungetrimmtem Originaltitel. Solange der
aktuelle Entwurf ebenfalls lebt, entfällt eine zweite Schrittliste. Wenn nach
weiteren Eingaben nur noch die alte Baseline lebt, halten beide Varianten eine
Liste und dieselben Schrittobjekte; die neue Variante hält zusätzlich das
Entwurfsobjekt. Dieser kleine feste Mehrbesitz gilt unabhängig von der Schrittzahl.
Ein nicht normalisierter Originaltitel kann ebenfalls länger leben. Die Messung
erfasst keinen retained heap und behauptet keinen generell kleineren dauerhaften
Speicherbedarf.

Der optionale Diagnosecode samt Compiler-Abhängigkeit ist selbst Wartungsaufwand.
Er ersetzt keine Produktabstraktion und wird nicht in die App oder den normalen
Build eingebunden. Seine Aufgabe ist ein wiederholbarer Vergleich der tatsächlichen
Implementierungen; Verhalten, Android-Wiederherstellung und Integration müssen
weiterhin durch die normalen PR-Prüfungen belegt werden.
