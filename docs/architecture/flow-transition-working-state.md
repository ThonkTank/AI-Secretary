# Ein Arbeitsstand je Ablaufaktion

Ausgang der projektweiten Strukturrunde vom 21. Dezember 2026:
`0142cf40325bf7711240c38353841041a3dc18b5`.

## Ziel und Auswahl

Aus dem Verhalten folgt eine einfache Grenze: Ein angenommener Fachbefehl verändert
einen eingefrorenen Ablauf, löst fällige Wartezeiten auf, gibt Kapazität frei und
bietet anschließend passende Schritte an. Erst das vollständige Ergebnis wird
unveränderlich veröffentlicht und zusammen mit Buchungen gespeichert. Ein alter
Bildschirmbefehl darf dadurch kein neu entstandenes Angebot ausführen.

Unabhängige Suchen betrachteten Fachkern/Room, UI/Editoren sowie Tests, Build,
Betrieb und Dokumentation. Die aktuelle Architekturkarte und offene PRs waren
Teil des Abgleichs; insbesondere die Listen-, Aufgabenblatt- und Assistentenarbeit
bleibt bei ihren vorhandenen Besitzern.

| Kandidat | Reichweite und belegter Nutzen | Risiko, Restaufwand und Entscheidung |
| --- | --- | --- |
| Ein Arbeitsstand pro Ablaufaktion | Gemeinsamer Reducer für App, Widget und Hintergrundarbeit. Entfernt vollständige Zwischenzustände und deren wiederholte Graph-/Lease-Prüfung. | Schemafrei, keine neue öffentliche API; Reihenfolge von Zulassung, Freigabe und Ernte muss erhalten bleiben. Gewählt. |
| Hosttests ohne Modellassets | Der vorherige grüne [Actions-Lauf](https://github.com/ThonkTank/AI-Secretary/actions/runs/50797514639) erzeugt und mergt 639.029.504 Byte Modellassets; warm etwa fünf Sekunden. JNI wird dort bereits nicht gebaut. | Ein einfacher öffentlicher AGP-Ausschluss fehlt; eigener Assetmerge oder zusätzliche Variante brächten neue Prüfflächen. Gegenüber dem belegten warmen Nutzen zurückgestellt. |
| Editorbaseline ohne vollständige Entwurfskopie | `EditorUiState` baut auch bei Navigation einen `TaskDraftSnapshot`, einschließlich Schrittliste; Persistenz übersetzt zurück. | Nur ein Bedienpfad; Baseline-, Whitespace-, Altformat- und Konfliktsemantik müssten erneut getrennt abgesichert werden. Schwächer als der gemeinsame Ablaufpfad. |
| Gemeinsamer Ausführungskern statt Graph-/Occurrence-Brücke | Könnte Übersetzungen zwischen Graphangebot, Schrittergebnis, Timer und Buchung entfernen. | Diese Identitäten tragen heute echte Mengen-, Historien- und Reparaturregeln. Breiter Schema-/Ledgerumbau ohne entsprechend belegten Nutzen; keine sichere Vereinfachung dieser Runde. |
| Vollständiger Compose-Listenumbau oder universeller Session-Store | Könnte zusätzliche Darstellungs- beziehungsweise Speicherpfade entfernen. | Offene PRs besitzen den Listenumbau; Editorrevisionen und Konfliktbaselines sind unterschiedliche Verträge. Gemeinsame Mechanik existiert bereits. |

Materialisierung, Dashboardreads, Transaktionsverdrahtung, Releaseprofile und
Wiederverwendung identischer PR-Nachweise sind bereits konsolidiert. Es wurde
kein weiterer Umbau allein aufgrund von Dateigröße oder ähnlichen Klassennamen
angehängt.

## Änderung und Gegenposition

`complete` und `adjustWait` legen ihre Schritt-/Lease-Kopien einmal an. Die private
Settlement-Operation verarbeitet dieselben Collections. Eine kleine, nur bei
tatsächlichem Warteablauf angelegte Menge hält die gerade abgelaufenen Warte-IDs
fest; ihre Kapazität wird vor der topologischen Neuvergabe freigegeben.
Der unveränderte öffentliche `FlowGraphRun`-Konstruktor validiert das Endergebnis.

| Szenario | Vorher | Nachher |
| --- | --- | --- |
| Abschluss schaltet Nachfolger frei | Abschluss-Snapshot → zweite Arbeitskopie → aktivierter Snapshot | Ein Arbeitsstand → ein validierter Snapshot |
| Letzte Aktion und unabhängige letzte Wartezeit enden gleichzeitig | Abschluss-, Aktivierungs- und Erntesnapshot | Ein Arbeitsstand → ein validierter, abgegoltener Snapshot |
| Wartezeit endet durch Änderung sofort | Änderungssnapshot → zweite Arbeitskopie → aktivierter Snapshot | Ein Arbeitsstand → ein validierter Snapshot; keine automatische Ernte |
| Künftige Wartezeit ändern | Ein Snapshot, zusätzlich ungenutzte Settlement-Kopien | Ein Snapshot, dieselbe Arbeitskopie |
| Leerlauf, separate Sammlung oder alleiniger Warteablauf | Bereits höchstens ein neuer Snapshot | Weiterhin höchstens einer; kein asymptotischer Gewinn |

Die stärkste Gegenposition: Die bisherigen Zwischen-Snapshots prüfen Invarianten
zwischen den Phasen. Deshalb bleiben die unveränderlichen `Step`-/`Lease`-Werte
und die vollständige Endvalidierung erhalten. Es gibt keinen ungeprüften
Konstruktor, langlebigen veränderlichen Store oder zusätzlichen Cache. Die
Aktionszulassung findet weiterhin vor Settlement statt, Zeitänderungen ernten
niemals automatisch und ein Leerlauf liefert dasselbe Objekt. Bei Fehlern bleiben
Eingabe und persistierter Zustand unangetastet. Bei mehreren gleichzeitig
ungültigen Rechenwerten kann eine interne Prüfung nun später erreicht werden;
es entsteht trotzdem kein veröffentlichter Teilzustand.

## Reproduzierbarer Wirkungsnachweis

Mit JDK 21 auf `PATH`, vom Repository aus:

```bash
python3 scripts/diagnostics/flow-transition/compare.py 0142cf40325bf7711240c38353841041a3dc18b5
```

Die Probe kompiliert beide Kernstände ohne Android/Gradle in temporäre Verzeichnisse
neben dem Worktree und entfernt diese anschließend. Sie vergleicht 100 deterministisch
generierte DAG-Abläufe mit Verzweigungen und Joins, je 160 Befehlen. Erfasst werden
Schritt- und Leasezustände, Reihenfolge, Zeitdaten, Salden, Zahlungsidentität,
Ablehnung/Fehler und No-op-Objektidentität. Zusätzlich prüft jede Beobachtung,
dass der Eingangslauf unverändert blieb. Das ersetzt keine Room-Transaktionsprüfung.

Die synthetische Allokationsprobe verwendet Ketten mit 8 beziehungsweise 256
Schritten und ebenso vielen bis zum letzten Schritt reichenden Kapazitätsbindungen.
Aufbau und Eingabedaten liegen außerhalb der Messung. Je Fall: 250 Aufwärmaufrufe,
dann Median aus fünf Serien mit je 100 Aufrufen. `ThreadMXBean` misst Bytes pro
Aufruf. Die JVM verwendet 128–512 MiB Heap, synchrone Kompilierung und einen
einheitlichen niedrigen JIT-Schwellwert (`-Xbatch -XX:-TieredCompilation
-XX:CompileThreshold=100`). Auch die Ein-Snapshot-Fälle werden gemessen.

Ergebnis auf Linux x86_64 mit JDK 21: **16.000 identische Beobachtungen**.
Gemessener Median in Byte/Aufruf, Ausgang → Ergebnis:

| Befehl | 8 Schritte/Bindungen | 256 Schritte/Bindungen |
| --- | ---: | ---: |
| Abschluss mit Folgeangebot | 14.232 → 8.304 | 4.936.880 → 2.490.352 |
| Letzte Aktion und Ernte | 13.728 → 7.112 | 4.923.360 → 2.461.408 |
| Künftige Wartezeit ändern | 7.800 → 6.728 | 2.481.984 → 2.457.080 |
| Wartezeit bis jetzt verkürzen | 13.256 → 7.032 | 4.923.880 → 2.463.312 |
| Warteablauf allein | 6.576 → 6.528 | 2.460.896 → 2.454.872 |
| Separate Sammlung | 5.912 → 5.720 | 2.437.416 → 2.431.272 |
| Leerlauf | 2.544 → 2.512 | 74.112 → 67.936 |
| Veraltete Aktion | 32 → 32 | 32 → 32 |

Die Abschlussfälle sparen in diesem Versuch rund 42–50 % Allokation. Kleine
Unterschiede auch bei unveränderten Pfaden hängen von JVM-Inlining und Escapeanalyse
ab und sind kein eigener Optimierungsnachweis. Ein tatsächlicher Warteablauf braucht
nun zusätzlich die kurzlebige Menge seiner IDs; ohne Ablauf wird sie nicht angelegt.
Eine separate Sammlung behält den gecachten Gesamtbetrag. Es entstehen keine neuen
persistenten Daten, Netzaufrufe, Buildvarianten oder Pflichtläufe im normalen Testweg.

Die Validierung bleibt asymptotisch unverändert; lange Lease-Reichweiten kosten
weiterhin Graphdurchläufe. Die Änderung reduziert wiederholte Arbeit innerhalb
eines Befehls. Die ausgegebenen Nanosekunden sind eine lokale JVM-Mikromessung,
keine Aussage über Android-Bedienlatenz oder gesamte CI-Laufzeit.

## Verhaltenserhalt

Vier neue Fälle in `FlowGraphExecutionTest` prüfen kombinierte Risiken:
letzte Aktion plus abgelaufene Geschwisterwartezeit mit bestehender Teilzahlung;
Warteverkürzung und sofortige Kapazitätsneuvergabe; aggregierter Belohnungsüberlauf
ohne Eingangsmutation; abgelehnte veraltete Aktion trotz inzwischen fälligem
Vorgänger. Bestehende Tests prüfen alternative Starts, Joins, Mehrfachressourcen,
Nachfragen, Leerlauf, doppelte Sammlung und eingefrorene Definitionen.

Die vollständigen Host-/Room- und nativen Prüfungen laufen im PR auf GitHub Actions.
Insbesondere `GraphFlowRuntimePersistenceTest` prüft Wiederöffnung einer Wartezeit,
inzwischen belegte Kapazität, gemeinsame Buchung und Rollback. Die Runde verändert
weder Schema noch Persistenzadapter oder UI-Verträge.
