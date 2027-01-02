# V2 · Vom Verhalten zur Struktur

## Laufregel ab der nächsten Wiederaufnahme

- Vor jedem Lauf: `AGENTS.md` von Remote-`main`, eigene PRs mit Titelpräfix „AutoSecretary V2“ und eigene `refactor/v2-*`-Branches gegen `main` sowie den letzten gesicherten Stand abgleichen.
- **Reconciliation-Gate nach PR #771/#772:** Der Abgleich ist auf dem integrierten Remote-`main` `6ec6ac5a2e50c4b678e65bf49e281a841c6c9692` fortgeführt. `COMPONENTS.md` führt 295 Blätter (198 dokumentiert, 97 offen), 68 Ketten und 25 Eltern-/Gruppenprüfungen; `STATUS.md` enthält die vollständige offene ID-Menge, die 9 atomaren Inventurbereiche (ohne „Gesamtsystem“) und die getrennte Abschlussbedeutung. Y4 ist als statischer Vertrag dokumentiert, nicht umgesetzt/abgenommen und nicht erneut zu starten. Phase 7 und Produktänderungen bleiben bis zur unabhängigen Struktur- und Laufzeitprüfung gesperrt.
- Konkrete Aufgaben, Fehlerfälle, fachliche Entscheidungen und Abnahmeszenarien werden ausschließlich hier bzw. in den verknüpften Projektunterlagen gepflegt; maßgebliche GitHub-Issues dienen nur als verlinkte Quelle. Fremde und nicht ausdrücklich V2-zugeordnete Backlog-Arbeit bleibt außen vor.
- Der appweite Vorher-Nachher-Vergleich gilt für jede Planungs-, Umsetzungs- und Abnahmeentscheidung: gleiche Ausgangslage, Nutzerziel, Erwartung, Ergebnis, Aufwand, Rückmeldung, Fehler und Rücknahme über alle betroffenen Bedienwege. Codevereinfachung allein rechtfertigt keine Verhaltensänderung.
- Funktionen, Designsprache, Daten, Einstellungen, Offlinebetrieb, Neuinstallation, Upgrades sowie Schutz- und Gerätepflichten bleiben erhalten. Es gibt keine neuen Features und keine manuellen Freigabestufen. Unabhängige frische Gegenprüfungen erhalten diese Regeln ohne Gesprächsverlauf.

## 6 · Von unten nach oben

Die IDs in [COMPONENTS](COMPONENTS.md) und die Nachträge in [STATUS](STATUS.md) einschließlich S6b bilden die Prüfliste. Zuerst T1 und T2 sowie alle Überschriften der Blattprüfungen, dann Ketten, Gruppen und Inventurbereiche mit Änderungen am aktuellen main abgleichen. Zu große Einheiten nachvollziehbar teilen. Fehlende V2-Einträge sind offen. Keine historische A/B/C-Prüfung zählt als neuer Entwurf.

Jede Einheit auch aus Nutzersicht prüfen, rückwirkend bei neuen Vorgaben. Gleiche oder ähnlich wirkende Aktionen über alle Bedienwege hinweg verknüpfen. Auch einzelne umständliche Abläufe untersuchen. Ausgangslage konstant halten und Ziel, Erwartung, tatsächliches Ergebnis, Aufwand, Rückmeldung, Fehler und Rücknahme vor und nach dem Entwurf vergleichen. Beobachtung, statische Ableitung und offene Geräteprobe unterscheiden. Bei belegtem Vorteil Verhalten und nötige UI-Details angleichen. Sinnvolle Unterschiede durch Kontext, Ziel oder Schutz verständlich machen. Reine Codeersparnis genügt dafür nicht.

Für jedes Blatt alle zugehörigen Dateien lesen. Benenne reale Abnehmer, nötige Entscheidungen, erzwungene Arbeit, einfachsten vollständigen Ablauf und die übergeordnete Änderung, die das Blatt entbehrlich machen könnte. Belege am Quelltext und Gegenproben mit IDs in [TARGET](TARGET.md) bündeln. Offen gebliebene Konflikte zum zuständigen Elternteil tragen.

Je Kette, Gruppe und Bereich aus den konkreten Kindbefunden unabhängig konkurrierende Zuschnitte entwickeln. Verfolge Ereignis, Zustand, Speicherung, Gerätewirkung und Rückweg soweit zutreffend. Vergleiche, welche Verantwortung samt alten Aufrufern wirklich entfällt und welche Kosten anderswo entstehen. Begründe Auswahl oder Kombination. Überschneidungen explizit auflösen, gegenteilige Befunde zurückspielen. Vor Phase 7 ID-Mengen und Pfadabdeckung unabhängig gegen den aktuellen Baum prüfen.

### Aktueller Blatt-Schnitt

