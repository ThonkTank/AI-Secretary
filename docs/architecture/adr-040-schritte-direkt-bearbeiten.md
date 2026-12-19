# ADR-040: Schritte direkt in Heute hinzufügen und bearbeiten

Status: implementiert; Verifikation siehe PR.

## Bedienung und Zustandsbesitz

Das Drei-Punkte-Menü bietet „Schritt bearbeiten“ einschließlich Notiz. Der separate
Notiz-Menüpunkt entfällt; bei offenen normalen Schritten steht stattdessen „Schritt entfernen“
zur Verfügung (siehe [Today-Aktionen](../implementation/today-placement-actions.md)).
Er verwendet die Schritt-Eingaben und die gemeinsame Schrittvalidierung des Task Wizards,
öffnet aber keine Task-Seiten. Name, Rhythmus, Menge/Dauer, Satzpause und Notiz lassen sich
mit Speichern dauerhaft übernehmen oder mit Abbrechen/Zurück verwerfen. Bei einmaligen
Aufgaben und Folge-Schritten bleibt der Rhythmus ausgeblendet.

„+ Schritt“ öffnet denselben Editor mit einem leeren vollständigen Entwurf. Ein Name genügt;
Menge/Dauer, Pause, Notiz und bei wiederkehrenden Aufgaben der Rhythmus können direkt mit
angegeben werden. Die Felder und die ausdrückliche Bestätigung folgen dem gemeinsamen Editor;
die frühere Beschränkung auf 80 Zeichen und das Absenden per IME Done gehörten nur zum
entfernten nativen Namensdialog. Validierungs- und Speicherfehler lassen den Entwurf offen.

`TodayStepDialogs` im `TodayViewModel` besitzt genau einen Entwurf samt ursprünglichen Feldwerten,
Validierungs- und Speicherfehlern. `StepEditDraft` enthält die vollständige Bearbeitung,
`StepNoteDraft` eine reine Notizbearbeitung ohne erforderliche Vorlagendefinition und
`StepCreateDraft` die Erstellung mit fester Zielausführung und Auftrags-ID. Alle Varianten
verwenden denselben Compose-Dialograhmen und gemeinsame Speichern-/Abbrechen-Aktionen.
Der Besitzer bestimmt anhand des aktiven Entwurfs die fachliche Operation; der Host besitzt
keinen zweiten Notizdialog. Das Notizfeld ist auch mit dem Wizard geteilt.

Die vollständigen Schrittfelder liefern einzelne `EditorStepChange`-Aktionen. Der Besitzer
prüft Dialog- und Schrittidentität und verarbeitet die Änderung am aktuellen Schritt.
Satzanzahl/Wiederholungen, Minuten/Sekunden und Wochentage können deshalb nacheinander aus
derselben dargestellten Ansicht geändert werden, ohne ihre jeweiligen anderen Werte
zurückzusetzen. Eingaben aus einer inzwischen abgewählten Mengen-, Pausen- oder Rhythmusart
ändern den neuen Modus nicht. Der ursprüngliche Schritt bleibt als Speicherbasis erhalten;
der reine Notizmodus behält seinen bisherigen Eingabe- und Speichervertrag.

`SavedStateHandle` bewahrt die bestehenden `step`-/`note`-Formate unter `today.stepDialog`;
Erstellungsentwürfe verwenden den eigenen `create`-Zweig.
Alte Notizentwürfe behalten ihren Text und Fehlerzustand auch dann, wenn noch eine Vorlage
existiert; sie werden nicht automatisch neu geladen oder in vollständige Entwürfe umgewandelt.
Nach einer Wiederherstellung ist `saving` wieder falsch. Ein noch nicht gespeicherter Auftrag
muss erneut bestätigt werden. Bei einem Erstellungsentwurf wird zuerst sein dauerhafter
Schreibbeleg gelesen. Ein bereits ausgeführter Auftrag schließt den Entwurf, bevor neue
Eingaben möglich sind; andernfalls wird er wieder editierbar. Ein fehlgeschlagener Belegabruf
bleibt als Fehler mit einer erneuten Prüfmöglichkeit sichtbar und gibt keine Eingaben frei.
Das Wiederherstellen selbst schreibt keine Schritte. Ausstehende Öffnungsaufträge und verspätete Ladeantworten
nach Abbruch oder Bildschirmwechsel dürfen keinen Dialog öffnen. Ein ausgeblendeter,
bereits geladener Entwurf bleibt für die Rückkehr erhalten.
Die Compose-Präsentation leitet Eingaben an die Sitzung weiter. Initialer und
wiederhergestellter Eingabefokus warten auf das aktive Fenster. Der Dialog setzt den initialen Tastaturmodus und Größenanpassung explizit,
damit auf API 26 weder der Tastaturstart verloren geht noch Touch-Scrollen hinter der
Tastatur landet. Der Dialog verarbeitet Systemleisten- und IME-Insets selbst; damit
misst Compose auf API 26 nicht mit der vollen Displayhöhe hinter der Tastatur.
Leere Mengen sind zulässige Zwischenstände im Editor; eine ungültige
Vorgabe kann die validierte Domain-Speichergrenze nicht passieren.

