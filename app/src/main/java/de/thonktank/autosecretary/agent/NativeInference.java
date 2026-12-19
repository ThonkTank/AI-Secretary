package de.thonktank.autosecretary.agent;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

final class NativeInference {
    static { System.loadLibrary("autosecretary_assistant"); }
    private NativeInference() { }

    static String reply(String path, String prompt, String grammar) {
        return reply(path, prompt, grammar, new AtomicBoolean());
    }

    static String reply(String path, String prompt, String grammar, AtomicBoolean cancelled) {
        return new String(generate(path.getBytes(StandardCharsets.UTF_8),
                prompt.getBytes(StandardCharsets.UTF_8), grammar.getBytes(StandardCharsets.UTF_8), cancelled),
                StandardCharsets.UTF_8);
    }
    private static native byte[] generate(byte[] path, byte[] prompt, byte[] grammar, AtomicBoolean cancelled);
}
