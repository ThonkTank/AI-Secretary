# Auto Secretary – Builds und Updates veröffentlichen

Der Workflow verwendet die drei Profile aus
[ADR-042](architecture/adr-042-persoenliches-android-zielprofil.md).
Dokumentation und reine Hosttests erzeugen keinen Release. Vollständige Änderungen benötigen
Hostverträge einschließlich Goldens, Lint, Builds, Paketidentität/-größe und eine vollständige
native Android-17-Suite mit Animationen. CI-/Freigabeänderungen sind selbst vollständig und
releasewirksam. Main kann ausschließlich identische, profil-/policygleiche und vollständig
grüne PR-Nachweise mit gleicher Soak-Entscheidung übernehmen. Jeder Produktrelease prüft das signierte In-place-Upgrade von
0.2.226 und vom letzten veröffentlichten Offline-Release. Sind beide Quellen identisch,
genügt ein Lauf.

Die native Interaktionssuite läuft auf dem Software-Renderer mit 30 Hz. Damit bleibt bei
dauerhaft animiertem Hintergrund Zeit zwischen Frames für die Leerlaufabfragen von
ActivityScenario. Die drei Animationsskalen bleiben auf 1,0. Der separate Gesten-Soak
und die signierten Upgradeprüfungen behalten ihren bisherigen Bildtakt.

## Dauerhafter Signaturschlüssel

Das Repository verwendet diese Actions-Secrets:

| Secret | Inhalt |
| --- | --- |
| `KEYSTORE_BASE64` | Base64-kodierter Produktions-Keystore |
| `KEYSTORE_PASSWORD` | Keystore-Passwort |
| `KEYSTORE_ALIAS` | Schlüsselalias; Übergangsfallback `release` |
| `KEY_PASSWORD` | separates Schlüsselpasswort; Übergangsfallback `KEYSTORE_PASSWORD` |

Alias und Passwörter sind unabhängig; die Fallbacks erhalten lediglich die bestehende
Secretkonfiguration. Die Pipeline akzeptiert nur den in `release/release.properties`
festgehaltenen Zertifikat-Fingerprint. App-ID und Signaturkontinuität dürfen nach der ersten
Installation nicht unkontrolliert geändert werden, sonst kann Android spätere APKs nicht als
Update installieren. Backup, Restore, Kompromittierung und die noch nicht aktivierte
Signing-Lineage-Strategie beschreibt das
[Signing- und Recovery-Runbook](signing-and-recovery.md).

[`verify_apk.py`](../scripts/release/verify_apk.py) führt die APK-Identitätsprüfung
mit `apksigner` und `aapt` aus. Paketjob und Upgradejob prüfen ihre tatsächlichen
Dateien jeweils erneut gegen die Erwartungen aus Releaseplan beziehungsweise Fixture.
Der Prüfer bündelt Werkzeugaufrufe und Auswertung; Metadaten-, Byte-, Run- und
Manifestbindung bleiben eigene Prüfungen. Die
[ausführbaren Tests](../scripts/release/test_verify_apk.py) prüfen auch Werkzeugfehler
und abweichende Identitäten.

## Abschlusszustände einer Änderung

Die zwei automatisiert belegbaren Zustände werden bewusst getrennt gemeldet:

- **Implementiert:** Der beabsichtigte Code- und Dokumentationsstand ist committed, der Pull
  Request hat alle vorgeschriebenen Prüfungen bestanden, wurde per Squash nach `main` übernommen
  und der anwendbare Main-Workflow für den exakten Squash-Stand ist grün. Dieser Zustand allein
  beweist bei einer nicht produktwirksamen Änderung bewusst keine neue App-Version.
- **Veröffentlicht:** Der Workflow für den exakten `main`-Commit ist vollständig grün. Tag,
  Release-Metadaten und `AutoSecretary.apk` sind stabil veröffentlicht und zeigen nachweislich auf
  diesen Commit. Produktionsupgrade, Packaging, Signatur-, Hash-, Paket-, Versions- und
  Trust-Prüfungen wurden auf genau diesem Artefakt ausgeführt.