## Speichervertrag

`AddTodayStep.executeOnce` nimmt Auftrags-ID, Zielausführung und eine validierte
`TaskStepDefinition` ohne persistente Vorlagen-ID entgegen. Es prüft die offene normale
Ausführung und ihre vorhandene, nicht archivierte oder beendete Aufgabe beim Speichern frisch.
Nur normale geplante Schritte werden ergänzt. Die Operation schreibt Vorlage, Snapshot für
die ausgewählte Ausführung und den `TODAY_STEP_ADD`-Beleg gemeinsam in einer Transaktion.
Vorlage und Ausführung erhalten jeweils die nächste Position ihrer eigenen Reihenfolge.
Andere materialisierte Ausführungen und deren Fortschritt bleiben unverändert.

Die ausdrückliche Ergänzung ist in der ausgewählten Ausführung sofort vorhanden. Ihr Rhythmus
steuert erst zukünftige Ausführungen; bei einer aktuell einmaligen Aufgabe werden die
Rhythmuswerte neutralisiert. `TaskWriteReceipts` speichert eine leere Ergebnisliste, da keine
neue Aufgabe entsteht. Ein vorhandener Beleg wird vor erneuter Zielprüfung ausgewertet:
derselbe Auftrag kann weder einen zweiten Schritt anlegen noch einen später gelöschten
rekonstruieren. Ein neuer Hinzufügen-Vorgang erhält eine neue Auftrags-ID und darf gleichen
Inhalt erneut anlegen. Die bestehende Belegtabelle benötigt dafür keine Schemamigration.

Der Dialogbesitzer gibt zusätzlich eine Freigabe für den noch wartenden Schreibauftrag mit.
Die Operation prüft sie innerhalb derselben Transaktion nach dem Belegabruf und vor den
Änderungen. Nach dem endgültigen Schließen des Besitzers darf ein noch nicht gestarteter
Auftrag nichts mehr anlegen. Hat er diese Prüfung bereits passiert, wartet ein neuer
Belegabruf auf seinen Commit. Dadurch kann ein wiederhergestellter Entwurf keine neuen
Eingaben annehmen, während ein alter Besitzer erst später die vorherigen Werte speichert.

`EditStep` arbeitet über `StepEditRepository` in einer Transaktion und liest beim Speichern
Quelle und Fortschritt erneut. Nur bearbeitete Felder werden aus dem Entwurf übernommen;
unberührte Felder behalten zwischenzeitliche Änderungen. Task-Einstellungen, Platzierung,
Schrittidentitäten, Ablaufverbindungen und Ressourcen werden nicht bearbeitet.

Die Vorlage übernimmt alle Änderungen. Die gewählte Ausführung und ihr zugehöriger
Ablauf-Snapshot übernehmen Name und Notiz sofort. Mengen-, Dauer- und Pausenvorgaben werden
nur bei unbegonnenen Schritten sofort geändert. Erfasste Sätze, Erledigung oder eine vorhandene
Timer-Sitzung (auch pausiert oder beendet) schützen die bisherigen Vorgaben. Bereits
betätigte Ablauf-Schritte behalten ebenfalls ihre Laufvorgaben. Der Dialog erklärt diese
Regel; bei einer solchen Änderung bestätigt die Rückmeldung die Gültigkeit ab der nächsten
Ausführung. Rhythmusänderungen gelten nur für künftige Ausführungen.

Andere materialisierte Ausführungen bleiben unverändert. Ein Startkandidat bearbeitet nur
seine Vorlage und startet keinen Lauf. Fehlende Vorlagen oder Ziele werden nicht rekonstruiert;
bei einer verwaisten Ausführung öffnet derselbe Menüpunkt „Schritt bearbeiten“ den Notizmodus
im gemeinsamen Compose-Dialog. `EditStep.open` liefert aus einer Abfrage entweder
`EditableStep` für die vollständige Bearbeitung oder `StepNote` für eine erhaltene
Ausführung ohne Vorlage. Fehlt das Ziel ganz, erscheint ein Fehler. Speicher- und Lesefehler lösen keinen solchen
Wechsel aus. Verschwindet die Vorlage während einer vollständigen Bearbeitung, bleibt der
vollständige Entwurf mit Fehler offen. Im Notizmodus führt `EditStepNote` ausschließlich
seinen bestehenden Notiz-Schreibvertrag aus; Mengen-/Titelvalidierung und Hinweise auf
künftige Vorgaben gehören nur zum vollständigen Editor. Ziel-ID und Vorlagen-ID bleiben
getrennt. Eine künstliche vollständige Definition für verwaiste Ausführungen ist nicht nötig.

