# Lesende Antworten ohne zweiten Vorschlagsvertrag

Ausgang dieser eigenständigen Strukturrunde ist
`ba5d71de943235afe3f4ebedf842b3fa5e74ef7c`.
Drei unabhängige Bestandsaufnahmen prüfen Fachcode/Persistenz,
Oberflächen/Plattform/Assistent und Infrastruktur/Tests/Dokumentation.
Die offenen PRs #491, #502, #545, #630, #640 und #641 bleiben unberührt.

## Vom Produktvertrag nach innen

Eine Nachricht braucht entweder eine lesende Antwort oder einen prüfbaren
Änderungsentwurf. Erst die ausdrückliche Bestätigung eines gespeicherten Vorschlags
darf Fachdaten verändern. Der Gesprächsdienst besitzt Zulassung, Abbruch und
Persistenz; die Oberfläche beobachtet seinen Zustand. Alte gespeicherte Vorschläge
müssen nach einem Upgrade weiter angezeigt, bestätigt und verworfen werden können.

`AppContainer` verwendet als einzige produktive `AgentInference`-Implementierung
`BundledAssistant`. Dessen `review` liefert die neue `AssistantReview` aus dem
`FormInterpreter`, oder leitet eine Frage an den lesenden Antwortpfad weiter.
Die Grammatik dieses Pfades kennt nur `heute` und `antwort`. Trotzdem verpackte
`AssistantPrompt` den Antworttext erneut in `contractVersion/message`-JSON.
`SecretaryConversation` decodierte diese interne Hülle in einen `Turn`, der außerdem
einen alten ausführbaren Änderungsvorschlag aufnehmen und neu speichern konnte.
Kein produktiver Erzeuger nutzte diesen zweiten Vorschlagsweg. Test-Fakes hielten ihn
jedoch aktiv, indem sie alte Vorschläge als vermeintliche neue Modellantworten lieferten.

Die Änderung entfernt diesen internen Antwortvertrag. Die Inferenz liefert Text;
der Gesprächsdienst trimmt ihn und prüft weiterhin 1 bis 8.000 UTF-16-Codeeinheiten.
Eine lesende Antwort speichert keinen neuen Vorschlag. `ReviewCodec` bleibt der
Erzeugungsweg für neue Entwürfe. `AgentJsonCodec` bleibt für gespeicherte alte
Vorschläge und gemeinsame Definitionsserialisierung erhalten. Das Modell-JSON an
der JNI-Grenze bleibt ebenfalls erhalten: Es unterscheidet eine Antwort von der
Anforderung des aktuellen Tagesstands.

## Vergleich der Alternativen

| Kandidat | Belegter Nutzen | Verbleibende Regeln, Kosten und Entscheidung |
| --- | --- | --- |
| Internen Antwortumschlag und zweiten Vorschlagserzeuger entfernen | Jede lesende Chatantwort; ein Encode/Decode-Paar und ein Turn-Objekt entfallen, neue Vorschläge haben nur noch einen Erzeugungspfad | Textgrenze, Abbruch und Zulassung bleiben; beide persistenten Vorschlagsformate bleiben lesbar. Keine neue Abhängigkeit, Migration oder Zustandsquelle. Gewählter Schnitt. |
| Alle alten Vorschläge in Reviews migrieren | Würde auch das zweite persistierte Vorschlagsformat beseitigen | Neue Migration für offene und abgeschlossene Vorschläge, Auftragsidentität, Revision und Konfliktprüfung erforderlich. Die Datenkompatibilität wäre komplexer als ein schmaler alter Leser. Radikale Alternative verworfen. |
| `TaskStepTemplate` aus `TaskId` und `TaskStepDefinition` zusammensetzen | Acht gespiegelte Definitionsfelder und wiederholte Rückübersetzung könnten entfallen | Zahlreiche Feldzugriffe ändern sich; dauerhaft ein zusätzliches Wrapper-/Definitionsobjekt. Weniger klarer Nettogewinn als das Entfernen eines ganzen ungenutzten Protokollzweigs. |
| Unbenutzte historische Wiederholungs-Spalte entfernen | Ein gespeichertes Feld weniger | `TaskWritePathTest` und das Upgrade-Szenario verlangen ausdrücklich den Erhalt von `9,unlesbar`. Kein entbehrlicher Datenvertrag; Ersatzarchiv oder Datenverlust wären Folgekosten. |
| Preview-/Benchmarkapparat entfernen | 18 versionierte Dateien mit 3.798 Zeilen plus Buildverdrahtung | Eigener Workflow, Bildnachweise und physischer Paritätsvertrag des offenen Listenumbaus #491 nutzen ihn weiterhin. Entfernung würde eine Qualitätsanforderung aufgeben. Bereichsübergreifende Alternative verworfen. |
| Hosttests von Modellassets trennen | Modell hat laut Deskriptor 639.029.504 Bytes; potenziell weniger lokale/CI-Kopien | Host- und Gerätetests teilen den Instrumentation-Variant. Aufrufabhängige Assets oder ein weiterer Variant bringen neue Build-/Paritätsregeln. Keine neue belastbare Nettomessung gegenüber der vorigen Runde. |
| Assistenten-Katalogdetails bündeln | Einzelne benannte Treffer könnten gemeinsam geladen werden | Höchstens 64 Namen und 1.100 Zeichen Kontext; zusätzlicher Lesevertrag statt entfallendem Zustandsmodell. Kein belegter größerer Nutzen. |
| Ereignisspeicher statt Room-Use-Cases | Einheitliche Wiederholung als grundlegende Alternative | Aufgaben-, Ausführungs-, Graphsnapshot-, Ergebnis- und Buchungsidentitäten bleiben nötig; Replay, Versionsvertrag und Migration kommen hinzu. Kein belegter Einfachheitsgewinn. |
| Tote Klassen, alte Runner-Schalter und Dokuaufteilung | 106 Zeilen unreferenzierte UI-/Receiver-Klassen; ein ungenutzter Runner-Boolean; kürzere Dokumente möglich | Unabhängige Kleinbereinigungen entfernen keinen vergleichbaren produktiven Vertrag und werden nicht künstlich in diese Phase aufgenommen. |

