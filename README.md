# Auto Secretary

Eine kleine, private ADHS-Task-App für Android mit **jetzt**, **danach** und einem ruhigen Tagesblick.

## Was bereits funktioniert

- Einmalige und wiederkehrende Aufgaben in einem ruhigen Vollbild-Editor
- Tageszeiten Morgen, Mittag, Abend und Später
- Wiederholungen: täglich, alle N Tage und ausgewählte Wochentage, auch mehrmals täglich
- Fristen und Laufzeitgrenzen sowie Schritte mit Wochentagen, Mengen und Notizen
- Gemeinsame Aufgabenliste mit „Heute“ und „Alle“, Suche und Priorität. Über das Filtermenü öffnet sich die Verwaltung zum Bearbeiten und Ordnen.
- Der Assistent funktioniert ab Installation im Flugmodus. Sein Sprachmodell (Qwen3.5-0.8B, rund 639 MB) gehört zur APK. Beim ersten Modellaufruf legt die App eine private Modellkopie an. Eine direkte Frage nach den offenen Aufgaben heute beantwortet sie aus der Tagesansicht. Tageskontext, Aufgaben und Gespräch bleiben auf dem Gerät. Vorgeschlagene Aufgabenänderungen brauchen eine Bestätigung.
- Ist-Wiederholungen direkt erfassen und Schritte oder Schrittnotizen im Heute-Tab bearbeiten
- Sanftes Verschieben mit „Später“, XP-Stufen, Routinegefäßen und einer sichtbaren Kombo-Maserung
- Uhrzeitabhängiger Heute-Screen im Design „Tiefer Wald, goldener Sonnenaufgang“
- Vier responsive Homescreen-Widgetgrößen mit direkten Schritt- und Abschlussaktionen
- Rein lesende Einbindung aller sichtbaren Kalender über die Android-Kalenderfreigabe
- Optionen für automatische, helle oder dunkle Darstellung und einen geprüften GitHub-Updatekanal
- Das Widget zeigt fällige Aufgaben. Selbst gestartete Timer können ihr Ende per Benachrichtigung melden.
- Tägliche und manuelle Updateprüfung mit signiertem In-App-Download und Android-Installer

## Aufgaben im Assistenten planen

Schreibe frei oder füge eine Liste mit bis zu 100.000 Zeichen ein. Ein Vorschlag kann bis zu 100 Aufgaben umfassen. Absätze helfen bei langen Listen. Eine feste Schreibweise brauchst du nicht.

> Ich möchte montags und donnerstags morgens 30 Minuten trainieren. Zuerst 5 Minuten aufwärmen, dann 3 Sätze Kniebeugen mit je 10 Wiederholungen und 60 Sekunden Pause. Benenne außerdem Einkauf in Wocheneinkauf um.

Der Assistent zeigt die erkannten Angaben vor dem Speichern. Klappe einen Eintrag auf, vergleiche ihn mit deiner Nachricht und korrigiere ihn bei Bedarf im Aufgabeneditor. Du kannst im Chat antworten oder einzelne Änderungen abwählen. Das lokale Modell kann Angaben auslassen oder falsch zuordnen. Prüfe deshalb auch als bereit markierte Aufgaben.

Mögliche Duplikate erfordern eine Entscheidung. Löschungen sind einzeln auszuwählen. Mit „Bestätigen“ speicherst du alle ausgewählten Änderungen gemeinsam. Die Analyse lässt sich abbrechen. Eine schon vorhandene Vorschau bleibt dabei erhalten.

## Einstieg für Änderungen

