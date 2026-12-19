package de.thonktank.autosecretary.agent;

/** Only the local model sees this schema. References are titles, never storage IDs or write commands. */
final class FormPrompt {
    static final String GRAMMAR = """
            root ::= "[" ws entry ("," ws entry)* ws "]"
            entry ::= "{" ws (task | step | other) ws "}"
            task ::= ("\\"neu\\"" | "\\"ändern\\"" | "\\"löschen\\"" | "\\"Entwurf\\"") pair ("," ws taskfield pair)*
            step ::= ("\\"Schritt\\"" | "\\"Schritt ändern\\"" | "\\"Schritt entfernen\\"") pair ("," ws stepfield pair)*
            other ::= ("\\"Frage\\"" | "\\"Rückfrage\\"") pair
            taskfield ::= common | "\\"Rhythmus\\"" | "\\"Tageszeit\\"" | "\\"bis\\"" | "\\"Wochen\\"" | "\\"Anzahl\\"" | "\\"Rückstand\\"" | "\\"außer\\""
            stepfield ::= common | "\\"Sätze\\"" | "\\"Wiederholungen\\"" | "\\"Pause\\"" | "\\"Position\\""
            common ::= "\\"Titel\\"" | "\\"Dauer\\"" | "\\"Notiz\\"" | "\\"Wochentage\\"" | "\\"Intervall\\"" | "\\"unklar\\""
            pair ::= ws ":" ws string
            string ::= "\\"" ([^"\\\\\\x00-\\x1F] | "\\\\" ["\\\\/bfnrt])* "\\""
            ws ::= [ \\n]?
            """;

    private static final String INSTRUCTIONS = """
            Du übersetzt deutsche Alltagssprache vollständig in ein JSON-Array von Formularfeldern.
            Jede Aufgabe ein Objekt, danach je ein Objekt pro dazugehörigem Schritt, in Reihenfolge.
            Erster Schlüssel: neu, ändern, löschen (nur auf ausdrücklichen Wunsch), Entwurf (Antwort zur Vorschau), Schritt, Schritt ändern, Schritt entfernen, Frage (reine Auskunft) oder Rückfrage.
            Titel, Schritte und Notizen wortgetreu. Keine Werte erfinden, fehlende Felder weglassen.
            Felder: Titel (Umbenennen), Rhythmus (einmalig/täglich), Wochentage, Intervall (Tage),
            Tageszeit (morgens/mittags/abends/später), Dauer mit Einheit, bis (Datum), Wochen, Anzahl,
            Rückstand (sammeln/bündeln), Notiz, Sätze, Wiederholungen, Pause mit Einheit, Position.
            Zeitbedarf ist Dauer. Intervall nur bei Wiederholung alle N Tage. 2×8 sind 2 Sätze mit je 8 Wiederholungen.
            Schreibe Mengen als Ziffern. Benutze unklar für widersprüchliche Details.
            Bei Antworten auf Rückfragen: Entwurf mit Titel oder "alle" und ggf. außer. /no_think
            """;

    static String text(String input, String context) {
        return "<|im_start|>system\n" + INSTRUCTIONS + "<|im_end|>\n"
                + example("Lege eine Aufgabe Fenster putzen an.", "[{\"neu\":\"Fenster putzen\"}]")
                + example("Ich will dienstags und donnerstags abends für eine Stunde laufen. Erst fünf Minuten aufwärmen.",
                    "[{\"neu\":\"Laufen\",\"Wochentage\":\"Dienstag, Donnerstag\",\"Tageszeit\":\"abends\",\"Dauer\":\"1 Stunde\"},{\"Schritt\":\"Aufwärmen\",\"Dauer\":\"5 Minuten\"}]")
                + example("Garten – alle 7 Tage morgens\n- Heben, 3×10, 60 Sekunden Pause\nBrief – bis morgen, Notiz: Einschreiben",
                    "[{\"neu\":\"Garten\",\"Intervall\":\"7\",\"Tageszeit\":\"morgens\"},{\"Schritt\":\"Heben\",\"Sätze\":\"3\",\"Wiederholungen\":\"10\",\"Pause\":\"60 Sekunden\"},{\"neu\":\"Brief\",\"bis\":\"morgen\",\"Notiz\":\"Einschreiben\"}]")
                + example("Leg Einkauf auf Samstag und lösche Altpapier.",
                    "[{\"ändern\":\"Einkauf\",\"Wochentage\":\"Samstag\"},{\"löschen\":\"Altpapier\"}]")
                + example("Was habe ich heute noch zu tun?", "[{\"Frage\":\"Heute\"}]")
                + example("Training – mittwochs morgens, 45 Minuten\n- Kniebeugen, 2×8, 30 Sekunden Pause\n- Dehnen, 5 Minuten",
                    "[{\"neu\":\"Training\",\"Wochentage\":\"Mittwoch\",\"Tageszeit\":\"morgens\",\"Dauer\":\"45 Minuten\"},{\"Schritt\":\"Kniebeugen\",\"Sätze\":\"2\",\"Wiederholungen\":\"8\",\"Pause\":\"30 Sekunden\"},{\"Schritt\":\"Dehnen\",\"Dauer\":\"5 Minuten\"}]")
                + "<|im_start|>user\n" + context.replace("<|", "‹|") + input.replace("<|", "‹|")
                + "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n";
    }

    private static String example(String text, String json) {
        return "<|im_start|>user\n" + text + "<|im_end|>\n<|im_start|>assistant\n" + json + "<|im_end|>\n";
    }

    private FormPrompt() {}
}
