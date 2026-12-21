# Aufgaben über den Offline-Assistenten

## Von der Nachricht zum Vorschlag

Die Eingabe umfasst höchstens 100.000 Zeichen. `FormInterpreter` teilt lange Texte an Absatz- und Zeilengrenzen, bei Bedarf auch an Satz- und Wortgrenzen. Es gibt keine vorgeschriebene Eingabesyntax. Das mitgelieferte Modell entscheidet, welche Aufgaben, Schritte und Felder gemeint sind. In der Antwort legt eine interne Grammatik zulässige Felder fest. Sie enthält keine Datenbank-IDs oder ausführbaren Schreibbefehle.

`FormEvidence` prüft die Belege für Zahlen, Titel und Notizen. `FormValues` rechnet bereits zugeordnete Einheiten um und prüft widersprüchliche Angaben. Wenn Zahlen in einer Aufgabenüberschrift fehlen und das Modell die nachfolgenden Schritte bereits zugeordnet hat, kann es die Überschrift separat prüfen. Diese zweite Antwort darf weder Aktionen noch Schritte ändern. Ein Datum ohne Jahr meint den nächsten passenden Kalendertag. Für eine einmalige Aufgabe ohne Tageszeit sieht man die zeitabhängige Vorbelegung des Editors. Eine wiederkehrende Aufgabe ohne Tageszeit bleibt offen. Der lokale Assistent kann Angaben falsch zuordnen oder auslassen. Auch vollständig wirkende Einträge sind vor der Übernahme zu prüfen.

`ReviewRow` verwendet `TaskEditorDraft`, `TaskEditorValidator` und die gemeinsame Aufgabendefinition. Die Vorschau zeigt den Quellabschnitt, bisherige und neue Werte, Rückfragen und Namensgleichheiten. Für uneindeutige bestehende Aufgaben ist eine Zielauswahl erforderlich. Löschungen sind anfangs abgewählt. Das Bearbeiten im Editor ändert nur den Vorschlag. Bei einer erneuten Antwort bleibt die Vorschlags-ID erhalten und die Revision steigt.

`ReviewCodec` speichert die Vorschau versioniert und komprimiert im vorhandenen Vorschlagsspeicher. Frühere ausführbare Vorschläge bleiben über `AgentJsonCodec` lesbar. Die Entscheidung prüft die gespeicherte Revision, Duplikate und die Fingerabdrücke betroffener Aufgaben. Ausgewählte Änderungen, Quittung und Gesprächsstatus werden gemeinsam in einer Transaktion gespeichert. Bei einem Konflikt mit einer bestehenden Aufgabe bleibt die Vorschau offen.

Lesende Antworten gelangen als Text an den Gesprächsdienst. Er entfernt äußere
Leerzeichen und prüft die Länge von 1 bis 8.000 UTF-16-Codeeinheiten. Dieser Pfad
erzeugt keine Vorschläge; eine bereits offene Vorschau bleibt erhalten.
Die JSON-Grammatik an der Modellgrenze unterscheidet weiterhin `heute` und `antwort`.
Eine zusätzliche interne Antwortversion oder Vorschlagshülle ist nicht erforderlich.
[Verhaltenstest](../app/src/test/java/de/thonktank/autosecretary/presentation/secretary/SecretaryViewModelRobolectricTest.java)

Wenn das Modell eine Nachricht ohne offene Vorschau als reine Auskunftsfrage deutet, prüft es mit zusätzlichen Beispielen, ob eine höfliche Bitte gemeint sein könnte. Widersprechen sich die Antworten, darf diese Prüfung nur einen einzelnen neuen Entwurf mit Rückfrage anbieten. Vor der Übernahme müssen Titel und Zeitplan im Editor geprüft werden.

## Modell und Laufzeit

Quelle, Revision, Dateiname, Größe und SHA-256 der Gewichte stehen im
[Modelldeskriptor](../assistant-runtime/model.properties). Für einen Modellwechsel wird
dieser eine Vertrag geändert. `prepare_model.py` prüft den Download und stellt die
Gewichte atomar bereit; erst danach entfernt es frühere generierte GGUF-Assets.
Der gemeinsame Downloadcache bleibt erhalten. Gradle behandelt Deskriptor und Leser
als Build-Eingaben und erzeugt daraus die Modellkonstanten für die App.
Die APK-Prüfung verlangt genau dieses unkomprimierte Modell, die vier ABIs und die
bestehenden Größenlimits. Modellqualität und native Laufzeit müssen bei einem
Modellwechsel weiterhin separat geprüft werden.

