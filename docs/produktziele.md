# Auto Secretary – Produktziele

Eine persönliche, deutschsprachige ADHS-Task-App. Die Aufgabenliste öffnet einen ruhigen Tagesblick. „Heute“ und „Alle“ wechseln den Umfang derselben Liste. Über das Filtermenü lässt sich die Verwaltung öffnen. Der Assistent hat einen eigenen Tab.

## Verhalten

- Aufgaben sind einmalig, wiederkehrend oder fortlaufende Vorhaben und dürfen Schritte enthalten.
- Wiederholungen: täglich, alle N Tage oder bestimmte Wochentage.
- Fortlaufende Vorhaben bleiben offen, bis eine Erledigungskondition erfüllt ist. Wiederkehrende Schritte tauchen zum nächsten passenden Termin wieder auf.
- Nicht erledigte Aufgaben werden sanft weitergetragen. Überfälligkeit bleibt eine ruhige Information statt eines Alarms.
- Jede Aufgabe und jeder Schritt hat eine eigene Kombo. Rechtzeitige Aktivität stärkt ihre Maserung, Inaktivität und verspätete Einzelaufgaben lassen sie langsam abklingen.
- Schritte sammeln ihre kombomultiplizierten XP in einem Gefäß; eine Routine-Ernte multipliziert die Summe erneut. Gesamt-XP treiben die Stufe im Kopfblatt.
- Bei normalen Aufgaben sammelt ein Tippen auf das Gefäß fertige Arbeit ein. Bei offenen Schritten zeigt ein Tippen einen Hinweis. Ein langer Druck öffnet „Für heute beenden“. Erst die Bestätigung verbucht die tatsächlich erarbeiteten XP. Offene Arbeit erscheint am Folgetag wieder. Auch ein leeres Gefäß lässt sich so ohne XP beenden. Bei auflaufenden Rückständen ruht die betroffene Tageszeit bis morgen. Fortlaufende Bedingungen haben einen eigenen Abschlussdialog, Abläufe ihre eigenen Sammelaktionen.
- „Rest erledigen“ ergänzt bei Mengenschritten ausschließlich fehlende Slots mit dem Planwert. Positive, am Tageswechsel noch offene Mengenarbeit wird mit ihren Ist-Werten abgeschlossen und automatisch geerntet. Erledigte Aufgaben verschwinden aus Fokus und Tagesfolge und bleiben in einer standardmäßig eingeklappten Heute-Historie exakt rückgängig machbar.
- Mengen- und Satzschritte werden im Fokusblatt ausgeklappt und dort bearbeitet. Ihre XP folgen dem Verhältnis aus tatsächlicher und geplanter Menge, sind bei Übererfüllung nicht gedeckelt und werden bei Korrekturen als Differenz angepasst. Ein explizites Null-Ergebnis löst den Termin ohne XP oder Kombo; „Für heute abschließen“ bewahrt Teilwerte ohne erfundene Nullresultate.
- Satzschritte erfassen Ist-Wiederholungen direkt im Fokusblatt. Gewicht und andere Hinweise
  stehen als Freitext in der Schrittnotiz. Die bestehenden Gewichtsvorgaben wurden bei der
  [Entfernung des Trainingsassistenten](architecture/adr-039-schrittnotizen-ohne-trainingsassistent.md)
  in die Notizen übernommen.
