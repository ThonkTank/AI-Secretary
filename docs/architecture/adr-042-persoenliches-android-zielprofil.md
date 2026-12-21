# ADR-042: Persönliches Android-Zielprofil und vereinfachte Verifikation

Datum: 07.12.2026 · Umsetzung in #486 / PR #490. Ersetzt die Prüfauswahl der Policy 2 aus ADR-037; der signierte Update- und Datenvertrag bleibt bestehen.

## Entscheidung

Die App wird für ein persönliches Nutzungsprofil (Pixel 8, Android 17 / API 37) gepflegt.
Nicht genutzte Android-Versionen sind keine regulären Abnahmedimensionen. Der
API-35-Robolectric-Host ist eine JVM-Sandbox, kein Supportversprechen. minSdk 26,
targetSdk 35 und compileSdk 37 bleiben in dieser Phase unverändert. Historische App- und
Room-Migrationen, Produktionssignatur und ARM64-Bibliotheken bleiben erhalten.

Policy 3 unterscheidet nur docs, host und full. Zwei große parallele CI-Jobs genügen:
quality-host führt alle Hostverträge und Goldens einmal aus; quality-android baut und prüft
alle vorgesehenen APKs und verwendet denselben Workspace für eine vollständige API-37.0-Suite
mit Animationen. Identität und SHA-256 des isolierten APK-Paars werden vor und nach dem
Gerätetest geprüft. Der bisherige Übergabepfad für native Bibliotheken zwischen Jobs entfällt.
Ein gemeinsamer check-changes.sh-Einstieg ersetzt die fünf separaten Quality-Wrapper.

Die native JUnit-Suite verlangt die exakte aus den Quellen abgeleitete Methodenmenge ohne
unerwartete Skips, fehlende oder zusätzliche Ergebnisse. Diagnose-Lifecycle und Fehlerartefakte
bleiben aktiv. Policy-2-Nachweise dürfen nicht wiederverwendet werden. Die fünfmal wiederholte Gestensuite läuft auf derselben Ziel-API und startet nur bei Änderungen
am Touch-Treiber oder dem Soak-Runner automatisch im PR; ansonsten bleibt sie optional manuell.
Für geänderte Touch-Treiber ist ihr Nachweis gemäß Release-Anleitung erforderlich.

Präzisierung #506 (Policy 4): Die bedingte Pflicht für Treiber-, Runner- und Workflowänderungen
liegt im Scope-Classifier und im verbindlichen Verify-Gate einschließlich Main-Reuse;
die separate manuelle Diagnose ist optional. Siehe [Releasevertrag](../releasing.md).

Präzisierung #510/#512 (Policy 5): Die reguläre Vollsuite nutzt unabhängige
AndroidJUnitRunner-Discovery ohne positiven Methodenfilter. Die konservative Quellinventur
liefert ausschließlich das Soll für den exakten JUnit-XML-Abgleich; zusätzliche, fehlende,
doppelte, übersprungene oder rote Methoden verhindern die Freigabe. Discoverbare
JUnit-Deklarationen außerhalb der erkannten Quellformen scheitern am Abgleich;
dies ist kein allgemeiner JUnit-Parser. Jeder Pflichtsoak-Versuch selektiert nur die
Zielklasse und prüft separat deren vollständige Methodensollmenge. Bewusst partielle
Direktaufrufe behalten ihre bisherige Semantik. Policy 4 ist nicht wiederverwendbar.
Der frühere zweiphasige JUnit-Upgradeadapter ist entfernt. Die reguläre Vollsuite
benötigt keine Negativselektion; der signierte Upgrade-Runner bleibt separat.

Die signierte Upgrade-Prüfung prüft weiterhin beide unterschiedlichen unterstützten
Quellinstallationen, den exakten signierten Kandidaten, die gebündelte Inferenz, Diagnose,
Persistenz und Folgetag-Recovery auf API 37.0. Der Übergangsrelease
[0.2.261](https://github.com/ThonkTank/AI-Secretary/releases/tag/forest-offline-1026101)
hat denselben signierten Kandidaten für beide Quellen auf beiden APIs erfolgreich geprüft
([Release-Lauf vom 8. Dezember 2026](https://github.com/ThonkTank/AI-Secretary/actions/runs/48061002958)).
Damit entfällt die befristete API-35-Release-Lane; alle ausgewählten Quellen bleiben auf
API 37.0 verpflichtend. Das betrifft weder die reguläre PR-Prüfung noch den JVM-Host.
Freigabegates und Produkt-ID bleiben unverändert. Kein Publish bei fehlendem Nachweis.

## Abnahme und Grenzen

Die Umstellung ist erst nach grüner vollständiger PR-Prüfung, aktuellem Main-Stand,
erforderlicher Gesten-Soak-Abnahme und erfolgreichem signierten Releaseweg abgeschlossen.
Die zwei CI-Jobs ersetzen neun bisherige schwere Prüfjobs; ihre Nettoersparnis wird anhand
vergleichbarer abgeschlossener Läufe gemessen. Die API-37.0-Canary-Emulatorumgebung ist
kein physischer Pixel-8-Nachweis. Die bisher getrennten API-37-Canary-Klassen sind nach
erfolgreichem Nachweis ihrer Verträge durch die gemeinsamen nativen Suites abgelöst.
Keine Abschwächung der Persistenz- und Freigabeprüfungen.