Die App benötigt auch beim ersten Modellaufruf keine Verbindung. `BundledModel`
verwendet einen eigenen privaten Cache mit der Prüfsumme als Dateiname. Beim
Extrahieren prüft es Länge und SHA-256 vor der atomaren Veröffentlichung. Bereits
geprüfte Kopien werden ohne erneutes Assetlesen anhand von Identität und Länge
wiederverwendet; dies ist keine laufende Prüfung gegen spätere gleich große
Dateibeschädigungen. Vorhandene Kopien der beiden älteren App-Versionen werden nach
Inhaltsprüfung atomar in den Cache verschoben, ohne eine zweite Modellkopie anzulegen.
Bei einem Inhaltswechsel bleiben alte Kopien bis zum erfolgreichen Abschluss erhalten.
Erst danach entfernt die App überholte eigene Kopien; fehlgeschlagene Löschungen werden
beim nächsten Zugriff erneut versucht. Aufgaben, Gespräche, Entwürfe und unbekannte
Dateien gehören nicht zu diesem Cache.

`BundledModelTest` prüft auf API 26 und 35 Identitätswechsel bei gleicher Dateigröße,
Wiederanlauf, Übernahme alter Kopien, Abbruch und Bereinigung. `test_assistant_model.py`
führt kleine Modellwechsel vom Deskriptor über die Bereitstellung bis zur APK-Prüfung
und deren Fehlerfälle durch. Die bestehende signierte Modellprobe prüft die echte
JNI-Inferenz auf API 37.

`inference.cpp` lädt die Gewichte einmal pro Prozess. Jeder Abschnitt bekommt einen eigenen Kontext mit 4.096 Tokens und bis zu 896 Antworttokens. Vollständige Tokenblöcke der statischen Beispiele und Anweisungen können im Arbeitsspeicher wiederverwendet werden. Die beiden Vorlagen für den Gesamtauftrag und für eine gezielte Nachprüfung können jeweils bis zu 48 MiB belegen. Die Abbruchmarke wird beim Kopieren, zwischen den Eingabeblöcken und bei jedem generierten Token geprüft.

Die Anzeige „Einlesen“ misst die bereits verarbeiteten Eingabetokens des aktuellen Modellaufrufs. Danach folgt die Auswertung. Bei einer erneuten Prüfung desselben Abschnitts startet ein neuer Aufruf. Der signierte Oberflächentest misst die Zeit vom Senden bis zum sichtbaren Entwurf. Nach drei Minuten ohne neuen sichtbaren Lesefortschritt oder spätestens nach sechs Minuten bricht er ab. Der Test prüft weiterhin den Titel, die Rückfrage und die Aktivierung der Bestätigung.

## Vergleich mit dem manuellen Editor

`AssistantParityScenario` erstellt 50 verschieden konfigurierte Aufgaben mit 137 Schritten in zwei getrennten Room-Datenbanken. Verglichen werden nach der Übernahme und Tagesvorbereitung alle Spalten von `tasks`, `task_steps`, `task_schedule_entries`, `occurrences` und `occurrence_steps`. Eine zweite Ausführung desselben Auftrags muss dieselben IDs zurückgeben.

Zwei Hosttests prüfen den Weg von den Formularfeldern bis zur Datenbank. Der erste verwendet von Hand vorgegebene Modellantworten. Der zweite spielt Ausgaben des lokalen Qwen3.5-Modells für genau diesen synthetischen Testkorpus ab. Die Aufzeichnung entstand mit der nativen Windows-Laufzeit und denselben Gewichten. Sie dient als Regressionstest, da die Beispiele auch zur Entwicklung verwendet wurden.

Die Datei `app/src/test/resources/agent/qwen35-parity.jsonl` enthält pro Abschnitt die ursprüngliche Modellantwort und die separate Auswertung der Überschrift. Die Antworten sind als Zeichenketten gespeichert, damit doppelte Schlüssel erhalten bleiben. Der Test verwendet die zweite Antwort nur, wenn der produktive Interpreter sie anfordert. Ein fehlgeschlagener Aufruf am Tokenlimit ist als `null` samt der Antwort auf den einmaligen Wiederholungsversuch in Spalte drei erfasst. Der Test korrigiert keine Modellwerte von Hand.

```sh
./gradlew :app:testInstrumentationUnitTest --tests '*AssistantParityTest' --tests '*FormInterpreterTest' --tests '*AssistantPromptTest' --tests '*SecretaryViewModelRobolectricTest'
```

Der lange Android-Test übergibt dieselbe Nachricht dem installierten Modell. Er fordert den vollständigen Vergleich ohne nachträgliche Korrekturen. Bei einer offenen Rückfrage oder einer Abweichung schlägt er fehl. Auf einem angeschlossenen Testgerät mit Android ab API 35 ausführen und für die Zeitmessung Modell des Geräts, Betriebssystem, Build und Temperaturzustand festhalten.

```sh
./gradlew :app:connectedInstrumentationAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=de.thonktank.autosecretary.agent.BundledAssistantInstrumentationTest -Pandroid.testInstrumentationRunnerArguments.assistantParity=50
adb logcat -d -s BundledAssistantTest:I AssistantParity:I
```

Der erste Modellaufruf misst das Laden einschließlich einer eventuell benötigten Extraktion. Die folgende Analysezeit misst die 50 Aufgaben mit bereits geladenem Modell. Das Protokoll enthält Fortschritt und Laufzeiten, keine Aufgabentexte.

## Alltagssprache separat prüfen

