# Repository-Regel

Für Änderungen gezielt den [Einstieg nach Aufgabe](docs/architecture/architecture-map.md#einstieg-nach-aufgabe) nutzen: Ist-Owner/Featurepfad, Soll und aktives Arbeitsissue oder Produkt-/Prüf-/Releasevertrag. Keine pauschale ADR-Lektüre.

Jede Implementierungsphase wird auf einem eigenen Themenbranch entwickelt und committed. Der
Branch wird als Pull Request gegen `main` geprüft. Erst wenn alle erforderlichen Checks grün sind,
wird er per Squash-Merge nach `main` übernommen; der gemergte Stand auf dem Remote-Branch `main`
ist der Abschluss der Phase.

Direkte Pushes auf `main` sind nur für dokumentierte Notfälle zulässig. Der Grund, die vorherigen
Prüfungen und die nachgelagerte Verifikation müssen dann im Commit beziehungsweise in der
zugehörigen Betriebsdokumentation nachvollziehbar sein. Ein fehlgeschlagener regulärer Check ist
kein Notfallgrund.

## Wenn der lokale Git-Zugriff ausfällt

Für eine vollständige Textsuche oder einen Room-Build auf GitHub einen Branch
`diagnostics/inspect/<Ziel-SHA>/<Begriffe>` vom aktuellen, vertrauenswürdigen
`main` mit dem Inspect-Workflow anlegen. Nur eigene geprüfte Repository-Commits
als Ziel verwenden, da deren Gradle-Code ausgeführt wird. Ziel-SHA vollständig
(40 Kleinbuchstaben/Hexziffern), Suchbegriffe durch Komma trennen (Buchstaben
A–Z, Ziffern, Unterstrich, z. B. `RewardBooking,reward_assignment`). Keine
vertraulichen Daten in Branchnamen. Identische Anfragen über den vorhandenen
Lauf wiederholen. Den Push-Lauf am **Workflow-Commit** über Branch und
protokollierte Ziel-SHA zuordnen.

Der Job sucht vor dem Build ohne Beachtung der Großschreibung in allen
versionierten Textdateien. Fundstellen stehen im Joblog, Trefferzeilen und
Schema-JSONs nach dem Debug-Build sieben Tage im Artefakt. Bei Buildfehlern
sind vorhandene JSONs kein Exportnachweis. Neue Schemafassung, Inhalt und
Migration gesondert prüfen. Indirekte Aufrufer anhand der Treffer nachverfolgen.
Die Diagnose ersetzt weder PR-Gate noch Review. Bei einem vor Testbeginn
belegten temporären Downloadfehler nur fehlgeschlagene Jobs am unveränderten
Stand erneut starten und Ergebnis prüfen.