- Das Schrittmenü in Heute bietet „Schritt bearbeiten“ (einschließlich Notiz) und bei normalen
  offenen Schritten „Schritt entfernen“. Entfernen löscht nach Bestätigung die unbegonnene
  gewählte Ausführung und ihre Vorlage; andere gespeicherte Ausführungen und Fortschritte bleiben
  erhalten. Begonnene Schritte mit Ergebnissen oder Timern sind geschützt. „+ Schritt“ unten rechts
  öffnet direkt die Eingabe, ohne Zwischenauswahl. Name und Notiz gelten nach dem Speichern sofort. Bei begonnenen Schritten schützen die
  [Speicherregeln](architecture/adr-040-schritte-direkt-bearbeiten.md#speichervertrag) vorhandene
  Ergebnisse und Laufvorgaben. Rhythmusänderungen gelten für künftige Ausführungen.
- Offene Schritte lassen sich im Fokusblatt per langem Druck für das heutige Vorkommen umsortieren. Diese Ausführungsreihenfolge verändert weder die Schrittdefinition noch spätere Vorkommen.
- Das Widget ist der Arbeitsbereich: abhaken, später setzen und Bedingungen erfüllen. Erstellen und Bearbeiten öffnen die App.
- In der Verwaltung lassen sich aktive und archivierte Aufgaben suchen und nach Status, Tageszeit
  oder Rhythmus filtern. Jede Zeitplatzierung erhält eine eigene ruhige Karte; Bearbeiten oder
  Löschen wirkt auf die gemeinsame Definition. Auch archivierte Definitionen dürfen bearbeitet
  werden und bleiben dabei archiviert. Schritte aktiver Aufgaben können ergänzt, bearbeitet,
  verschoben oder getauscht werden.
- Eine eigene Sortieransicht zeigt jede eingeplante Tageszeit einer Aufgabe separat. Die
  Reihenfolge und Tageszeit werden ausschließlich per bewusstem Drag-and-drop geändert.
- Das Widget zeigt fällige Aufgaben. Für einen selbst gestarteten Schritt- oder Pausentimer kann die App nach Ablauf eine Benachrichtigung ausgeben.

## Aufgabenblatt

Bestehende normale Aufgaben zeigen Felder, Schritte und Wochenvorschau in einem Blatt.
Neuanlage und Assistentenvorschau behalten den Wizard. Die Wochenvorschau zählt pro fälligem
Termin die passenden Schritte; Schrittintervalle folgen auch nach Änderungen dem gespeicherten
Kalenderanker. Mehrfacheingaben bleiben bis zur Übernahme ein aufklappbarer Entwurf. Während
der Sitzung können bis zu 40 Änderungen rückgängig gemacht werden.

Der Rückblick umfasst die vier vorangegangenen, abgeschlossenen Montag-bis-Sonntag-Wochen.
Er zählt echte Plantermine und am Fälligkeitstag erledigte Schritte; bei schrittlosen Terminen
zählt der Aufgabenabschluss. Während der Bearbeitung bleibt diese Auswertung unverändert,
beim erneuten Öffnen wird sie frisch geladen.
[Einstiegstest](../app/src/test/kotlin/de/thonktank/autosecretary/TaskEditorSheetTest.kt)

## Gleichzeitige Ablaufbearbeitung

Ein geöffneter Ablaufentwurf darf später gespeicherte Änderungen an Name, Schritten,
Verbindungen, Wartevorgaben oder Zuordnungen nicht überschreiben. Das gilt auch nach
Wiederherstellung der App und für im Entwurf bearbeitete gemeinsame Kapazitäten.
Bei einem Konflikt bleiben die Eingaben erhalten; zum Laden des aktuellen Stands wird der
Editor ausdrücklich geschlossen und erneut geöffnet. Bereits erfolgreich gespeicherte
Anfragen bleiben wiederholbar. Änderungen an laufenden Ausführungen und deren eingefrorenen
Daten bleiben davon getrennt.

## Bewusste Grenzen

- Der mitgelieferte Assistent verarbeitet Nachrichten, relevante Aufgaben und offene Schritte auf dem Gerät. Auch der erste Chat funktioniert ohne Internet. Vorschläge werden lokal gespeichert. Erst die ausdrückliche Bestätigung übernimmt vorgeschlagene Aufgabenänderungen.
- Die App verzichtet auf soziale Vergleiche, Bestrafungs-Tracking und eine zum Erledigen drängende Gesamtliste.
- Manuelle Reihenfolgen werden nie automatisch aus dem Nutzungsverhalten überschrieben.
- Release-APKs kommen über GitHub Releases; reguläre Updates erhalten den lokalen Zustand.


## Bestehende Installation

Die persönliche Installation auf Release 0.2.226 (Room-Schema 36) bildet die Untergrenze für weitere Updates. Ihr Datenbestand muss auch beim Überspringen von Releases erhalten bleiben. Das umfasst frühere Aufgaben und Ausführungen, XP-Buchungen, Wiederholungsergebnisse, laufende Abläufe, Gespräche und vorhandene Recovery-Einträge. Bei einer Neuinstallation entsteht das aktuelle Schema direkt. Die [Release-Anleitung](releasing.md) dokumentiert die automatisierten Nachweise.
