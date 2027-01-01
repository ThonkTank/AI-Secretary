# Arbeitspakete

Grundlage [Ziel und Grenzen](TARGET.md#8--ziel-und-grenzen), [Verhaltensvertrag](TARGET.md#5--verhaltensvertrag) und [Umsetzung](IMPLEMENTATION.md). Die IDs ordnen Entscheidungen zu. Für jeden Eintrag gelten die Gegenfälle der zugehörigen [Ketten](COMPONENTS.md#3--kettenprüfungen). Alle Einträge beginnen OPEN. Abweichenden Zustand, Basis, Ergebnis und nächsten Schritt bei der jeweiligen ID führen.

## Abnahme und Rückfall für jede Zeile

- Eine abgrenzbare Änderung je eigener PR. Vorher Eingaben, reale Aufrufer und fremde Pfade neu prüfen. Überschneidungen überspringen, unabhängige Pakete vorziehen. Betroffene Schutzprüfungen zuerst. Vor Änderung Verhalten unabhängig belegen. Bestehende Gegenproben nutzen, nur echte Lücken ergänzen. Unbelegte oder komplexere Optimierungen nach unabhängiger Kontrolle mit Begründung beim Bestand belassen.
- Tests und Doku der Änderung im selben Paket, Architekturkarte nur für tatsächlich geänderte Wege. Keine Referenzbilder passend machen. Identische Datenformate und fachliche Fehlerfolgen. Aufwand vor und nach der Änderung vergleichen. Kein zweiter Dauerpfad. Frischer Review am letzten Diff. Aktuelle Pflichtchecks, Geräte-, Offline-, Upgrade- und Liefernachweise aus 5d gelten zusätzlich gemäß betroffenem Profil.
- Vor Integration eigenen Diff verwerfen oder korrigieren. Nach Integration über geprüften Gegen-PR den vorherigen Pfad wiederherstellen, abhängige Änderungen zuerst zurücknehmen. Neue eigenständig gültige Schutztests erhalten. Keine Rückmigration, keine Änderung an Nutzerdaten oder veröffentlichten Versionen. Bei Freigabefehler Auslieferung gesperrt lassen und korrigierten Stand erneut prüfen.

## Reihenfolge

P- kennzeichnet Pakete. Die Spalte „Nach“ enthält direkte Voraussetzungen. Ein Strich erlaubt unabhängige Bearbeitung. 8c umfasst P-C, 8a P-A und 8b P-B einschließlich ihrer Verweise. Maßgeblich ist die erste ausführbare Zeile. Beibehaltung ist nur dann ein abgeschlossener Vorgänger, wenn alle vom Nachfolger benötigten Zusagen nachweislich gelten.

| Paket | Änderung und Komponenten | Nach | Verhaltenstest und Abnahme |
| --- | --- | --- | --- |
| P-C1 | Git-Basis in change_scope absichern | – | Fehlende/leere Basis bei erwarteter Vergleichsbasis, leere Eingabe → full, Release, Soak. Belegter Leerdiff → docs. |
| P-C2 | Wiederverwendung CI4 absichern | P-C1 | Jüngeres created_at fehlt, Baum/Profil/Policy/Soak abweichend → neu prüfen. |
| P-C3 | Paketbedingung verify.yml prüfen | P-C2 | Auch bei Wiederverwendung nur grünes quality und instrumentation-gate zulassen. PR-Gate bleibt Pflicht. |
| P-C4 | Echte Soak-Schleife CI10/11 testen | P-C3 | Fünfte XML unvollständig → beide Gates rot. Fünf frische vollständige Installationen → grün. |
| P-C5 | Klassensoll einmal einlesen CI10/11 | P-C4 | Ein Scan, fünf getrennte XML-Abgleiche. Vollsuche unverändert. |
| P-C6 | test_compare_task_card.py in Verify aufnehmen | P-C1 | Echter Aufruf, allein host ohne Release. Produktions- und Benchmarkprofile unverändert. |
| P-C7 | Kartenvergleich B1/2, CI13 validieren | P-C6 | Zielpakete, vier Szenarien, je Reihenfolge/Renderer/Messart fünf Läufe mit passenden Traces. 6+5 scheitert. |
| P-C8 | app/build/ aus .gitignore entfernen | P-C1 | README plus APK → docs, neue Java-Datei → full mit Release. |
| P-C9 | APK-Prüfung AA1–3/10, CI7/9 erweitern | P-C3 | Fehlende Filter, falsche Exporte/Identitäten, Schriften-/Lizenzverlust, Modell- oder Budgetfehler sperren. |
| P-C10 | Bildregister CI8 vollständig prüfen | P-C3 | 79/80 im Gesamtlauf scheitert. Teilprüfungen und Übernahmesperren bleiben. |
| P-C11 | Bilder in Verify mitliefern | P-C10 | Vom entpackten Index Soll/Ist und vorhandene Differenzen erreichbar, kein Neurendern. |
| P-C12 | Diagnoseziel AA12/13 absichern | P-C9 | Schreibzugriff nur Testziel auf ranchu/goldfish. Fremdziel bleibt unverändert. |
| P-C13 | Diagnoseabschluss CI12/17 prüfen | P-C12 | Protokoll, Bericht, Prozessende, gleiche Halte-PID verlangen. Absturz schlägt OK, Abbruch ohne OK. |
| P-C14 | Worker-Nachweis AA13/CI12 binden | P-C13 | Nach Ende/Abbruch ursprüngliche ID bis SUCCEEDED verfolgen. Nur Kontrolle ohne Worker. |
| P-C15 | Upgrade-Matrix CI16/17 testen | P-C13 | Je 5d-Quelle Seed, Diagnose, install -r, Diagnose, verify, Folgetag resume/retry. Gleiche Quelle einmal. |
| P-C16 | Archivpflicht CI16 testen | P-C15 | Fehlender Originalpayload trotz gleicher Fixture-Bytes scheitert je Quelle. |
| P-C17 | UpgradePersistenceProbe erweitern | P-C15 | Vor/nach beiden COMPLETE Timer, Maschinenfreigabe, getrennte Angebots-IDs und Buchungen gemäß K-AA3 prüfen. |
| P-C18 | CurrentUpgradeSmokeRoomTest ergänzen | – | Migrierten DELETE zweimal bestätigen → STALE, zweite Meldung „nicht mehr offen“, eine zusätzliche Systemnachricht insgesamt, keine Löschung/Beleg. |
| P-C19 | BundledModel testen | – | Passende Altkopie übernommen, abweichende bis erfolgreichem Ersatz erhalten. |
| P-C20 | Erstchat separat offline prüfen | P-C15 | Netztrennung belegen. Signierte Standardprobe nur current vor Deinstallation, kein Netzbeleg. |
| P-C21 | Downloadprüfung CI14–16 absichern | P-C15 | Vertauschte APK oder Metadaten trotz stimmiger Paarung sperren Veröffentlichung. |
| P-C22 | Metadatenhash CI14 wiederverwenden | P-C21 | Je Erzeugung einmal, geschriebene Dateien separat prüfen. |
| P-C23 | Quellhash CI16 wiederverwenden | P-C21 | Nur innerhalb einer Erzeugung, nach Download unabhängig erneut prüfen. |
| P-C24 | Latest-Tagregel CI3/14 teilen | P-C21 | Ungültiger hoher Tag gewinnt nie. |
| P-C25 | keytool per Umgebung versorgen | P-C9 | Keine Passwörter in Argumenten, Zertifikatsprüfung bleibt. |
| P-C26 | Aktionsziele X13/AA6 testen | – | Gleichnamige Aufgaben und Belohnungsanker liefern richtige IDs. |
| P-C27 | NativeScreen AA16 testen | – | Veraltetes Scrollziel erzeugt höchstens eine Eingabe. |
| P-C28 | RewardAnimator X12 testen | – | Regulär genau eine Quittung, nach dispose keine. |
| P-C29 | WIDE-Randtreffer AA9 testen | – | Innen Editor→COMPLETE, außen App, richtige Ausführungs-ID. |
| P-C30 | Traversierung X3 testen | – | Tatsächliche Fokusfolge am Gerät prüfen. |
| P-C31 | Maserung X5–9 charakterisieren | P-C11 | 714399/714400 kalt/warm beidseitig, Nähte, Alpha, Masken, Generation. Kollision und Kontrast ausklammern. |
| P-C32 | GrainOcclusion bündeln | P-C31 | Ein Clip je Text, identische Masken nach Scrollen. |
| P-C33 | WoodGrainRenderBuilder vereinfachen | P-C31 | Ein Zwischenraster je Auftrag, leere Gruppen ohne Distanzfeld, Konturen identisch. |
| P-C34 | ComposeGrainBridge entlasten | P-C31 | LIGHT–DARK–LIGHT ändert nur Tinte. Späte Platzierung bleibt wirksam. |
| P-C35 | DayPalette-Grenzen teilen | P-C11 | Gruß und Farbe an acht Ankern prüfen. |
| P-C36 | Nachtpalette wiederverwenden | P-C35 | AUTO 04:18–04:20, Restzeit 3→2→1, Grußwechsel, LIGHT, Sonne und Tageswechsel erhalten. |
| P-C37 | Journal X2 entlasten | P-C11 | Keine unnötigen Vektoren, Journal- und Widgetbilder identisch. |
| P-C38 | Gradle-Versionen AA1 bündeln | P-C9 | Gleiche Varianten, Klassenpfade, Modulgrenzen. |
| P-C39 | ValidationIssue AA4 bündeln | – | Seite und ID-Pflicht beim Wiederherstellen identisch. |
| P-C40 | StepTextFormatter AA7 bündeln | P-C29 | Mengen, Notizen und Ressourcenwahl identisch. |
| P-C41 | Filtertext AA11 teilen | P-C11 | Beide leeren Filteransichten identisch. |
| P-C42 | Leeransicht AA5 entfernen | P-C11 | Nur ohne Aufrufer, Laden und Leerzustand unverändert. |
| P-C43 | Ressourcen AA8/9 bereinigen | P-C9, P-C29 | Nur nach vollständiger Referenzprüfung, vier Widgetgrößen unverändert. |
| P-C44 | Modellfälle X12/13 isolieren | – | Gleiche Validator- und Projektionsfälle ohne Room/Android. |
| P-C45 | ArchitectureBoundaryTest AA17 vereinfachen | – | Elf Varianten ohne Dateien, echte Quellprüfung bleibt. |
| P-C46 | Einstieg DO1–18 ordnen | – | Vier Hauptverweise, Historie, Design und ausführbare Nachweise getrennt. Status verlinkt Einzelbelege, FINAL-Squash und grüner Main-Lauf separat. |
| P-A1 | Filtervertrag in TaskManagementUiStateTest und TaskListProjectionTest ergänzen | – | Gegenläufige Katalog-/Planränge, ACTIVE in SORT, historische Plätze, unterschiedliche ALL-Zähler, Aufklappen, Vorrang und Quellenwechsel vor/nach Erstzugriff trennen. |
| P-A3 | Schreibgrenzen in TaskWritePathTest und AgentTaskIntegration absichern | – | Gleiches Limit, Rest 1→0. Editor übernimmt live, Assistent lehnt veralteten Stand ab. Unverändertes Speichern hinterlässt eigenen Beleg. |
| P-A6 | Tageswechsel in XpComboRobolectricTest und ComboDecayRoomTest absichern | – | Abrechnung bleibt einmalig bestätigt. Verfallsfehler erhält Planung, verhindert Aktivierung und Wecken. Wiederholung behält IDs. |
| P-A7 | TodayStepOrderTest und StepExecutionReadTest ergänzen | – | Erledigte Quelle/Ziel, geschlossen, fremd, fehlend, Selbstablage jeweils Status und null Writes. Nullziel hängt an. Lücken ändern Zahlen, erledigte Listenplätze bleiben. |
| P-A8 | MoveTodayStep prüft vollständige TodayStepOrder vor Zielnachschlag | P-A7 | Room-Trace eine Besitzerabfrage regulär, weitere nur bei fehlender gesetzter ID. Eine Transaktion ohne ID-Liste. Verdeckt x ergibt [b,a,x]. |
| P-A9 | Vorlagenzug und Transfer in TaskManagementFeatureRobolectricTest absichern | – | Erledigte Schritte mitbewegen. Mit/ohne Zielplatz Zuordnung, Rückblickverlust, spätere Umbenennung und Rollback prüfen. |
| P-A10 | StepExecutionReadTest und AssistantDay ergänzen | – | Nullabschluss/Undo ohne Gegenbuchung, leere Ergebnisse, Nullwerte, Präfix ab 0, Lückenwarnung, erneute Auswertung bei altem done=false. |
| P-A12 | GraphFlowRuntimePersistenceTest erweitert Startkonkurrenz | – | Vorschau reserviert nichts. Art, Wurzel, Kapazität neu prüfen. Lauf und Verbrauch einmal atomar, sonst Rollback. |
| P-A13 | GraphFlowRuntimePersistenceTest prüft Schlussübergang | P-A12 | Letzter Satz aktiviert keinen fremden Lauf. Dauer und spätere Ernte mit aktuellem Stand. |
| P-A14 | CurrentUpgradeSmokeRoomTest ergänzt CONDITION und späten Abbruch | P-C18 | Neu 39, 36→37→38→39. Zuordnung, Archivoriginal, Bootbezug, Altvorschlag aus C18. Nur eindeutige normale Vorlagen/offene Nichtabläufe verdichten. |
| P-A4 | TaskSchedule.desiredSlots direkt aus TimeOfDay.slots | P-A6, P-A14 | DomainModelTest vorab für 15 Masken, NIGHT und ONCE. Reihenfolge, Ersatzplatz und DefinitionOrder-IDs gleich. |
| P-A5 | OccurrencePlanner übernimmt bei COLLAPSE calendar.slots und ergänzt Altplätze | P-A4 | Übertrag vorab prüfen. Morgen Rang 7 mit Herkunft erhalten, nur freier neuer Abend verbraucht Rest und erzeugt Pflichten. IDs gleich. |
| P-A11 | RoomExecutionStepRepository erzeugt Satzlisten je Treffer | P-A10, P-A14 | Sonst unveränderlich leer. Gleiche Abfragen, Fortschritte, Belege und getrennte Timerübernahme. |
| P-A15 | DatabaseFactory und RoomSetRest beim Wiederöffnen prüfen | – | Diagnose/Öffnen ohne Tagesplanung. INHERIT-Frist übersteht Einstellungswechsel. |
| P-B1 | Tageswechseltest F2/F8/Q1 | – | Lesefehler nach zweifachem Datumswechsel, nächster Minutentakt bereitet erneut vor, gleichdatiger Erfolg beendet Wiederholung. |
| P-B2 | DayRefresh.merge vereinfacht | P-B1, P-A6 | Deckender Folgeauftrag identisch übernommen. Heute CLOCK→DATABASE ergibt beide Bedarfe und Uhr null, Widget behält Signalzeit. |
| P-B3 | MainActivity/OptionsRequestHost testen | – | Fortschritt bei TASK_LIST mit Uhr, Dialog, Vorschau. Hinter wiederhergestelltem Fehler FLOW einmal ohne ID starten, Zurück und Quittung erhalten. |
| P-B4 | TaskListStateOwner/TaskManagementViewModel testen | – | Früher Chat löscht passende Suche, später nicht. SORT-Reset erhält Suche/Vorrang, Listenreset Wochentag. Bei gleicher Priorität und archiviertem B ergibt A hinter C die Folge B,C,A. |
| P-A2 | Y2 TaskManagementUiState, TaskManagementRow.scheduleRows und Java-Tests auf getSchedule umstellen | P-A1, P-B4 | Privater statischer Halter ohne Vorzustand je Katalogidentität, Filter und wirksamem Wochentag. Synchronisiert einmal, Zeilen lesen einmal. TaskManagementComposeControls/Dispatcher behalten state.schedule. SORT vor Veröffentlichung im bisherigen Kontext, LIST ohne Zugriff null Sortierungen. Bei Pflichtzugriff je Änderung Bestand behalten. |
| P-B5 | TaskListDrop/TodayMove testen | P-B4 | Gleichbleibender Index wechselt Platz, Wiederholung bei Teilaufschub ohne Schreiben, verborgenes X ermöglicht X,A,B. |
| P-B6 | TodayReducer.rebind ermittelt offene IDs einmal | P-C26, P-C27 | TODAY↔ALL erhält nur offene Auswahl desselben Fokus. Kalender unterbricht, verspätete Quittung ersetzt keine Vorschau. Alte Fehlermeldung bleibt separat. |
| P-B7 | FocusStepListLayout/StepReorderGesture vermeiden identische Vorschaukopie | P-B6, P-A8, P-B5, P-C30 | Randscrollen, Abbruch, Fremdfehler testen. a vor b mit aufgeschobenem x speichert [x,a,b], mit erledigtem x ohne Positionsänderung. |
| P-B8 | FocusStepListLayout berücksichtigt expandedAll beim Binden | P-B7, P-C11 | Langtitel, Kopf, Scrollen, Wischen, Fokus und Bedienhilfen stabil. Wiederöffnung erhält native Details, Compose klappt zu. |
| P-B9 | TodayDialogHost/TodayViewModel testen | – | Frühe/späte Teilaufschubfrage zeigt unterschiedliche Texte. Identische ID einmal quittiert, Ausführung bleibt offen, ohne Ertrag keine Buchung. |
| P-B10 | Wiederholungskorrektur Q8/Q9 testen | P-C28 | Kompakt unwirksam, aufgeklappt 13→0 erzeugt negative Buchung ohne Pause. Animationsquittung leert nur Effekt. |
| P-B11 | TaskEditorDraft teilt eigene unveränderte Schritte | P-A3 | Fremdmutation wirkungslos, Rohtext/Undo erhalten, normalisierter Vergleich erkennt geänderte Schritt-ID. |
| P-B12 | TaskEditorViewModel übernimmt vollständige SAVE-Prüfung | P-B11 | Zweites Tageslesen bleibt, Mitternacht erzwingt Neuprüfung. Rest null neu/erschöpft, Konfliktwahl, Beleg, manuelle Wiederholung und Verlauf prüfen. |
| P-B13 | TodayStepDialogs testen | – | Fokuswechsel erhält Anlageziel. Verspätete Notiz nach Dialogwechsel trifft aktuellen Entwurf, normale Geschwister bleiben unverändert. |
| P-B14 | FlowTileEditorScreen/FlowEditorViewModel samt Testhost prüfen einmal im UI | P-B3, P-A12 | FLOW mit ID. Kapazität lokal/live überschritten öffnet richtiges Formular nach 0/1 Schreibversuchen. Checkpoint erhält Schlüssel, Workerprüfung, Ergebnis, Wecken und Room-Rücklauf. |
| P-B15 | FlowDeadlineScheduler überspringt fristlose Läufe | P-A13 | Alle Zweige wecken. Verlängerung sperrt alte Ernte bis Fälligkeit, gespeichertes Minimum und WorkManager bleiben. |
| P-B16 | TimerManager schützt eigene Sortierung ohne Zweitkopie | P-A15 | Snapshot.of mutationsfest. Bootwechsel wechselt Bedienziel bei fortbestehender Sperre, Alarmfehler verhindert Vordergrundabschluss nicht. |
| P-B17 | CalendarRepository testen | – | Recht bleibt, verworfener Providerfehler einmal protokolliert, zweiter Filter liefert leeren Erfolg. |
| P-B18 | WidgetPresenter.CycleData spart leere Terminsuche | P-B17, P-C29 | Fristwechsel aktualisiert Ziel und Termin ohne erneute Providerabfrage. Serieller abgelehnter Satzklick bereitet Tag vor. |
| P-B19 | SecretaryConversation testen | P-C18 | Abbruch und Lesefehler um Antwortcommit. Ältester Altvorschlag zuerst, Ablehnung zeigt neue Revision 0, sichtbare Korrektur 1. |
| P-B20 | Review-Bestätigung H2/H8/H9 testen | P-B19 | Revisionskonflikt/Rollback ohne Teilwirkung. Gemeinsame Bestätigung samt Nachricht bleibt bei Vorbereitungsfehler, Altentscheidung ohne Vorbereitung. |
| P-B21 | FormPrompt/AssistantPrompt teilen Abschluss | P-B19, P-C19, P-C20 | Alle Varianten samt Zusatzbeispielen und Markern in Vorschau/Eingabe behalten Präfix und geschützten Text. |
| P-B22 | AssistantPrompt überspringt Fokussuche ohne Auswahl | P-B21, P-B4 | Chatknopf, Retry, Tagesantwort, frischer Treffer und Widgetspitze getrennt prüfen. |
| P-B23 | GitHubUpdateRepository/OptionsViewModel testen | – | Versionswechsel bei 99 verhindert Freigabe und 100. Nach Erlaubnis Navigation vor gleicher APK mit neuer ID. |
| P-B24 | UpdateUiState bündelt Belegtsperre | P-B23, P-B3 | OptionsView und ViewModel sperren nur CHECKING/DOWNLOADING. Produktionsgrenze, Transportprüfung und atomare Freigabe erhalten. |