Der [Einstieg nach Aufgabe](docs/architecture/architecture-map.md#einstieg-nach-aufgabe) führt zu Ist-Owner, Featurepfad, Soll, aktivem Arbeitsissue und verbindlichen Verträgen. Die [Änderungsrechte](docs/architecture/architecture-map.md#änderungsrechte-und-hintergrundarbeit) zeigen, wer einen gespeicherten Wert ändern darf.

Beantworte im Feature-PR die folgenden Fragen. Die [Architekturkarte mit Einstiegstests](docs/architecture/architecture-map.md#featurepfade) führt für jeden betroffenen Pfad zu Code und Verhaltenstest.

1. Wer besitzt die Fachregel oder den zu ändernden Zustand?
2. Über welchen bestehenden Lese- oder Schreibpfad erreicht die Änderung die Nutzerdaten?
3. Welcher Test würde ein falsches Ergebnis für die Nutzer erkennen?

Bei dauerhaften Schreibaufträgen gehört in den Feature-PR, was eine Wiederholung nach Prozessabbruch bewirkt.
Bei häufigen Lesezugriffen beschreibe, welche Arbeit bei gleichem sichtbarem Ergebnis mit dem Alter des Nutzerbestands wächst.
Belege die jeweils betroffene Zusage am tatsächlichen Einstieg. Implementierungsdetails und
Prüfzahlen bleiben beim Code und seinen Tests. Die Architekturkarte ändert sich nur bei neuen
Zuständigkeiten, Grenzen oder Einstiegen. Neue Produktzusagen bleiben im Fachvertrag dokumentiert.
Einmalige Messprogramme, Alternativenvergleiche und Befundberichte bleiben im PR; sie werden
nicht als weitere dauerhaft zu pflegende Prüfumgebung ins Repository aufgenommen.

- [Schrittregeln](docs/architecture/adr-025-mengenbasierte-schritt-rewards.md) für Mengen, XP und
  Tagesabschluss sowie [Speicherregeln für Schrittänderungen](docs/architecture/adr-040-schritte-direkt-bearbeiten.md#speichervertrag)
  für Vorlage, laufende Ausführung und vorhandenen Fortschritt.
- [Dialogzustand in Heute](docs/architecture/architecture-map.md#dialogzustand-in-heute) für
  Entwürfe, Wiederherstellung und Speichern.
- [Signierte Upgradepflicht](docs/architecture/adr-037-risikobasierte-verifikation-und-aktuelles-upgrade.md#wiederverwendung-und-veröffentlichung)
  für Produktreleases und [Release-Anleitung](docs/releasing.md).
- [Produktziele](docs/produktziele.md) und [Architekturindex](docs/architecture/README.md).

Die [gezielten Testbefehle für Mengenfortschritt und Schrittbearbeitung](docs/architecture/teststrategie.md#schrittregeln-prüfen)
prüfen XP-Korrekturen und schützen bereits erfasste Ausführungen.

Belege bei Änderungen an persistenten Daten das Verhalten mit vorhandenen Nutzerbeständen.
Prüfe bei Lifecycle- oder Bedienänderungen den betroffenen nativen Ablauf.

## Lokal testen

```bash
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

Der lokale Vorabcheck wählt dasselbe Risikoprofil wie CI und berücksichtigt unversionierte Dateien:

```bash
./scripts/ci/check-changes.sh            # gegen origin/main
./scripts/ci/check-changes.sh --all      # Vollprüfung erzwingen
```

Der gemeinsame Einstieg unterstützt `--profile docs`, `--profile host` und
`--profile full`. Hostprüfungen enthalten sämtliche JVM-/Robolectric- und Bildverträge.
Die lokale Vollprüfung umfasst außerdem Lint und Paketierung; echte Gerätetests laufen in CI.
Gezielte Tests bleiben direkt über Gradle `--tests` möglich.

CI führt bei Produktänderungen zwei unabhängige große Jobs aus: `quality-host` und
`quality-android` (Build, vollständige Android-17-Suite mit Animationen, Diagnostik).
Die stabilen Aggregate verlangen alle ausgewählten Nachweise. Details:
[ADR-042](docs/architecture/adr-042-persoenliches-android-zielprofil.md).
Reguläre Gerätetests installieren die sichtbar benannte App „Auto Secretary Test“ unter
`de.thonktank.autosecretary.test`; nur der signierte Upgrade-Probe-Pfad verwendet die echte
Produktions-ID. Die Mindestversion des APK-Formats bleibt unverändert; ältere Betriebssysteme
sind keine verpflichtenden Testplattformen.

Deterministische Zustände für Layout Inspector und Preview-Werkzeuge liegen im Debug-Build
unter `DebugPreviewFixtures`. Für den normalen Aufgabeneditor prüft Robolectric zehn Wizard-
und drei Nacht- oder Kompaktansichten; kompakte Titel- und Rhythmusbedienung werden strukturell
geprüft. Für Today sichern repräsentative Phone-Goldens die Gestaltung; leere und teilgefüllte
XP-Gefäße sowie verbleibende Abendinhalte werden zusätzlich am tatsächlichen Host geprüft.
Die reguläre Geräteprüfung verwendet API 37.0 mit aktivierten Animationen.

Releasewirksame Änderungen werden nach ihrem grünen Main- und signierten Upgrade-Gate
automatisch als installierbarer Build veröffentlicht. Beim
ersten Wechsel von einem Debug-Build ist wegen der dauerhaft anderen Signatur eine einmalige
Neuinstallation nötig; danach bleiben Aufgaben bei Updates erhalten.