Auf `main` `3979e750` wurden Y5, Y7, Y8, Q2, Q7 und Q8 vollständig verfolgt. Die Befunde stehen in [TARGET](TARGET.md#6--phase-6-blattbefunde-auf-3979e750) und bleiben bis zum Elternvergleich Arbeitsunterlage. Y5/Y8/Q8 bilden den vorläufigen Projektions-/Fokus-Schnitt: nur defensive Kopien und doppelte Projektion entfernen; die Auswahlregel für „Alle“, Flow-/Vorlagenidentitäten, Header-Aktion und kompakte Aktionen sind beobachtbares Verhalten. Y7 bleibt ein separater typisierter Aktionsvertrag mit allen Produzenten, bis V1 die Übersetzung tatsächlich vereinigt. Q7 bleibt ein separater Dialog-/Receipt-Vertrag; die ID-Zusammenlegung ist unentschieden. Q2 wird nicht isoliert umgesetzt, sondern mit Q9, RewardEffectQueue, MainActivity und den drei heutigen Zustandsbesitzern verglichen. Die Vorgaben aus [#504](https://github.com/ThonkTank/AI-Secretary/issues/504) und [#519](https://github.com/ThonkTank/AI-Secretary/issues/519) gelten für die Rückwege mit.

Vor einer Kettenauswahl sind für diesen Schnitt mindestens folgende Wege mit gleicher Ausgangslage zu vergleichen: Heute/Alle und Flow-Projektion, Dashboard/Prototyp/Widget/Dialog-Aktion, A→B mit Quittung zwischen beiden Zuständen, Schritt-Neuanlage nach verlorener Antwort sowie neuer Satz gegen Korrektur bei laufender Pause. Statische Ableitung, isolierte JVM-/SQLite-Probe, Room/Robolectric, Geräte-, Offline- und Upgrade-Nachweis getrennt ausweisen.

### Y6-Elternprüfung vor Umsetzung

Y4 bleibt als bereits integrierte statische Planung in [TARGET](TARGET.md) erhalten und wird nicht doppelt gestartet. Der nächste eigenständige Phase-6-Schritt ist die Elternprüfung der Publikationsreihenfolge für Y6; die Produktumsetzung bleibt gesperrt. Y6 selbst ist als Blattplanung geschlossen: `FlowChainUiModel.java`, `FlowCountdown.java`, `FlowWaitUiModel.java`, `RewardTextFormatter.java` und `XpVesselUiModel.java`; direkte Modell-/Renderer-Abnehmer sind `DashboardProjection`, `FlowChainStripView`, `XpVesselView` sowie die Prototype-Views `TaskCardPrototype.kt` und `PrototypeGraphicViews.kt`. `TodayViewModel` ist eine angrenzende Orchestrierungs-/Publikationsgrenze. `FlowRunsActivity`/`FlowRunCard` und Compose verwenden den unveränderten geteilten Typ `FlowRunSummary` und eigene Zeitformatierungen und bleiben als Vergleichs- und Schutzgrenze ausgewiesen. Y6 ist hier nur statisch dokumentiert; Umsetzung und Abnahme sind nicht freigegeben.

Für Y6 sind zwei konkrete Doppelarbeiten belegt: `FlowChainUiModel` durchläuft `run.steps` zweimal und berechnet dabei vorhandene `FlowRunSummary`-Werte wie `run.available`/`run.readyAtEpochMillis` erneut; außerdem formatiert `RewardTextFormatter.breakdown()` den Multiplikator erneut, obwohl `XpVesselUiModel` bereits an den Formatter delegiert. Aus den konkurrierenden Entwürfen bleibt ein kleiner Y6-lokaler Projektionsschritt (B) ausgewählt: vorhandene `FlowRunSummary`-Werte werden wiederverwendet, ohne den geteilten Typ oder dessen öffentliche Struktur zu ändern; nur die Y6-Anzeigedaten werden in einem Durchlauf gebündelt. Die getrennten Ledger-/Persistenzgrenzen von Room und Reward und die Timer-/Wake-Grenzen bleiben erhalten. Ein lokaler Ein-Pass-Fix (A) bleibt Rückfall, ein Zusammenzug in `DashboardProjection` oder eine Änderung des geteilten `FlowRunSummary` (C) ist wegen zu großer Verantwortung verworfen.

Verbindliche Y6-Invarianten sind `READY > TAU > COUNTDOWN > RESOURCE`, Vorrang des verfügbaren parallelen Zweigs vor einer früheren Wartefrist, exakte `runId`/`waitId`, persistierte Aktionszeit, kein künstlicher Countdown für Resource-Waits und getrennte Task-/Step-Kombinationen. Vor einer Umsetzung werden Collect/Reward, Wait-Abbruch und exakte Wait-Bestätigung, Schreibfehler/Offline, Wake/Neustart ohne Doppel-Collect, Scroll/Touch/Accessibility sowie Reduced-Motion-/Offscreen-Verhalten mit gleicher Vorher-Nachher-Methode geprüft. Die übergeordnete Rückgabeordnung von `publishContent()` und `publishRewards()` ist zuerst zu klären, weil Y6 allein keinen älteren Dashboard-Snapshot nach einem neueren Reward-Beleg verhindern kann.

## 7 · Vergleich

Mehrere Gesamtentwürfe aus den Einzelentscheidungen zusammensetzen und unabhängig angreifen. Zuerst Wartbarkeit, Verständlichkeit, Effizienz, Kopplung, KISS, DRY und YAGNI vergleichen. Migration gesondert kalkulieren. Für Bestand und Kandidaten dieselbe mehrteilige UI-Änderung, persistentes Aufgabenfeld, Sortierung und Wiederanlauf durchspielen. Eingriffsdateien von bloßen Prüfstellen trennen. Entscheidungen, Zustandsquellen, Übergaben und doppelte Berechnung ausweisen. Schätzungen markieren. Bei ähnlichem Aufwand neu entwerfen oder konkret belegen, weshalb weitere Vereinfachung schadet.

## 8 und 9 · Rückweg

Von Bereich bis Blatt jede ID mit Zielort, Abnehmern, Begründung und Nachweis verknüpfen. Behalten, vereinfachen, zusammenlegen, teilen, ersetzen oder entfernen. Widersprüche iterativ lösen. Erst dann [Umbauten](PACKAGES.md) nach messbarem Nutzen und echten Abhängigkeiten planen. Je Umbau Quellen, betroffene Bedienwege und erwartete Ergebnisse bis zu Regressionstests und Rückfall verfolgen. Vollständigkeit, technischen und nutzerseitigen Nutzen, Schutz und Rückfall unabhängig prüfen und Lücken vor der Umsetzung schließen.


### Laufende Blattbasis auf `52994a8`

M8, M9, M10, U1, U2 und U3 sind als eigenständige Phase-6-Blätter geprüft und in [TARGET](TARGET.md#6--phase-6-blattbefunde-auf-52994a8) verknüpft. Die vorläufigen Strukturkandidaten werden nicht isoliert umgesetzt: Occurrence-Abschluss/Progress/Buchung gehören mit M13/M14 und U14–U18 zusammen; Flow-Append mit E/I, U3 und K-Verschieben; Tagesadapter mit D3/P-Z; History und Katalog bleiben getrennt; Vorlagen-IDs mit E2 und SaveFlowGraph. Die Elternprüfung muss diese Abhängigkeiten auflösen, bevor Phase 7 beginnt.

Ab jetzt ist jede Prüfung zusätzlich ein konkreter Vorher-Nachher-Vergleich über gleiche oder ähnlich wirkende Bedienwege. „Einfacherer Code“ ist kein Verhaltensgrund. Die Prüfung erwartet nachvollziehbare Gleichheit nur bei gleichem Nutzerziel und gleichem Schutzbedarf; Unterschiede werden begründet erhalten. Für jede spätere Umsetzung gelten die Szenarien „Schritt anhängen“, „Satz ändern“, „Einzelaufschub“ und „Definition ändern“ aus TARGET samt Fehler-, Wiederaufnahme- und Rücknahmeweg.

### Unabhängige Erweiterung der Blattbasis

Die frische Gegenprüfung hat E, I, O, Q3/Q5/Q6/Q9–Q13, L und X ergänzt (70 Blätter; Q1/Q2/Q4/Q7/Q8 waren bereits erfasst). Für den Elternvergleich werden nicht einzelne Kopien isoliert entfernt, sondern konkurrierende Gesamtentwürfe gebildet: gemeinsame Graph-/Viewport-Projektion, eindeutiger Pending-Zielschlüssel, ein Zeit-/Deadline-Besitzer und eine gemeinsame Interaktions-/Golden-Spezifikation. Generation-/Prozessschutz, Transaktions-/Save-Grenzen, Reward-Acknowledgement, Offline, Upgrade und Gerätepflichten bleiben getrennte Verträge.

Die repräsentativen Vergleiche werden um verspätete Note-Rückrufe, vierarmigen Flow mit Prozessneustart, denselben Wait aus Today und Runs, Drag bei Katalogwechsel, Repetition mit Korrektur/Reward, Widget-`LATER` sowie Alpha-/Touch-/Large-font-Goldenänderungen ergänzt. Jede strukturelle Auswahl muss zeigen, welche Zustandsquelle, Übergabe und doppelte Berechnung tatsächlich entfällt und welche Regression an allen betroffenen Bedienwegen sie erkennt.

### Update-, Widget- und Kalenderpfad

A1–A8, W1–W3 und C1–C3 sind zusätzlich unabhängig geprüft. Der Elternvergleich C1–C3 → K-C → P-C ist abgeschlossen dokumentiert, die Umsetzung bleibt Phase 7 vorbehalten. Für C konkurrieren (1) der unveränderte Vertrags-Schnitt mit nur bewiesenen Kopier-/Feldreduktionen, (2) der ausgewählte unveränderliche Kalender-Read-Snapshot bei CalendarRepository als einzigem Cachebesitzer und (3) der verworfene globale CalendarCoordinator. Variante 2 bündelt Schlüssel, Status, Generation und Frische an einer Stelle, lässt aber Permission-Status, Today-Atomizität, Widget-Lifecycle, Fehlerdarstellung und Loggergrenze getrennt.

Die repräsentativen Änderungsszenarien werden jeweils aus Nutzerziel, Erwartung, tatsächlichem Ergebnis, Aufwand, Rückmeldung, Fehler und Rücknahme wiederholt: fehlende Berechtigung ohne Provider-Query; Freigabe und Rückkehr; Rechteverlust während eines Reads; ALL_VISIBLE/GOOGLE_ONLY während eines laufenden Reads; DST-Frühjahr/Herbst und Zeitzonenwechsel; nuller Cursor, SecurityException und sonstige RuntimeException; langsamer Read nach Providerinvalidierung; Cacheablauf und Widget-Neuladen; Optionen/Heute/Widget mit gleichem Datenstand und vier Widgetgrößen; null installierte Widgets; Flugmodus/Provider unavailable; Diagnoseblock für Activity, Receiver, Widget, Worker und Business-DB. Prüfstellen werden von diesen Bedienwegen getrennt: bestehende Robolectric-/JVM-Verträge, Paritätstest, reale Geräte-, Offline-, Installations- und Upgradebelege.

Kein Entwurf darf Installer-Capability, Offlinebetrieb, Daten-/Einstellungsbestand, Diagnose-/Schutzpflichten oder Gerätepflichten entfernen. Phase 7 entscheidet erst nach grünen Pflichtnachweisen, ob die im Snapshot mögliche Kopien-/Sortierreduktion ohne beobachtbare Änderung sicher ist; bis dahin bleibt die Änderung eine Planungsentscheidung, nicht Produktcode.

### Domain-, Flow-, Use-Case- und Repository-Gesamtentwurf

Die unabhängige Prüfung der verbleibenden M/U/D-Blätter bestätigt sechs dauerhafte Grenzen, die in Phase 7 nicht versehentlich zusammengelegt werden dürfen: Draft versus persistierte Definition, Kandidat versus gefrorener Run, Vorlage versus gefrorene Ausführung, Dashboard versus sichtbare Today-Agenda, Kapazitätsvorschau versus transaktionale Aufnahme sowie lokaler Tag versus Epoch-Zeit. Gegenentwürfe dürfen nur die interne Berechnung bündeln, wenn identische typed results, IDs, Rollback, Offline-/Upgrade-Semantik und Gerätewirkung nachgewiesen bleiben.

Zu vergleichen sind drei strukturelle Varianten: gemeinsamer Due-Stream für normale und Flow-Planung, gemeinsamer immutable Read-Snapshot für Dashboard/Today/Widget sowie dünnere Use-Case-Façades mit direkter parent-result-Übergabe. Die repräsentativen Szenarien umfassen stale Agent-Bestätigung, ONCE-/Intervallwechsel, Vorschau mit nachträglicher Kapazitätsänderung, Prozessneustart, doppelte Collection, einzelne Schrittverschiebung/-ausblendung und Mitternacht/DST/Zone. Keine dieser Varianten wird vor dem vollständigen Elternvergleich als Umsetzungsvorgabe behandelt.

### S6b · Wiederöffnung als ergänzende Blattprüfung

S6b ist nach dem Abgleich mit S6 als abgeschlossenes Phase-6-Blatt dokumentiert. Die Prüfung bleibt bewusst eigenständig: der Diagnose-Gate, die normale Room-Wiederöffnung, die Recovery-Meldung und der laufende Satzpausen-Timer bilden einen engeren Schutz-/Wiederanlaufvertrag als der breite Schema-36–39-Smoke. Das Nutzerziel „nach Neustart mit unverändertem laufenden Zustand weiterarbeiten“ ist damit statisch bis zu Room und Timer verfolgt; Geräte-, Offline-, Upgrade- und echte Laufzeitnachweise bleiben offen.

Für spätere Elternvergleiche ist S6b an K-S1/K-S2/K-Z3, S1/S4/S5/S6/S11 sowie F2/F7/F8 zu berücksichtigen. Keine gemeinsame Test- oder Produktabstraktion wird aus der Namensähnlichkeit abgeleitet. Die bestehenden vier Vergleichsszenarien bleiben unverändert maßgeblich.

### Maßgeblicher Phase-6-Referenzstand

Der maßgebliche Vergleichsstand für die weitere Phase-6-Arbeit ist der aktuelle Remote-`main` `6ec6ac5a2e50c4b678e65bf49e281a841c6c9692` (integriert nach PR #771/#772, 2027-01-02). Die früheren Hashes in Befundüberschriften sind historische Lesestände; die Folge-PRs änderten ausschließlich `docs/refactor/**`, der Produktcode blieb unverändert. Der Vorher-Nachher-Vergleich muss je Szenario den aktuellen Main als Vorher festhalten; betroffene Produktpfade sind vor Auswahl und Umsetzung trotzdem frisch zu lesen.

### Verbindliche Vergleichszeile

Jede Blatt-, Ketten- und Elternentscheidung erhält mindestens eine verknüpfte Zeile mit `ID | Nutzerziel | Ausgangslage | Bedienweg | Vorher | Kandidat/Nachher | Fehler/Rücknahme/Neustart | Evidenzart | Entscheidung`. Fehlt die Zuordnung zu einem konkreten Bedienweg, bleibt die ID offen. „Soweit betroffen“ ist durch konkrete Wege oder eine begründete Nichtbetroffenheit aufzulösen. Strukturelle Vereinfachung, notwendige Verhaltenskorrektur und unveränderte Schutz-/Persistenzgrenze werden getrennt klassifiziert.

### Lokale Issue-Abgrenzung

GitHub-Issues und PRs liefern nur ausdrücklich übernommene Nutzervorgaben oder Gegenproben; fremde Backlog-Arbeit wird nicht übernommen. Die aktuelle Zuordnung ist:

| Quelle | Rolle in V2 | Eigene Umsetzung |
| --- | --- | --- |
| [#504](https://github.com/ThonkTank/AI-Secretary/issues/504) | ausdrücklich übernommene Einzelaufschub-/Abrechnungsentscheidung und Gegenprobe | ja, nur innerhalb des V2-Refactors |
| [#519](https://github.com/ThonkTank/AI-Secretary/issues/519) | ausdrücklich übernommene Paarungsentscheidung als Folge von #504 | ja, nur innerhalb des V2-Refactors |
| [#533](https://github.com/ThonkTank/AI-Secretary/issues/533) | Gegenprobe/Abgrenzung fehlender Vorlagen | nein, nicht als eigenes Backlog |
| [#491](https://github.com/ThonkTank/AI-Secretary/pull/491), [#502](https://github.com/ThonkTank/AI-Secretary/pull/502), [#545](https://github.com/ThonkTank/AI-Secretary/pull/545), [#663](https://github.com/ThonkTank/AI-Secretary/pull/663), [#667](https://github.com/ThonkTank/AI-Secretary/pull/667) | fremde offene Entwürfe bzw. Prüfkontext; nur als Quelle/Gegenprobe, unverändert lassen | nein |

### Elternvergleich P-Q/P-V/P-Z am integrierten Stand `25b1e408`

Die frischen Gegenprüfungen bestätigen drei unterschiedliche Strukturentscheidungen. P-Q wählt den engen Fälligkeitsfix mit nicht persistiertem Read-Snapshot, weil der konkrete Einzelaufschub-Fehler sonst in einen neuen zentralen Due-/Buchungsbesitzer ausgreifen würde. P-V wählt einen gemeinsamen unveränderlichen Lesestand mit getrennten Verbrauchern und typisiertem, generationsgebundenem Befehl; Widget, Flow und Today behalten ihre eigenen Lebensdauer-, Offline- und Wiederanlaufverträge. P-Z wählt einen gemeinsamen Schritt-Read-Snapshot und atomare Post-Commit-Veröffentlichung, ohne Dauer- und REST-Sitzungen oder ihre Schutzregeln zusammenzulegen.

Die Entscheidungen gelten erst nach den in [TARGET](TARGET.md#6--elternvergleich-p-q-p-v-und-p-z-auf-25b1e408) verknüpften Gegenproben als umsetzbar. Insbesondere bleibt der Nutzerfehler aus #504 eine Verhaltenskorrektur, keine bloße Codevereinfachung: A auf morgen darf B–D heute und am Folgetag nicht unterdrücken. Die vier appweiten Vergleichsszenarien, Fehler-, Rücknahme-, Neustart-, Offline-, Upgrade- und Geräteprüfungen werden in Phase 9/10 je Bedienweg wiederholt. Keine dieser Elternprüfungen berechtigt bereits zu Produktcode oder zur Erstellung eines Umsetzungspakets.


## Historische Arbeitsgrundlage nach der Wiederaufnahme

Der Remote-Stand `98cb7d2bc553767d7cc88a7f38b38df5dda653df` war die damalige Vorher-Basis für die Phase-6-Vergleiche. Gegenüber `25b1e408f250bd242ad0b3c0adbe1106fccec197` wurden nur die drei Refactor-Arbeitsunterlagen fortgeschrieben; es gab keinen neuen Produkt- oder Testpfad. Daher bleiben alle bisherigen Blatt-, Ketten- und Elternbefunde als historische Evidenz gültig; neue Entscheidungen sind am integrierten Main `6ec6ac5` zu verifizieren.

Die Wiederaufnahmeprüfung hat keine neue Nutzervorgabe ergeben: #504 und #519 bleiben offene, ausdrücklich zugeordnete Gegenproben; #533 bleibt eine abgeschlossene Abgrenzung. Fremde offene PRs und nicht ausdrücklich V2-bezogene Issues sind keine Arbeitsaufträge. Die nächste Auswahl muss weiterhin je ID eine Vergleichszeile mit Nutzerziel, Ausgangslage, Bedienweg, Vorher/Nachher, Fehler/Rücknahme/Neustart und Evidenzart liefern. Eine Elternentscheidung darf erst in einen Umbau übergehen, wenn die offenen Kindbefunde, die vier appweiten Änderungsszenarien und die Schutz-/Offline-/Upgrade-/Geräteprüfungen dazu vollständig verknüpft sind.


## Unabhängige Elterngegenprüfung am Phase-6-Stand `98cb7d2`

Drei frische Prüfer haben die noch offenen Elternbereiche ohne Verlauf am selben Produktstand bis zu Persistenz, Rückweg und Gerätewirkung verfolgt. Die konkreten Auswahlentscheidungen und Vergleichszeilen stehen in [TARGET](TARGET.md#6--frische-unabhängige-elterngegenprüfung-auf-98cb7d2). Gemeinsames Ergebnis: eng begrenzte immutable Lese-/Identitätsprojektionen mit getrennten typisierten Schreibbefehlen; globale Coordinatoren sind wegen vermischter Lebensdauern, Schutz- und Recoverygrenzen verworfen.

Vor einer Phase-7-Auswahl bleiben die Pflichtproben offen. Zusätzlich zu den vier appweiten Szenarien sind die in TARGET genannten Fälle für Editor/Flow/Run/Today/UI, #504/#519/#533, Chat-Revision, Flow-Preview/Start, Timer-Commit/Alarm/Boot, Kalender-Rechteverlust, Widget-Lifecycle, Diagnose-Gate, Offline, Upgrade 36–39 und API 37 auszuführen. Die unabhängigen Berichte sind statische Evidenz und begründen keine Laufzeit- oder Gerätebehauptung. Bereits geprüfte Blatt- und Elternbefunde werden nicht doppelt gezählt; neue Nachweise müssen am aktuellen integrierten main wiederholt werden.


## Aktuelle Arbeitsgrundlage nach PR #760

Der frühere Remote-Stand `80dbfa95bf58f971aeb990a1ad04cf90626b6622` bleibt lediglich historische Vorher-Basis der damaligen Revalidierung. Gegenüber `12740f89845a510c6f28b2c06fefd4c60d305f14` wurden nur die Refactor-Arbeitsunterlagen fortgeschrieben; es gibt keinen neuen Produkt- oder Testpfad. Die bisherigen Blatt-, Ketten- und Elternbefunde bleiben Evidenz, müssen aber vor jeder Umsetzung am aktuellen Main frisch gelesen werden.

Die Wiederaufnahmeprüfung bestätigt: #504 und #519 bleiben offene, ausdrücklich zugeordnete Gegenproben; #533 bleibt eine abgeschlossene Abgrenzung. Fremde offene PRs und nicht ausdrücklich V2-bezogene Issues sind keine Arbeitsaufträge. Die nächste Auswahl muss weiterhin je ID eine Vergleichszeile mit Nutzerziel, Ausgangslage, Bedienweg, Vorher/Nachher, Fehler/Rücknahme/Neustart und Evidenzart liefern. Eine Elternentscheidung darf erst in einen Umbau übergehen, wenn die offenen Kindbefunde, die vier appweiten Änderungsszenarien und die Schutz-/Offline-/Upgrade-/Geräteprüfungen vollständig verknüpft sind.


## Phase-6-Gate nach der frischen Gegenprüfung

Vor einer Phase-7-Auswahl werden die drei konkreten Lücken geschlossen: (1) eine kanonische Zustands- und Rückbuchungsmatrix für den Einzelaufschub aus #504, (2) eine eindeutige 1:1-Paarungsentscheidung für #519 einschließlich ungepaarter Fälle und (3) eine eigenständige P-V-Elternprüfung über Today, ALL, Verwaltung, Flow Runs, Widget, Generation/Stale, Neustart und Offline. Die vier appweiten Änderungsszenarien werden je Auswahl mit Vorher/Nachher, Fehler, Rücknahme, Restart, Room, Offline, Upgrade und Gerätewirkung als getrennte Evidenz geführt. Bis dahin bleiben die Kandidaten unverbindliche Planungsoptionen; keine Umsetzungspakete, Tests oder direkte main-Änderungen.


## Historischer Zwischenstand: Y9 (durch aktuelle Reconciliation überholt)

Y9 wurde in einer notwendigen Reconciliation-Gegenprüfung gelesen; es ist nicht die nächste kanonische Einheit: `today-core/src/main/java/de/thonktank/autosecretary/presentation/today/TodayCoordinator.java`, `TodayFeatureState.java`, `TodayReducer.java` und die zugehörigen Tests. Der Aufrufer-/Rückweg wird gegen Y8 und K-Y3 verfolgt; Nutzerziel, Ausgangslage, Bedienweg, Vorher/Nachher, Fehler, Rücknahme, Neustart und Evidenzart erhalten eine vollständige Vergleichszeile. Y9 bleibt offen, bis die Dateien am aktuellen SHA gelesen und unabhängig gegengeprüft sind. Keine Ausweitung auf Ketten, Gruppen, Eltern oder Produktumbau in derselben Einheit.


## P-V: unveränderlicher Lesestand mit getrennten Verbrauchern

Die unabhängige Gegenprüfung vergleicht (A) einen unveränderlichen gemeinsamen Aufgaben-Lesestand mit getrennten Flow-/Widget-Lebensdauern, (B) einen globalen Coordinator und (C) vollständig unabhängige Projektionen. A ist ausgewählt, weil sie doppelte Read-/Identitätsberechnung reduziert, ohne Activity-, Widget-, Worker-, Timer-, Kalender-, Offline- oder Diagnosegrenzen zu verschmelzen. B vermischt Schutz und Lebensdauer; C schützt stale Ziele nicht zuverlässig.

Der Zielvertrag umfasst `ReadVersion(processToken, generation, readDay, invalidationCause, changedTables, targetFingerprint)`, stabile Ausführungs-/Vorlagen-/Schedule-IDs und typed commands mit beobachteter Version. Generation steigt nur bei erfolgreicher vollständiger Veröffentlichung; Room validiert Ziel-Fingerprint und Fachzustand erneut. Ergebnisse sind `APPLIED`, `STALE_PROCESS`, `STALE_GENERATION`, `STALE_TARGET`, `TARGET_MISSING`, fachliche Ablehnung oder Fehler. Stale-Befehle haben keine Schreib-, Reward-, Timer- oder Receipt-Wirkung und fordern eine neue Lesung an. Widget und Flow Runs teilen diese Semantik, aber nicht ihre Zustandsquelle oder Lebensdauer.

Repräsentative Vergleiche: alter Widget-Klick nach Today-Änderung, Management-Drag während Kataloginvalidierung, Flow-Wartezeitänderung von anderer Oberfläche, Prozessneustart mit altem Widget und Management-Reset ohne Zwischenzustand. Pflichtnachweise für Room/Robolectric, Fehler/Rücknahme/Restart, Offline, Upgrade, API 37 und Gerät bleiben offen.


## Historische Reconciliation auf `9120e24f14501f0879dc1d698084de982a44a69d`

Die früheren Basisangaben `25b1e408`, `98cb7d2`, `80dbfa9`, `2880c7de`, `6362521` und `12740f8` bleiben historische Prüfstände der jeweiligen PRs. Für neue Phase-6-Befunde ist ausschließlich der integrierte Remote-`main` `6ec6ac5a2e50c4b678e65bf49e281a841c6c9692` maßgeblich; die folgende Reconciliation beschreibt den damaligen Stand `9120e24f` nur noch historisch. PR #767 änderte nur `docs/refactor/**`; der gelesene Produktcode und die Tests blieben unverändert. Die Wiederaufnahmeprüfung von #504, #519 und #533 ergab keine neue, dieser V2-Arbeit zuzuordnende Produktentscheidung. Fremde offene PRs und sonstige Backlog-Aufgaben bleiben außen vor.

### Unabhängige Y3-Gegenprüfung

Drei frische Prüfer lasen Y3 am identischen SHA ohne gemeinsamen Verlauf. Alle bestätigten Y3-01 als Modellinkonsistenz: `DashboardProjection.focus()` setzt `nextAction` aus dem ersten offenen Schritt, `applyOpenOrder()` ersetzt danach nur die Schrittfolge. Der Nutzerweg läuft über Native und Compose mit demselben Reorder-Ablauf bis `MoveTodayStep` und transaktionalem Room-Schreiben; `MOVED`/Fehler/Rücknahme sind getrennt modelliert.

Der Vorher-Nachher-Vergleich bleibt eng: Ziel ist ein konsistenter unveränderlicher Focus-Lesestand, in dem `steps[0]` und `nextAction` denselben offenen Schritt meinen. Aktuell ist keine sichtbare Fehlanzeige nachgewiesen, weil die geprüften Renderer `nextAction` nicht direkt verwenden und Schrittaktionen über IDs laufen. Deshalb wird keine UI-Änderung behauptet und keine globale Koordination oder vollständige Neulesung vorweggenommen. Der lokale Reducer-Fix und der spätere gemeinsame Focus-/Row-Projektionsschritt bleiben als konkurrierende Entwürfe mit dem Y8-Elternvergleich verknüpft.

### Y3-Vergleichs- und Abnahmelücken

- A→B mit unterschiedlichen Titeln, `MOVED` und `NO_CHANGE`: `steps=[B,A]` und `nextAction=B`.
- Teilweise erledigte Schritte sowie `conditionText`, `markDone` und `allDone`-Fallbacks.
- Fehler, stale command, Rebind/Refresh, Room-Reload und Prozessneustart.
- Unmittelbarer Native-/Compose-Pfad nach bestätigtem Reorder; Offline, Upgrade, API 37, Gerät und CI getrennt.
- Gleiche Sortierschlüssel/History-Tie-Break und Y4/K-Y1/K-Y2 nicht als Y3-Nachweis zählen.

### Nächste Einheit

Y3 bleibt als offene Phase-6-Blatteinheit dokumentiert. Die nächste kanonische Einheit wird erst nach dem Projektkatalog bestimmt; Y9 bleibt die notwendige Reconciliation und wird nicht vorgezogen. Bis zur unabhängigen Elternauswahl bleiben alle Produktänderungen gesperrt; nur Arbeitsunterlagen werden fortgeführt.


### Y10-Blattbefund und offene Gegenprüfung

Y10 ist am integrierten Remote-`main` `fcfbd988502fe96aa83e32b77adc2f7c3067fcd0` statisch geprüft und umfasst ausschließlich die `:today-core`-Java-17-Modulgrenze und die exportierte `FocusTaskFixtures`-Testdatenfabrik. Die bestehende Modulgrenze ist einfach und ohne belegten Nutzerverhaltenswechsel; ob die Fixture unverändert bleiben kann, ist wegen vereinfachter Aktionen und möglicher verlorener Testfelder noch offen. Vor einer Entscheidung sind die konkreten Consumer, `:today-core:compileTestFixturesJava` und die App-Testauflösung zu prüfen. Eine Phase-7-Produktänderung ist aus Y10 allein nicht begründet.

Die Vergleichszeile und Abnahmestellen stehen in [TARGET](TARGET.md#6--y10--modulgrenze-und-fokus-testdaten-am-integrierten-main-fcfbd988502fe96aa83e32b77adc2f7c3067fcd0). Die unabhängigen Gegenprüfungen müssen die Modulauflösung, Java-17-Grenze, Test-Fixture-Nutzung und die Nichtbetroffenheit von Room, Geräten, Offlinebetrieb und Upgrades bestätigen. Umsetzung und Endabnahme bleiben bis zum Gesamtvergleich offen; Y10 wird nicht doppelt gestartet.

### Konkreter nächster Schritt: Y6-Publikationsordnung

Die unabhängige Gegenprüfung von Y6 hat den übergeordneten Vertrag als offene Entscheidung isoliert: `TodayViewModel.publishContent()` und `publishRewards()` veröffentlichen unabhängig, während `TodayScreenState` keine Generation oder Commit-Version trägt. Zuständig ist der Elternvertrag von Today-/Reward-Publikation, nicht `FlowChainUiModel`.

Vor einer Produktänderung werden mindestens zwei konkurrierende Elternentwürfe verglichen: ein gemeinsamer serialisierter Veröffentlichungskanal gegenüber monotonen, generationsgebundenen Veröffentlichungen mit Stale-Ablehnung. Der Vergleich muss dieselben Ausführungsszenarien über Today, Flow-/Runs-Pfad, Reward-Quittierung, Rebind/Neustart und Fehler-/Offline-Rückweg führen. Maßgeblicher Race-Fall: ein älterer Dashboard-Read `[A,B]` trifft nach einer neueren Reward-/UI-Veröffentlichung `[B]` ein und darf `[A,B]` nicht wieder sichtbar machen. Der ausgewählte Entwurf erhält konkrete Besitzer, Dateien, Zustandsquelle, Rücknahme und Pflichtnachweise; bis dahin keine Y6- oder Y4-Produktumsetzung.

Y10 ist davon getrennt, bleibt bis zur Fixture-/Build-Gegenprüfung offen und bleibt in TARGET verknüpft. Es ändert weder den nächsten Elternschritt noch die Umsetzungssperre.

### Y6-Elternentscheidung: generationsgebundene Publikation

Die unabhängige Elternprüfung am integrierten main 9714c2a verfolgt den verspäteten Content-Read bis TodayViewModel, TaskListStateOwner, TodayScreenState, RewardEffectQueue und MainActivity. Ein gemeinsamer Ankunftskanal reicht allein nicht: Ein älterer Read kann nach einer neueren Reward-/UI-Aktion eintreffen und würde dann zuletzt sichtbar. Ein globaler Coordinator würde unabhängige Widget-, Kalender-, Flow-Runs-, Offline- und Diagnoselebensdauern vermischen.

Ausgewählt ist daher eine generationsgebundene Elternpublikation. Content-Ergebnisse tragen eine monotone Read-/Commit-Generation; der Elternbesitzer übernimmt sie nur, wenn sie noch aktuell ist. Stale Content darf weder Today/ALL noch Reward-/Timerzustand zurücksetzen. Die konkrete minimale Besitzer-/Dateiliste bleibt vor Umsetzung offen und muss zuerst gegen die tatsächlich getrennten TaskList- und Today-State-Rückwege aufgelöst werden. Die Vergleichszeile, der Race-Fall und die Pflichtnachweise stehen in TARGET unter P-Y6.

### P-Y6-Reconciliation: atomare Queue-Publikation statt Generation

Die Folgeprüfung am aktuellen integrierten main hat den zuvor ausgewählten Generation-Entwurf gegen den realen Steuerfluss gehalten. LatestReadPipeline verwirft veraltete Content-Reads bereits per collectLatest/ensureActive. Der konkrete, reproduzierbare Elternrace entsteht dagegen, weil TodayViewModel rewardQueue.acknowledge()/enqueue() den Snapshot vor publishRewards() und damit außerhalb des stateLock erzeugen kann.

Ausgewählt ist daher der kleinere vollständige Elternfix: Acknowledge bzw. Enqueue mutiert die Queue, erzeugt den Snapshot und veröffentlicht TodayScreenState in einem atomaren ViewModel-Abschnitt. TodayScreenState, RewardEffectQueue, Renderer, Compose, Widget, Room, Timer und Upgradegrenzen bleiben unverändert. Eine Generation bleibt nur Rückfall, falls die neue Content-/Pipeline-Gegenprobe entgegen der statischen Lesart einen echten ungefilterten stale Read zeigt.

Die konkrete Produktumsetzung erfolgt erst nach dem dokumentierten Interleaving-Testplan in TARGET. Der nächste V2-Schritt ist die Umsetzung dieses einzelnen Elternumbaus auf eigener Themenbranch mit den bestehenden Pflichtprüfungen.

## P-Y6-R1 · integrierte Umsetzung am Remote-main `f3041bf576cf436001267325763b1d5224300c19`

Die unabhängige Gegenprüfung von PR #777 und der geschlossenen Doppelung #778 bestätigt PR #777 als kleinste vollständige Lösung. Der deterministische Test hält den bestehenden `stateLock`, lässt Enqueue(B) vor der Lock-Grenze blockieren, quittiert A und prüft anschließend ausschließlich B. Damit würde der alte Vorher-Pfad mit stale Snapshot [A,B] fehlschlagen; der neue Pfad bleibt bei [B].

Die Umsetzung ist nach squash-merging integriert. Es wurden keine Zustandsquellen, öffentlichen Screen-State-Verträge, Room-/Reward-Ledger-, Timer-, Widget-, Kalender-, Offline-, Installations- oder Upgradegrenzen verschoben. #778 wird nicht erneut begonnen. Phase 7 ist nicht freigegeben; der nächste Lauf reconciliiert den Push-/Release-Nachweis und wählt erst danach eine neue disjunkte Phase-6-Einheit.
## Phase 6 — Y4 als nächster Umsetzungsschnitt am `ea3f4d2fe78b71a0a22ee2398f1af0b4fdfa3159`

Die unabhängige Reconciliation wählt Y4 (Kalender und Ausführungen), weil der konkrete Statusverlust zwischen `CalendarResult`, Today und Widget einen Nutzerunterschied erzeugt und die erneute Kalenderkopie/-sortierung belegte Strukturarbeit ist. Y4 ist bereits als Verhaltensvertrag dokumentiert und wird nicht erneut inventarisiert.

### Konkurrierende Umsetzung

- **A — ausgewählt:** `CalendarRepository` erzeugt einen unveränderlichen Snapshot mit Status, sortierter Ereignisliste und stabilen Ereignis-IDs. Today und Widget konsumieren denselben Wert je eigener Lebensdauer. Die Kalenderliste wird nicht erneut sortiert/kopiert.
- **B — verworfen als unvollständig:** nur `TodayUiModel.withCalendar()` vereinfachen. Das spart Arbeit, lässt aber den beobachtbaren Fehlerstatusverlust und die Renderer-Identitätsabweichung bestehen.
- **C — verworfen:** globaler Coordinator/Cache für Today, Widget, Worker und Provider. Er würde Prozess-/Lebensdauer-, Offline- und Schutzgrenzen vermischen.

### Von oben bis zum Blatt

Der gemeinsame Kalenderwert endet am bestehenden `CalendarResult`-/UI-Snapshot-Rand. Providerzugriff, Berechtigungsprüfung, ContentObserver und Invalidierung bleiben in `CalendarRepository`; Today/Widget erhalten keine neuen Datenbank-, Reward-, Timer- oder Retry-Verantwortungen. `TaskExecutions` und der Positionsindex werden nicht vom Kalender abhängig gemacht. Die UI erhält nur die bereits vorhandenen Status-/Optionsgrenzen; ein neuer Bedienweg entsteht nicht.

Die Änderung wird in drei Nachweisen getrennt: (1) Status-/Pending-Parität, (2) Identität/Sortierung/keine Doppelprojektion, (3) Lebensdauer-/Rückweggrenzen. Fehler, Rücknahme, Neustart und Offline werden mit denselben Ausgangsdaten verglichen. Die Phase bleibt offen, bis der unabhängige Produktgegenprüfer den finalen Diff und die Pflichtläufe am letzten SHA bestätigt.


## Y4-Implementierungs- und Gegenprüfungsprotokoll

Der ausgewählte Snapshot-Entwurf wird in PR #783 umgesetzt. Maßgebliche Vereinfachung: Der Kalenderprovider ist weiterhin einzige Cache-/ID-Quelle; Renderer erhalten stabile Schlüssel und Status, während TaskExecutions, Room, Reward, Timer und eigene Widget-/Today-Lebensdauern getrennt bleiben. `CalendarResult.Success` besitzt den einzigen defensiven Listenschnitt; der normale Today-Pfad verwendet `TodayUiModel.withCalendarSnapshot()` ohne erneute Kopie oder Sortierung. Die öffentliche Komfortmethode `withCalendar()` behält für direkte, möglicherweise ungeordnete Aufrufer ihre defensive Sortierung. Ein direkter Verhaltensvergleich führte zu drei bewussten Regeln:

1. Erfolgreich leer bleibt leer; PermissionMissing, ProviderUnavailable und Error werden im vorhandenen Kalenderbereich als Status sichtbar.
2. Bei Pending/Fehler wird der alte Today-Kalender vor dem neuen Ergebnis entfernt; ein Fehler wird als ERROR und nicht als EMPTY veröffentlicht.
3. Native, Compose und Widget nutzen exakt denselben am Repository-Snapshot materialisierten `calendarKey`; fehlende IDs erhalten nach deterministischer Sortierung eine stabile gruppeninterne Duplikatnummer. Renderer-Indizes erzeugen keine Identität. Der ALL-Aufgabenzähler bleibt auf Ausführungen plus Vorlagen begrenzt.

Die unabhängige Endabnahme bleibt bis zum grünen Android-/Gerätegate und den projektweit geforderten Offline-/Upgrade-/Recovery-Nachweisen offen.


## Y4-Korrekturabgleich am letzten Arbeitsstand

Die unabhängige Gegenprüfung führte zu sechs gezielten Korrekturen ohne neue fachliche Wege: (1) `CalendarRepository` sortiert mit deterministischen Tie-Breaks und materialisiert stabile Schlüssel einschließlich der Fallback-Duplikatposition; (2) `TodayUiModel.withCalendarSnapshot()` übernimmt den bereits unveränderlichen Snapshot ohne zweite Kopie, während direkte Altaufrufe weiterhin defensiv behandelt werden; (3) `TodayContentReader` setzt den Read-Marker je Vorbereitung zurück, damit Dashboard-/Room-Fehler keinen stale Kalenderstatus erzeugen; (4) jeder Widget-Zyklus leert die bestehende Kalender-RemoteView partiell vor dem Read, auch bei Pipelinefehlern; (5) Statuszeilen tragen eine explizite Statussemantik und werden in Native, Compose-Projektion und Widget gleich identifiziert; (6) ein geworfener Widget-Kalenderread wird als sichtbarer Status-Snapshot gerendert, dessen Unterzeile nicht mehr Terminmetadaten behauptet. Renderer-Indizes erzeugen keine Kalenderidentität.

Die verbleibende Abnahme bindet diese Regeln an den letzten SHA: Pending-/Fehler-/Recovery-Proben für Today und Widget, Native-/Compose-Rebind, echte Geräte-, Offline- und Upgrade-Grenzen sowie CI.
