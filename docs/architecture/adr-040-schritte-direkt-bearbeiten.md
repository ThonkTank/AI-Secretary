# ADR-040: Schritte direkt in Heute bearbeiten

Status: implementiert; Verifikation siehe PR.

## Bedienung und Zustandsbesitz

Das Drei-Punkte-Menü bietet „Schritt bearbeiten“ einschließlich Notiz. Der separate
Notiz-Menüpunkt entfällt; bei offenen normalen Schritten steht stattdessen „Schritt entfernen“
zur Verfügung (siehe [Today-Aktionen](../implementation/today-placement-actions.md)).
Er verwendet die Schritt-Eingaben und die gemeinsame Schrittvalidierung des Task Wizards,
öffnet aber keine Task-Seiten. Name, Rhythmus, Menge/Dauer, Satzpause und Notiz lassen sich
mit Speichern dauerhaft übernehmen oder mit Abbrechen/Zurück verwerfen. Bei einmaligen
Aufgaben und Folge-Schritten bleibt der Rhythmus ausgeblendet.

`TodayStepDialogs` im `TodayViewModel` besitzt genau einen Entwurf samt ursprünglichen Feldwerten,
Validierungs- und Speicherfehlern. `StepEditDraft` enthält die vollständige Bearbeitung,
`StepNoteDraft` eine reine Notizbearbeitung ohne erforderliche Vorlagendefinition. Beide
verwenden denselben Compose-Dialograhmen und gemeinsame Speichern-/Abbrechen-Aktionen.
Der Besitzer bestimmt anhand des aktiven Entwurfs die fachliche Operation; der Host besitzt
keinen zweiten Notizdialog. Das Notizfeld ist auch mit dem Wizard geteilt.

`SavedStateHandle` bewahrt die bestehenden `step`-/`note`-Formate unter `today.stepDialog`.
Alte Notizentwürfe behalten ihren Text und Fehlerzustand auch dann, wenn noch eine Vorlage
existiert; sie werden nicht automatisch neu geladen oder in vollständige Entwürfe umgewandelt.
Nach einer Wiederherstellung ist `saving` wieder falsch. Ein unterbrochener Speicherversuch
muss erneut bestätigt werden. Ausstehende Öffnungsaufträge und verspätete Ladeantworten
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
im gemeinsamen Compose-Dialog. Dazu liefert `EditStep.loadIfAvailable` bei fehlendem Ziel oder fehlender Quelle
explizit keinen vollständigen Editor; anschließend wird geprüft, ob noch ein Notizziel besteht.
Fehlt auch dieses, erscheint ein Fehler. Speicher- und Lesefehler lösen keinen solchen
Wechsel aus. Verschwindet die Vorlage während einer vollständigen Bearbeitung, bleibt der
vollständige Entwurf mit Fehler offen. Im Notizmodus führt `EditStepNote` ausschließlich
seinen bestehenden Notiz-Schreibvertrag aus; Mengen-/Titelvalidierung und Hinweise auf
künftige Vorgaben gehören nur zum vollständigen Editor. Ziel-ID und Vorlagen-ID bleiben
getrennt. Eine künstliche vollständige Definition für verwaiste Ausführungen ist nicht nötig.

Room aktualisiert Ausführungsdetails mit partiellen Updates, die Zustände, Ergebnisse,
Timer, Identitäten, Zeitpunkte und Rewards nicht schreiben. Die vorhandenen Invalidierungen
aktualisieren App und Widget. Das Datenbankschema bleibt unverändert.

## Verifikation

`StepQuickEditRobolectricTest` prüft produktive Use Cases, TodayViewModel und Room auf API 26/35,
einschließlich Transaktionsabbruch, konkurrierendem Fortschritt, unveränderten Ergebnissen und
Timern, Ablaufkandidaten sowie Entwurfswiederherstellung. Historische Notiz-Bundles werden
ausdrücklich für verknüpfte und verwaiste Ziele eingelesen. `PresentationStateRobolectricTest`
prüft zusätzlich ausstehende Ladeaufträge und Abbruchregeln. `StepEditorHostRobolectricTest`
prüft mit der Compose-Testlaufzeit die echten Fenster bei Navigation, die Anfragefolge und
die Wiederherstellung des Hosts.
Bestehende Wizard-Goldens sichern die extrahierten Eingaben ab.
`StepQuickEditorGoldenRobolectricTest` sichert vollständige und reine Notizdialoge jeweils
hell, dunkel und mit 160 % Schriftgröße im Golden-Profil ab.

`StepQuickEditInstrumentationTest` bedient das produktive Drei-Punkte-Menü, den Compose-Dialog,
die Bildschirmtastatur und Room. Es prüft Speichern mit vorhandenem Satzfortschritt,
Abbrechen, Validierung, Activity-Wiederherstellung und Ablaufkandidaten. Zusammen mit
`StepNoteDialogInstrumentationTest` ist es auch im expliziten Animationsfilter enthalten.
Der Notizmodus prüft mehrzeilige Eingabe, Leeren, verwaiste Ziele, Tastatur und Wiederherstellung.
Activity- und
SavedState-Tests sind kein nativer Nachweis eines Prozessabbruchs oder einer Abnahme auf
einem physischen Gerät.
