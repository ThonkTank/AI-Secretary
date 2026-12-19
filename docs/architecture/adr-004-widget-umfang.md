# ADR-004: Widget-Funktionsumfang

- Status: angenommen
- Datum: 2026-08-15

## Kontext

Das Widget ist der schnelle Arbeitsbereich. RemoteViews und die verfügbare Fläche begrenzen
jedoch Inhalt und Interaktion.

## Entscheidung

Gemeinsam für alle Größen:

- Tippen auf Fläche oder Titel öffnet das Dashboard.
- Tau-Aktionen ändern binäre und direkt togglebare Dauer-Schritte unmittelbar.
  Mengen-/Satzschritte und Ablaufangebote öffnen die App ohne direkten Schreibauftrag
  oder zugesagte Fokusnavigation.
- Wo der Größenausschnitt eine Primäraktion zeigt, schließt sie den aktuellen Block
  unmittelbar ab.
- Das Plus öffnet den Editor in der App.
- Eine endgültige Bedingungs- oder Verlustaktion wird in der App bestätigt.
- Ein Widget-Refresh ist lesend; fachliche Materialisierung wird getrennt ausgelöst.

Größenbezogener Ausschnitt:

| Größe | Inhalt |
| --- | --- |
| Small / 2×2 | Marker, Fokustitel, kompakter Fortschritt, Primäraktion |
| Wide / 4×2 | Fokus und bis zu drei Schritte mit kompakter Mengen-/Notizzeile und Restzahl |
| Tall / 3×4 | Fokus, bis zu drei Schritte mit kompakter Mengen-/Notizzeile, Primäraktion, nächster Kalendertermin |
| Large / 4×4 | Fokus, bis zu drei Schritte mit kompakter Mengen-/Notizzeile, danach-Blatt, nächster Kalendertermin, Plus |

Alle bedienbaren Flächen sollen mindestens 48 dp erreichen. Wo ein Launcher die effektive
Widgetfläche kleiner liefert, wird Inhalt reduziert statt das Touchziel weiter zu
verkleinern.

## Konsequenzen

Ein widgeteigenes UI-Modell wird größenabhängig projiziert. Daten werden pro
Updatezyklus einmal geladen und anschließend für alle Widget-IDs gerendert.
Schritttitel, Metadaten und Aktionsfähigkeit stammen aus der kompakten, datierten
`TodayAgenda.Focus` mit derselben fachlichen Tagesauswahl wie die Today-Ansicht;
der widgeteigene Mapper projiziert sie in die Darstellung. Gemeinsame Formatierungsregeln liegen im
`StepTextFormatter`; fertige Fokusmodelle werden nicht geteilt. Die vollständige Kombination
aus Titel und Metadaten bleibt auch bei visueller Kürzung als Inhaltsbeschreibung verfügbar.

Die verbraucherspezifische Modellgrenze wird in
[ADR-011](adr-011-verbraucherspezifische-praesentationsmodelle.md) festgelegt.
Widgetinvalidierungen erfolgen gemäß [ADR-012](adr-012-unidirektionaler-dashboard-zustand.md)
nur nach widgetrelevanten Änderungen; reine Dashboard-Render- oder Stepper-Draftänderungen
lösen keinen Aktualisierungszyklus aus.
