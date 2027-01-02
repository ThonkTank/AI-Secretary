# V2 · Arbeitsstand

Basis `fcfbd988502fe96aa83e32b77adc2f7c3067fcd0` (aktueller integrierter Remote-`main`, PR #771/#772; Produktcode-Referenz unverändert `89c99b2`; beide PRs änderten ausschließlich `docs/refactor/**`). Die Y4-Lektüre bleibt am Produktcode-Stand `12740f8` verankert. Nächster Themenbranch wird je Phase-6-Einheit neu angelegt; bisherige Phase-6-Arbeit abgeglichen. [Wiederaufnahme](README.md) und [Planung](PLANNING.md). Phasen 0–5 unten sind historische Evidenz. Altplanung ab 6 aufgehoben.

| ID | Entscheidung und Umsetzung | Nachweis am Stand | Status und nächster Schritt |
| --- | --- | --- | --- |
| 6 Inventar | Ausgangsbestand plus S6b für app/src/test/java/de/thonktank/autosecretary/DatabaseReopenRoomTest.java bei P-S und Android-App | Git Trees c9e6e0e4 rekursiv ungekürzt, 1.213 Blobs. Vergleich 320ac00d…99e98d5b über 65 Commits, 37 Pfade, eine Ergänzung. | Erneuter Baumvergleich 320ac00d…d2191e6a, 37 Änderungen bestehender Dateien plus S6b, keine Löschung. S6b ist nach vollständigem Abgleich mit S6 dokumentiert; Geräte-, Offline- und Laufzeitnachweise bleiben offen. |
| 6 T1, T2, Y1, Y2, V1, V3 | [Pilot Aufgabenliste](TARGET.md#6--v2-aufgabenliste) als Blattentwürfe | Vollständige Quellen an 99e98d5b statisch gelesen. Keine Produktänderung oder Laufzeitmessung. | Entwürfe. V1 und V6 bieten alternative Wege für die Eingaben, in K-V1–3 vergleichen. |
| 6 V2, V4–V12 | [Bedienung, Verschieben und Nachweise](TARGET.md#v2--anzeigen-und-quittieren-trennen) als Blattentwürfe | 34 Dateien an d2191e6a vollständig gelesen, darunter zehn PNGs gesichtet. Statische Gegenprüfung, keine Laufzeitmessung. | #739 integriert. Bei K-V3 Selbstanker, bei X11 AT-04/10 nachverfolgen. |
| 6 U2, U3, U5, U6 | [Katalog, Schreiben und Verschieben](TARGET.md#u2--geladene-daten-an-der-verwendung-ausrichten) | 16 Dateien an d2191e6a vollständig statisch gelesen. #739 änderte nur Arbeitsunterlagen. Keine Laufzeitmessung. | #740 integriert. Bei K-V2/K-V3 die tatsächlichen Schreibmengen und Rückwege mit D5/D8, R3/R6/R8 und S5 abgleichen. |
| 5e, 6 U9 und R2 | [Bedienvergleich](TARGET.md#5e--bedienvergleich-der-bisherigen-listenentwürfe) für bisherige 20 Entwürfe. [#504](https://github.com/ThonkTank/AI-Secretary/issues/504) für Einzelaufschub und Abrechnung. | bed0f3c8, sechs weitere Dateien vollständig gelesen. SQLite-Teilprobe, keine App-Ausführung. | #741 integriert. Zielverhalten in Phase 10 umsetzen, Room-, UI-, Wiederanlauf- und Buchungsproben in 10–12 unabhängig belegen. Nach den Abrechnungsproben aus #504 die [Paarung #519](https://github.com/ThonkTank/AI-Secretary/issues/519) in U6/D8 fortführen. |
| 6 R1, F7, F3, U8, R4, R7 | [Katalog und Tageswechsel](TARGET.md#r1--katalog-planung-und-schreibbelege) | 33 Dateien an 4415405f vollständig statisch gelesen. Vier isolierte SQLite-Fälle zu [#504](https://github.com/ThonkTank/AI-Secretary/issues/504), keine App-Ausführung. | #742 integriert. |
| 6 U16, U17, R8, F8, Q4, H1 | [Abschluss](TARGET.md#u16--abschluss-nach-nutzerabsicht) und [Lesewege](TARGET.md#f8--leseauftrag-bis-zur-veröffentlichung) | 29 Dateien an e5c33d9e vollständig statisch gelesen. SQLite-Teilprobe zu [#504](https://github.com/ThonkTank/AI-Secretary/issues/504). | #743 integriert. |
| 6 U14, U15, R3, R6, U18, R9, Q1 | [Schritt und Rücknahme](TARGET.md#u14--einen-konkreten-schritt-ausführen), [Pflichten](TARGET.md#r3--fälligkeit-und-wirksame-ausführung) und [Anzeige](TARGET.md#q1--tagesstand-erst-nach-vollständiger-lektüre) | 24 Dateien vollständig statisch gelesen, auf c39f4e90 unverändert. SQLite mit Schema 39 zu Rückblick, Korrektur und Quelllöschung für [#504](https://github.com/ThonkTank/AI-Secretary/issues/504). Keine App- oder Geräteprobe. | #744 integriert. Bei D8 Paarung aus [#519](https://github.com/ThonkTank/AI-Secretary/issues/519) mit den Gegenfällen aus R6 und R9 prüfen. |
| 6 K-V1 | [Katalog und Chat](TARGET.md#k-v1--katalog-und-chat) | Zwei unabhängige Entwürfe auf e5c33d9e, statischer Vergleich. | Vorläufige Auswahl. Bei P-V und P-Q mit K-V2 und K-V3 gegenprüfen. |
| 6 S5, R11, Z4 | [Schreiben und Timer](TARGET.md#s5--timer-am-ende-des-schreibvorgangs-abgleichen) | Vier Dateien an 04b7bb93 vollständig gelesen. SQLite-Teilproben zu S5 und R9. Keine Android-Ausführung. | #745 integriert. |
| 6 D5, D8, M1, M4, S10 | [Plätze und Übertragung](TARGET.md#d5--planplatz-und-offene-ausführungen), Rang und Löschfolgen | 26 Dateien vollständig gelesen auf 3b795c50. Isolierte Java- und SQLite-Proben, keine App-Ausführung. | #746 integriert. |
| 6 K-V2, K-V3 | [Ordnen und Löschen](TARGET.md#k-v2--rang-und-löschumfang), [Verschieben](TARGET.md#k-v3--vom-markierten-ziel-bis-zum-neuen-stand) | Je zwei unabhängige Entwürfe auf 3b795c50, mit K-V1 abgeglichen. | Vorläufige Auswahl. Bei P-V die drei Ketten gemeinsam prüfen. Abrechnung vor endgültiger Paarung nach D8. |
| 5f, 6 Z1–3, Z5–6, S4, S11, F17 | [Zeitbasis bis Gerätewirkung](TARGET.md#z1--zeitbasis-der-sitzung), Z4 erneut geprüft | 17 Dateien und Z4 vollständig gelesen auf 483edc3f. Isolierte Java-21- und SQLite-Proben, keine Android-Ausführung. | [Bedienziele](TARGET.md#5f--satz-zeit-und-schrittänderung) bei Q2/Q8 und beiden Renderern prüfen. Abweichung von ADR-041 beim kompakten Neusatz in 10 umsetzen und unabhängig nachweisen. |
| 6 M6, U7, R5 | [Ändern, Anlegen und Entfernen](TARGET.md#m6--was-am-schritt-geändert-wurde) | 13 Dateien vollständig auf 483edc3f. Java-Teilprobe zu konkurrierender Änderung, SQLite zu Schutz und Notiz. | Mit Q7 und E6 die Entwürfe und alte Notizen bis zur tatsächlichen Anzeige verfolgen. |
| 6 K-Z1–3 | [Dauer](TARGET.md#k-z1--dauer-zwischen-bedienung-und-anzeige), [Pause](TARGET.md#k-z2--pause-beim-nächsten-satz), [Wiederanlauf](TARGET.md#k-z3--wiederanlauf-und-rückkehr) | Unabhängige Entwürfe, [Gegenproben](TARGET.md#teilproben-an-483edc3f) auf 483edc3f. | Vorläufige Auswahl. In P-Z zusammengeführt. Geräte-, Offline- und Upgradeprüfung offen. |
| 6 D3 und P-Z | [Erfassung](TARGET.md#d3--betroffene-ausführungen-vor-änderungen-erfassen) und [Timer](TARGET.md#p-z--timer-als-gemeinsamer-ablauf) | TransactionRunner und alle 14 Timerdateien auf 483edc3f vollständig gelesen, unverändert auf 7113f3fd. Zwei unabhängige Gruppenentwürfe und isolierte Java-Probe. | Vorläufige Auswahl. Bei K-S2 und P-Q die Schreibgrenzen und Fehlerrückgabe prüfen. |
| 6 Y5, Y7, Y8, Q2, Q7, Q8 | [Phase-6-Blattbefunde](TARGET.md#6--phase-6-blattbefunde-auf-3979e750) | Relevante Quell-/Testpfade aller sechs Blattgruppen am aktuellen main statisch gelesen. Unabhängige Gegenprüfungen bestätigten die Nutzerwege und fanden zusätzlich doppelte Aktionsübersetzung, veraltete Y8-Header-Aktion, Q2-Reward-Race, fehlende Q7-ID-Konsistenzprüfung und unvollständige Q8-Korrekturwege. Keine Produktänderung, keine Laufzeit- oder Gerätebehauptung. | Befunde dokumentiert. Y5/Y8/Q8 als vorläufiger Fokus-Schnitt, Y7 und Q7 separat, Q2 nur mit Q9/RewardEffectQueue/MainActivity und State-Owner-Vergleich. Q8 enthält einen konkreten Vertragskonflikt bei Korrektur trotz laufender Satzpause. Für Elternvergleich und weitere Blätter offen. |
| 6 S6b | [Room-Wiederöffnung neben dem Upgrade-Smoke](TARGET.md#s6b--room-wiederöffnung-neben-dem-upgrade-smoke) | S6b und S6 vollständig statisch auf 08e1abc gelesen und entlang Diagnose, Room, Recovery, Timer und Materialisierung verglichen. Keine Produktänderung oder Testausführung. | Abgeschlossen als ergänzende Blattprüfung. S6b und S6 bleiben getrennte Verträge; spätere Elternprüfung führt K-S1/K-S2/K-Z3 und S1/S4/S5/S6/S11 mit. |
| 6 M8, M9, M10, U1, U2, U3 | [Phase-6-Blattbefunde](TARGET.md#6--phase-6-blattbefunde-auf-52994a8) | Occurrence-/Satzfortschritt, Flow-Append, lokaler Buchungstag, History-Aggregation, Vorlagen-Identitäten und Save-Rückwege am aktuellen main statisch gelesen; getrennte Gegenprobe der Zustände, Übergaben und Nutzerziele. Keine Produktänderung, keine Laufzeit-/Gerätebehauptung. | Befunde dokumentiert. Kandidaten: einheitlicher Occurrence-Übergang, eine geprüfte Progress-Übergabe, ein einmaliger Graph-Append, gemeinsamer Tagesadapter, gebündelter History-Aggregator und bedarfsgerechtes Edit-Ergebnis. Elternvergleich mit M13/M14/U14–U18, E/I, D3/P-Z und Ketten offen. |
| 6 E, I, O, Q3/Q5/Q6/Q9–Q13, L, X | [Unabhängige Phase-6-Blattbefunde](TARGET.md#6--unabhängige-phase-6-blattbefunde-eioxlx-auf-52994a8) | Frische Gegenprüfung am selben main für Editor, Ablaufeditor, Laufübersicht/Wecken, übrige Tagesaktionen, Tagesansicht und Gestaltung; 70 Blätter statisch gelesen. Keine Produktänderung und keine Laufzeit-/Gerätebehauptung. | Kandidaten: gemeinsame Graph-/Viewport-Projektion, eindeutige Pending-Zielidentität, zentraler Zeit-/Deadline-Umrechner, gemeinsamer Interaktions-/Golden-Harness. Elternvergleich und echte Proben offen. |
| 6 A1–A8, W1–W3, C1–C3 | [Unabhängige A/W/C-Blattbefunde](TARGET.md#6--unabhängige-phase-6-blattbefunde-awc-auf-52994a8) | Frische Gegenprüfung der Update-, Widget-, Kalender- und Diagnosegrenzen am selben main; 14 Blätter statisch gelesen. Keine Produktänderung und keine Laufzeit-/Gerätebehauptung. | Kandidaten: Update-Policy/Gateway-Außenkante, kompakter Widget-Snapshot und verpflichtender Kalender-Frischevertrag. Schutz-, Diagnose-, Offline- und Installationsgrenzen bleiben. |
| 6 M2, M3, M5, M7, M11–M15, U4, U10–U13, U19–U23, D1, D2, D4, D6, D7, D9–D17 | [Unabhängige M/U/D-Blattbefunde](TARGET.md#6--unabhängige-phase-6-blattbefunde-mud-auf-52994a8) | Frische Gegenprüfung der Domain-, Flow-, Use-Case-, Repository- und Testverträge; 33 neue Blätter statisch gelesen. M8–M10/U1–U3 waren bereits dokumentiert und nicht doppelt gezählt. | Keine sichere Phase-6-Löschung belegt. Kandidaten für Phase 7: Due-Stream, immutable Read-Snapshot nach Parität und dünnere Façades; Elternvergleich und echte Proben offen. |
| 6 Eltern C | [Elternvergleich C1–C3 → K-C → P-C](TARGET.md#elternvergleich-c1c3--k-c--p-c) | C1–C3, K-C und P-C von Blatt über Kette bis Abnehmer vollständig gelesen; drei Entwürfe unabhängig angegriffen, Nutzerwege und Prüfstellen verknüpft. Nur statische Evidenz. | Variante 2 als Phase-7-Kandidat ausgewählt: unveränderlicher Read-Snapshot bei getrennten Verbrauchergrenzen. Umsetzung, Laufzeit-, Geräte-, Offline-, Upgrade- und Diagnosebelege offen. |
| 6 AA12–AA17 | [Diagnose, Recovery, Upgrade und Geräteprüfungen](TARGET.md#6--unabhängige-phase-6-blattbefunde-aa12aa17-auf-29074762) | Sechs Dateien-/Aufrufergruppen vollständig statisch gelesen; Diagnose-Gate, Workerbeleg, Upgradeinhalt, Trace-Reihenfolge, Klickbudget und Architekturgrenze verfolgt. Keine Laufzeit-, Geräte-, Offline- oder Upgradeausführung. | Befunde dokumentiert. Kandidat: gemeinsamer Diagnoseparser/Gate, begrenzter Recovery-Nachweis, atomare Trace-Sequenz, gemeinsamer Klickresolver und präzisere Grenzprüfung. Unabhängige Elternprüfung und echte Proben offen. |
| 6 Eltern P-Q, P-V, P-Z | [Elternvergleich P-Q/P-V/P-Z](TARGET.md#6--elternvergleich-p-q-p-v-und-p-z-auf-25b1e408) | Drei frische unabhängige Gegenprüfungen am integrierten Stand `25b1e408`; konkrete Nutzerwege, konkurrierende Entwürfe und Schutzgrenzen dokumentiert. Keine Laufzeit-, Room-, Geräte-, Offline- oder Upgradeausführung. | P-Q: enger Fälligkeitsfix plus Read-Snapshot; P-V: gemeinsamer Read-Snapshot mit getrennten Verbrauchern; P-Z: gemeinsamer Timer-Read-Snapshot mit atomarer Post-Commit-Veröffentlichung. Pflichtproben vor Phase 7/Umsetzung offen. |
| 6 Rest | 198 von 295 Blattentwürfen. Weiter mit den übrigen offenen Blättern. | [Historische Zuordnung](COMPONENTS.md) | 97 Blätter offen. S6b, AA12–AA17, Y4 und Y6 sind dokumentiert; drei Elternvergleiche ergänzt, übrige Ketten/Gruppen/Bereiche offen. |
| 6 Y3 | [Dashboard-Projektion und Reorder-Rückweg](TARGET.md#6--y3--dashboard-projektion-und-unmittelbarer-reorder-rückweg-auf-remote-main-fcb32625aec400a13ddef200b0d7f40a68f4ad4b) | Drei frische unabhängige statische Gegenprüfungen am Produktcode `12740f8`; der damalige Main `fcb3262` änderte daran nichts. | Y3-01 bestätigt: nach `[A,B] → [B,A]` kann `nextAction` veraltet bleiben. Sichtbare Fehlwirkung nicht behauptet. `MOVED`/`NO_CHANGE`, Titelgleichheit, Teilfortschritt, stale/Rebind, Room-Reload, Neustart, Native/Compose sowie Offline-, Upgrade-, API-37- und Geräteproben offen. |

| 6 Main-Revalidierung nach #766 | [Wiederaufnahme](README.md) und einschlägige V2-Issues (#504, #519, #533) am aktuellen Remote-`main` geprüft. | `12740f8` → `fcb3262`; Vergleich zeigt ausschließlich Änderungen unter `docs/refactor/**`, Produktcode unverändert. | Kein neuer Y3-Start und keine fremde Backlog-Arbeit. Verhaltensvertrag, Planung und Abnahme um die aktuellen Laufregeln ergänzt; mit dem nächsten offenen Phase-6-Blattschnitt fortsetzen. |
| 6 Main-Reconciliation nach #767 | PR #767 nach Squash-Merge am aktuellen Remote-`main` verifiziert. | `fcb3262` → `fd03bd3`; Vergleich zeigt ausschließlich Änderungen unter `docs/refactor/**`, Produktcode und Tests unverändert. | Kein neuer Y4-Start und keine Phase-7-Freigabe; Y4 bleibt der nächste offene Umsetzungsschnitt. |
| 6 Main-Reconciliation nach #768 | PR #768 nach Squash-Merge am aktuellen Remote-`main` verifiziert; keine offene eigene V2-PR und kein Nachweis für `AutoSecretary V2 FINAL`. | `fd03bd3` → `9a095ff`; Vergleich zeigt ausschließlich Änderungen unter `docs/refactor/**`, Produktcode und Tests unverändert. | Y4 nicht doppelt gestartet. Der nächste Lauf führt die offene Phase-6-Blatt-/Elternprüfung am aktualisierten Main fort; keine fremde Backlog-Arbeit. |
| 6 Main-Reconciliation nach #769 | PR #769 nach Squash-Merge am aktuellen Remote-`main` verifiziert; der Y4-Verhaltensvertrag ist integriert, kein Nachweis für `AutoSecretary V2 FINAL`. | `9a095ff` → `d49023b`; Vergleich zeigt ausschließlich Änderungen unter `docs/refactor/**`, Produktcode und Tests unverändert. | Y4 nicht doppelt gestartet und weiterhin nicht umgesetzt/abgenommen. Nächster Lauf führt die offene Phase-6-Blatt-/Elternprüfung am aktuellen Main fort; keine fremde Backlog-Arbeit. |
| 6 Main-Reconciliation nach #770 | PR #770 nach Squash-Merge verifiziert; kein offener eigener V2-PR und kein Nachweis für `AutoSecretary V2 FINAL`. | `d49023b` → `9120e24`; Vergleich: ausschließlich `docs/refactor/STATUS.md`, Produktcode und Tests unverändert; Main-CI grün (Run 1689). | Y4 bleibt statisch geplant, formal/offen für Nachweise und Umsetzung; nicht doppelt starten. Vor dem nächsten Blatt: ID-/Zähl-Reconciliation und vollständige Y4-Vergleichszeile als Dokumentationsgate. |
| 6 Main-Reconciliation nach #771/#772 | PR #771 und PR #772 nach Squash-Merge am aktuellen Remote-`main` verifiziert; kein Nachweis für `AutoSecretary V2 FINAL`. | `9120e24` → `045e7a5` → `6ec6ac5`; ausschließlich `docs/refactor/**`, vollständige Blattmatrix 198/97, 68 Ketten und 25 Eltern-/Gruppenprüfungen. | Reconciliation-Gate abgeschlossen. Y4 wird nicht erneut gezählt; keine Phase-7- oder Produktfreigabe. Y6 ist statisch dokumentiert, Umsetzung und Abnahme bleiben offen. |
| 6 Y4 | [Kalender und Ausführungen](TARGET.md#6--y4--kalender-und-ausführungen-am-integrierten-main-6ec6ac5a2e50c4b678e65bf49e281a841c6c9692) | Relevante Kalender-, Today-, Widget-, Native-, Compose-, Room-Lese- und Testpfade am Produktcode `12740f8` vollständig verfolgt; der integrierte Main `6ec6ac5` änderte daran nur Arbeitsunterlagen. | Y4-02 bestätigt Statusverlust (Fehler wird zu leerem Kalender) und stale Kalenderzeilen bis zum nächsten Read; Status-/UI-Matrix, Pending-Leerung, gemeinsamer `calendarKey` als Zielvertrag und getrennte `TaskExecutions`-Teilfolge jetzt verbindlich dokumentiert. Die Provider-Identität fehlt im aktuellen Snapshot noch und bleibt Umsetzungsvorbehalt. Y4-01 bleibt als strukturelle Arbeitseinsparung ohne Laufzeitbehauptung. Snapshot-Entwurf ausgewählt; Umsetzung sowie JVM/Room/Robolectric-, Native/Compose-, Widget-, Geräte-, Offline-, Upgrade- und CI-Nachweise offen. |
| 6 Y6 | [Flow-Ketten, Wartezeiten und Gefäße](TARGET.md#6--y6--flow-ketten-wartezeiten-und-gefäße-am-integrierten-main-6ec6ac5a2e50c4b678e65bf49e281a841c6c9692) | Fünf UI-/Formatierungsblätter, direkte Dashboard-/Native-/Prototype-Abnehmer und die Today-/Runs-/Compose-Orchestrierungs- und Vergleichsgrenzen bis zu Flow/Reward/Timer-/Gerätegrenzen verfolgt; zwei frische unabhängige Gegenprüfungen. | Zwei Doppelarbeiten präzisiert: doppelter `run.steps`-Durchlauf einschließlich erneuter `FlowRunSummary`-Werte und erneute Multiplikatorformatierung in `breakdown()`. Entwurf B (kleiner Y6-lokaler Ein-Pass-Projektionsschritt mit Wiederverwendung des unveränderten Summary) ausgewählt; kein Verhaltensänderungsbedarf. Modus-/ID-/Zeit-/Geräte-Invarianten und Zwei-Phasen-Wartevergleich verbindlich; keine Produktänderung. Vor E2E-Abnahme ist die übergeordnete Reihenfolge von `publishContent()`/`publishRewards()` zu klären. |
| 6 Eltern | 4 von 25 Elternprüfungen dokumentiert; 68 Ketten und 25 Eltern-/Gruppenprüfungen sind die maßgebliche aktuelle Zählung. | [Historische Zuordnung](COMPONENTS.md) | 21 Eltern-/Gruppenprüfungen bleiben offen; P-Q, P-V und P-Z sind nur Planungsentscheidungen. Weitere Kindbefunde und unabhängige Elternangriffe vor Phase 7 fortführen. |
| 7–12 | Noch offen | [Umbauten](PACKAGES.md) | Keine Produktfreigabe. |

### Aktueller Phase-6-Stand auf `6ec6ac5a2e50c4b678e65bf49e281a841c6c9692`

Die Reconciliation aus PR #771/#772 ist integriert und unabhängig gegengeprüft: 295 Blätter sind genau einmal zugeordnet (198 dokumentiert, 97 offen), dazu 68 Ketten und 25 Eltern-/Gruppenprüfungen. „Dokumentiert“ bedeutet weiterhin statischer Befund/Entwurf; „abgenommen“ bedeutet unabhängige Verifikation am endgültigen integrierten Stand. Y4 und Y6 sind statisch dokumentiert, aber nicht umgesetzt/abgenommen; Y4 wird nicht doppelt gestartet. Phase 7 und Produktänderungen bleiben bis zu den dokumentierten Struktur-, Laufzeit-, Geräte-, Offline-, Upgrade- und CI-Nachweisen gesperrt.

### Historischer Phase-6-Reconciliation-Gate auf `9120e24f14501f0879dc1d698084de982a44a69d`

Historischer Arbeitsstand vor PR #771/#772: Die Wiederaufnahme hatte den Remote-`main` gegen `AGENTS.md`, eigene V2-PRs/Branches und die einschlägigen V2-Issues geprüft. Fremde offene PRs blieben unverändert. Die damals noch fehlende vollständige Matrix wurde anschließend in PR #771/#772 ergänzt und ist oben am integrierten Stand verifiziert. Produktcode-Referenz `12740f8` und Basis `89c99b2` sind außerhalb `docs/refactor/**` inhaltsgleich; `12740f8` bezeichnet den gelesenen Produktpfad, `89c99b2` den unveränderten Produktcode-Anker der V2-Basis.

#### Inventurbereiche

Die neun atomaren Inventurbereiche sind die neun nicht aggregierten Bereiche aus COMPONENTS.md. „Inventar vollständig“ bedeutet hier nur: Pfade, Modi und Besitzzuordnung wurden statisch erfasst; es ist keine Produktabnahme.

| Bereich | Inventarstand | Phase-6-/Endabnahme |
| --- | --- | --- |
| Android-App | vollständig inventarisiert | offen |
| Fachlogik | vollständig inventarisiert | offen |
| Tagesansicht und Listen | vollständig inventarisiert | offen |
| Assistent | vollständig inventarisiert | offen |
| Messung | vollständig inventarisiert | offen |
| Infrastruktur | vollständig inventarisiert | offen |
| Dokumentation | vollständig inventarisiert | offen |
| Arbeitsunterlagen | vollständig inventarisiert | offen |
| Wurzel | vollständig inventarisiert | offen |

Die zusammenfassende Überschrift „Gesamt“ ist kein zehnter Bereich. Blatt-, Ketten- und Elternstatus bleiben separat.

#### Blatt-Reconciliation

Die folgende Matrix ist die vollständige, aus `COMPONENTS.md` und den bestehenden Phase-6-Einträgen normalisierte Blattzuordnung. Bereichsangaben sind inklusiv; `S6b` ist die nicht numerische Zusatz-ID. „Dokumentiert“ bedeutet weiterhin nur statischer Befund/Entwurf, nicht Produktabnahme. Damit sind alle 295 IDs genau einmal zugeordnet: 198 dokumentiert und 97 offen.

| Zustand | Blatt-IDs | Anzahl |
| --- | --- | ---: |
| dokumentiert | A1–A8; AA12–AA17; C1–C3; D1–D2, D4–D17; E1–E17; F3, F7–F8, F17; H1; I1–I12; L1–L12; M1–M15; O1–O8; Q1–Q13; R1–R9, R11; S4–S5, S10–S11; S6b; T1–T2; U1–U23; V1–V12; W1–W3; X1–X13; Y1–Y6, Y7–Y9; Z1–Z6 | 198 |
| offen | AA1–AA11; B1–B2; CI1–CI17; D3; DO1–DO18; F1–F2, F4–F6, F9–F16; G1–G7; H2–H10; N1–N3; R10, R12; S1–S3, S6–S9, S12–S17; Y10 | 97 |

Die offene ID-Menge ist damit explizit auditierbar; sie umfasst keine Ketten- oder Eltern-ID. Eine ID gilt erst nach unabhängiger Prüfung am integrierten Endstand als abgenommen. Bis dahin bleiben die offenen Room-, Laufzeit-, UI-, Offline-, Installations-, Upgrade- und Gerätenachweise sowie die Umsetzungssperre unverändert.

## Evidenz der Phasen 0–5

Basis c3438959e659647c208fe7643bc40a7109910bb1. Vor Einstieg [Ablauf](README.md) lesen. Nur Analyse, keine Produktänderungen. Pilotbasis oben. Aktuelle Messbasis 320ac00d6ef81eef12f1a854357dd6f5b708ba9a.

| ID | Zustand | Ergebnis und nächster Schritt |
| --- | --- | --- |
| Pilot P1 | DONE | Frischer Prüfer bestätigte T1 in [Komponenten](COMPONENTS.md), alle Dateizahlen und Bytes. Direkter ALL-Zähltest mit Vorlagen in den geprüften Tests nicht gefunden. |
| Pilot P2 | DONE | Frischer Agent fand T2 über Remote-Status. Unabhängiger Review bestätigte Kopien, Zuständigkeit und Testbelege. #668 integriert am 320ac00d. |
| 0 | DONE | Messwerte und vier Änderungspfade unabhängig geprüft. #669 auf main integriert (347eb19f). |
| 1 | DONE | [Inventur](COMPONENTS.md) am d7a467df. Beide Differenzen leer, Sonderbestände und korrigierter Basisvergleich unabhängig bestätigt. #671 auf ef146914 integriert. |
| 2 | DONE | [Blätter und Ketten](COMPONENTS.md) · 2a #672 b8febbca, 2b #673 ebff7f4b, 2c/2d #674 005038eb, 2e/2f #675 3a1df3e3 integriert. 2g #676 auf 9cb64bee integriert und geprüft. |
| 3 | DONE | [A/B/C](COMPONENTS.md#3--blattprüfungen) · 3af #708 auf 0c77a162 integriert und kontrolliert. |
| 4 | DONE | [Ursachen](TARGET.md) · #709 auf 49bf1e1c integriert und kontrolliert. |
| 5 | DONE | [Verhaltensvertrag](TARGET.md#5--verhaltensvertrag) · #710 auf 26c60a3c integriert und kontrolliert. |

## Kontrolle zu Phase 2

Git Trees rekursiv, ungekürzt. 294 Blätter, 1.212 unterschiedliche Dateien, kein Mehrfachbesitz, kein fehlender oder überzähliger Pfad. 68 Ketten als Querverweise. Alle Einzelzahlen geprüft. Für die Wiederholung nur die Pfade am Anfang der Einträge mit ID und Anzahl expandieren, T1/T2 zusätzlich je einmal. Abkürzungen je Abschnitt auflösen, Java-Endung ergänzen, Alternativen in Klammern und Verzeichnisse gegen den vollständigen Baum expandieren. Pro Datei genau einen Treffer verlangen.

Unabhängige Kontrollen der unveränderten Bereiche auf 3a1df3e3 (vier Module, 71 Blätter / 271 Dateien), 456832da (app, 188 / 794) und e4aec306 (CI und Wurzel 17 / 67, Dokumentation 18 / 80). Blattgrenzen anhand Quellumfang und Nachbarn geprüft, Binärbestände gesondert behandelt. Stichproben u. a. für Widget, Editor, Chat, Undo, Diagnose, Upgrade und Veröffentlichung. Unabhängige Gesamtkontrolle an 63f7c073 bestätigte Bestand, Modulgrenzen, Kettenverweise und Korrekturen an T2 und AA. Danach nur CI-Zweige und Chatentwurf auf Prüferhinweis präzisiert. Statische Zuordnung, kein Geräte- oder Laufzeitnachweis.

## Integrationen der Phase 3

T1/T2 siehe Pilot.

3a Y1–Y10, N1–N3 und B1/B2 mit Gegenproben integriert (#678, 3f050f7b).

3b M1–M15 mit Gegenproben aller 78 Pfade integriert (#677, 235adace).

3c U1–U23 #679 auf 10c0aae8 integriert.

3d D1–D17 #680 auf ca310fba integriert.

3e A/W/Z/C #681 auf 79af6ea1 integriert.

3f R1–R12 #682 auf 62e6321a integriert.

3g G1–G7 #683 auf 56f6e0dd integriert.

3h S1–S17 #684 auf 540516b2 integriert.

3i H1–H10 #685 auf 4b74def9 integriert.

3j V1–V12 #686 auf 9f622a26 integriert.

3k F1–F17 #687 auf 2ae25e46 integriert.

3l E1–E17 #688 auf 96fa87c3 integriert.

3m I1–I12 #689 auf ec8705a3 integriert.

3n O1–O8 #690 auf e5d85310 integriert.

3o Q1–Q13 #691 auf a569788c integriert.

3p L1–L12 #692 auf b6778615 integriert.

3q X1–X13 #693 auf 51211357 integriert.

3r AA1–AA17 #694 auf f14c7e47 integriert.

3s CI1–CI17 #695 auf 76f9225d integriert.

3t DO1–DO18 #696 auf 305baae0 integriert.

3u K-Y1–K-Y3, K-N, K-B, K-U1–K-U4 #697 auf 44ec98dd integriert.

3v K-D1/K-D2, K-A, K-W, K-Z1–K-Z3, K-C #698 auf b3680c3d integriert.

3w K-R1–K-R6 #699 auf 28b00955 integriert.

3x K-G1–K-G4, K-S1–K-S4 #700 auf 4c1bb48c integriert.

3y K-H1–K-H3 #701 auf 2b5def86 integriert.

3z K-V1–K-V3 und K-F1–K-F3 #702 auf f8bdc39e integriert.

3aa K-E1–K-E4 und K-I1–K-I3 #703 auf bb7dbcd9 integriert.

3ab K-O1–K-O3, K-Q1–K-Q4 und K-L1–K-L3 #704 auf bbcef8ae integriert.

3ac K-X1–K-X3, K-AA1–K-AA3, K-CI1/K-CI2, K-DO1–K-DO3 #705 auf c1573cb4 integriert.

3ad P-Y, P-N, P-B, P-M, P-U, P-D, P-A, P-W, P-Z und P-C #706 auf f0250583 integriert.

3ae P-R, P-G, P-S, P-H, P-V, P-F, P-E, P-I, P-O, P-Q, P-L, P-X, P-AA, P-CI und P-DO #707 auf 343df5a3 integriert.

## Kontrolle zu Phase 3

Statische Befunde. Testlücken beziehen sich auf die genannten Prüfungen. Gegenproben U1–U23 in Listenreihenfolge in Dreiergruppen, zuletzt U22/U23, an 6c286b22, bf794639, da97381c, 3cfbaca9, 0215ffb9, 25556e26, 4b4b972d und e335705a. Unabhängiger Abgleich am ungekürzten Git-Baum 4b4b972d und Nachkontrolle an e335705a. Alle 220 Dateien von core-domain genau einmal zugeordnet (M 78, U 87, D 55), beide Differenzen leer. Seit 9cb64bee nur COMPONENTS und STATUS geändert.

D1–D17 an 4d0fb70b, 7536c594, f59f182e, b14be5fc, e283409f und 8ba4e236 in Dreiergruppen, zuletzt D16/D17, unabhängig geprüft. D9-A an b14be5fc, Präzisierungen D14/D15/D17 an 1ee61fbe nachgeprüft. 17 vollständige A/B/C, alle 55 Pfade eindeutig. #502 berührt D11. Keine Laufzeitaussagen aus den statischen Befunden ableiten.

A1–A8 in drei Gruppen an 437cf019, W1–W3 an 8438c0b1, Z1–Z3 an 65d116a3, Z4–Z6 an c3e46382 und C1–C3 an 136046aa unabhängig geprüft. Nachproben zu A/W an 89519926 und 65d116a3, zu Z6 an 136046aa. Pfadabgleich am ungekürzten Git-Baum ca310fba (1.212 Dateien) für diese 20 Blätter, 38 + 9 + 14 + 7 = 68 eindeutige Primärpfade, beide Differenzen leer. #545 berührt A1/A3/A4/A8, #502 W2. W3 „später setzen“ bleibt ungeklärt, Ist-Verhalten erhalten. Keine Änderung an Update-Freigaben oder Fehlerverhalten ableiten.

R1–R12 in Dreiergruppen an c31e6de8, ef7a1eb8, 1a4b428b und 6ee1f1e4 unabhängig geprüft. Nachproben zu R2/R5 an 1a4b428b, zu U19 und R7–R9 an 6ee1f1e4. Letzte Präzisierungen an 32877ec2 bestätigt. Git Trees an 1a4b428b ungekürzt, 51 eindeutige Primärpfade (43 main, 8 test), beide Differenzen leer. #630 berührt R9, #502 R11. Seit 9cb64bee nur Arbeitsunterlagen geändert.

G1–G3 an 70430156, G4/G5 an 585cea75, G6/G7 und Präzisierung G2 an 779f99da unabhängig geprüft. G6 vollständig in zwölf Methodengruppen (62 Tests, 1.801 Zeilen) gelesen. Git Trees an 79af6ea1 ungekürzt, alle 24 G-Pfade eindeutig. R/G/S decken unter `app/src/**/data/local` alle 75 Dateien je einmal ab. #663 berührt G1 und G6. Stand einschließlich Pilot 111/294 Blätter, anschließend noch Ketten und Eltern.

S1–S3 an c25bbc1d, S4–S6 und S11 an 49084f2e, S7–S10 an d397878f, S13–S15 an 0393a827, S12/S16/S17 an 84ff3b4e unabhängig geprüft. Nachproben an d397878f, 76cea3c1 und 84ff3b4e. Letzte Präzisierungen und Umfang an f85c12e4 bestätigt. Git Trees an 76cea3c1 ungekürzt, 1.212 Dateien, alle 35 S-Pfade eindeutig. #640 betrifft S17. Kombo-Folge S15 bei den Optionen erneut prüfen, keine Verhaltensänderung. Mit Pilot 128/294 Blätter, Ketten und Eltern weiterhin offen.

H1–H3 an cc5ad220, H4–H7 und H2/H3-Präzisierungen an 34b417db, H8–H10 an 922f4e3e unabhängig geprüft. Nachkontrolle an 60139f29. Git Trees an 34b417db und 56f6e0dd ungekürzt. Alle 42 H-Pfade eindeutig, Pfade, Modi und Blob-IDs unverändert. Kein offener Fremd-PR berührt diese Dateien. H1 Zeichenlimit und H7 Zeilenabgleich und Schalttag für die Kettenprüfung offen. Mit Pilot 138/294 Blätter. Keine Geräteprüfung aus statischer Analyse ableiten.

V1–V5 an 565b9320, V6–V10 an 874940ee, V11/V12 an 6358538f unabhängig geprüft. Nachproben an 501839b3 und 6358538f. Git Trees an 565b9320 und 540516b2 ungekürzt. Alle 41 V-Pfade eindeutig, Pfade, Modi und Blob-IDs unverändert. #491 berührt V1/V4/V5/V12. T1 ALL-Zähler und T2 Status bei SORT siehe V4. Für die Ketten V1 Ladefehler, V2 Rücknahme, V5/V8 Zielwahl und V11 Bildschwelle mitführen. Mit Pilot 150/294 Blätter. Statische Bildanalyse, kein Geräte- oder Laufzeitnachweis.

F1–F6 an 52f2988f, F7–F13 an 0a6cdefb, F14–F17 an bc0a6448 unabhängig geprüft. Nachproben an 646ede2c und bb650769. Git Trees an 0a6cdefb und 4b74def9 ungekürzt. Alle 57 F-Pfade eindeutig, keine Änderung der Quellen. #491 berührt F3, #545 F3 und F9–F12, #502 F15/F16. Bei den Ketten F2 Datumswechsel, F9/S15 Komboregel, F11 externe Wirkungen und F15/W3 Beschriftung mitführen. Mit Pilot 167/294 Blätter.

E1–E10 in zwei Gruppen an 8b6dd218, E11–E15 an a86c3e91 und E16/E17 an 82430a94 unabhängig geprüft. Nachproben an eb80d4dc. Git Trees an 82430a94 und 9f622a26 ungekürzt. Alle 95 E-Pfade eindeutig, Modi und Blob-IDs unverändert. Kein offener Fremd-PR berührt diese Dateien. Für Ketten E1/E2 Laden, E6/E7 Eingabefolgen, E9 Dauer, E10 Konfliktdatum und E13 Notizwechsel mitführen. Mit Pilot 184/294 Blätter. Bildvergleich statisch, ohne Android-Neudarstellung.

I1–I6 an 030611de, I7–I10 und I11/I12 an 3559832d unabhängig geprüft. Nachkontrolle an ecad608b. Git Trees an 030611de und 2ae25e46 ungekürzt. Alle 44 I-Pfade eindeutig, einschließlich 13 Sitzungsköpfen und fünf PNGs. #663 berührt I2/I7/I8/I9. I1 Rückkehr, I3/I6 Zielwahl und I7 Speicherprüfung bei den Ketten mitführen. Mit Pilot 196/294 Blätter.

O1–O3 an bbe3c77e, O4/O5 an 62eb886e, O6–O8 und O2/O3-Präzisierungen an f6a61f32 unabhängig geprüft. Nachkontrolle an 54a98975. Git Trees an f6a61f32, 96fa87c3 und ec8705a3 ungekürzt. Alle 50 O-Pfade eindeutig, einschließlich elf PNGs. #663 berührt O8. O2/O4 Restzeit, O3/O7 Planung und O5 Geometrie in den Ketten mitführen. Mit Pilot 204/294 Blätter.

Q1–Q6 an bce91d79, Q7–Q10 an 4d379308, Q11–Q13 und Präzisierungen Q3/Q6 an c818abf0 unabhängig geprüft. Nachkontrolle an c0632cc7, Schritt-ID nach Hinweis präzisiert. Git Trees an 4dd55f1b, ec8705a3 und e5d85310 ungekürzt. Alle 53 Q-Pfade eindeutig, davon 30 main und 23 test. #491, #502, #663 und #667 berühren Q1–Q6. Für die Ketten Q1 Mitternacht, Q2/Q9 Anzeigequittung, Q3 Menüziele und Q6 Umsortierung mitführen. Mit Pilot 217/294 Blätter.

L1–L6 an 41655a6a, L7–L9 und L10–L12 an 0f34adb8 unabhängig geprüft. Nachkontrolle an a9c3f4bd. Git Trees an 185ea5d3, e5d85310 und a569788c ungekürzt. Alle 73 L-Pfade eindeutig, einschließlich zwölf PNGs. #491 berührt 16 Pfade in L1–L4 und L8–L12. Für Ketten L2 Umsortierung, L3 Korrektur, L5/L6 Füllstand, L8 Menü und L10 Wartezeitansage mitführen. Mit Pilot 229/294 Blätter. Keine Geräteausführung oder Neudarstellung.

X1–X4 an 5afba499, X5–X9 an 3eea839a und X10–X13 an cbe96d16 unabhängig geprüft. Nachproben an 0419e502 und 37e7dfab. X10 Bildname und Szenario an c60a4360 präzisiert. X13 vollständig in Methodengruppen (61 Tests). Git Trees an cbe96d16, a569788c und b6778615 ungekürzt. Alle 79 X-Pfade eindeutig, einschließlich 22 PNGs. #491 berührt X3/X6/X10/X12/X13, #502 X10. X4 Filterkontrast und X8 Rundungsgrenze statisch geprüft, kein Gerätenachweis. Mit Pilot 242/294 Blätter. AA, CI, DO und anschließend Ketten und Eltern offen.

AA1–AA5 an c907ccb4, AA6–AA11 an eec5d95d und AA12–AA14 sowie AA15–AA17 an ad229b70 unabhängig geprüft. Nachproben zu AA4/5/10/12/16 und Umfang an 955b6cd2. AA8 auf Prüferhinweis als entfernter Aufruf präzisiert. Git Trees an a569788c, 51211357 und ad229b70 ungekürzt. Alle 81 AA-Pfade eindeutig und unverändert. #502 berührt AA11. Für die Ketten AA9 Trefferflächen, AA13 Worker-ID und AA14 getrennte Folgeangebote mitführen. Mit Pilot 259/294 Blätter. Keine Geräteausführung oder APK-Prüfung.

CI1–CI5 an 8330c335, CI6–CI9 an d2afbf48, CI10–CI15 an 6f19ccbf und CI16/17 an b0739d37 unabhängig geprüft. Nachproben zu CI2/9 und Umfang an b5b942bf. CI16 auf Prüferhinweis präzisiert. Git Trees an 51211357, f14c7e47 und 6f19ccbf ungekürzt. Alle 67 Pfade eindeutig und unverändert. #491 berührt CI3. Für die Ketten CI3 Latest, CI4 fehlende Zeitangabe, CI8 Bildvollständigkeit und CI17 gemischte Signale mitführen. Mit Pilot 276/294 Blätter. Isolierte Gegenproben zu CI1/3/4/5, kein Geräte- oder Veröffentlichungsnachweis.

DO1–DO8 an 3148153e, DO9–DO13 an e01084d1 und DO14–DO18 an 5ea2fc0d unabhängig geprüft. Nachproben zu DO3/9/13/18 an 78c10e5a. #491 berührt DO2, #502 DO1/3, #545 DO9, #641 DO4 und #663 DO1. Statischer Bildvergleich einschließlich zwölf PNG. Befunde zu historischen Entwürfen beschreiben Abweichungen, ohne sie als Anforderungen zu übernehmen.

**Blattkontrolle** an 5ea2fc0d unabhängig bestätigt. Git Trees an 9cb64bee und 5ea2fc0d ungekürzt. Alle 1.212 Pfade und Modi unverändert, nur COMPONENTS und STATUS mit neuen Blob-IDs. DO gesondert expandiert, 80 eindeutige Treffer, beide Differenzen leer. 292 reguläre Blätter plus T1/T2 mit je einmal A/B/C. Phase 3 bleibt für 68 Ketten und die Eltern offen.

K-Y1/K-Y2 und K-Y3 an e292159f, K-N/K-B an 88661505 unabhängig geprüft. Nachproben zu K-Y an b7adf5be und 7aac77c6. K-B Parsergegenprobe mit simulierten Dateien bestätigt. K-Y3 Zwischenzustand statisch, ohne sichtbaren Gerätenachweis.

K-U1/K-U2 an 0e6743f9, K-U3 und K-U4 an 0c0a6065 unabhängig geprüft. Nachproben zu K-U1/3/4 an 0c0a6065 und fe4b9046. K-U3 ist ein künstlich erzeugter SQL-Altfall, kein Nachweis eines realen Upgradefehlers. Bisheriges Verhalten erhalten. 9/68 Ketten in Listenreihenfolge mit A/B/C. Seit 76f9225d nur COMPONENTS und STATUS geändert. Main-Prüfungen für #694–696 erfolgreich (53062495632, 53063202624, 53064028269).

3v · K-D1/D2 an e5912775, K-A/W und K-Z1/Z2 an f079f477, K-Z3/C an 77d38f5e unabhängig am Code geprüft. Nachproben an c625efb9 und 270d74d6 bestätigen die Präzisierungen zu Planrängen, Nullabschluss, Warteschlange, Widget, Timern und Kalender. 17/68 Ketten in Listenreihenfolge mit A/B/C. Statische Befunde, keine Laufzeitmessungen. Abweichende Klickziele, Berechtigungshinweise und Wiederholungszeitpunkte nicht ändern. #697 auf main geprüft (53065121460).

3w · K-R1/R2 an 15fbeeeb, K-R3–K-R6 an a12e5727 unabhängig gegen Quelltext und Tests geprüft. Nachproben an 7f9fe449 und f5b1923b zu Belegen, Tagesvorbereitung, Kartenablage, Undo, Schrittzuordnung und Ergebnisauswahl. 23/68 Ketten mit A/B/C. Testfälle statisch abgeleitet. #698 auf main geprüft (53066194027).

3x · K-G1/G2 an f3029a1c, K-G3/G4 an 0011c842 und K-S1–K-S4 an 0ad6af43 unabhängig am Code geprüft. Nachproben an 5d993bc2 und 627040a6 bestätigen Rückgabefeld, Abfrageziele, Buchungsfolge, Historie, Rollback und Anzeigezustände. 31/68 Ketten mit A/B/C. Testvorschläge statisch abgeleitet. Bestehende Unterschiede bei konkurrierender Bearbeitung, Pausensperre und Kombo-Anzeige erhalten. #699 auf main geprüft (53067065594).

3y · K-H1–K-H3 am Stand 2403a9f3 von #700 untersucht, identisch auf 4c1bb48c integriert. Unabhängige Prüfung an cafc494e und Nachproben an db80719c bestätigen Erstabruf, Seitenwechsel, offenen Vorschlag, Rückweg und Transaktionsabbruch. 34/68 Ketten mit A/B/C. Fehleranzeigen und Altweg statisch geprüft, zusätzliche Testfälle vorgeschlagen. #700 auf main geprüft (53069423749).

3z · K-V1 am 2b5def86, K-V2/V3 am c5a3081d und K-F1–K-F3 am d9531b07 unabhängig am Code geprüft. Nachprobe am 91cf5115 zu Chatziel, Löschkaskaden und Zielgeometrie. Filterzeitpunkt am 3af04824 präzisiert. 40/68 Ketten mit A/B/C. Statische Befunde und Testvorschläge. Ruhender Langdruck auf dem Gerät und gewünschte Filterwirkung bei ausstehendem Katalog offen. #701 auf main geprüft (53069947550).

3aa · K-E1–K-E3 am Kopf 9d26cf6d von #702 untersucht, unverändert auf f8bdc39e integriert. Gegenproben K-E1/E2 am 1ee57a5a, K-E3 am 51887f06, K-E4 am 33e09916, K-I1 am d04592b7, K-I2 am 42d2d867 und K-I3 am f59ee8c6. Reihenfolge und je einmal A/B/C für 47/68 Ketten am f59ee8c6 unabhängig bestätigt. Testvorschläge statisch abgeleitet. Wiederanlaufziele, verspätete Rückrufe, Reihenfolge und parallele Kapazitätsänderungen ohne Produktentscheidung belassen. #702 auf main geprüft (53075564932).

3ab · K-O1–K-O3 am 2fb4dca5 unabhängig geprüft. Bei K-O3 den Schlussschritt vom einsammelbaren Lauf getrennt. K-Q1–K-Q3 am 6fde2177 und K-Q4 am a9b5186b unabhängig geprüft. Bei K-Q1 Kalenderattrappe, K-Q2 ungefilterte Nachbarn und K-Q3 reguläre Buchung und Animation nachgezogen. Nachkontrolle am e5744d3b. K-L1 am 05c347ea, K-L2/L3 am ed1d23c7 unabhängig geprüft. Zweite Quelle, Abschnittswechsel und XP-Höhen präzisiert. Kettenfolge, K-Q2 und K-L1 am 59bdc92d, K-L2/L3 am 8600735e nachgeprüft. 57/68 Ketten mit A/B/C. Testvorschläge statisch abgeleitet. Gesten, Animationsziele und Weckaufträge bleiben gerätepflichtig. #703 auf main geprüft (53076466505).

3ac · K-X1–K-X3 am Kopf 8600735e von #704 untersucht, unverändert auf bbcef8ae integriert. Gegenproben am 59d6fb28, K-AA1–K-AA3 am f826de33. Taktwechsel, Kopfblatt, Ziel-IDs, Widgettexte, Diagnoseprotokoll und Buchungsumfang präzisiert und am b23c2037 nachgeprüft. K-CI1 am b23c2037, K-CI2 und K-DO1 am 574b3bb7, K-DO2 und K-DO3 am 5392c0b4 unabhängig geprüft. Bei K-DO3 ist die Gegenprobe auf die gepackte Erwartung begrenzt. Die beschriebenen Prüfungen sind statische Befunde und Testvorschläge, kein Gerätenachweis. #704 auf main geprüft (53083096580).

**Kettenkontrolle** am e4339c37 gegen bbcef8ae unabhängig bestätigt. Git Trees ungekürzt. 1.212 Dateien mit gleichen Pfaden und Modi, nur COMPONENTS und STATUS geändert. Alle 68 Ketten genau einmal mit A/B/C in Listenfolge. Nachprobe K-CI1/2 und K-DO1 am e4339c37, K-DO3 am d810ac8a. Phase 3 bleibt für die Eltern offen.

3ad · Eltern Y, N, B, M, U, D am d810ac8a untersucht. Auf c1573cb4 bis auf STATUS unverändert. #705 auf main geprüft (53084386514). Gegenproben P-Y, P-N, P-B und P-M am b0ab153c, P-U und P-D am 36233607. Bei P-D den bisherigen Testumfang und die Richtung der Änderung präzisiert. Nachprobe P-Y/N/B am 79f575a3. P-A/W am c07dcbf2 und P-Z/C am 4acbdaef unabhängig geprüft. Bei den Testvorschlägen für Version und Kalender die Eingaben präzisiert. Nachprüfung P-D und Reihenfolge aller 372 Einträge am 4acbdaef, P-A/W/C am 2ad61e15. 10/25 Gruppen der Blattzuordnung mit A/B/C. Statische Befunde, keine Geräte- oder Laufzeitmessungen.

3ae · P-R/G/S am Kopf 2ad61e15 von #706 untersucht, unverändert auf f0250583 integriert. Gegenproben P-R/G am dae0a6d4, P-S/H/V am bd747e25. Nachkontrolle P-R/G/H/V am 7ae6bae7. P-F und der dritte Einstieg in den Ablaufeditor über F11 (K-G1, I1, K-I1, K-I3) am f573e820 bestätigt. P-E/I am f573e820, P-O am 6c75124f und P-Q/L/X am 10972785 unabhängig geprüft. Bei P-F/I Zugänge und Zuordnungsschlüssel, bei P-O Sichtbarkeit, bei P-Q Quittierung und Schreibwirkung präzisiert. P-AA am 10972785, P-CI/DO am 86599bb7 unabhängig geprüft. Bei P-AA nur Fixture-Schreibzugriff gemeint. Isolierte Gegenprobe P-DO mit Klassifizierer und Gate bestätigt die fehlende Erkennung des übersprungenen Vertragstests. SQLite-Gegenprobe mit reduzierten Testdaten bestätigt P-R. Kein Room- oder Android-Lauf. #706 auf main geprüft (53085150122).

Nachproben P-F/I/O/Q/L/X am 1607fd78, P-L/AA/DO nach Präzisierung am c9f7c81c. Erledigte Zeile über sichtbaren Text, offene über die Bedieninformation prüfen.

**Gruppenkontrolle** am 1607fd78 unabhängig bestätigt. Git Trees gegen f0250583 ungekürzt. Alle 1.212 Dateien mit gleichen Pfaden und Modi. Nur COMPONENTS und STATUS geändert. 294 Blätter, 68 Ketten und 25 Gruppen in Listenfolge mit je einmal A/B/C.

3af · App am 1f2e098d, Fachlogik, Infrastruktur und Dokumentation am c9f7c81c, Arbeitsunterlagen am dc7bb86c, Wurzel am 343df5a3 untersucht. Unabhängige Gegenproben an dc7bb86c, f84df673 und f09adec4. Git-Baum und Quelltext, simulierte Prüfergebnisse bei der Infrastruktur. #707 auf main geprüft (53086656658).

### Abdeckung

App 794 = P-A bis P-AA plus T2 genau einmal bei V/Q. Fachlogik 220 = P-M/U/D. Für die drei deckungsgleichen Bereiche P-Y (42 inkl. T1), P-N (5) und P-B (4) die vorhandenen Befunde verwenden. Infrastruktur 60 = P-CI ohne die sieben Wurzeldateien, einschließlich gradle/. Dokumentation 69 = DO1–16 ohne die drei Wurzeldateien. Arbeitsunterlagen 8 = DO17/18. Wurzel 10 = CI1 ohne gradle/ sowie README, AGENTS und CHANGELOG.

**Unabhängige Kontrolle** am 650a6c50 gegen den Abschluss der Phase 2 (9cb64bee). Beide rekursiven Git Trees ungekürzt. Alle Besitzmuster erneut expandiert. 1.212 unterschiedliche Dateien, kein Mehrfachbesitz, jede Einzelzahl korrekt, beide Differenzen leer. Pfade und Modi unverändert, nur COMPONENTS und STATUS mit neuen Blob-IDs. A/B/C für 294 Blätter, 68 Ketten und 25 Gruppen in Listenfolge, sechs zusätzliche Bereichsprüfungen und drei deckungsgleiche Bereiche. Nachkontrolle von App, Fachlogik und Infrastruktur am selben Stand. Simulator für den Benchmark-Parser und isolierte Git-Probe zur Wurzel bestätigen die Testgrenzen.

Gesamt am f09adec4 untersucht, an 0fff68b3 unabhängig am Code geprüft. Bei der Wiederholung eines alten Löschvorschlags den Worker abwarten und die Tagesfolge frisch laden. Statische Analyse mit Testvorschlägen. Keine Aussage über die Ausführung der Android-, Upgrade- oder physischen Geräteprüfungen.

## Kontrolle zu Phase 4

Drei getrennte Analysen und unabhängige Gesamtprüfung an 0a6994fb mit Gegenproben am Code. Die Nachprüfung an ee3fa258 bestätigt Ursachen, Belege und Lastverschiebungen einschließlich Transfer ohne Zielplatz, Fokus, Planübertrag, Offline-Altdateien und vier entbehrlicher Scans bei fünf Soak-Läufen. Danach nur Kopfblattmaß und Aufschub präzisiert. Statische Befunde, keine Geräte- oder Laufzeitmessung.

## Kontrolle zu Phase 5

Basis 49bf1e1c, 5a–c am inhaltsgleichen PR-Stand df00b07f. Statische Zuordnung von [Verhalten](TARGET.md#5--verhaltensvertrag), [Produktzusagen](../produktziele.md), Einstieg und ausgewählten Testankern. Ketten in [COMPONENTS](COMPONENTS.md#3--kettenprüfungen) enthalten weitere Grenzfälle und Lücken. Keine Aussage über Testausführung. Bei späterer Übergabe an den Greenfield-Entwurf nur den Verhaltensvertrag einschließlich der beobachtbaren Änderungsszenarien verwenden.

| Abschnitt und Zusage | Einstieg und Testanker | Ketten |
| --- | --- | --- |
| 5a Start und ruhiger Tagesblick | MainActivity, FooterNavigationView · PresentationStateRobolectricTest, DesignSystemTest, AccessibilityLayoutMatrixRobolectricTest, HomescreenGoldenRobolectricTest, WoodGrainGoldenRobolectricTest | K-F1–3, K-X1–3, K-AA1 |
| Heute, Alle, Filter und manuelle Ordnung | TaskListControls · TaskListProjectionTest, TaskManagementUiStateTest, TaskManagementComposeInstrumentationTest, TaskManagementFeatureRobolectricTest, TaskListViewportTest, MoveScheduleEntryTest, TodayQueueTest | K-Y1, K-V1–3, K-D1, K-R3 |
| Aufgabenblatt, Vorschau, Konflikte | TaskEditorNavigator · TaskEditorSheetTest, TaskEditorComposeInstrumentationTest, TaskEditorSessionStoreTest, TaskEditorSaveBoundaryRobolectricTest, TaskEditorWriteOwnershipTest | K-E1–3, K-U1, K-R1 |
| Schrittänderung und Transfer | AddTodayStep, RemoveTodayStep · StepQuickEditRobolectricTest, TransferTaskStepsTest, AddTodayStepRobolectricTest, StepQuickEditInstrumentationTest, PersistedStepNotesTest | K-E4, K-Q3, K-V3, K-R5 |
| Wiederholung, Übertrag, Rückblick | CurrentDayPreparation, LoadTaskHistory · ScheduleCalculatorTest, DuePlanningTest, UseCaseRobolectricTest, TaskEditorFeatureRobolectricTest | K-F1, K-U1–2, K-R1–2, K-E1 |
| 5b Fokus, Menge, Gesten und Ordnung | TodayOverviewView, FocusStepRowView · TodayInteractionInstrumentationTest, TodayFocusProjectorTest, TodayReducerTest, TodayStepOrderRoomTest, TodayStepExecutionTest, TodayPlacementRoomTest, DashboardCharacterizationTest, FocusStepGrainVisibilityRobolectricTest | K-Y2–3, K-D1, K-Q1–3, K-L1–3 |
| Ernte, Kombo, Storno und Tageswechsel | StepExecutionService, OccurrenceCompletionService, ApplyComboDecay · CompletionRoomTest, XpComboRobolectricTest, ScheduleAwareComboDecayTest, ComboDecayRoomTest, TodayActionIntegrationRobolectricTest | K-U2–3, K-D2, K-R2/4/6, K-F1, K-X2 |
| Timer und Neustart | TimerManager, TimerAlarmReceiver, TimerBootReceiver · TimerSessionTest, TaskWritePathTest, TodayActionIntegrationRobolectricTest | K-Z1–3, K-S2 |
| Widget | TaskWidgetProvider, TaskActionHandler · WidgetPresenterTest, WidgetDashboardMapperTest, WidgetRemoteViewsFactoryTest, TaskActionHandlerTest | K-W, K-Q4, K-F2 |
| 5c Ablauf, Kapazität | Editor · FlowEditorViewModelTest, FlowEditorPersistenceViewModelTest, FlowEditorSessionStoreTest, FlowTileInteractionTest, FlowGraphEditorPersistenceTest | K-I1–3, K-G1, K-E1 |
| Start, Ausführung und Ernte | Tagesfolge · GraphFlowRuntimePersistenceTest, StepFlowMaterializationRobolectricTest, FlowChainProjectionTest, FlowChainStripViewTest | K-U2–4, K-G2–4, K-O1, K-Y2 |
| Lauf und Archiv | Monitor und Wecken · FlowRunsViewModelTest, GraphFlowRunWaitInstrumentationTest, FlowDeadlineIntegrationTest, FlowWakeSchedulerTest, CurrentUpgradeSmokeRoomTest | K-O2–3, K-G4, K-S1, K-AA3 |
| Lokaler Erstchat und Verlauf | Assistent · BundledModelTest, SignedAssistantProbe, SecretaryHistoryInstrumentationTest, SecretaryViewModelRobolectricTest | K-N, K-H1–2, K-S3 |
| Vorschau und Bestätigung | Wizard und Entscheidung · AssistantPromptTest, FormInterpreterTest, AssistantParityTest, AgentTaskIntegrationRobolectricTest, AgentJsonCodecRobolectricTest | K-H2–3, K-S3, K-DO1, K-U1 |
| 5d Optionen und Kalender | Systemdialog und Rückkehr · OptionsViewTest, OptionsViewModelTest, OptionsActivityRecreationRobolectricTest, DayPaletteTest, ComboRulesTest, CalendarIntegrationRobolectricTest, WidgetCalendarRecoveryTest | K-F3, K-S4, K-C, K-W, K-Q1 |
| GitHub-Update | Angebot, Download, Installer · UpdateConfigurationTest, SharedUpdatePreferencesRobolectricTest, GitHubUpdateRepositoryTest, UpdateDomainTest, UrlConnectionHttpTransportTest, AndroidUpdateDialogsRobolectricTest, UpdateInstallerRobolectricTest | K-A, K-F3 |
| Bestehende Installation und Diagnose | Öffnen, Migration, Folgetag · CurrentUpgradeSmokeRoomTest, UpgradePersistenceProbe, test_current_upgrade_smoke.py, test_upgrade_runner.py, DiagnosticProbeInstrumentation, NormalDiagnosticRecoveryInstrumentation, test_diagnostic_lifecycle.py | K-S1–4, K-AA1–3, K-DO3, K-Z3 |
| Betrieb und Nachweise | Build, Freigabe und Kartenvergleich · test_change_scope.py, test_instrumentation_runner.py, test_verification_gate.py, test_workflow_contract.py, test_release_tool.py, test_verify_apk.py, test_assistant_model.py, TaskCardComparisonInstrumentationTest, test_compare_task_card.py | K-CI1–2, K-N, K-DO2–3, K-X3, K-B, K-L1 |

Vier getrennte Analysen. Unabhängige Kontrollen an dc47c080, 58512664 und e524faa7 mit Korrekturen insbesondere zu Rückstau, Abrechnung, Pausensperre, Chat-Wiederanlauf, Laufaktionen und Upgrade. Gesamtabgleich an 9e16924c ergab 18 Zeilen mit allen 68 Ketten und 89 unterschiedlichen vorhandenen Testdateien vor Ergänzung weiterer Anker. Nachprüfung an b2896805 und Abschlusskontrolle an 6e5a3330 bestätigen auch Notizreichweite bei mehreren Laufangeboten, Transfer auf Einzelziel, schrittlosen Abschluss und Freigabe. Die signierte Modellprobe allein erzwingt keine Netztrennung.


### Laufweise Gegenprüfung

Die sechs neuen Blätter wurden am aktuellen Remote-Stand erneut gegen ihre Aufrufer, Persistenzgrenzen und Rückwege gelesen. Die Statuszeile behauptet ausschließlich statische Evidenz. Für die spätere Umsetzung sind die in TARGET dokumentierten vier Änderungsszenarien, Room-/JVM-/Robolectric-Proben sowie Geräte-, Offline- und Upgrade-Nachweise Pflicht; bestehende Tests werden nicht abgeschwächt.

### Unabhängige Phase-6-Gegenprüfung

Eine frische Prüfung ohne Gesprächsverlauf deckte E1–E17, I1–I12, O1–O8, Q3, Q5, Q6, Q9–Q13, L1–L12 und X1–X13 ab. Q1/Q2/Q4/Q7/Q8 wurden wegen der bereits dokumentierten aktuellen Befunde nicht doppelt gezählt. Der Bericht bestätigt ausschließlich statische Befunde; offene Nachweise und die Abgrenzung zu nicht übernommenen Issues bleiben wie in TARGET dokumentiert.

### Zweite unabhängige Gegenprüfung

A1–A8, W1–W3 und C1–C3 wurden am aktuellen main ohne vorherigen Gesprächsverlauf gelesen. Z1–Z6 blieben wegen vorhandener Phase-6-Belege außen vor. Der Bericht bestätigt statische Befunde; Installations-, Offline-, Upgrade- und Geräteabnahmen sind offen.

### Dritte unabhängige Gegenprüfung

M2, M3, M5, M7, M11–M15, U4, U10–U13, U19–U23 sowie D1, D2, D4, D6, D7, D9–D17 wurden ohne vorherigen Gesprächsverlauf am aktuellen main gelesen. Die sechs überlappenden Blätter M8–M10/U1–U3 wurden nicht erneut gezählt. Keine Laufzeit-, Geräte-, Offline- oder Upgradebehauptung.


## Historische Wiederaufnahme am Remote-main `80dbfa95bf58f971aeb990a1ad04cf90626b6622` (aktueller Main: `9120e24f14501f0879dc1d698084de982a44a69d`)

- `AGENTS.md` wurde auf dem aktuellen Remote-`main` erneut gelesen (Blob `b626ad3d96c09750bea13b7725250cf2001758e6`).
- Der Abgleich `98cb7d2` → `80dbfa9` umfasst vier integrierte eigene V2-PRs (#757–#760) und ausschließlich `docs/refactor/PLANNING.md`, `docs/refactor/STATUS.md` und `docs/refactor/TARGET.md`; Produktcode und Tests sind unverändert.
- PR #760 ist integriert; es gibt keinen offenen eigenen PR mit dem Titelpräfix „AutoSecretary V2“. Fremde offene PRs bleiben unverändert und werden weder übernommen noch abgewartet.
- #504 und #519 sind unverändert offen und ausdrücklich als V2-Gegenproben zugeordnet; #533 bleibt die abgeschlossene Abgrenzung. Es gibt keine neue Nutzervorgabe gegenüber dem bestehenden Verhaltensvertrag.
- Die bisherige Phase-6-Evidenz und die drei frischen Elterngegenprüfungen werden übernommen. Die Auswahlentscheidungen bleiben Planungsentscheidungen; Phase 7–12 sind offen. Der nächste Schritt ist die unabhängige Vollständigkeitsprüfung von Blatt-, Ketten-, Gruppen- und Elternzuordnung am aktuellen SHA, danach die konkrete Phase-7-Auswahl mit den dokumentierten Pflichtproben.


## Frische unabhängige Elterngegenprüfung

Am Referenzstand `98cb7d2bc553767d7cc88a7f38b38df5dda653df` wurden drei disjunkte Bereiche ohne Gesprächsverlauf gegengeprüft; der danach integrierte main enthält nur Dokumentationskorrekturen.

| Gegenprüfung | Umfang | Ergebnis | Nachweisstatus |
| --- | --- | --- | --- |
| UI/Flow/Run/Today | E1–E17, I1–I12, O1–O8, Q3, Q5, Q6, Q9–Q13, L1–L12, X1–X13; P-E/P-I/P-O/P-Q/P-L/P-X | Jeweils eng begrenzte gemeinsame Read-/Viewport-/Identitätsprojektion gewählt; globale Koordinatoren verworfen. | Statisch bestätigt; Room, Geräte, Offline, Upgrade und unabhängige Regressionen offen. |
| Domain/Use-Case/Repository | U1, U4, U7, U10–U13, U19–U23; D1–D17; P-U/P-D | Gemeinsames Übergangs-/Orderprotokoll nur als immutable Vertrag; fachliche Schreib- und Schutzgrenzen getrennt. | #504/#519/#533, Transfer, Carry, Undo, Save/Start und FLOW_STEP-Abgrenzung als Pflichtproben verknüpft; Ausführung offen. |
| Persistenz/Flow/Assistant/Host/Timer | S1–S17, G1–G7, H1–H10, F1–F17, Z1–Z6; P-S/P-G/P-H/P-F/P-Z | Typisierte Post-Commit-Signale, Read-Snapshots und Host-Gateways; Migration/Recovery, Chat, Kalender, Widget, Timer und Diagnose getrennt. | Commit-/Alarm-/Boot-/Rechte-/Offline-/Upgrade-/API-37-Proben offen. |

## Historisches Phase-6-Gate nach unabhängiger Gegenprüfung auf `80dbfa9`

Die frische Gegenprüfung trennt drei noch nicht erfüllte Voraussetzungen für Phase 7:

- **#504 / U9:** Der beobachtbare Einzelaufschub ist enger als ein allgemeines „Überspringen“. Wird Schritt A auf morgen gelegt, bleiben B–D als eigene offene Schritte für ihre Fälligkeit sichtbar und ausführbar; `TOMORROW`, `SKIPPED_STEP`, erledigt, übertragen, neu fällig und wiedereröffnet dürfen nicht dieselbe Zustandsbedeutung erhalten. Die fachliche Ledger-/Erfüllungsentscheidung aus #504 ist festgehalten; Room-, Tageswechsel-, Rücknahme-, Reward-, Offline-, Upgrade- und Gerätebelege fehlen noch.
- **#519 / Transfer:** Die Paarungsregel für mehrere offene Ausführungen ist nicht entschieden. Vor Umsetzung müssen Schlüssel, stabiler Tie-Break, 1:1-Belegung, Verhalten ungepaarter Seiten, Teilwerte, Quelllöschung, XP/Timer/Obligationen und Rücknahme festgelegt und als Room-/Restart-Probe nachgewiesen werden. #533 bleibt nur eine Grenzregression für COLLAPSE und ersetzt #504 nicht.
- **P-V / gemeinsame Lesestände:** Die drei jüngsten Elterngegenprüfungen decken P-Q und P-Z ab, aber P-V nicht als eigenständige Gegenprüfung. Snapshot-Felder, Besitzer, Generation/Invalidierung, stale-command-Ergebnis und die Trennung von Today/ALL/SORT müssen vor Phase 7 konkret verglichen werden.

Alle bisherigen Evidenzen bleiben statisch. Es gibt weiterhin keinen Room-, Laufzeit-, Offline-, Upgrade- oder Gerätenachweis für die ausgewählten Entwürfe. Daher werden keine Produktdateien geändert und Phase 7 nicht begonnen; die nächste Einheit ist die unabhängige P-V- und #504/#519-Gegenprüfung mit anschließender Aktualisierung von TARGET, PLANNING und STATUS.


## Unabhängiger Vollständigkeitsabgleich

Eine weitere frische Prüfung am historischen SHA `80dbfa95bf58f971aeb990a1ad04cf90626b6622` bestätigt, dass Phase 6 nicht abgeschlossen ist:

- 100 von 295 Blättern, 62 von 68 Ketten, 21 von 25 Gruppen, 9 Inventarbereiche und nur 3 von 24 Elternprüfungen sind im Statusregister noch offen.
- `COMPONENTS.md` führt 25 `P-*`-Elternüberschriften, während `STATUS.md` mit 24 rechnet. Diese Zählung ist vor Phase 7 zu reconciliieren.
- Die geforderte Vergleichszeile `ID | Nutzerziel | Ausgangslage | Bedienweg | Vorher | Kandidat/Nachher | Fehler/Rücknahme/Neustart | Evidenzart | Entscheidung` ist global noch nicht durchgängig belegt; vorhandene Tabellen mit weniger Spalten zählen nicht als vollständiger Nachweis.
- Die aktuelle CI-Stichprobe war dokumentationsbeschränkt; übersprungene Android-/Upgrade-/Gate-Jobs sind kein Laufzeit-, Geräte-, Offline- oder Upgradebeleg.

Kleinste nächste Einheit: **Y9 allein** (`TodayCoordinator`, `TodayFeatureState`, `TodayReducer` und zugehörige Tests). Y9 wird am aktuellen main gegen Y8 und K-Y3 bis zum Nutzerergebnis verfolgt und erhält genau eine vollständige Vergleichszeile. Danach wird angehalten, bevor K-Y3, die Y-Gruppe oder ein Elternentwurf erweitert wird.


## P-V-Gegenprüfung am integrierten Stand `2880c7de`

Eine frische, unabhängige Prüfung von P-V verfolgt Today/ALL/Verwaltung, Flow Runs und Widget bis zu Room, Prozessgrenze und Rückweg. Drei Entwürfe wurden verglichen:

- **A ausgewählt:** unveränderlicher gemeinsamer Aufgaben-Lesestand für Today/ALL/Verwaltung, getrennte Lesestände für Flow Runs und Widget, typisierte Schreibbefehle mit beobachteter Version.
- **B verworfen:** globaler Coordinator für alle Oberflächen; vermischt Activity-, Widget-, Worker-, Timer- und Prozesslebensdauern sowie Schutzgrenzen.
- **C verworfen:** alle Projektionen unabhängig lassen; erhält doppelte Filter-/Sortierarbeit und schützt alte Drag-/Widget-Ziele nicht ausreichend.

Der konkrete Vertrag ist noch Planungsarbeit: `ReadVersion(processToken, generation, readDay, invalidationCause, changedTables, targetFingerprint)`; erfolgreiche Veröffentlichung erhöht genau einmal die Generation. Schreibtransaktionen lesen den Zielstand erneut und liefern explizit `APPLIED`, `STALE_PROCESS`, `STALE_GENERATION`, `STALE_TARGET`, `TARGET_MISSING`, fachliche Ablehnung oder Fehler. Stale-Ergebnisse schreiben weder Room noch Reward/Timer/Receipt und lösen eine neue Lesung aus. Reset veröffentlicht einen fachlichen Endzustand statt zweier sichtbarer Zwischenstände.

Betroffene IDs/Anker: T1/T2, Y1/Y2/Y4, V1–V12, K-Y1, K-V1–K-V3, K-W, K-F2; `TaskListProjection`, `TaskManagementViewModel`, `TodayViewModel`, `FlowRunsViewModel`, `WidgetRemoteViewsFactory`, `TaskActionHandler`, `LatestReadPipeline`, `RoomTransactionRunner`. Statische Gegenprüfung; keine Produktänderung und kein Room-/Geräte-/Offline-/Upgrade-Nachweis. P-V bleibt bis zur Pflichtabnahme offen.


## Aktueller V2-Arbeitsstand auf Remote-main `6362521` (PR #764)

- `AGENTS.md` wurde auf dem aktuellen Remote-`main` gelesen (Blob `b626ad3d96c09750bea13b7725250cf2001758e6`).
- Der aktuelle integrierte Stand ist `6362521b6918544468d0fabcd063ca8e44193497`; PR #764 änderte ausschließlich `docs/refactor/**`. Der für Y3 gelesene Produktcode-Stand `89c99b2` ist unverändert enthalten. Eigene offene PRs mit Titelpräfix „AutoSecretary V2“ gibt es nicht; fremde offene PRs bleiben unverändert.
- Abgeschlossene Phase-6-Dokumentation: 196/295 Blätter, 62/68 Ketten, 21/25 Gruppen und 4/25 Elternprüfungen. 99 Blätter und 21 Elternprüfungen bleiben offen. Die M/U/D-Zuordnung umfasst 33 Blätter.
- Die eigene Y9-Lektüre war eine notwendige Reconciliation-Gegenprüfung, zählt nicht als nächste Einheit. Sie bestätigt Y9-01 (Reducer akzeptiert eine fremde Start-ID, weil gegen die eigene Liste geprüft wird) und Y9-02 (nach bestätigtem Reorder kann `nextAction` gegenüber der Schrittfolge veraltet sein). Beide Befunde bleiben bis zur späteren kanonischen Y9-Einheit statisch offen; keine Produktänderung wurde daraus abgeleitet.
- **Nächste abgegrenzte Einheit: Y3.** Y3 ist am aktuellen SHA vollständig gelesen und unabhängig gegengeprüft. Der Rückweg Dashboard → Today → Reorder wurde verfolgt; die Projektion koppelt Row/Detail-Identität und trennt sichtbaren Platz vom Aktionsplatz. Offener Befund Y3-01: `TodayReducer.applyOpenOrder()` ersetzt die Schrittfolge, übernimmt aber den alten `FocusTaskUiModel.nextAction`. Das ist als interne Modellinkonsistenz belegt; eine konkrete sichtbare Fehlanzeige ist noch nicht ausreichend nachgewiesen.
- Y3 bleibt offen. Vor einer Umsetzung/Abnahme sind ein A→B-Regressionsfall mit unterschiedlichem `nextAction`, die unmittelbare Native-/Compose-Rückmeldung, Erfolgs-/Fehler-/stale-/Rebind-Fälle, Room/Reload/Neustart sowie die getrennten Y4/K-Y1/K-Y2-Nachweise zu führen. Offline-, Upgrade- und Gerätepflichten bleiben unverändert.
- #504 und #519 bleiben offene, ausdrücklich V2-zugeordnete Gates. Der Einzelaufschub darf andere fällige Schritte nicht unterdrücken; die Ledger-/Undo-Zuordnung und 1:1-Paarungsregel sind noch nicht entschieden bzw. nicht nachgewiesen. Produktcode bleibt bis zur unabhängigen Planungsabnahme unberührt.


## Y3 · unabhängige Gegenprüfung am integrierten Stand `12740f89845a510c6f28b2c06fefd4c60d305f14`

Y3-01 ist dreifach unabhängig bestätigt: Nach `[A,B] → [B,A]` übernimmt `TodayReducer.applyOpenOrder()` die neue Schrittfolge, aber `FocusTaskUiModel.nextAction` bleibt zunächst `A`. Das ist ein echter Modell-/Vertragsbruch. Native und Compose zeigen die Schrittfolge und ID-gebundenen Aktionen; `nextAction` wird im geprüften UI-Pfad nicht direkt gerendert. Eine aktuelle sichtbare Fehlanzeige ist deshalb nicht belegt.

Die Arbeitsunterlage hält als Ziel die gemeinsame Ableitung von Schrittfolge und `nextAction` fest, ohne Room-, Reward-, Timer-, Widget-, Offline-, Upgrade- oder Gerätebesitz zu verschieben. Ein lokaler Reducer-Fix und ein späterer gemeinsamer Focus-/Row-Projektionsschritt bleiben getrennte Entwürfe; vollständiges Re-Read und globaler Coordinator sind für Y3 verworfen. Keine Produktänderung, kein abgeschwächter Test und keine Freigabe aus diesem Befund.


## Reconciliation nach PR #773 und Blattabschluss Y10

Remote-`main` ist nach dem Squash-Merge von PR #773 `fcfbd988502fe96aa83e32b77adc2f7c3067fcd0`; es gibt keine offene eigene V2-PR und keinen Nachweis für `AutoSecretary V2 FINAL`. PR #773 änderte nur `docs/refactor/**` und schloss Y6 als statische Planung. Y4 und Y6 werden deshalb nicht erneut gestartet.

Y10 ist als eigenständiger Blattbefund vollständig geprüft: `today-core/build.gradle.kts` und `today-core/src/testFixtures/java/de/thonktank/autosecretary/FocusTaskFixtures.java`, einschließlich des `app`-Consumers. Die bestehende Java-17-/core-domain-API-/JUnit-/Test-Fixture-Grenze ist die einfachste vollständige Lösung; keine Produktänderung ist aus Y10 begründet. Unabhängige Y10-Gegenprüfungen und die abschließende Remote-Diff-/CI-Prüfung bleiben vor dem PR-Abschluss nachzuführen. Der nächste V2-Schritt ist stattdessen die unabhängige Elternprüfung der Y6-Publikationsordnung (`publishContent()`/`publishRewards()`); Y4/Y6-Produktumsetzung bleibt bis zur Entscheidung gesperrt.

| 6 Y10 | [Modulgrenze und Fokus-Testdaten](TARGET.md#6--y10--modulgrenze-und-fokus-testdaten-am-integrierten-main-fcfbd988502fe96aa83e32b77adc2f7c3067fcd0) | `today-core`-Modul, Fixture und `app`-Testverbraucher vollständig gelesen; keine Produkt-, Room-, Geräte-, Offline- oder Upgradewirkung | Statischer Blattbefund dokumentiert; Fixture-Treue sowie Build-/Consumer-Nachweise sind offen. Keine Produktumsetzung aus Y10 allein. |


### Aktueller nächster Phase-6-Schritt

Die offene Elternentscheidung liegt oberhalb von Y6: `TodayViewModel.publishContent()` und `publishRewards()` können unabhängig eintreffen, `TodayScreenState` besitzt keine Generation. Vor jeder Produktumsetzung sind serialisierter Veröffentlichungskanal und generationsgebundene Stale-Ablehnung anhand des dokumentierten Race-Falls unabhängig zu vergleichen. Der Nachweis muss das tatsächliche sichtbare Ergebnis, Reward-Quittierung, Rebind/Neustart sowie Fehler-/Offline-Rückweg umfassen. Y10 ist davon getrennt und rechtfertigt keinen Produktumbau.

### Y10-Prüfurteil

Die unabhängigen Gegenprüfungen bestätigen die Java-17-/core-domain-API-/JUnit-/Test-Fixture-Grenze und keine direkte Nutzerwirkung. Sie schließen Y10 jedoch nicht ab: `:today-core:compileTestFixturesJava` und App-Testauflösung müssen ausgeführt bzw. am PR nachgewiesen werden; die konkreten Fixture-Consumer müssen auf verlorene Aktionsarten, Verzögerungen, `noteTargetId`, `grainLevel` und `plannedXp` geprüft werden. Bis dahin bleibt Y10 ein dokumentierter, aber offener Blattbefund. Der nächste strukturelle V2-Schritt bleibt die unabhängige Y6-Elternprüfung der Publikationsordnung.

## Aktueller Phase-6-Elternstand: P-Y6

Am integrierten main 9714c2aff1efd70552283c94399c8533566b584a wurde der Y6-Elternvertrag unabhängig bis zu TodayViewModel, TaskListStateOwner, TodayScreenState, RewardEffectQueue und MainActivity verfolgt. Der dokumentierte Race-Fall ist: älterer Content-Read [A,B] beginnt vor der neueren Reward-/UI-Aktion, trifft aber danach ein und darf den bereits sichtbaren Stand [B] nicht zurücksetzen.

Ein reiner serialisierter Ankunftskanal wurde als unzureichend verworfen, weil er Herkunftsordnung nicht beweist und Provider-I/O hinter Nutzeraktionen schieben kann. Eine globale Koordination wurde wegen vermischter Lebensdauern und Schutzgrenzen verworfen. Für die weitere Planung ist eine generationsgebundene Elternpublikation ausgewählt: stale Content wird an einer atomaren Eltern-Commitstelle verworfen; Room, Reward-Ledger, Timer/Wake, Widget, Kalender und Prozess-/Upgrade-Recovery bleiben getrennt.

Die konkrete Besitzer-/Dateiliste und die Pflichtproben sind noch offen. Es gibt keine Produktänderung und keine Phase-7-Freigabe.

## P-Y6-Reconciliation am aktuellen integrierten main

Die vorherige P-Y6-Planung mit Generationstoken wurde unabhängig gegen den tatsächlichen Read-/Write-Steuerfluss geprüft und für diesen Befund ersetzt. LatestReadPipeline schützt bereits die Content-Read-Lebensdauer. Der belegte Race liegt in TodayViewModel: Queue-Snapshots entstehen vor dem stateLock und können in veralteter Reihenfolge in TodayScreenState veröffentlicht werden.

Der nächste Umsetzungsschnitt ist deshalb lokal: Queue-Mutation, Snapshot-Erzeugung und State-Veröffentlichung für Acknowledge/Enqueue in denselben TodayViewModel-Lock verschieben. Keine Änderung an TodayScreenState, RewardEffectQueue, Renderer, Widget, Room, Timer oder Upgrade-Schema. Die Umsetzungssperre endet erst mit dem deterministischen Interleaving-Test und den getrennten Room-/Offline-/Geräte-/Upgrade-/CI-Nachweisen.

## Reconciliation nach PR #777 am integrierten Remote-main `f3041bf576cf436001267325763b1d5224300c19`

- AGENTS.md wurde auf dem Remote-main erneut gelesen. Die beiden eigenen doppelten P-Y6-PRs wurden unabhängig verglichen: #777 ist der ausgewählte und integrierte Pfad; #778 wurde als schwächere Doppelung geschlossen.
- P-Y6-R1 ist umgesetzt: `TodayViewModel` führt Queue-Mutation, Snapshot und `TodayScreenState`-Publikation für Acknowledge und Enqueue unter dem bestehenden `stateLock` zusammen. `TodayScreenState`, Queue-API, Renderer, Room/Ledger, Timer/Wake, Widget, Kalender, Offline-, Recovery-, Installations- und Upgradegrenzen wurden nicht erweitert.
- Nachweis am letzten PR-SHA `e8155262dfd8a08a20885447de90e0cc96d8106c`: deterministischer Interleaving-Regressionsfall für [A] → Acknowledge(A) bei blockiertem Enqueue(B), danach ausschließlich [B]. Alle PR-Pflichtjobs grün: release_scope, verification-policy, verification-content, quality-host, quality-android, instrumentation-gate, pull-request-gate.
- Squash-Merge #777 ist verifiziert: Remote-main und `f3041bf576cf436001267325763b1d5224300c19` sind identisch; der produktive Diff umfasst nur `TodayViewModel.java` und den gezielten Robolectric-Nachweis.
- Status: P-Y6-R1 abgeschlossen und integriert; kein `AutoSecretary V2 FINAL`. Phase 6 sowie die übrigen dokumentierten Eltern-/Blattprüfungen bleiben offen. Nächster Schritt: erneute Main-Reconciliation nach dem laufenden Push-/Release-Gate und danach die nächste disjunkte Phase-6-Eltern-/Blatteinheit, ohne #504/#519 oder fremdes Backlog zu übernehmen.

## Main-Reconciliation nach PR #779 am gesicherten Stand `74387d1e00e3b18bc83cd0651b973aa87d05cb3a`

- PR #779 ist als reine Arbeitsstands-/Nachweisaktualisierung squash-integriert; zum Integrationszeitpunkt waren Remote-main und der Merge-SHA `74387d1e00e3b18bc83cd0651b973aa87d05cb3a` identisch.
- Die Formulierung im vorherigen Abschnitt über `f3041bf...` bezeichnet ausschließlich den Zwischenstand unmittelbar nach PR #777; sie ist kein aktueller Main-Referenzpunkt. Der aktuelle gesicherte Arbeitsstand ist `74387d1e...`.
- Push-/Release-Run 1725 für den Produktstand und Run 1727 für den integrierten Dokumentationsstand sind vollständig erfolgreich; enthalten sind u. a. Policy-/Content-/Instrumentation-Gates, signierter Produktionskandidat, beide Upgrade-Smokes und Publish. Der spätere Main-Run 1729 für die Statuskorrektur ist ebenfalls erfolgreich. Keine `AutoSecretary V2 FINAL`-Marke vorhanden.
- Status: P-Y6-R1 inklusive Nachweis- und Reconciliation-Unterlagen gesichert; `74387d1...` bezeichnet den gesicherten Produkt-/Arbeitsstand, spätere Commits ändern nur diese Arbeitsunterlagen. Phase 6 bleibt offen; nächster Lauf beginnt mit AGENTS-/PR-/Main-Abgleich und wählt erst danach eine neue disjunkte Phase-6-Eltern-/Blatteinheit.
## Phase-6-Fortsetzung: Y4-Umsetzung ausgewählt am Remote-main `ea3f4d2fe78b71a0a22ee2398f1af0b4fdfa3159`

- AGENTS.md wurde am aktuellen Remote-main erneut gelesen; PR #781 ist integriert, der aktuelle Main-Stand ist `ea3f4d2fe78b71a0a22ee2398f1af0b4fdfa3159`. Es gibt keinen offenen eigenen PR mit dem Titelpräfix „AutoSecretary V2“.
- Die frische unabhängige Auswahlprüfung bestimmt **Y4 — Kalender und Ausführungen** als nächste disjunkte Einheit. Y4 war bereits statisch als Vertrag dokumentiert; es wird nicht doppelt inventarisiert.
- Der belegte Nutzervorteil ist zweifach: Fehlerklassen dürfen nicht wie leerer Kalender aussehen, und die bereits sortierte Providerliste darf nicht im UI ein zweites Mal kopiert/sortiert werden. Der Positionsindex von `TaskExecutions` sowie Room, Reward, Timer, Offline, Upgrade und Gerätepflichten bleiben getrennt.
- **Planstatus:** Der konkrete Dateischnitt und die vier Statusklassen sind in TARGET/PLANNING nachgeführt. **Umsetzungsstatus:** offen; Produktcode bleibt bis zur eigenen Themenbranch/PR unverändert. **Nachweisstatus:** unabhängige Gegenprüfung und statische Quellpfadprüfung vorhanden; JVM-/Robolectric-, Native-/Compose-, Widget-, Offline-, Upgrade- und Gerätenachweise offen. Nächster Schritt ist die Umsetzung auf `refactor/v2-12-y4-calendar`, danach eine frische Diff-/Verhaltensgegenprüfung.


## Phase-6-Fortsetzung: Y4-Umsetzung im eigenen PR #783

- Stand: Produktkorrektur `faa20840df66d0926af6619236fb22aa33e949cc` auf refactor/v2-12-y4-calendar, PR #783 „AutoSecretary V2 – Y4-Kalender-Snapshot vereinfachen“ gegen Remote-main aa53b6a; der aktuelle PR-Head ergänzt nur diese Nachweise.
- Umgesetzt: CalendarEventSnapshot trägt einen stabilen Kalender-Key; Repository-IDs/Startzeit und deterministische Fallback-Ordnungsnummern werden bis Native, Compose und Widget geführt. Statusfälle bleiben von Erfolg/Leere getrennt; Today leert ausstehende Kalenderzeilen vor dem Read und veröffentlicht bei geworfenen Kalenderfehlern einen ERROR-Status. TaskExecution-/Room-/Reward-/Timer-/Offline-/Upgrade-/Gerätegrenzen wurden nicht erweitert.
- Regressionen nach Gegenprüfung: Doppelte Kalenderanker bleiben getrennt, der ALL-Zähler zählt Ausführungen und Vorlagen, erfolgreiche leere Widgets bleiben leer, Statuswidgets zeigen nur Fehlerstatus. `CalendarResult.Success` besitzt den einzigen defensiven Listenschnitt; der normale Today/Native/Compose/Widget-Pfad nutzt `withCalendarSnapshot()` ohne zweite Kopie oder Sortierung. Direkte ungeordnete Aufrufe behalten die defensive Komfortmethode.
- Nachweis: Content- und Policy-Gates am vorherigen Korrekturstand grün; Host-Gate nach dem letzten Testfix und Android-/Geräte-Gate am aktuellen Head noch laufend. Unabhängige Gegenprüfungen fanden und behoben die Fehler in Compile, Pending-Fehlerstatus, Widget-Permissionpfad und ALL-Zählung.
- Offen: Y4 ist nicht abgenommen. Ein sofortiger Pending-/Stale-Nachweis für bereits gerenderte Widget-RemoteViews, vollständige Native-/Compose-/Widget-Rebind-/Recovery-Proben sowie Offline-, Upgrade- und Gerätebelege sind noch auszuführen. Kein AutoSecretary V2 FINAL, keine Pause.


## Y4 · Gegenprüfung und Korrekturen am fortgeschriebenen PR #783

- Letzter Arbeitsstand wird nach jeder Korrektur neu geprüft; keine fremden PRs oder sonstige Backlog-Aufgaben übernommen.
- Behoben: `CalendarRepository` liefert den geordneten Provider-Snapshot; `TodayUiModel.withCalendar()` sortiert nur ungeordnete direkte Aufrufe an der gemeinsamen UI-Snapshot-Grenze. Im normalen Pfad entsteht dadurch keine doppelte Sortierarbeit. Dashboard-/Room-Fehler werden nicht mehr als Kalenderfehler ausgewiesen, weil `calendarReadStarted` den tatsächlichen Providerzugriff abgrenzt.
- Behoben: bestehende Widget-Kalenderblätter werden vor jedem neuen Read per `RemoteViews`-Teilupdate geleert. Statuszeilen sind in Native und Widget als Kalenderstatus gekennzeichnet; Compose/Native/Widget verwenden denselben `calendarKey`.
- Behoben: Fallback-Schlüssel hängen nicht mehr von der Providerreihenfolge ab. Deterministische Tie-Breaks sortieren gleiche Minuten, und vollständig gleiche synthetische Zeilen erhalten am Repository-Rand stabile gruppeninterne Schlüssel. Native, Compose und Widget verwenden exakt diesen Schlüssel; die Listenprojektion nummeriert nicht mehr nachträglich.
- Behoben: Ein abgebrochener Kalender-Read hinterlässt keinen stale Read-Marker für eine spätere reine Dashboard-/Room-Vorbereitung; der Widget-Status wird aus dem expliziten Statusfeld statt aus Zeit-/Start-Heuristiken abgeleitet.
- Behoben: Ein geworfener Widget-Kalenderread wird als sichtbarer Fehlerstatus gerendert; die Status-Unterzeile behauptet nicht mehr „im Kalender, fest“.
- Gegenprüfung am Produktstand: Native, Compose und Widget teilen Kalenderidentität und Statussemantik; die endgültige Geräte-/Offline-/Upgrade-Abnahme bleibt am aktuellen PR-Head offen.
- Offen bis zur Endabnahme: Pflicht-CI am letzten SHA, echte Native-/Compose-/Widget-Rebind-/Recovery-Proben sowie Offline-, Upgrade- und Gerätebelege. Kein `AutoSecretary V2 FINAL`, keine Pause.

- Remote-Trigger: Funktions- und Statusparitätskorrektur ist am PR-Head gesichert; Pflicht-CI muss diesen Head noch bestätigen.
