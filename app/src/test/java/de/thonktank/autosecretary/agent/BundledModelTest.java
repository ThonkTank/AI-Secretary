package de.thonktank.autosecretary.agent;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 35})
public final class BundledModelTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private static final byte[] FIRST = {1, 2, 3, 4};
    private static final byte[] SECOND = {4, 3, 2, 1};

    @Test public void sameNameAndSizeWithDifferentContentGetsANewGeneration() throws Exception {
        File root = temporary.newFolder();
        File first = prepare(root, FIRST);
        assertArrayEquals(FIRST, Files.readAllBytes(first.toPath()));

        File second = prepare(root, SECOND);

        assertEquals(managed(root, digest(SECOND) + ".gguf"), second);
        assertArrayEquals(SECOND, Files.readAllBytes(second.toPath()));
        assertFalse(first.exists());
    }

    @Test public void matchingGenerationDoesNotReopenThePackagedAsset() throws Exception {
        File root = temporary.newFolder();
        File existing = prepare(root, FIRST);
        AtomicInteger opens = new AtomicInteger();

        File reused = BundledModel.prepare(root, FIRST.length, digest(FIRST), () -> {
            opens.incrementAndGet();
            throw new IOException("Asset must not be opened for a cached generation");
        }, new AtomicBoolean());

        assertEquals(existing, reused);
        assertEquals(0, opens.get());
        assertArrayEquals(FIRST, Files.readAllBytes(reused.toPath()));
    }

    @Test public void shortAssetDoesNotPublishOrRetireThePreviousGeneration() throws Exception {
        File root = temporary.newFolder();
        File previous = prepare(root, FIRST);

        assertThrows(IOException.class, () -> BundledModel.prepare(root, SECOND.length,
                digest(SECOND), () -> new ByteArrayInputStream(new byte[] {4, 3}), new AtomicBoolean()));

        assertArrayEquals(FIRST, Files.readAllBytes(previous.toPath()));
        assertNoGeneration(root, SECOND);
    }

    @Test public void wrongDigestWithCorrectLengthDoesNotPublishOrRetireThePreviousGeneration() throws Exception {
        File root = temporary.newFolder();
        File previous = prepare(root, FIRST);

        assertThrows(IOException.class, () -> BundledModel.prepare(root, SECOND.length,
                digest(SECOND), () -> new ByteArrayInputStream(FIRST), new AtomicBoolean()));

        assertArrayEquals(FIRST, Files.readAllBytes(previous.toPath()));
        assertNoGeneration(root, SECOND);
    }

    @Test public void cancellationDuringExtractionPreservesExistingFilesAndClosesSource() throws Exception {
        File root = temporary.newFolder();
        File previous = prepare(root, FIRST);
        File unrelated = write(new File(root, "personal-note"), FIRST);
        AtomicBoolean cancelled = new AtomicBoolean();
        AtomicBoolean closed = new AtomicBoolean();
        InputStream source = new ByteArrayInputStream(SECOND) {
            private int reads;
            @Override public synchronized int read(byte[] buffer, int offset, int length) {
                if (++reads == 2) cancelled.set(true);
                return super.read(buffer, offset, Math.min(1, length));
            }
            @Override public void close() throws IOException {
                closed.set(true);
                super.close();
            }
        };

        assertThrows(IOException.class, () -> BundledModel.prepare(root, SECOND.length,
                digest(SECOND), () -> source, cancelled));

        assertTrue(closed.get());
        assertArrayEquals(FIRST, Files.readAllBytes(previous.toPath()));
        assertArrayEquals(FIRST, Files.readAllBytes(unrelated.toPath()));
        assertNoGeneration(root, SECOND);
    }

    @Test public void interruptedAtomicWriteRestoresBackupBeforeAcceptingCachedLength() throws Exception {
        File root = temporary.newFolder();
        File current = managed(root, digest(FIRST) + ".gguf");
        write(current, SECOND); // The interrupted replacement happens to have the expected length.
        File backup = write(new File(current.getPath() + ".bak"), FIRST);
        write(new File(current.getPath() + ".new"), new byte[] {9});

        File recovered = BundledModel.prepare(root, FIRST.length, digest(FIRST), () -> {
            throw new IOException("The committed backup should be reusable");
        }, new AtomicBoolean());

        assertEquals(current, recovered);
        assertArrayEquals(FIRST, Files.readAllBytes(recovered.toPath()));
        assertFalse(backup.exists());
        assertFalse(new File(current.getPath() + ".new").exists());
    }

    @Test public void cancellationAtEndOfInputDoesNotCommitOrRetireThePreviousGeneration() throws Exception {
        File root = temporary.newFolder();
        File previous = prepare(root, FIRST);
        AtomicBoolean cancelled = new AtomicBoolean();
        InputStream source = new ByteArrayInputStream(SECOND) {
            @Override public synchronized int read(byte[] buffer, int offset, int length) {
                int count = super.read(buffer, offset, length);
                if (count == -1) cancelled.set(true);
                return count;
            }
        };

        assertThrows(IOException.class, () -> BundledModel.prepare(root, SECOND.length,
                digest(SECOND), () -> source, cancelled));

        assertArrayEquals(FIRST, Files.readAllBytes(previous.toPath()));
        assertNoGeneration(root, SECOND);
    }

    @Test public void failedSourceReadClosesInputAndLeavesThePreviousGenerationUsable() throws Exception {
        File root = temporary.newFolder();
        File previous = prepare(root, FIRST);
        AtomicBoolean closed = new AtomicBoolean();
        InputStream source = new InputStream() {
            private int reads;
            @Override public int read() throws IOException {
                if (++reads > 1) throw new IOException("Simulated interrupted asset read");
                return SECOND[0];
            }
            @Override public void close() { closed.set(true); }
        };

        assertThrows(IOException.class, () -> BundledModel.prepare(root, SECOND.length,
                digest(SECOND), () -> source, new AtomicBoolean()));

        assertTrue(closed.get());
        assertArrayEquals(FIRST, Files.readAllBytes(previous.toPath()));
        assertNoGeneration(root, SECOND);
    }

    @Test public void successfulReuseRetiresOnlyManagedGenerationsAndKnownLegacyFiles() throws Exception {
        File root = temporary.newFolder();
        File current = prepare(root, FIRST);
        String old = digest(SECOND);
        String older = digest(new byte[] {5, 6, 7, 8});
        List<File> obsolete = List.of(
                write(managed(root, old + ".gguf"), SECOND),
                write(managed(root, old + ".gguf.new"), SECOND),
                write(managed(root, older + ".gguf.bak"), SECOND),
                write(new File(root, "Qwen3-0.6B-Q8_0.gguf"), SECOND),
                write(new File(root, "Qwen3-0.6B-Q8_0.gguf.bak"), SECOND),
                write(new File(root, "Qwen3.5-0.8B-Q6_K.gguf"), SECOND),
                write(new File(root, "Qwen3.5-0.8B-Q6_K.gguf.new"), SECOND));
        List<File> unrelated = List.of(
                write(new File(root, "another-model.gguf"), SECOND),
                write(managed(root, "notes.txt"), SECOND),
                write(managed(root, "custom.gguf"), SECOND),
                write(managed(root, old + ".gguf.keep"), SECOND));

        File reused = BundledModel.prepare(root, FIRST.length, digest(FIRST), () -> {
            throw new IOException("Cleanup must not require extraction");
        }, new AtomicBoolean());

        assertEquals(current, reused);
        assertArrayEquals(FIRST, Files.readAllBytes(current.toPath()));
        for (File file : obsolete) assertFalse(file.toString(), file.exists());
        for (File file : unrelated) assertArrayEquals(SECOND, Files.readAllBytes(file.toPath()));
    }

    @Test public void legacyModelsSurviveFailedReplacementAndRetireAfterSuccessfulReplacement() throws Exception {
        File root = temporary.newFolder();
        File legacy = write(new File(root, "Qwen3.5-0.8B-Q6_K.gguf"), FIRST);
        File older = write(new File(root, "Qwen3-0.6B-Q8_0.gguf"), FIRST);

        assertThrows(IOException.class, () -> BundledModel.prepare(root, SECOND.length,
                digest(SECOND), () -> new ByteArrayInputStream(FIRST), new AtomicBoolean()));

        assertArrayEquals(FIRST, Files.readAllBytes(legacy.toPath()));
        assertArrayEquals(FIRST, Files.readAllBytes(older.toPath()));
        assertNoGeneration(root, SECOND);

        File current = prepare(root, SECOND);

        assertArrayEquals(SECOND, Files.readAllBytes(current.toPath()));
        assertFalse(legacy.exists());
        assertFalse(older.exists());
    }

    @Test public void matchingLegacyCopyMovesWithoutOpeningTheAssetOrCopyingItsBytes() throws Exception {
        File root = temporary.newFolder();
        File legacy = write(new File(root, "Qwen3.5-0.8B-Q6_K.gguf"), FIRST);
        Object identity = Files.readAttributes(legacy.toPath(), BasicFileAttributes.class).fileKey();

        File current = BundledModel.prepare(root, FIRST.length, digest(FIRST),
                () -> { throw new AssertionError("Matching legacy copy must avoid asset extraction"); },
                new AtomicBoolean());

        assertEquals(managed(root, digest(FIRST) + ".gguf"), current);
        assertArrayEquals(FIRST, Files.readAllBytes(current.toPath()));
        assertFalse(legacy.exists());
        if (identity != null)
            assertEquals(identity, Files.readAttributes(current.toPath(), BasicFileAttributes.class).fileKey());
    }

    @Test public void secondLegacyCopyMatchesAfterSameLengthMismatch() throws Exception {
        File root = temporary.newFolder();
        File first = write(new File(root, "Qwen3-0.6B-Q8_0.gguf"), FIRST);
        File second = write(new File(root, "Qwen3.5-0.8B-Q6_K.gguf"), SECOND);
        BundledModel.Source unused = () -> { throw new AssertionError("Must not open the asset"); };

        assertThrows(IOException.class, () -> BundledModel.prepare(root, SECOND.length,
                digest(SECOND), unused, new AtomicBoolean(true)));
        assertArrayEquals(FIRST, Files.readAllBytes(first.toPath()));
        assertArrayEquals(SECOND, Files.readAllBytes(second.toPath()));
        assertNoGeneration(root, SECOND);

        File current = BundledModel.prepare(root, SECOND.length, digest(SECOND), unused, new AtomicBoolean());

        assertEquals(managed(root, digest(SECOND) + ".gguf"), current);
        assertArrayEquals(SECOND, Files.readAllBytes(current.toPath()));
        assertFalse(first.exists());
        assertFalse(second.exists());
    }

    @Test public void sameLengthCorruptLegacyCopyFallsBackToThePackagedAsset() throws Exception {
        File root = temporary.newFolder();
        File legacy = write(new File(root, "Qwen3.5-0.8B-Q6_K.gguf"), SECOND);
        AtomicInteger opens = new AtomicInteger();

        File current = BundledModel.prepare(root, FIRST.length, digest(FIRST), () -> {
            opens.incrementAndGet();
            return new ByteArrayInputStream(FIRST);
        }, new AtomicBoolean());

        assertEquals(1, opens.get());
        assertArrayEquals(FIRST, Files.readAllBytes(current.toPath()));
        assertFalse(legacy.exists());
    }

    @Test public void cancelledLegacyVerificationPreservesTheOriginalCopy() throws Exception {
        File root = temporary.newFolder();
        File legacy = write(new File(root, "Qwen3.5-0.8B-Q6_K.gguf"), FIRST);

        assertThrows(IOException.class, () -> BundledModel.prepare(root, FIRST.length, digest(FIRST),
                () -> { throw new AssertionError("Cancelled verification must not extract the asset"); },
                new AtomicBoolean(true)));

        assertArrayEquals(FIRST, Files.readAllBytes(legacy.toPath()));
        assertNoGeneration(root, FIRST);
    }

    @Test public void cleanupFailureKeepsTheSelectedModelUsableAndRetriesOnTheNextRead() throws Exception {
        File root = temporary.newFolder();
        File current = prepare(root, FIRST);
        File obsolete = write(managed(root, digest(SECOND) + ".gguf"), SECOND);
        var directory = current.getParentFile().toPath();
        var permissions = Files.getPosixFilePermissions(directory);
        BundledModel.Source unused = () -> { throw new AssertionError("Cleanup must reuse the selected model"); };
        try {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("r-x------"));
            assumeFalse("Root can bypass directory write permissions", Files.isWritable(directory));

            assertEquals(current, BundledModel.prepare(root, FIRST.length, digest(FIRST), unused, new AtomicBoolean()));
            assertArrayEquals(FIRST, Files.readAllBytes(current.toPath()));
            assertArrayEquals(SECOND, Files.readAllBytes(obsolete.toPath()));
        } finally {
            Files.setPosixFilePermissions(directory, permissions);
        }

        assertEquals(current, BundledModel.prepare(root, FIRST.length, digest(FIRST), unused, new AtomicBoolean()));
        assertFalse(obsolete.exists());
    }

    @Test public void cleanupPreservesDirectoriesAndSymlinksEvenWithManagedNames() throws Exception {
        File root = temporary.newFolder();
        File personal = write(new File(root, "personal"), SECOND);
        File managedLink = managed(root, digest(SECOND) + ".gguf");
        Files.createDirectories(managedLink.getParentFile().toPath());
        Files.createSymbolicLink(managedLink.toPath(), personal.toPath());
        File legacyLink = new File(root, "Qwen3.5-0.8B-Q6_K.gguf");
        Files.createSymbolicLink(legacyLink.toPath(), personal.toPath());
        File managedDirectory = managed(root, digest(new byte[] {9}) + ".gguf");
        File preserved = write(new File(managedDirectory, "personal"), FIRST);

        prepare(root, FIRST);

        assertTrue(Files.isSymbolicLink(managedLink.toPath()));
        assertTrue(Files.isSymbolicLink(legacyLink.toPath()));
        assertArrayEquals(SECOND, Files.readAllBytes(personal.toPath()));
        assertArrayEquals(FIRST, Files.readAllBytes(preserved.toPath()));
    }

    @Test public void selectedSymlinkIsRejectedWithoutReadingOrChangingItsTarget() throws Exception {
        File root = temporary.newFolder();
        File personal = write(new File(root, "personal"), FIRST);
        File selected = managed(root, digest(FIRST) + ".gguf");
        Files.createDirectories(selected.getParentFile().toPath());
        Files.createSymbolicLink(selected.toPath(), personal.toPath());

        assertThrows(IOException.class, () -> BundledModel.prepare(root, FIRST.length, digest(FIRST),
                () -> { throw new AssertionError("Unsafe cache path must be rejected before extraction"); },
                new AtomicBoolean()));

        assertTrue(Files.isSymbolicLink(selected.toPath()));
        assertArrayEquals(FIRST, Files.readAllBytes(personal.toPath()));
    }

    private static File prepare(File root, byte[] bytes) throws Exception {
        return BundledModel.prepare(root, bytes.length, digest(bytes),
                () -> new ByteArrayInputStream(bytes), new AtomicBoolean());
    }

    private static String digest(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static File managed(File root, String filename) {
        return new File(new File(root, "assistant-models"), filename);
    }

    private static File write(File file, byte[] bytes) throws IOException {
        Files.createDirectories(file.getParentFile().toPath());
        Files.write(file.toPath(), bytes);
        return file;
    }

    private static void assertNoGeneration(File root, byte[] bytes) throws Exception {
        String name = digest(bytes) + ".gguf";
        for (String suffix : List.of("", ".new", ".bak"))
            assertFalse(managed(root, name + suffix).toString(), managed(root, name + suffix).exists());
    }
}