Für UI-relevante Änderungen gelten die im Prüfprofil festgelegten Instrumentierungs-, Golden-,
Accessibility- und Interaktionsnachweise; Upgrade- und Updater-Verträge bleiben erhalten. Es gibt
keinen zusätzlichen manuellen Freigabeschritt nach einer vollständig grünen Veröffentlichung.

## Automatischer Ablauf

1. Eine Änderung wird auf einem Themenbranch committed. Der getestete Scope-Classifier entscheidet
   anhand des tatsächlichen Git-Status über Profil und Releasebedarf. Unbekannte, strukturelle
   oder gemischte Änderungen werden konservativ behandelt.
2. Der stabile Check `pull-request-gate` fasst alle für den Pull Request anwendbaren Prüfungen
   zusammen. Das Ruleset von `main` verlangt diesen aktuellen grünen Check und einen Squash-Merge.
   Instrumentierungsfehler laden je API Screenshot, UI-Hierarchie, Logcat und Input-/Displaydaten
   hoch; der ursprüngliche Test-Exitcode bleibt dabei maßgeblich.
3. Der Merge-Commit auf `main` wird erneut klassifiziert. Nur eine produktionswirksame Änderung
   darf Packaging, Upgrade und Publish starten; reine Hosttests und Dokumentation
   veröffentlichen keine App-Version. Upgrade-Probe, Build und Freigabelogik sind releasewirksam.
4. `scripts/release/release_tool.py` schreibt die letzte veröffentlichte Produktversion um genau
   eins fort. Workflownummern beeinflussen die sichtbare Version nicht; ein fehlgeschlagener Lauf
   kann deshalb keine Versionsnummer überspringen.
5. Der Paketjob bindet die unterstützte Mindestversion aus `release/upgrade-baseline.json`
   und den jüngsten stabilen Offline-Release. Die Mindestversion ist 0.2.226, Schema 36.
   Tag, Commit, Metadaten-/APK-Hash und Produktionsidentität werden vor dem Build geprüft.
   Der Paketjob liest den höchsten Room-Schemaexport aus dem gebundenen Git-Commit der
   Quell-APK und aus dem Checkout des Kandidaten. Bei beiden müssen Versionsnummer im
   Dateinamen und Datenbankversion im Export übereinstimmen. Das funktioniert auch mit
   dem vollständigen Exportverlauf der Mindestversion und den veröffentlichten v1-Metadaten.
   Bei zwei unterschiedlichen Versionen bekommt jede Quelle eine eigene Fixture. Die Pipeline
   signiert die Kandidaten-APK einmal. APK, Releaseplan und Metadaten bilden das Kandidatenartefakt;
   die signierte Test-APK, gebundenen Quellen und Fixtures bilden das getrennte Upgrade-Artefakt
   desselben Paketierungsversuchs.
6. Vor dem Upgrade vom jüngsten Produktrelease öffnet der signierte Helper den Chat der frisch
   installierten Kandidaten-APK auf dem API-37-x86_64-Emulator. Ein Erstellauftrag muss die
   passende Aufgabenkarte mit Bestätigung zeigen. Damit durchläuft der Test Modellextraktion,
   JNI und Inferenz im minifizierten Produkt. Die Prüfung aller vier ABI-Bibliotheken erfolgt
   am APK-Inhalt. Anschließend werden Helper und Kandidat vom Emulator entfernt.
   Upgrade lädt beide Artefakte anhand ihrer IDs, prüft die Bindung an den Paketierungsversuch
   und vergleicht die externe Fixture bytegleich mit dem Asset der signierten Test-APK.
   Ein isolierter API-37-Emulator führt je Quelle ein signiertes In-place-Upgrade durch.
   Die Freigabe benötigt weiterhin alle ausgewählten Quellergebnisse.
   Der Test prüft Aufgaben, Today-Platzierung, Ablaufhistorie, Schritt- und Wiederholungswerte,
   Timer, Buchungen, Assistentenverlauf samt offenem Vorschlag, Schreibbelege, Einstellungen
   und bestehende Recovery-Einträge. Am Planungstag müssen eine auf morgen zurückgestellte
   Aufgabe und ein wartender Waschgang mit belegter Maschine das Upgrade überstehen.
   Am Folgetag öffnet der Emulator den Kandidaten erneut. Die Maschine wird frei, die beiden
   Folgeschritte erhalten eigene Angebote und die Widgetaktion erledigt die zurückgestellte
   Ausführung. Ein weiterer Prozessstart mit wiederholter Widgetaktion prüft dieselben
   Angebots- und Buchungs-IDs. `current_upgrade_clock.py` stellt die ursprüngliche Uhr wieder her. Der Diagnosezugang wird
   mit dem produktionssignierten Helper vor und nach dem Upgrade geprüft. Jede ausgewählte
   Quelle muss erfolgreich sein, bevor Publish laufen kann. Die Quell- und Ziel-APK besitzen
   denselben Paketnamen und Signaturschlüssel, der Versionscode steigt zwingend.