Weitere Gegenprüfungen bestätigen aktive indirekte Nutzung von `FOLLOW_UP`,
Notizbearbeitung ohne gültige Vorlage, SQLite-Batching bei weiterhin `minSdk=26`,
unsichtbaren kapazitätsbelegenden Abläufen, Kalender-Observer/Minutenretry,
Timer-/Boot-Einstiegen und Lifecycle-Brücken. Die vorausgegangenen Runden haben
Modellidentität, PR-Nachweisauswahl, Upgradeadapter und APK-Identität bereits vereinfacht.

## Messung und Verhaltenserhalt

Die reproduzierbare Strukturmessung liegt in
[`scripts/diagnostics/assistant-answer/compare.py`](../../scripts/diagnostics/assistant-answer/compare.py).
Sie vergleicht den Ausgangscommit mit dem Arbeitsbaum anhand der konkreten
Antwortmethoden. Die Zählung beschreibt Quellverträge und Operationen im
erfolgreichen Antwortpfad; sie ist weder Laufzeitbenchmark noch Gerätegeschwindigkeitsnachweis.

```sh
python3 scripts/diagnostics/assistant-answer/compare.py ba5d71de943235afe3f4ebedf842b3fa5e74ef7c
```

| Gezählte Quellstelle | Vorher | Nachher |
| --- | ---: | ---: |
| Builder der internen Antworthülle | 1 | 0 |
| Serialisierung im direkten Heute-Zweig | 1 | 0 |
| Serialisierung im allgemeinen Modellantwort-Zweig | 1 | 0 |
| Decodierung der Hülle im Gesprächsdienst | 1 | 0 |
| `Turn`-Datentyp | 1 | 0 |
| Alte Vorschlagsserialisierung in einer neuen Antwort | 1 | 0 |
| Review-Serialisierung in einer neuen Antwort | 1 | 1 |
| Parsing des eigentlichen Modell-JSON | 1 | 1 |

Die beiden Serialisierungsstellen sind alternative Rückgabepfade: pro erfolgreicher
lesender Antwort entfällt ein Encode/Decode-Paar, nicht zwei. Das Skript bestätigt
zusätzlich bytegleichen persistenten Codec ab den `proposal`-Methoden und bytegleiche
Modellgrammatik. Beide persistenten Vorschlagsformate bleiben erforderlich; hinzu
kommen weder Abhängigkeit noch Datenmigration. Die verschobene Textvalidierung bleibt
eine Regel mit derselben Grenze. Der Vergleich misst keine Einsparung der Inferenzzeit.

Die stärkste Gegenposition ist der Verlust bislang impliziter Validierung oder
Altvorschlagskompatibilität. Daher prüfen die Hosttests die unveränderte Textgrenze,
Escaping und Unicode, offene Reviews bei lesenden Antworten, Abbruch und verspätete
Antworten sowie Bestätigung, Ablehnung, Konflikt und Wiederanlauf bereits gespeicherter
Altvorschläge. Vorschlagsähnliches JSON innerhalb einer Textantwort darf keinen
Vorschlag erzeugen. Native Tests verwenden den neuen direkten Textvertrag; die
bestehenden Formular-/Room-Paritätsprüfungen sichern den weiterhin einzigen neuen
Vorschlagsweg ab. Große Tests laufen über den unveränderten PR-Vertrag in GitHub Actions.

Nicht verändert werden Modellgewichte, Grammatik, Beispiele, Datenbankschema,
Transaktionen, gespeicherte Vorschläge oder die Qualität der natürlichsprachlichen
Erkennung. Ein grüner Emulatorlauf ist keine Abnahme auf einem physischen Gerät.
