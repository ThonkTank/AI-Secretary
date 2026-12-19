# ADR-023: Ein State-Owner für Optionen, Berechtigung und Updater

- Status: angenommen
- Datum: 2026-08-25

## Kontext

Der Optionenbildschirm wurde aus drei zeitlich unabhängigen Pfaden gerendert: Theme,
Fokuslimit, globale Pausentimer-Vorgabe, Kalenderstatus und Palette lagen im breiten
Dashboardzustand, der Updateablauf in einem separaten LiveData-ViewModel und Dialoge
beziehungsweise Installationsrückwege in einem Activity-Controller mit konsumierbaren Events.
Recreation zwischen Eventpublication und Konsum konnte Hostwork verlieren oder von der gerade
sichtbaren Renderprojektion trennen.

## Entscheidung

`OptionsViewModel` ist der einzige Presentation-State-Owner des Optionenbildschirms. Es
veröffentlicht ein `StateFlow<OptionsScreenState>` mit Darstellungspräferenzen, Palette,
Pausentimer-Vorgabe, Kalenderberechtigung und -status, `UpdateUiState` sowie einer geordneten
Liste `OptionsRequest`. Aktionen laufen über `dispatch(OptionsAction)`. Nur die synchrone Startreservierung
`beginInstallSettings` gibt dem Host direkt unter derselben Zustandssperre die Zulassung zurück.

Preferences und Kalender werden aus den gemeinsamen typisierten Invalidierungsquellen
projiziert. Datenbankänderungen lösen im Optionenowner keinen Read aus. Der Todayowner darf
Kalenderereignisse und Fokuslimit weiterhin als eigene, aus denselben dauerhaften Quellen
abgeleitete Projektion besitzen und die globale Pausentimer-Vorgabe beim Start eines Resttimers
direkt aus der dauerhaften Quelle lesen; die globale Legacy-Palette liegt seit ADR-026 im
Shellowner. Today enthält keinen Optionen- oder Updatestatus. Der laufende
`TimerManager.Snapshot` bleibt Today-Laufzeitzustand und gehört nicht zum Optionenowner.

Updateangebot, Installation, Fehler und Android-Systemnavigation sind bestätigbare Requests mit
stabilen IDs. Sie werden unmittelbar im `SavedStateHandle` gespeichert und erst nach einer
expliziten Hostantwort entfernt. Checkzulassung, Angebotsannahme und manueller Download
entscheiden unter derselben State-Grenze: Ein gültiges Angebot oder ein Installationsauftrag
blockiert einen neuen Check; die automatische Zeitmarke wird erst bei Zulassung gesetzt.
Annahme und manueller Download konsumieren den passenden Request nach vollständiger
Releaseidentität nur gemeinsam mit dem Übergang zu DOWNLOADING. Workerresultat, Requestliste
und SavedState werden als ein Folgezustand publiziert; verspätete Dialogcallbacks bleiben
wirkungslos.

Der Bundle-Codec restauriert einen Installationsauftrag zunächst nur als unverifizierte
Metadaten und privaten Kandidatenpfad. Der Updateworker benutzt den Repository-Nachweis
nach [ADR-009](adr-009-update-transport-und-download-vertrauen.md); bis dahin bleibt der
Auftrag intern an seiner Queueposition gespeichert, aber für den Host unsichtbar.
Vor dem Öffnen der Installationseinstellungen reserviert der Optionenowner die ID des
verifizierten ersten Auftrags im SavedStateHandle. Solange diese ID offen ist, darf der Host
weder erneut starten noch den Auftrag quittieren. Die bestehende ActivityResultRegistry
verwendet einen Schlüssel pro ID. Bei Recreation wird derselbe Schlüssel ohne Neustart
gebunden. Nur eine passende Antwort löst die Reservierung ein. Start- und Prüffehler
räumen sie auf. Alte Zustände ohne Bindung ignorieren fremde Antworten und durchlaufen
nach Prüfung den regulären Installationsweg mit aktueller Android-Berechtigung.

Eine früh eintreffende Berechtigungsantwort wird am selben Auftrag im SavedState gesichert.
Nach erfolgreicher Prüfung bleibt ohne Antwort die ID erhalten. Bei Zustimmung folgt ein
Installationsauftrag mit neuer ID am Queueende, bei Ablehnung bleibt nur der manuelle
Neustart der Installation. Das gilt auch nach erneutem Restore. Bei Prüffehlern greift
unabhängig von der Antwort der typisierte Fehlerweg. Vorangestellte Systemaufträge bleiben verfügbar. Ein bei Prozessverlust
laufender, noch nicht verifizierter Download wird nicht als scheinbar laufend restauriert und
kann sicher neu angestoßen werden.

`MainActivity` bleibt Host für Runtime-Permission, App-Einstellungen, Dialogadapter,
Installationsberechtigung und Systeminstaller. Sie rendert ausschließlich den ersten Request und
bestätigt das erledigte Hostwork; sie schreibt keine Optionsdaten in den Dashboardowner. Der
frühere `UpdateEvent`-/`UpdateFlow`-/`UpdateUiController`-/`UpdateViewModel`-Pfad entfällt.

## Konsequenzen

Activity- und Prozess-Recreation verlieren offene Optionenaufträge nicht. Doppelte Checks,
Downloads und Installationsaufträge werden abgewiesen oder semantisch dedupliziert; asynchrone
Resultate tragen eine Workflowgeneration. Der Updateexecutor wird beim Ownerende geordnet
geschlossen, damit begonnene I/O nicht hart unterbrochen wird, während Resultate eines bereits
beendeten Owners nicht mehr publiziert werden.

Die Java-View und die Androidadapter bleiben bis zum Compose-Cutover in Phase 7 erhalten. Der
Releaseabschluss richtet sich nach
[ADR-030](https://github.com/ThonkTank/AI-Secretary/blob/7a677c7ee729de8b889d517699f1681bafc06604/docs/architecture/adr-030-minimale-trainingsarchitektur-und-automatisierter-abschluss.md); diese
Entscheidung führt keinen eigenen nachgelagerten Gate-Zustand.