7. Publish lädt ausschließlich das Kandidatenartefakt, nachdem alle ausgewählten Upgrades
   erfolgreich sind. Ein neuer oder nach einem Fehler wiederaufgenommener Draft erhält genau
   `AutoSecretary.apk` und `release-metadata.json`; vorhandene Assets werden kontrolliert ersetzt.
8. GitHub lädt beide Dateien zur Gegenprüfung erneut herunter, vergleicht die APK byteweise mit
   dem getesteten Kandidaten und veröffentlicht erst danach. Der höchste Build wird als „Latest“
   markiert.

Policy 5 behält die verbindliche Soak-Bindung aus Policy 4 bei und verlangt unabhängige
Runner-Discovery für die reguläre Vollsuite. Die Quellinventur liefert nur das exakte
Methodensoll, nicht den Ausführungsfilter. Alle regulären JUnit-Methoden gehören zur
Vollsuite; sie benötigt keine Klassenausschlüsse. Die signierten Upgrade-Prüfungen
laufen ausschließlich über UpgradeProbeInstrumentation. In jeder der fünf Soak-Wiederholungen
wird die Zielklasse als Klasse selektiert und ihr vollständiges Methodensoll separat mit
frischem XML abgeglichen. Zusätzliche, fehlende, doppelte, übersprungene oder rote Methoden
blockieren den Pflichtnachweis. Bewusst partielle direkte Diagnoseaufrufe behalten ihre
Teilsemantik. Nachweise der Policy 4 oder älter sind nicht wiederverwendbar. Der Scope-Classifier
entscheidet für Änderungen am testinternen Touch-Treiber, Soak-Runner oder Soak-Workflow
(auch alte Rename-/Copy-Pfade) sowie Vollprüfung ohne Diff-Evidenz, ob Verify zusätzlich
den gemeinsamen Soak-Workflow aufruft. Die isolierte Gestensuite läuft nach jeweils sauberer
Deinstallation fünfmal auf API 37 mit Animationen, ohne automatische Retries. Fehlende oder
nicht erfolgreiche Pflichtläufe blockieren das Instrumentierungs- und damit das PR-/Release-Gate.
Main übernimmt den Nachweis nur aus einem vollständig grünen Verify-PR mit identischem Tree,
Policy und Soak-Entscheidung; sonst führt Main die ausgewählten Prüfungen erneut aus.
Die Nachweisauswahl prüft zuerst den eindeutig zugehörigen gemergten PR und dessen Tree,
dann den neuesten passenden Verify-Lauf. Nur dessen aktuelle Jobnachweise werden geladen.
Ein neuerer roter oder unvollständiger Lauf sperrt ältere grüne Nachweise; ein nicht mehr
benötigter alter Jobabruf kann die Wiederverwendung nicht verhindern. Fehlende oder
unvollständige benötigte API-Antworten führen weiterhin zur erneuten Main-Prüfung.
Das gilt auch bei mehr als 100 passenden Läufen: Die erste API-Seite genügt dann
nicht als vollständiger Nachweis für die Auswahl.
Gewöhnliche Änderungen starten keinen Soak. Der separate manuelle Diagnoseaufruf bleibt
verfügbar, ersetzt aber keinen Pflichtnachweis. Die lokale Vorprüfung ist kein Gerätenachweis.

