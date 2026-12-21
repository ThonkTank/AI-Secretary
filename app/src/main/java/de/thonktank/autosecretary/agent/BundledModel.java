package de.thonktank.autosecretary.agent;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;
import de.thonktank.autosecretary.BuildConfig;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.atomic.AtomicBoolean;

/** One verified, reproducible private copy of the model packaged with this application. */
final class BundledModel {
    // The only released versions that stored model copies outside the managed directory.
    private static final String[] LEGACY = {"Qwen3-0.6B-Q8_0.gguf", "Qwen3.5-0.8B-Q6_K.gguf"};

    @FunctionalInterface interface Source { InputStream open() throws IOException; }

    static File file(Context app, AtomicBoolean cancelled) throws IOException {
        return prepare(app.getNoBackupFilesDir(), BuildConfig.ASSISTANT_MODEL_BYTES,
                BuildConfig.ASSISTANT_MODEL_SHA256,
                () -> app.getAssets().open("assistant/" + BuildConfig.ASSISTANT_MODEL_FILE), cancelled);
    }

    // Serializes extraction and retirement even if more than one assistant instance is created.
    static synchronized File prepare(File root, long bytes, String sha256, Source source,
                                     AtomicBoolean cancelled) throws IOException {
        File directory = new File(root, "assistant-models");
        if (Files.isSymbolicLink(directory.toPath())) throw new IOException("Ungültiger Modellcache.");
        Files.createDirectories(directory.toPath());
        File file = new File(directory, sha256 + ".gguf");
        for (String suffix : new String[]{"", ".bak", ".new"}) {
            File part = new File(file.getPath() + suffix);
            if (Files.isSymbolicLink(part.toPath()) || (part.exists() && !part.isFile()))
                throw new IOException("Ungültige Modellkopie.");
        }
        AtomicFile model = new AtomicFile(file);
        // openRead restores an interrupted AtomicFile before checking the selected identity.
        try (FileInputStream cached = model.openRead()) {
            if (cached.getChannel().size() == bytes) {
                retire(directory, file, root);
                return file;
            }
        } catch (FileNotFoundException missing) {
            // First use of this content identity.
        }

        // Reuse an unchanged legacy model without requiring room for a second 610 MiB copy.
        for (String name : LEGACY) {
            File legacy = new File(root, name);
            if (!Files.isSymbolicLink(legacy.toPath()) && legacy.isFile() && legacy.length() == bytes
                    && transfer(() -> new FileInputStream(legacy), null, bytes, sha256, cancelled)) {
                checkCancelled(cancelled);
                Files.move(legacy.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
                retire(directory, file, root);
                return file;
            }
        }

        FileOutputStream destination = model.startWrite();
        try {
            if (!transfer(source, destination, bytes, sha256, cancelled))
                throw new IOException("Das installierte Modell ist unvollständig oder beschädigt.");
            checkCancelled(cancelled);
            model.finishWrite(destination);
        } catch (IOException | RuntimeException failure) {
            model.failWrite(destination);
            throw failure;
        }
        if (!file.isFile() || file.length() != bytes)
            throw new IOException("Die Modellkopie konnte nicht gespeichert werden.");
        retire(directory, file, root);
        return file;
    }

    /** A null destination verifies a legacy copy without creating another model-sized file. */
    private static boolean transfer(Source source, FileOutputStream destination, long bytes, String expected,
                                    AtomicBoolean cancelled) throws IOException {
        MessageDigest digest = sha256();
        byte[] buffer = new byte[256 * 1024];
        long count = 0;
        try (InputStream input = source.open()) {
            int read;
            while ((read = input.read(buffer)) != -1) {
                checkCancelled(cancelled);
                if (destination != null) destination.write(buffer, 0, read);
                digest.update(buffer, 0, read);
                count += read;
            }
        }
        checkCancelled(cancelled);
        return count == bytes && hex(digest.digest()).equals(expected);
    }

    private static void checkCancelled(AtomicBoolean cancelled) throws IOException {
        if (cancelled.get()) throw new IOException("Verarbeitung abgebrochen.");
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static String hex(byte[] digest) {
        StringBuilder text = new StringBuilder(64);
        for (byte value : digest) text.append(Character.forDigit((value & 255) >>> 4, 16))
                .append(Character.forDigit(value & 15, 16));
        return text.toString();
    }

    private static void retire(File directory, File selected, File root) {
        File[] copies = directory.listFiles();
        if (copies != null) for (File copy : copies) {
            if (!copy.equals(selected) && copy.getName().matches("[0-9a-f]{64}\\.gguf(?:\\.bak|\\.new)?"))
                removeCopy(copy);
        }
        // One-time compatibility with the two versions that extracted into noBackupFilesDir.
        // Future versions live solely in assistant-models and need no predecessor list.
        for (String legacy : LEGACY)
            for (String suffix : new String[]{"", ".bak", ".new"}) removeCopy(new File(root, legacy + suffix));
    }

    private static void removeCopy(File file) {
        if (!Files.isSymbolicLink(file.toPath()) && file.isFile() && !file.delete())
            Log.w("BundledModel", "Unable to remove an obsolete model copy");
    }
}