Der Vergleich mit dem Editor misst die gespeicherten Werte für vier wiederkehrende Aufgabenmuster. Für frei formulierte Nachrichten gibt es eine getrennte Messung mit `EverydayScenario`. Sie nutzt die installierten Modellgewichte und einen eigenen Aufgabenkatalog im Arbeitsspeicher. Es werden keine Vorschläge übernommen. Die beiden getrennt ausgewerteten Gruppen von 24 und 12 Nachrichten sind synthetisch und enthalten unter anderem Tippfehler, indirekte Bitten, knappe Handytexte, mehrere Aufträge, Korrekturen, Zitate, Verneinungen und fehlende Angaben. Die Fälle liegen ausschließlich im Testcode.

```sh
./gradlew :app:connectedInstrumentationAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=de.thonktank.autosecretary.agent.BundledAssistantInstrumentationTest -Pandroid.testInstrumentationRunnerArguments.assistantEveryday=true
adb logcat -d -s AssistantEveryday:I
```

Der Bericht enthält Fallkennung, Ziel, Ergebnis, Zahl der bereits bestätigbaren ausgewählten Zeilen, Löschvorschläge ohne das erwartete bestätigte Ziel und Laufzeit. Technische Fehler und vorausgewählte Löschungen lassen den Test scheitern. Die übrigen Ergebnisse sind Messwerte. Ein grüner Testlauf allein sagt nichts über die Erkennungsquote aus.

| Ergebnis | Bedeutung |
| --- | --- |
| EXACT | Art, bisheriger Titel, Reihenfolge und der vollständige normalisierte Editorentwurf stimmen. Großschreibung des Aufgabentitels wird ignoriert. |
| CLARIFIED | Bei einem unklaren Auftrag ist eine einzelne Zeile ohne Löschung gesperrt. Die Nützlichkeit des Fragetextes erfordert eine eigene Beurteilung. |
| READ_ONLY | Bei einer Auskunft oder einem ausdrücklichen Verzicht wird keine Aufgabe vorgeschlagen. Die Antwort selbst wird nicht bewertet. |
| NEEDS_REVIEW | Für einen klaren Auftrag bleibt mindestens eine Angabe offen. |
| UNEXPECTED | Bei einer Auskunft oder einem Verzicht wurde trotzdem etwas vorgeschlagen. |
| MISMATCH | Der Vorschlag weicht vom erwarteten Ergebnis ab. Auch sinnvolle Umformulierungen können beim strengen Vergleich abweichen. |
| MISSED | Für einen Auftrag entstand kein Entwurf. |
| ERROR | Der Auftrag ließ sich nicht auswerten. |

Für Änderungen an Modell, Beispielen oder Aufteilung zuerst mehrere Ansätze an denselben Entwicklungsnachrichten vergleichen. Danach die Variante festlegen und an zuvor unbenutzten Nachrichten prüfen. Fälle mit gemeinsamem Inhalt oder bloßen Umformulierungen zusammenhalten. Nach Auswertung sind die Nachrichten nur noch für Regressionstests geeignet. Keine Testtexte in Modellbeispiele kopieren. Für Nutzertests nur freiwillig bereitgestellte, anonymisierte Beispiele verwenden und keine privaten Nachrichten oder Kataloge ins Repository übernehmen.

### Beobachtete Grenzen

Die ersten Messungen nutzten die gebündelten Qwen3.5-Gewichte über die native Windows-Laufzeit auf einem Intel Core i7-6700HQ. Vor der ersten Runde wurden mehrere Varianten der Modellanweisung mit 16 anderen Nachrichten verglichen. Kürzere Varianten verwechselten unter anderem eine Verneinung mit einem Löschwunsch. Die Gewichte wurden nicht nachtrainiert. Eine isolierte Klassifikation der Absicht wurde ebenfalls verworfen, weil sie echte Aufträge unterdrückte.

| Beim ersten Einsatz der jeweiligen Nachrichten | Runde 1 | Runde 2 |
| --- | ---: | ---: |
| Eindeutige Aufträge | 15 | 8 |
| Davon vollständig korrekt | 5 | 2 |
| Davon mit Prüfbedarf | 8 | 5 |
| Davon ohne Vorschlag | 2 | 1 |
| Unklare Aufträge mit gesperrtem Entwurf | 5 von 5 | 1 von 2 |
| Auskünfte oder Verzicht ohne Vorschlag | 2 von 4 | 1 von 2 |

Die drei unerwünschten Vorschläge waren gesperrt. Bei einer ausdrücklich gewünschten Löschung war das Ziel ungeklärt und die Löschung abgewählt. In Runde 2 wurde eine unbestimmte Häufigkeit irrtümlich als einmalig zur Bestätigung angeboten. Anschließend wurde die Prüfung für nicht belegte Rhythmen verschärft. Spätere Läufe mit diesen Nachrichten prüfen Regressionen. Für eine neue unabhängige Messung braucht es weitere Nachrichten. Diese kleinen Stichproben erlauben keine Aussage zur Trefferquote bei echten Nutzern oder zur Geschwindigkeit auf einem Smartphone.