Ein Fehler vor der abschließenden Prüfung veröffentlicht nichts. Ein Wiederanlauf verwendet einen
vorhandenen Draft, Tag und Assets desselben Commits weiter. Ein bereits veröffentlichter Commit
erzeugt kein Duplikat.

### Einen fehlgeschlagenen Releasejob wiederholen

**Übergang zur gemeinsamen Warteschlange ab [#578](https://github.com/ThonkTank/AI-Secretary/pull/578)**

Vor der Umstellung alle laufenden und wartenden `verify.yml`-Läufe auf `main`
prüfen und produktionswirksame Altstarts abschließen lassen. Ein Wiederanlauf
verwendet die ursprüngliche Workflowfassung. Ältere Fassungen mit einer Gruppe je SHA
laufen außerhalb der neuen Warteschlange und prüfen die Abstammung nicht. Solche
Releasejobs nach der Umstellung nicht erneut starten. Falls eine Veröffentlichung
noch aussteht, den aktuellen Stand von `main` über `workflow_dispatch` prüfen und
veröffentlichen. Die folgenden Wiederanlaufschritte gelten für die neue Fassung.

`package` veröffentlicht die zwei unveränderlichen Artefakt-IDs zusammen mit erzeugendem Lauf,
Paketierungsversuch, Commit und Kandidaten-APK-Hash als Joboutputs. Das Gate verlangt zwei
verschiedene gültige IDs aus demselben erfolgreichen Produzenten, den erwarteten Lauf und Commit
sowie einen gültigen erzeugenden Versuch. `current-upgrade` lädt beide IDs in getrennte
Verzeichnisse, `publish` nur die Kandidaten-ID. Nach dem Download muss die APK zum übergebenen
Hash passen. Upgrade vergleicht zusätzlich den Bindungsbeleg (Lauf, Versuch, Commit, Kandidaten-
und Probe-APK-Hash) mit dem Produzenten und der tatsächlichen Probe sowie die externe Fixture
mit dem eindeutigen internen Asset. Die bisherigen Paket-, Signatur-, Versions-, Quellen-
und Inhaltsprüfungen bleiben erforderlich.

- Scheitert ein Upgradejob, beispielsweise beim Emulatorstart, wiederhole diesen Job über
  **Re-run jobs** oder `gh run rerun --job JOB_ID`. GitHub wiederholt auch seine abhängigen
  Jobs. Erfolgreiche, nicht erneut gestartete Jobs behalten ihre Outputs. Der Verbraucher
  darf deshalb einen Kandidaten aus einem früheren Versuch desselben Laufs verwenden.
- Scheitert ausschließlich `publish`, wiederhole diesen Job. Die erfolgreiche Paketierung
  und die zu genau diesem Kandidaten gehörenden Upgradeergebnisse bleiben verwendbar.
- Wird `package` selbst erneut gestartet, entstehen zwei neue Artefakt-IDs und neue
  Kandidatenoutputs. Alle davon abhängigen Upgradejobs und die Veröffentlichung müssen
  erneut laufen. Beide Uploadnamen enthalten weiterhin die Versuchsnummer, um Namenskollisionen
  zwischen unveränderlichen Artefakten zu vermeiden.
- Beide Artefakte werden **zwei Tage** aufbewahrt. Fehlt ein vom Verbraucher benötigtes
  Artefakt oder ist es abgelaufen, muss ab `package` neu gestartet werden. Ein Verbraucher-Wiederanlauf verlängert die
  Aufbewahrung nicht. Es gibt keine Suche nach einem Ersatzkandidaten, keine Auswahl nur
  anhand des Commits und keine Wiederverwendung aus einem anderen Workflow-Lauf.

Seit #578 teilen sich neue Läufe von `verify.yml` auf `main` eine Warteschlange. So kann während
der Paketierung und der signierten Upgrades kein zweiter solcher Lauf dieselbe nächste
Version einplanen. Das gilt auch für manuelle Starts auf `main`. PRs laufen weiterhin
getrennt nach Commit. [GitHub Actions](https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-syntax#concurrency)
lässt mit `queue: max` bis zu 100 wartende Läufe zu. Die Einreihung richtet sich nach
dem Wartebeginn und kann von der Commit-Reihenfolge abweichen.

Vor Paketierung und Veröffentlichung prüft `release_tool.py plan --verify-history`
die vollständige Git-Historie. Der Commit der höchsten stabilen Produktionsversion
muss ein Vorfahr des Kandidaten sein. Beide Schritte verwenden dieselbe Quellauswahl
wie das signierte Upgrade. Der Planvergleich bindet zusätzlich Tag und Commit dieser
Quelle. Damit kann ein verspäteter älterer Stand keine höhere Version erhalten.
Bereits veröffentlichte Commits bleiben ohne erneute Veröffentlichung.

Bei abgelehnter Abstammung prüfe den im Fehler genannten Commit und das aktuelle
Produktions-Tag. Einen überholten Lauf nicht wiederholen. Für eine gewollte Rücknahme
eine neue Änderung auf aktuellem `main` durch den regulären PR-Prozess führen.
Fehlt die Git-Historie, zuerst den vollständigen Checkout wiederherstellen.

Der aktuelle Releaseplan wird vor der Veröffentlichung weiterhin erneut geprüft. Passt er
inzwischen nicht mehr zum Kandidaten, muss neu paketiert und geprüft werden. Ein Wiederanlauf
verwendet den ursprünglichen Workflow- und Quellstand. Neue Läufe verwenden ausschließlich
getrennte Artefakte; es gibt keinen Fallback auf die frühere gemeinsame Ablage.

Die [GitHub-Regeln für Wiederanläufe](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/re-run-workflows-and-jobs)
beschreiben den Erhalt der Joboutputs und das erneute Ausführen abhängiger Jobs.

Das Schemaexport-Verzeichnis beginnt bei Schema 36. Eine neue Schemaänderung benötigt einen
expliziten, datenerhaltenden Room-Migrationspfad ab dieser Basis. Die Release-Basis bleibt
unabhängig vom jüngsten Release festgebunden. Eine Anhebung erfordert eine bewusste Änderung
an `release/release.properties` und `release/upgrade-baseline.json` mit den nachgeprüften
Identitäten.

### Datenerhalt bei einem Schemawechsel

Das [Upgrade-Szenario](../release/current-smoke/scenario.json) beschreibt den Ausgangsbestand
und die unabhängig festgelegten Sollwerte nach dem Neustart. Der
[Generator](../scripts/release/upgrade_scenario.py) passt nur den Ausgangsbestand an das
Quellschema an. Schema 36 nutzt eigene Buchungszuordnungen, 36 und 37 enthalten Lücken
in der Schrittreihenfolge und bis einschließlich 38 fehlt die Boot-ID. Die Quellen eines
Paketierungsversuchs teilen sich denselben UTC-Planungstag.

Bei einer neuen Room-Version den Schemaexport ergänzen, die Migration in
[DatabaseFactory](../app/src/main/java/de/thonktank/autosecretary/data/local/DatabaseFactory.java)
registrieren und das Szenario auf den neuen Stand bringen. Im Generator die unterstützten
Quellschemata erweitern und die bisherigen physischen Zeilen erhalten. Ein unbekanntes
Schema oder ein abweichender Zielstand bricht die Vorbereitung ab.

Die Python-Tests prüfen die Ausgangszeilen gegen die exportierten SQLite-Tabellen.
Gradle erzeugt aus demselben Szenario die Eingaben für den
[Room-Test](../app/src/test/java/de/thonktank/autosecretary/CurrentUpgradeSmokeRoomTest.java).
Er öffnet jede ältere Datenbank über die Migrationskette der App und prüft beim Start,
nach erneutem Öffnen und am Folgetag die gespeicherten Daten und fälligen Aktionen.

```bash
python3 -m unittest discover -s scripts/release -p 'test_current_upgrade_smoke.py'
./gradlew :app:testInstrumentationUnitTest --tests '*CurrentUpgradeSmokeRoomTest'
```

## Releasewerkzeug lokal prüfen

Die versionierte Python-Implementierung ist die gemeinsame Vertragslogik für lokale Prüfungen und
GitHub Actions. Sie benötigt nur Python aus der Standardbibliothek:

```bash
python3 -m unittest discover -s scripts/release -p 'test_*.py' -v
python3 scripts/release/release_tool.py --help
```

Das Werkzeug validiert `release/release.properties`, plant neue oder wiederaufzunehmende Releases,
erzeugt und prüft Metadaten, wählt den vorherigen stabilen Build und validiert bereits vorhandene
Git-Tags. GitHub-spezifische Zugriffe bleiben bewusst im Workflow; die fachlichen Entscheidungen
liegen im lokal testbaren Werkzeug.

## Update in der App

Die App prüft höchstens einmal täglich nach dem Start und jederzeit manuell unter
**Optionen → Updates**. Ein Download wird vor der Installation auf Größe, SHA-256, Paketname,
Versionscode und dieselbe Android-Signatur wie die installierte App geprüft. Anschließend öffnet
die App den Android-Systeminstaller; dessen Bestätigung kann und soll nicht umgangen werden.

Releasefeed, Metadaten, APK und jeder Redirect-Hop müssen HTTPS und einer exakten GitHub-
Host-Allowlist entsprechen. Antworten sind größenbegrenzt; Timeouts, Rate-Limits und temporäre
Serverfehler werden höchstens dreimal mit kurzem exponentiellem Backoff versucht. Ein Abbruch
beendet den Transfer typisiert. Die APK bleibt bis zum erfolgreichen Hash-, Paket-, Versions-,
Commit- und Signaturnachweis eine temporäre Datei und wird erst dann atomisch als installierbar
finalisiert. Eine unbekannte Quelle oder eine nicht vollständig verifizierte APK erreicht den
Android-Systeminstaller nicht.

Diese Remote-Prüfungen sind ausschließlich in Produktions-/Release-Builds aktiv. Debug-Builds
verwenden eine explizite netzwerkfreie Development-Konfiguration; die manuelle Schaltfläche kann
dort deshalb weder GitHub noch einen anderen echten Updateendpunkt kontaktieren.

Beim ersten Wechsel von einem lokal oder durch CI debug-signierten Build muss dieser Build
einmalig deinstalliert werden. Ab der Installation des ersten Produktions-Releases bleiben lokale
Aufgaben bei allen folgenden Updates erhalten.

## Release lokal prüfen

Der lokale Quality-Gate bleibt:

```bash
./scripts/ci/check-changes.sh --all
```

Ein lokaler `assembleRelease` bleibt absichtlich unsigned. Ein signierter Build erfordert den
Produktionsschlüssel und `-PrequireReleaseSigning=true`; reguläre signierte Builds entstehen nur
in GitHub Actions.

## Offline-Assistent und bestehende Installationen

Das signierte Produkt trägt den Tag-Präfix `forest-offline-`. Die APK enthält die
unkomprimierten, per SHA-256 geprüften Qwen-Gewichte und die native CPU-Laufzeit für die
vier Android-ABIs. Das Gesamtlimit beträgt 768 MiB. Der Build prüft auch in der signierten Kandidaten-APK Modell, native
Bibliotheken und verbleibenden App-Anteil separat. Beim ersten Modellaufruf braucht Android
zusätzlich rund 639 MB privaten Speicher für die per mmap geladene Modelldatei.

Die unterstützte Ausgangsversion 0.2.226 enthält den Offline-Updater. Er folgt dem Kanal
`forest-offline-`. Der Paketjob prüft den zuletzt veröffentlichten Stand zusätzlich zur
festgelegten Mindestversion.
