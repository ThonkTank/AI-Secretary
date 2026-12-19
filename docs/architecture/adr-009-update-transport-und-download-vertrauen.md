# ADR-009: Vertrauensgrenze für Update-Transport und Download

- Status: angenommen
- Datum: 2026-08-16

## Kontext

Ein Update ist ausführbarer Code. HTTPS allein reicht deshalb nicht als Freigabekriterium:
automatische Redirects könnten einen Download auf einen nicht vorgesehenen Host umlenken,
unbegrenzte Antworten Speicher oder Datenträger füllen und vorübergehende Serverfehler einen
Release unnötig unbenutzbar machen. Unvollständige Dateien dürfen außerdem nie den
Android-Installer erreichen.

## Entscheidung

Der produktive Updatekanal verwendet eine explizite, exakt vergleichende HTTPS-Allowlist für
`api.github.com`, `github.com` sowie die derzeit von GitHub verwendeten Asset-Hosts
`release-assets.githubusercontent.com`, `objects.githubusercontent.com` und
`github-releases.githubusercontent.com`. Subdomain-Suffixe, Host-Lookalikes, Userinfo und andere
Ports als der implizite oder explizite HTTPS-Port 443 werden abgewiesen. Sowohl das Repository
als auch der HTTP-Transport prüfen die URLs. Der Transport folgt höchstens fünf Redirects
manuell und prüft jeden einzelnen Ziel-Hop erneut.

Verbindungen besitzen 10 Sekunden Connect- und 30 Sekunden Read-Timeout. Netzwerkfehler,
Timeouts, HTTP 429, ein durch `X-RateLimit-Remaining: 0` bestätigtes GitHub-403 und HTTP 5xx
werden höchstens dreimal mit exponentiellem Backoff von 250 und 500 Millisekunden versucht.
Andere HTTP-Fehler werden sofort typisiert zurückgegeben. Ein gesetztes Interrupt-Flag wird vor
jedem Request und während des Kopierens als `CANCELLED` behandelt; ein unterbrochener Backoff
stellt das Flag wieder her.

Releasefeed, Metadaten und APK haben getrennte Obergrenzen. Deklarierte und tatsächlich
gelesene Größen werden geprüft; die APK muss zusätzlich exakt der in den Release-Metadaten
angegebenen Größe entsprechen. Das anwendungsweit vorhandene Repository serialisiert Download,
Wiederverwendung, Restore-Verifikation und Dateibereinigung; Releasechecks bleiben unabhängig.
Die Datei entsteht als eigene `.partial` im privaten Cache und wird erst nach Längen-, SHA-256-,
Paket-ID-, Versions- und APK-Signaturprüfung per `ATOMIC_MOVE` ohne Ersetzen finalisiert.
Die Release-Commit-Bindung wird beim Check geprüft. Der fertige Name bindet Version, APK-Hash
und einen Fingerabdruck des vollständigen Releasevertrags einschließlich APK-URI. Widersprüche
derselben stabilen Version werden abgelehnt; übereinstimmende Kandidaten werden nach erneuter
Prüfung ohne HTTP wiederverwendet. Bei nachweislich falscher Länge oder SHA-256 eines bereits
gebundenen Kandidaten wird dieselbe Releaseidentität nach erneuter Vertrauensprüfung auf einem
noch freien, zusätzlich nummerierten Pfad finalisiert. Der beschädigte Pfad bleibt unverändert;
auch nummerierte Pfade bleiben an denselben vollständigen Vertrag gebunden und werden bei
Restore sowie Wiederverwendung identisch geprüft. Andere Identitäten derselben Version
bleiben unzulässig; Lese-/Pfad- oder Signaturfehler werden nicht als Freigabe umgedeutet.

Unter derselben Grenze werden nur eigene verwaiste temporäre Dateien und nach installierter
Version obsolete Kandidaten entfernt. Hostbestätigung, Ownerende oder neuer Download geben
noch installierbare Pfade nicht frei. Der real nutzbare Cacheplatz muss vor neuem Download
mindestens der deklarierten APK-Größe entsprechen; Knappheit oder Fehler beim Schreiben/
Finalisieren ergeben einen typisierten Fehler, ohne frühere Kandidaten zu löschen. Android darf
den Cache weiterhin räumen. Ein restaurierter Pfad ist kein Nachweis: Der Repository-Eingang
`revalidate` prüft Pfad, Vertrag, Länge, Hash, Paket, Version und Signer erneut. Ein Restore verlangt auch bei
vorhandener gebundener Kopie die intakte referenzierte Datei. Für einen alten Versionspfad
`update-V.apk` gilt der vollständige Vertrag des gespeicherten Auftrags oder des aktuellen
Checks. Nur dieser Vertrag wird gebunden. Frühere Metadaten lassen sich nicht rekonstruieren.

Fehlt eine gültige gebundene Ausgabe, wird eine passende Altdatei unter derselben Sperre
offline über eine eigene `.partial` kopiert, erneut geprüft und atomar gebunden. Dafür muss
zusätzlich Platz für eine APK verfügbar sein. Alte Datei und URI bleiben unverändert.
Eine abweichende Länge oder Prüfsumme der Altdatei erlaubt einen erneuten HTTP-Download
nur bei bereits vorhandener Bindung derselben Identität. Restore lädt nie nach. Nur ein
`VerifiedUpdate` mit gebundenem Pfad erreicht den Installer-Port.

## Konsequenzen

Ein unzulässiger Host oder eine nicht vollständig verifizierte APK kann den Android-Installer
nicht erreichen. Temporäre, übergroße oder unvollständige Downloads werden nicht als fertige
Datei sichtbar. Vorübergehende GitHub- und Netzwerkfehler sind tolerierbar, ohne unbeschränkte
Last oder Wartezeit zu erzeugen.

Die Hostliste ist bewusst operativ streng: Ändert GitHub seine Asset-Infrastruktur, ist eine
geprüfte Codeänderung mit Tests und neuem Release erforderlich. Die Lösung verwendet den
Android-System-Truststore und die unabhängige APK-/Metadatenprüfung, aber kein Certificate
Pinning und kein separates TUF-ähnliches Update-Root-of-Trust. Diese verbleibende Abhängigkeit
ist akzeptiert, solange Releases weiterhin durch den dauerhaften Android-Signaturschlüssel und
den im Repository fixierten Zertifikat-Fingerprint abgesichert werden.
