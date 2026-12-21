# Repository-Regel

[Einstieg nach Aufgabe](docs/architecture/architecture-map.md#einstieg-nach-aufgabe) statt pauschaler ADR-Lektüre.

Jede Implementierungsphase wird auf einem eigenen Themenbranch entwickelt und committed. Der
Branch wird als Pull Request gegen `main` geprüft. Erst wenn alle erforderlichen Checks grün sind,
wird er per Squash-Merge nach `main` übernommen; der gemergte Stand auf dem Remote-Branch `main`
ist der Abschluss der Phase.

Direkte Pushes auf `main` sind nur für dokumentierte Notfälle zulässig. Der Grund, die vorherigen
Prüfungen und die nachgelagerte Verifikation müssen dann im Commit beziehungsweise in der
zugehörigen Betriebsdokumentation nachvollziehbar sein. Ein fehlgeschlagener regulärer Check ist
kein Notfallgrund.

## Ressourcen bei lokaler Agentenarbeit

- Nutze für Android-Builds, vollständige Tests und Emulatoren standardmäßig die
  GitHub-Actions-Prüfungen des PRs. Prüfe deren Ergebnis für den aktuellen Commit.
  Ein zusätzlicher lokaler Volllauf ist für den Merge nicht erforderlich.
- Wenn ein gezielter lokaler Gradle-Lauf nötig ist, prüfe vorher den freien Platz auf
  den Dateisystemen des Worktrees und des Gradle-Caches. Bei weniger als 24 GiB
  freiem Platz verwende CI. Starte nur einen Lauf gleichzeitig und begrenze ihn
  mit `--max-workers=2 --no-daemon`. Ein temporäres RAM-Dateisystem wie `/tmp`
  eignet sich nicht als Ausweichort für APKs oder Modellkopien.
- Entferne nach Abschluss aus deinem eigenen temporären Worktree die selbst
  erzeugten Build-Zwischenstände, Modellkopien und nicht mehr benötigten Test-APKs.
  Prüfe die Pfade vorher. Bewahre angeforderte Artefakte, Nachweise, Signierschlüssel,
  Nutzerdateien und fremde Änderungen. Gemeinsame Caches bleiben erhalten.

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
