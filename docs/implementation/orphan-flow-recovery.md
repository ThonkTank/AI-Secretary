# Recovery-Archiv in bestehenden Installationen

Die Room-Tabelle `migration_recovery` bewahrt Datensätze, die frühere Updates beim Reparieren fehlender Elternzeilen gesichert haben. Solche Einträge können auch in der unterstützten Installation mit Schema 36 liegen. Ihre Identität besteht aus Quellschema, Quelltabelle und ursprünglicher Datensatz-ID. Das Feld `payload` enthält die ursprünglichen Spalten und Werte einschließlich ihrer SQLite-Typen. Löschungen an aktiven Aufgaben lassen diese unabhängigen Archiveinträge bestehen.

Der [Room-Adapter](../../app/src/main/java/de/thonktank/autosecretary/data/local/OrphanFlowRecovery.java) protokolliert beim Öffnen ausschließlich die Anzahl pro Quellschema und Tabelle. Für die aggregierte Diagnose gilt dieselbe Abfrage:

```sql
SELECT sourceSchema, sourceTable, COUNT(*)
FROM migration_recovery
GROUP BY sourceSchema, sourceTable;
```

Der [signierte Upgradetest](../releasing.md) prüft einen bereits vorhandenen Archiveintrag samt Inhalt. Das gezielte Untersuchen einer Installation beschreibt [ADR-038](../architecture/adr-038-frueher-diagnose-bootstrap.md). Die damaligen Reparaturschritte und Beobachtungen auf dem Pixel sind im [historischen Gerätebericht](https://github.com/ThonkTank/AI-Secretary/blob/7a677c7ee729de8b889d517699f1681bafc06604/docs/implementation/orphan-flow-recovery.md) erhalten.
