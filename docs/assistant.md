# Aufgaben über den Offline-Assistenten

## Von der Nachricht zum Vorschlag

Die Eingabe umfasst höchstens 100.000 Zeichen. `FormInterpreter` teilt lange Texte an Absatz- und Zeilengrenzen, bei Bedarf auch an Satz- und Wortgrenzen. Es gibt keine vorgeschriebene Eingabesyntax. Das mitgelieferte Modell entscheidet, welche Aufgaben, Schritte und Felder gemeint sind. In der Antwort legt eine interne Grammatik zulässige Felder fest. Sie enthält keine Datenbank-IDs oder ausführbaren Schreibbefehle.

`FormEvidence` prüft die Belege für Zahlen, Titel und Notizen. `FormValues` rechnet bereits zugeordnete Einheiten um und prüft widersprüchliche Angaben. Wenn Zahlen in einer Aufgabenüberschrift fehlen und das Modell die nachfolgenden Schritte bereits zugeordnet hat, kann es die Überschrift separat prüfen. Diese zweite Antwort darf weder Aktionen noch Schritte ändern. Ein Datum ohne Jahr meint den nächsten passenden Kalendertag. Für eine einmalige Aufgabe ohne Tageszeit sieht man die zeitabhängige Vorbelegung des Editors. Eine wiederkehrende Aufgabe ohne Tageszeit bleibt offen. Der lokale Assistent kann Angaben falsch zuordnen oder auslassen. Auch vollständig wirkende Einträge sind vor der Übernahme zu prüfen.

`ReviewRow` verwendet `TaskEditorDraft`, `TaskEditorValidator` und die gemeinsame Aufgabendefinition. Die Vorschau zeigt den Quellabschnitt, bisherige und neue Werte, Rückfragen und Namensgleichheiten. Für uneindeutige bestehende Aufgaben ist eine Zielauswahl erforderlich. Löschungen sind anfangs abgewählt. Das Bearbeiten im Editor ändert nur den Vorschlag. Bei einer erneuten Antwort bleibt die Vorschlags-ID erhalten und die Revision steigt.

`ReviewCodec` speichert die Vorschau versioniert und komprimiert im vorhandenen Vorschlagsspeicher. Frühere ausführbare Vorschläge bleiben über `AgentJsonCodec` lesbar. Die Entscheidung prüft die gespeicherte Revision, Duplikate und die Fingerabdrücke betroffener Aufgaben. Ausgewählte Änderungen, Quittung und Gesprächsstatus werden gemeinsam in einer Transaktion gespeichert. Bei einem Konflikt mit einer bestehenden Aufgabe bleibt die Vorschau offen.

Wenn das Modell eine Nachricht ohne offene Vorschau als reine Auskunftsfrage deutet, prüft es mit zusätzlichen Beispielen, ob eine höfliche Bitte gemeint sein könnte. Widersprechen sich die Antworten, darf diese Prüfung nur einen einzelnen neuen Entwurf mit Rückfrage anbieten. Vor der Übernahme müssen Titel und Zeitplan im Editor geprüft werden.

## Modell und Laufzeit

Die Gewichte stammen aus [Qwen3.5-0.8B-GGUF von Unsloth](https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/tree/6ab461498e2023f6e3c1baea90a8f0fe38ab64d0). `scripts/assistant/prepare_model.py` prüft die heruntergeladene Q6_K-Datei per SHA-256. Die App braucht zur Ausführung keine Verbindung. Die APK-Prüfung prüft zusätzlich Dateigröße, Prüfsumme, alle vier ABIs und das bestehende Größenlimit.

`inference.cpp` lädt die Gewichte einmal pro Prozess. Jeder Abschnitt bekommt einen eigenen Kontext mit 4.096 Tokens und bis zu 896 Antworttokens. Vollständige Tokenblöcke der statischen Beispiele und Anweisungen können im Arbeitsspeicher wiederverwendet werden. Die beiden Vorlagen für den Gesamtauftrag und für eine gezielte Nachprüfung können jeweils bis zu 48 MiB belegen. Die Abbruchmarke wird beim Kopieren, zwischen den Eingabeblöcken und bei jedem generierten Token geprüft.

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
