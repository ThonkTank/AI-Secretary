# ADR-005: Release- und Updatevertrag

Angenommen am 15. August 2026. Der Kanal für die Offline-APK und die unterstützte Installation wurden am 30. November 2026 aktualisiert.

## Identität und Vertrauensgrenze

AutoSecretary wird als signierte APK über GitHub Releases verteilt. Derselbe Paketname und dasselbe Zertifikat ermöglichen ein In-place-Update. Die Version des Kandidaten muss höher sein. Das Releasewerkzeug und der Android-Build beziehen Paket, Tag-Präfix, Assetnamen und erwarteten Zertifikat-Fingerprint aus [release.properties](../../release/release.properties).

Ein stabiler Release bindet den gebauten Commit, die APK und die Metadaten. Vor der Übergabe an den Android-Systeminstaller prüft die App Paket, Version, Signatur, Größe und SHA-256. Der Nutzer bestätigt die Installation. [Update-Vertrauensgrenze](adr-009-update-transport-und-download-vertrauen.md)

## Prüfung und Veröffentlichung

Die Pipeline baut den signierten Kandidaten einmal. Die Upgradeprüfung bindet die unterstützte persönliche Installation und das zuletzt veröffentlichte Produkt. Stimmen beide Quellen überein, genügt ein Lauf. Veröffentlicht wird die geprüfte APK nach dem Bytevergleich. Dokumentänderungen und Hosttests folgen der [risikobasierten Prüfauswahl](adr-037-risikobasierte-verifikation-und-aktuelles-upgrade.md).

Die [Release-Anleitung](../releasing.md) beschreibt Nummerierung, Draft-Wiederaufnahme, Quellenprüfung und Veröffentlichung. Schlüsselwiederherstellung und Rotation stehen im [Signing-Runbook](../signing-and-recovery.md).
