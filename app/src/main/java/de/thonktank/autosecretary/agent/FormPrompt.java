package de.thonktank.autosecretary.agent;

/** Only the local model sees this schema. References are titles, never storage IDs or write commands. */
final class FormPrompt {
    static final String GRAMMAR = """
            root ::= "[" ws entry ("," ws entry)* ws "]"
            entry ::= "{" ws (task | step | other) ws "}"
            task ::= ("\\"neu\\"" | "\\"ändern\\"" | "\\"löschen\\"" | "\\"Entwurf\\"") pair ("," ws taskfield)*
            step ::= ("\\"Schritt\\"" | "\\"Schritt ändern\\"" | "\\"Schritt entfernen\\"") pair ("," ws stepfield)*
            other ::= ("\\"Frage\\"" | "\\"Rückfrage\\"") pair
            taskfield ::= common | ("\\"bis\\"" | "\\"außer\\"") pair | ("\\"Wochen\\"" | "\\"Anzahl\\"") count | "\\"Rückstand\\"" sep ("\\"sammeln\\"" | "\\"bündeln\\"") | "\\"Rhythmus\\"" sep ("\\"einmalig\\"" | "\\"täglich\\"" | "\\"wöchentlich\\"") | "\\"Tageszeit\\"" sep "\\"" slot (", " slot)* "\\""
            stepfield ::= common | ("\\"Sätze\\"" | "\\"Wiederholungen\\"" | "\\"Position\\"") count | "\\"Pause\\"" pair
            common ::= ("\\"Titel\\"" | "\\"Dauer\\"" | "\\"Notiz\\"" | "\\"unklar\\"") pair | "\\"Wochentage\\"" sep "\\"" day (", " day)* "\\"" | "\\"Intervall\\"" count
            slot ::= "morgens" | "mittags" | "abends" | "später"
            day ::= "Montag" | "Dienstag" | "Mittwoch" | "Donnerstag" | "Freitag" | "Samstag" | "Sonntag"
            count ::= sep "\\"" [1-9] [0-9]* "\\""
            sep ::= ws ":" ws
            pair ::= ws ":" ws string
            string ::= "\\"" ([^"\\\\\\x00-\\x1F] | "\\\\" ["\\\\/bfnrt])* "\\""
            ws ::= [ \\n]?
            """;

    private static final String INSTRUCTIONS = """
            Du übersetzt deutsche Alltagssprache vollständig in ein JSON-Array von Formularfeldern.
            Jede Aufgabe ein Objekt, danach je ein Objekt pro dazugehörigem Schritt, in Reihenfolge.
            Erster Schlüssel: neu, ändern, löschen (nur auf ausdrücklichen Wunsch), Entwurf (Antwort zur Vorschau), Schritt, Schritt ändern, Schritt entfernen, Frage (reine Auskunft) oder Rückfrage.
            Titel, Schritte und Notizen wortgetreu mit Nummern. Nummern im Titel immer beibehalten, auch wenn sie in der Notiz erneut vorkommen. Keine Werte erfinden, fehlende Felder weglassen.
            Felder: Titel (Umbenennen), Rhythmus (einmalig/täglich), Wochentage, Intervall (Tage),
            Tageszeit (morgens/mittags/abends/später), Dauer mit Einheit, bis (Datum), Wochen, Anzahl,
            Rückstand (sammeln/bündeln), Notiz, Sätze, Wiederholungen, Pause mit Einheit, Position.
            Zeitbedarf ist Dauer. Intervall nur bei Wiederholung alle N Tage. 2×8 sind 2 Sätze mit je 8 Wiederholungen.
            Mo = Montag, Di = Dienstag, Mi = Mittwoch, Do = Donnerstag, Fr = Freitag, Sa = Samstag, So = Sonntag. Schreibe Mengen als Ziffern. Benutze unklar für widersprüchliche Details.
            Bei Antworten auf Rückfragen: Entwurf mit Titel oder "alle" und ggf. außer. /no_think
            """;

