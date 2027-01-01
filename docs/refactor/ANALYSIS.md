# Bestand prüfen · historische Methode der Phasen 0–5

Für V2 gilt [Planung](PLANNING.md).

Pilot vor der Skalierung. Ein Blatt der Aufgabenliste vollständig lesen, A/B/C prüfen und auf einem Remote-Branch sichern. Ein frischer Agent muss ohne Chatverlauf den nächsten Auftrag finden, die Belege gegen den Code prüfen und die nächste Aufgabe bearbeiten können. Fehler im Ablauf zuerst korrigieren. Pilotbefunde weiterverwenden.

0. Ausgangs-SHA fixieren. Reproduzierbar Dateien, Umfang von Code, Tests, Doku, Kopplung, Verarbeitungsschritte und verfügbare CI-/Buildzeiten erfassen. Für Kartenlayout, Sortierung, neues Aufgabenfeld und Filter betroffene Besitzer, Dateien, Transformationen und Prüfungen nachvollziehen. Gemessene Werte, statische Schätzungen und fehlende Messungen trennen. Abnahme durch Wiederholung der Messmethode und Stichprobe der Änderungspfade.
1. Vollständigen Git-Baum gegen Bereiche in [Komponenten](COMPONENTS.md) abgleichen. git ls-files am sauberen Stand oder GitHub Git Trees rekursiv über den Commit-Baum, bei truncated Teilbäume einzeln laden. Alle Dateien einschließlich versteckter Dateien, Assets, generierter und externer Inhalte einordnen. Abnahme nur bei leerer Differenz in beide Richtungen.
2. Nach Nutzeraktionen und Datenflüssen bis zu DB, Nebenwirkungen und Rückweg zerlegen. Für jedes Blatt Besitzerpfade, Ein-/Ausgänge und Nachbarn nennen. Eindeutige Primärzuordnung über Pfade oder Muster mit Ausnahmen, Querverweise erlaubt. Ketten als eigene Knoten behalten. Zu große Blätter teilen, sobald Code, Verträge, Tests und Bearbeitung nicht gemeinsam in einen frischen Kontext passen. Abnahme durch vollständige eindeutige Blattabdeckung, Prüfung der Grenzen und der Lesbarkeit. Neue Dateien seit Basis nachführen.
3. Blattweise vorgehen, danach ganze Ketten von unten nach oben prüfen. Unabhängige Teilprüfungen in Listenreihenfolge eintragen.
- A. Eleganz, Effizienz, KISS, YAGNI, DRY. Wer hält Wissen und Zustand? Welche Indirektion, Kopie, Abfrage oder Abstraktion könnte mit weniger Gesamtaufwand entfallen?
- B. Dokumentation, Repositorystruktur und relevante Historie. Historie zur Erklärung des Ist-Zustands nutzen. Auch alte Planungsunterlagen auf Doppelpflege, Widersprüche und unnötige Vorgaben prüfen.
- C. Schutz des Verhaltens, Prüfkosten, Lücken, Redundanz und Infrastruktur. Welche Fehler würden die Prüfungen wirklich erkennen?

Nur Fundstelle, belegten Nachteil, Ursache und Nutzen einer Vereinfachung festhalten. „Keine Änderung erforderlich“ ist ein gültiger Befund. Zusammen kürzer als der Bestand, Kleinstteile gesammelt dokumentieren. Unbekanntes offen kennzeichnen. Abnahme durch A/B/C für alle Blätter und Eltern, Gegenprobe an Quelltext und Abgleich mit aktuellem Baum. Keine Gesamtplanung vor vollständiger Prüfung.
