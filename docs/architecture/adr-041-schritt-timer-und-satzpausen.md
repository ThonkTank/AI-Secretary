# ADR-041: Dauer-Schritte und Satzpausen

## Entscheidung

Timer gehören zu einem konkreten Occurrence-Schritt. Ein Dauer-Schritt verwendet weiterhin
`StepAmount.Duration`; der Benutzer startet seinen Countdown in der Today-Fokuskarte und schließt
den Schritt nach Ablauf weiterhin manuell ab. Ein `SETS_REPS`-Schritt startet nach jedem
regulär gespeicherten, noch nicht letzten Satz eine Pause, sofern die Pausenpolicy nicht `OFF` ist.
Korrekturen vorhandener Satzwerte und die kompakte Planwert-Advance-Aktion starten keine Pause. Während einer laufenden oder pausierten Satzpause ist die Eingabe des nächsten Satzes
gesperrt; die Pause kann jederzeit übersprungen werden.

Die Pausenlänge ist pro Schritt `INHERIT`, `CUSTOM` oder `OFF`. Neue und migrierte
`SETS_REPS`-Schritte verwenden beim Neusatz die jeweils aktuelle globale Options-Vorgabe
(Initialwert 60 Sekunden). Andere Mengenarten sind
immer `OFF`. Dauerwerte werden im Editor als Minuten und Sekunden eingegeben.

## Laufzeitvertrag

Jeder Countdown wird als unabhängige `timer_sessions`-Zeile in Room gespeichert. Mehrere Schritte
können parallel laufen; ein zweiter Start desselben Timer-Typs auf demselben Schritt lässt eine
laufende oder pausierte Sitzung unverändert. Eine beendete Sitzung wird beim Neustart durch eine
neue Sitzungs-ID ersetzt. Eine laufende Sitzung speichert die monotone Deadline zusammen mit
`Settings.Global.BOOT_COUNT`. Im selben Boot gilt `elapsedRealtime` auch nach Prozessende,
Paketaktualisierung und Wandzeitänderungen. Bei anderem Boot oder fehlender Kennung in
Altzeilen wird die Restzeit einmal aus der Epoch-Deadline bestimmt. Ist sie positiv, werden
neue monotone Deadline und Bootkennung gemeinsam gespeichert. Die Epoch-Deadline bleibt
zur Erkennung verspäteter Alarme unverändert. Bei Fälligkeit endet die Sitzung genau einmal.
Ohne lesbare aktuelle Kennung oder erfolgreichen Prozesscache bleibt die Wiederherstellung
ausstehend. Die Fokuskarte zeigt dann einen Prüfstatus statt einer Restzeit. Die Sitzung
tickt nicht und bleibt zurücksetzbar. Eine solche Satzpause hat bei der Anzeige Vorrang,
sperrt die nächste Eingabe und lässt sich weiterhin überspringen. Beim Wechsel in den
Vordergrund versucht der TimerManager die ausstehende Wiederherstellung erneut.
Ein neuer Satz mit notwendiger Pause kann dann nicht gebucht werden. Pause,
Fortsetzen, Zurücksetzen und Überspringen werden ebenfalls persistiert. Der reguläre Neusatzbefehl
prüft laufende oder pausierte REST-Sitzungen in seiner Ausführungstransaktion und schreibt die
notwendige neue Pause gemeinsam mit Fortschritt und XP. Erst der erfolgreiche äußerste Commit
übergibt die konkrete Sitzungs-ID für die Plattformplanung; die Übernahme prüft erneut den
persistierten Zustand und die lebende Ausführungs-ID. Eine verzögerte Plattformqueue ändert daher
weder die fachliche Zulassung noch die Wiederanlaufbarkeit.

Android `AlarmManager` übernimmt das Ende außerhalb des Vordergrunds. Exakte Alarme werden genutzt,
wenn die Sonderfreigabe vorhanden ist; ansonsten wird ein weniger genauer Alarm geplant und im
Vordergrund weitergezählt. Das Ende erzeugt eine High-Importance-Benachrichtigung mit Ton und
Vibration sowie einmalig eine Animation an der Schrittzeile. Es gibt bewusst keine Sprachausgabe.

Fehlende Benachrichtigungs- oder Exaktalarm-Freigaben verhindern weder App-Start noch Timer-Start.
Die App weist auf die eingeschränkte Zuverlässigkeit hin und bietet die Android-Freigaben an.
Ein abgelaufener Timer schließt fachlich niemals selbst einen Schritt ab.

Nach dem Commit behandelt `TimerPlatform` Fehler beim Planen, Abmelden und Benachrichtigen
unabhängig voneinander. Scheitert die Alarmplanung, tickt die Sitzung im Vordergrund weiter.
Beim nächsten Wechsel in den Vordergrund prüft `TimerManager` die gespeicherte Sitzung erneut
und versucht die Planung für weiterhin laufende Timer. Ein angenommener ungenauer Alarm
braucht keinen zweiten Auftrag. Nach Prozessende gilt die normale Rekonstruktion aus Room.

### Abschluss und Wiederanlauf

App und Widget schließen Schritte und Vorkommen über dieselben Fachoperationen ab. Die automatische
Vortagsabrechnung prüft den aktuellen Zustand und die Wiedervorlage innerhalb der Abrechnung des
einzelnen Vorkommens. Jeder Schreibweg meldet die betroffene Ausführungs-ID an den
`TransactionRunner`. Das gilt auch für mehrere Löschungen in einem bestätigten Assistentenvorschlag.

Der Room-Adapter erfasst dazugehörige Sitzungen vor möglichen Löschkaskaden. Direkt vor dem Commit
prüft er den Endzustand ihrer Schritte, Vorkommen und Aufgaben. Bei Abläufen gehören auch die
Lauf-ID und die Verfügbarkeit des Laufzeitschritts zur Prüfung. Erledigte oder übersprungene
Schritte verlieren ihren Timer in derselben Transaktion wie Fortschritt und XP. Ein offener,
auf morgen verschobener Schritt behält seine Sitzung. Nach erfolgreichem Commit räumt der
`TimerManager` Alarme und Benachrichtigungen auf. Kaltstart und direkte Alarmzustellung prüfen
dieselbe Zugehörigkeit für bereits gespeicherte Sitzungen.

## Persistenz

Schema 17 ergänzt `restTimerMode` und `restTimerSeconds` an Definitionen und Occurrence-Snapshots
sowie die Tabelle `timer_sessions`. Die Migration setzt bestehende `SETS_REPS`-Schritte auf
`INHERIT` und alle anderen auf `OFF`.