    private static final String REQUEST_EXAMPLES =
            example("Wie lange dauert der Sprachkurs?", "[{\"Frage\":\"Sprachkurs\"}]")
                + example("Erinnere mich donnerstags nach Feierabend daran, die Wäsche zu waschen.",
                    "[{\"neu\":\"Wäsche waschen\",\"Wochentage\":\"Donnerstag\",\"Tageszeit\":\"abends\"}]")
                + example("Habe ich am Wochenende etwas vor?", "[{\"Frage\":\"Wochenende\"}]")
                + example("Kannst du mich jeden Dienstagmorgen daran erinnern, beim Bäcker einzukaufen?",
                    "[{\"neu\":\"Beim Bäcker einkaufen\",\"Wochentage\":\"Dienstag\",\"Tageszeit\":\"morgens\"}]");

    static String text(String input, String context, boolean checkRequest) {
        return "<|im_start|>system\n" + INSTRUCTIONS + "<|im_end|>\n"
                + example("Lege eine Aufgabe Fenster putzen an.", "[{\"neu\":\"Fenster putzen\"}]")
                + example("Benenne Vortrag in Referat um.", "[{\"ändern\":\"Vortrag\",\"Titel\":\"Referat\"}]")
                + example("Antwort: alle abends außer Blumen", "[{\"Entwurf\":\"alle\",\"Tageszeit\":\"abends\",\"außer\":\"Blumen\"}]")
                + example("Immer samstags morgens einkaufen gehen", "[{\"neu\":\"Einkaufen gehen\",\"Wochentage\":\"Samstag\",\"Tageszeit\":\"morgens\"}]")
                + example("Ich will dienstags und donnerstags abends für eine Stunde laufen. Erst fünf Minuten aufwärmen.",
                    "[{\"neu\":\"Laufen\",\"Wochentage\":\"Dienstag, Donnerstag\",\"Tageszeit\":\"abends\",\"Dauer\":\"1 Stunde\"},{\"Schritt\":\"Aufwärmen\",\"Dauer\":\"5 Minuten\"}]")
                + example("Garten – alle 7 Tage morgens\n- Heben, 3×10, 60 Sekunden Pause\nBrief – bis morgen, Notiz: Einschreiben",
                    "[{\"neu\":\"Garten\",\"Intervall\":\"7\",\"Tageszeit\":\"morgens\"},{\"Schritt\":\"Heben\",\"Sätze\":\"3\",\"Wiederholungen\":\"10\",\"Pause\":\"60 Sekunden\"},{\"neu\":\"Brief\",\"bis\":\"morgen\",\"Notiz\":\"Einschreiben\"}]")
                + example("Leg Einkauf auf Samstag und lösche Altpapier.",
                    "[{\"ändern\":\"Einkauf\",\"Wochentage\":\"Samstag\"},{\"löschen\":\"Altpapier\"}]")
                + example("Was habe ich heute noch zu tun?", "[{\"Frage\":\"Heute\"}]")
                + example("Projekt 5 – bis 6. Mai, 2 Stunden\n- Ideen sammeln\n- Folien erstellen",
                    "[{\"neu\":\"Projekt 5\",\"bis\":\"6. Mai\",\"Dauer\":\"2 Stunden\"},{\"Schritt\":\"Ideen sammeln\"},{\"Schritt\":\"Folien erstellen\"}]")
                + example("Kraftzirkel 4 – mittwochs morgens, 45 Minuten\n- Kniebeugen, 2×8, 30 Sekunden Pause\n- Dehnen, 5 Minuten",
                    "[{\"neu\":\"Kraftzirkel 4\",\"Wochentage\":\"Mittwoch\",\"Tageszeit\":\"morgens\",\"Dauer\":\"45 Minuten\"},{\"Schritt\":\"Kniebeugen\",\"Sätze\":\"2\",\"Wiederholungen\":\"8\",\"Pause\":\"30 Sekunden\"},{\"Schritt\":\"Dehnen\",\"Dauer\":\"5 Minuten\"}]")
                + example("Den Filter austauschen – alle 21 Tage abends", "[{\"neu\":\"Den Filter austauschen\",\"Intervall\":\"21\",\"Tageszeit\":\"abends\"}]")
                + example("Brot backen – jeden Freitag abends", "[{\"neu\":\"Brot backen\",\"Wochentage\":\"Freitag\",\"Tageszeit\":\"abends\"}]")
                + example("Lektion 8 – einmalig morgens bis übermorgen, 20 Minuten, Notiz: Seite 6\n- Vokabeln üben, 2 Minuten\n- Lesen, 4×5, 60 Sekunden Pause, Notiz: laut",
                    "[{\"neu\":\"Lektion 8\",\"Rhythmus\":\"einmalig\",\"Tageszeit\":\"morgens\",\"bis\":\"übermorgen\",\"Dauer\":\"20 Minuten\",\"Notiz\":\"Seite 6\"},{\"Schritt\":\"Vokabeln üben\",\"Dauer\":\"2 Minuten\"},{\"Schritt\":\"Lesen\",\"Sätze\":\"4\",\"Wiederholungen\":\"5\",\"Pause\":\"60 Sekunden\",\"Notiz\":\"laut\"}]")
                + example("Sprachkurs 2 – Di und Do morgens für 4 Wochen, 20 Minuten, Notiz: Modul 2\n- Vokabeln, 15 Wiederholungen, nur dienstags",
                    "[{\"neu\":\"Sprachkurs 2\",\"Wochentage\":\"Dienstag, Donnerstag\",\"Tageszeit\":\"morgens\",\"Wochen\":\"4\",\"Dauer\":\"20 Minuten\",\"Notiz\":\"Modul 2\"},{\"Schritt\":\"Vokabeln\",\"Wiederholungen\":\"15\",\"Wochentage\":\"Dienstag\"}]")
                + example("Kurs 13 – alle 5 Tage abends, 8 Termine, 40 Minuten, Notiz: Buch 13\n- Wiederholen, 4 Wiederholungen, nur freitags",
                    "[{\"neu\":\"Kurs 13\",\"Intervall\":\"5\",\"Tageszeit\":\"abends\",\"Anzahl\":\"8\",\"Dauer\":\"40 Minuten\",\"Notiz\":\"Buch 13\"},{\"Schritt\":\"Wiederholen\",\"Wiederholungen\":\"4\",\"Wochentage\":\"Freitag\"}]")
                + example("Kontrolle 6 – täglich mittags und abends, Rückstände sammeln, Notiz: Liste 6\n- Dokumentieren, alle 3 Tage",
                    "[{\"neu\":\"Kontrolle 6\",\"Rhythmus\":\"täglich\",\"Tageszeit\":\"mittags, abends\",\"Rückstand\":\"sammeln\",\"Notiz\":\"Liste 6\"},{\"Schritt\":\"Dokumentieren\",\"Intervall\":\"3\"}]")
                + example("Schwimmkurs 15 – Mo und Fr abends für 5 Wochen, 80 Minuten, Notiz: Bahn 15\n- Einschwimmen, 6 Minuten\n- Beinschlag, 4×8, 40 Sekunden Pause, Notiz: Ruhig\n- Kraulen, 6 Wiederholungen, nur freitags",
                    "[{\"neu\":\"Schwimmkurs 15\",\"Wochentage\":\"Montag, Freitag\",\"Tageszeit\":\"abends\",\"Wochen\":\"5\",\"Dauer\":\"80 Minuten\",\"Notiz\":\"Bahn 15\"},{\"Schritt\":\"Einschwimmen\",\"Dauer\":\"6 Minuten\"},{\"Schritt\":\"Beinschlag\",\"Sätze\":\"4\",\"Wiederholungen\":\"8\",\"Pause\":\"40 Sekunden\",\"Notiz\":\"Ruhig\"},{\"Schritt\":\"Kraulen\",\"Wiederholungen\":\"6\",\"Wochentage\":\"Freitag\"}]")
                + example("Offene Vorschau. Beziehe Antworten mit Entwurf auf: Musik Zu welcher Tageszeit?; Kochen\nAntwort: Alle abends außer Kochen.",
                    "[{\"Entwurf\":\"alle\",\"Tageszeit\":\"abends\",\"außer\":\"Kochen\"}]")
                + (checkRequest ? REQUEST_EXAMPLES : "")
                + "<|im_start|>user\n" + context.replace("<|", "‹|") + input.replace("<|", "‹|")
                + "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n";
    }

