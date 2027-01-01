# AutoSecretary V2

Einstieg über [Stand](STATUS.md), [Planung](PLANNING.md) und [Verhaltensvertrag](TARGET.md). [Bestand](COMPONENTS.md) und [Prüfmethode](ANALYSIS.md) dokumentieren Phasen 0–5 auf den dort genannten Ständen. Vor Verwendung am aktuellen main prüfen. Frühere Entwürfe, Paketfolgen, Sperren und Roadmaps sind keine Vorgaben. Maßgeblich sind beobachtbares Verhalten, Produktzusagen und [Projektregeln](../../AGENTS.md). Alle Funktionen inklusive UI, Fehlerverhalten, lokaler Inferenz, Offlinebetrieb, Einstellungen, Daten, Neuinstallation, Upgrades und Gerätepflichten erhalten. Keine Features hinzufügen.

## Wiederaufnahme

1. AGENTS.md auf Remote-main lesen. Eigene PRs „AutoSecretary V2 …“ und Branches refactor/v2-* einschließlich laufender Checks mit main und dem letzten gesicherten Stand abgleichen. Bereits integrierte Arbeit verifizieren. Bei bestätigtem Abschluss über AutoSecretary V2 FINAL nur diese Automation pausieren.
2. Ausschließlich eigene V2-PRs bearbeiten. Andere offene Arbeiten weder übernehmen noch abwarten. Bei neuem main betroffene Befunde aktualisieren, Konflikte am eigenen Branch lösen und erneut prüfen. Diese Grenzen an jeden Bearbeiter weitergeben.
3. Je Aufgabe und Gegenprüfung unabhängige frische Agenten ohne Verlauf einsetzen. Ohne Agenten getrennte frische Läufe nutzen. Nur die Koordination schreibt. Unabhängige Einheiten parallel bearbeiten, bei laufender CI weiterplanen. Den Stand samt nächstem Schritt vor Laufende am Remote sichern.
4. Bis zur unabhängigen Abnahme von Phase 9 ausschließlich Arbeitsunterlagen ändern. Auch dafür gelten Themenbranch, PR, Pflichtchecks und Verifikation gemäß [Umsetzung](IMPLEMENTATION.md). Keine manuellen Zwischenfreigaben.