Beim Speichern ermittelt `StepEditPlan` die Änderungen gegenüber dem ursprünglichen Entwurf.
Ändert sich nur die Satzanzahl, bleibt eine abweichende Pause der Ausführung erhalten.
Beim Wechsel zu Sätzen übernimmt die Ausführung die Pause der aktualisierten Vorlage.
Beim Wechsel zu einer anderen Mengenart entfällt die Satzpause.

Room aktualisiert Ausführungsdetails mit partiellen Updates, die Zustände, Ergebnisse,
Timer, Identitäten, Zeitpunkte und Rewards nicht schreiben. Die vorhandenen Invalidierungen
aktualisieren App und Widget. Die damalige Edit-/Add-Implementierung änderte das Datenbankschema nicht.
Für das Entfernen und zulässige Wiederöffnen normaler Ausführungen sowie die einmalige Reparatur
in Schema 38 gilt der gemeinsame Positionsvertrag der [Today-Aktionen](../implementation/today-placement-actions.md).

## Verifikation

`AddTodayStepRobolectricTest` prüft vollständige Erstellung, unabhängige Anhängepositionen,
Rhythmus und frische Zielprüfung sowie Rollback bei Snapshot- oder Belegfehlern. Er liest
einen erfolgreichen Auftrag nach Datenbank-Wiederöffnung erneut und prüft Wiederholungen
auch nach dem Entfernen des erzeugten Schritts. Die Today-Zustandstests prüfen Erstellungsentwürfe,
Abbruch, asynchrone Antworten und den Belegabgleich vor der erneuten Bearbeitbarkeit.

`StepQuickEditRobolectricTest` prüft produktive Use Cases, TodayViewModel und Room auf API 26/35,
einschließlich Transaktionsabbruch, konkurrierendem Fortschritt, unveränderten Ergebnissen und
Timern, Ablaufkandidaten sowie Entwurfswiederherstellung. Mehrere Feldaktionen vor einer
erneuten Darstellung werden gemeinsam gespeichert; eine andere Ausführung derselben Vorlage
weist die alte Dialogidentität ab. `EditorStepChangeTest` prüft zusätzlich aktuelle
Geschwisterwerte, Zeitbestandteile, Moduswechsel und unvollständige Eingaben.
Historische Notiz-Bundles werden
ausdrücklich für verknüpfte und verwaiste Ziele eingelesen. `PresentationStateRobolectricTest`
prüft zusätzlich ausstehende Ladeaufträge und Abbruchregeln. `StepEditorHostRobolectricTest`
prüft mit der Compose-Testlaufzeit die echten Fenster bei Navigation, die Anfragefolge und
die Wiederherstellung des Hosts.
Bestehende Wizard-Goldens sichern die extrahierten Eingaben ab.
`StepQuickEditorGoldenRobolectricTest` sichert Erstellungs-, vollständige Bearbeitungs- und reine Notizdialoge jeweils
hell, dunkel und mit 160 % Schriftgröße im Golden-Profil ab.

`StepQuickEditInstrumentationTest` bedient „+ Schritt“, das produktive Drei-Punkte-Menü, den Compose-Dialog,
die Bildschirmtastatur und Room. Es prüft Speichern mit vorhandenem Satzfortschritt,
Abbrechen, Validierung, Activity-Wiederherstellung und Ablaufkandidaten. Die Erstellungsfälle
prüfen den einfachen Namen, vollständige Angaben und Abbruch nach Wiederherstellung.
`TodayProductInteractionScenario` fügt über den gemeinsamen Editor mehrere Schritte hinzu
und prüft anschließend die gespeicherte Ausführungsreihenfolge. Zusammen mit
`StepNoteDialogInstrumentationTest` ist es auch im expliziten Animationsfilter enthalten.
Der Notizmodus prüft mehrzeilige Eingabe, Leeren, verwaiste Ziele, Tastatur und Wiederherstellung.
Activity- und
SavedState-Tests sind kein nativer Nachweis eines Prozessabbruchs oder einer Abnahme auf
einem physischen Gerät.