    // A second pass may only complete a single new task. It cannot change actions or steps.
    static final String HEADER_GRAMMAR = """
            root ::= "[{" ws "\\"neu\\"" pair ("," ws taskfield)* ws "}]"
            """ + GRAMMAR.substring(GRAMMAR.indexOf("entry ::="));

    static String header(String input) {
        return "<|im_start|>system\nKopiere den Aufgabentitel samt Nummer, alle Zeitangaben, Grenzen und die Notiz. "
                + "Verwende nur ausdrücklich genannte Felder. Antworte nur mit einer Aufgabe als JSON. /no_think<|im_end|>\n"
                + example("Filter tauschen – alle 9 Tage mittags, 7 Termine, 15 Minuten, Notiz: Lager",
                    "[{\"neu\":\"Filter tauschen\",\"Intervall\":\"9\",\"Tageszeit\":\"mittags\",\"Anzahl\":\"7\",\"Dauer\":\"15 Minuten\",\"Notiz\":\"Lager\"}]")
                + example("Projekt 0 – einmalig abends bis morgen, 30 Minuten, Notiz: Teil 0",
                    "[{\"neu\":\"Projekt 0\",\"Rhythmus\":\"einmalig\",\"Tageszeit\":\"abends\",\"bis\":\"morgen\",\"Dauer\":\"30 Minuten\",\"Notiz\":\"Teil 0\"}]")
                + example("Yoga 8 – Mo, Do und Fr abends für 9 Wochen, 20 Minuten, Notiz: Kurs 8",
                    "[{\"neu\":\"Yoga 8\",\"Wochentage\":\"Montag, Donnerstag, Freitag\",\"Tageszeit\":\"abends\",\"Wochen\":\"9\",\"Dauer\":\"20 Minuten\",\"Notiz\":\"Kurs 8\"}]")
                + example("Übung 13 – täglich morgens und abends, Rückstände sammeln, 5 Minuten, Notiz: Kapitel 13",
                    "[{\"neu\":\"Übung 13\",\"Rhythmus\":\"täglich\",\"Tageszeit\":\"morgens, abends\",\"Rückstand\":\"sammeln\",\"Dauer\":\"5 Minuten\",\"Notiz\":\"Kapitel 13\"}]")
                + example("Beet 7 – alle 8 Tage morgens, 15 Termine, 10 Minuten, Notiz: Nord 7",
                    "[{\"neu\":\"Beet 7\",\"Intervall\":\"8\",\"Tageszeit\":\"morgens\",\"Anzahl\":\"15\",\"Dauer\":\"10 Minuten\",\"Notiz\":\"Nord 7\"}]")
                + example("Block 3 – Mo, Mi und Sa morgens für 3 Wochen, 50 Minuten, Notiz: A 3",
                    "[{\"neu\":\"Block 3\",\"Wochentage\":\"Montag, Mittwoch, Samstag\",\"Tageszeit\":\"morgens\",\"Wochen\":\"3\",\"Dauer\":\"50 Minuten\",\"Notiz\":\"A 3\"}]")
                + "<|im_start|>user\n" + input.replace("<|", "‹|")
                + "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n";
    }

    private static String example(String text, String json) {
        return "<|im_start|>user\n" + text + "<|im_end|>\n<|im_start|>assistant\n" + json + "<|im_end|>\n";
    }

    private FormPrompt() {}
}
