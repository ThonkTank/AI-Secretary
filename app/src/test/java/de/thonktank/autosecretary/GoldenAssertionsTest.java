package de.thonktank.autosecretary;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.CRC32;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class GoldenAssertionsTest {
    private static final String RESOURCE = "/golden/components/case.png";
    private static final String RUN_ID = "golden-helper-test-run";
    private static final int COLOR = 0xff102030;

    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private File root, stem, baseline;
    private String previousRoot, previousRunId;

    @Before public void useIsolatedReviewDirectory() throws Exception {
        previousRoot = System.getProperty("golden.review.root");
        previousRunId = System.getProperty("golden.review.runId");
        root = temporary.newFolder("goldens");
        stem = new File(root, "components/case");
        baseline = temporary.newFile("baseline.png");
        Files.writeString(baseline.toPath(), "baseline must never be written by a test");
        System.setProperty("golden.review.root", root.getAbsolutePath());
        System.setProperty("golden.review.runId", RUN_ID);
    }

    @After public void restoreReviewProperties() {
        restoreProperty("golden.review.root", previousRoot);
        restoreProperty("golden.review.runId", previousRunId);
    }

    @Test public void matchingComparisonRecordsResourceBytesAndNeverWritesBaseline() throws Exception {
        Bitmap actual = bitmap(2, 2, COLOR);
        try {
            byte[] original = withComment(png(actual));
            Class<?> owner = resourceOwner(original);
            GoldenAssertions.compare(owner, RESOURCE, baseline, stem, actual, 0, 0d);

            JSONObject result = result();
            assertEquals(1, result.getInt("schema_version"));
            assertEquals(RUN_ID, result.getString("run_id"));
            assertEquals("components/case.png", result.getString("id"));
            assertEquals(owner.getName(), result.getString("test_class"));
            assertEquals("matched", result.getString("status"));
            assertTrue(result.getBoolean("update_allowed"));
            assertEquals(sha256(original), result.getString("baseline_sha256"));
            assertEquals(result.getString("baseline_sha256"), result.getJSONObject("expected").getString("sha256"));
            assertNotEquals(result.getString("baseline_sha256"), result.getJSONObject("actual").getString("sha256"));
            assertArrayEquals(original, Files.readAllBytes(artifact(result, "expected")));
            assertEquals(2, result.getInt("expected_width"));
            assertEquals(2, result.getInt("actual_height"));
            assertEquals(0d, result.getDouble("changed_ratio"), 0d);
            assertTrue(result.isNull("diff"));
            assertArtifactsMatchTheirHashes(result);
            assertBaselineUntouched();
        } finally {
            actual.recycle();
        }
    }

    @Test public void mismatchPublishesTripletAndMetadataBeforeTheAssertionFails() throws Exception {
        Bitmap expected = bitmap(2, 2, COLOR);
        Bitmap actual = bitmap(2, 2, 0xff405060);
        try {
            AssertionError failure = assertThrows(AssertionError.class, () ->
                    GoldenAssertions.compare(resourceOwner(png(expected)), RESOURCE, baseline, stem, actual, 0, 0d));
            assertTrue(failure.getMessage().contains("golden difference was 1.0"));
            JSONObject result = result();
            assertEquals("mismatch", result.getString("status"));
            assertEquals(1d, result.getDouble("changed_ratio"), 0d);
            assertEquals(0, result.getInt("channel_tolerance"));
            assertEquals(0d, result.getDouble("maximum_changed_ratio"), 0d);
            Bitmap difference = BitmapFactory.decodeFile(artifact(result, "diff").toString());
            try {
                assertEquals(0xffff00ff, difference.getPixel(0, 0));
            } finally {
                difference.recycle();
            }
            assertArtifactsMatchTheirHashes(result);
            assertBaselineUntouched();
        } finally {
            expected.recycle();
            actual.recycle();
        }
    }

    @Test public void channelAndChangedRatioBoundariesRetainTheirExistingMeaning() throws Exception {
        Bitmap expected = bitmap(2, 2, COLOR);
        Bitmap actual = bitmap(2, 2, COLOR);
        try {
            actual.setPixel(0, 0, COLOR + 8);
            actual.setPixel(1, 0, COLOR + 9);
            Class<?> owner = resourceOwner(png(expected));
            GoldenAssertions.compare(owner, RESOURCE, baseline, stem, actual, 8, .25d);
            assertEquals("matched", result().getString("status"));
            assertEquals(.25d, result().getDouble("changed_ratio"), 0d);
            nextRun();
            assertThrows(AssertionError.class, () ->
                    GoldenAssertions.compare(owner, RESOURCE, baseline, stem, actual, 8, .24d));
            assertEquals("mismatch", result().getString("status"));
        } finally {
            expected.recycle();
            actual.recycle();
        }
    }

    @Test public void differentDimensionsAlwaysFailEvenWhenAllChangedPixelsAreAllowed() throws Exception {
        Bitmap expected = bitmap(2, 2, COLOR);
        Bitmap actual = bitmap(3, 1, COLOR);
        try {
            assertThrows(AssertionError.class, () ->
                    GoldenAssertions.compare(resourceOwner(png(expected)), RESOURCE, baseline, stem, actual, 255, 1d));
            JSONObject result = result();
            assertEquals("mismatch", result.getString("status"));
            assertEquals(2, result.getInt("expected_width"));
            assertEquals(2, result.getInt("expected_height"));
            assertEquals(3, result.getInt("actual_width"));
            assertEquals(1, result.getInt("actual_height"));
            assertEquals(1d, result.getDouble("changed_ratio"), 0d);
            assertArtifactsMatchTheirHashes(result);
        } finally {
            expected.recycle();
            actual.recycle();
        }
    }

    @Test public void missingAndUnreadableResourcesProduceDistinctFailedRecords() throws Exception {
        Bitmap actual = bitmap(2, 2, COLOR);
        try {
            assertThrows(AssertionError.class, () ->
                    GoldenAssertions.compare(resourceOwner(null), RESOURCE, baseline, stem, actual, 0, 0d));
            JSONObject missing = result();
            assertEquals("missing", missing.getString("status"));
            assertTrue(missing.isNull("baseline_sha256"));
            assertTrue(missing.isNull("expected"));
            assertTrue(missing.isNull("expected_width"));
            assertTrue(missing.isNull("changed_ratio"));
            assertArtifactsMatchTheirHashes(missing);

            nextRun();
            byte[] corrupt = "not a PNG".getBytes(StandardCharsets.UTF_8);
            assertThrows(AssertionError.class, () ->
                    GoldenAssertions.compare(resourceOwner(corrupt), RESOURCE, baseline, stem, actual, 0, 0d));
            JSONObject unreadable = result();
            assertEquals("unreadable", unreadable.getString("status"));
            assertEquals(sha256(corrupt), unreadable.getString("baseline_sha256"));
            assertArrayEquals(corrupt, Files.readAllBytes(artifact(unreadable, "expected")));
            assertTrue(unreadable.isNull("diff"));
            assertTrue(unreadable.isNull("expected_height"));
            assertArtifactsMatchTheirHashes(unreadable);
            assertBaselineUntouched();
        } finally {
            actual.recycle();
        }
    }

    @Test public void readOnlyComparisonCannotBecomeAnUpdateCandidate() throws Exception {
        Bitmap expected = bitmap(2, 2, COLOR);
        Bitmap actual = bitmap(2, 2, 0xff405060);
        try {
            Class<?> owner = resourceOwner(png(expected));
            assertThrows(AssertionError.class, () -> GoldenAssertions.compareReadOnly(
                    owner, RESOURCE, baseline, stem, actual, 0, 0d));
            assertEquals("mismatch", result().getString("status"));
            assertFalse(result().getBoolean("update_allowed"));
            nextRun();
            GoldenAssertions.compareReadOnly(owner, RESOURCE, baseline, stem, expected, 0, 0d);
            assertEquals("matched", result().getString("status"));
            assertFalse(result().getBoolean("update_allowed"));
            assertBaselineUntouched();
        } finally {
            expected.recycle();
            actual.recycle();
        }
    }

    @Test public void failedResourceReadStillPublishesAnUnreadableFailure() throws Exception {
        Bitmap actual = bitmap(2, 2, COLOR);
        try {
            AssertionError failure = assertThrows(AssertionError.class, () ->
                    GoldenAssertions.compare(resourceOwner(null, true), RESOURCE, baseline, stem, actual, 0, 0d));
            assertTrue(failure.getCause() instanceof IOException);
            JSONObject result = result();
            assertEquals("unreadable", result.getString("status"));
            assertTrue(result.isNull("baseline_sha256"));
            assertTrue(result.isNull("expected"));
            assertTrue(result.isNull("changed_ratio"));
            assertArtifactsMatchTheirHashes(result);
            assertBaselineUntouched();
        } finally {
            actual.recycle();
        }
    }

    @Test public void repeatedComparisonsRemoveOldTripletsInsteadOfReusingThem() throws Exception {
        Bitmap expected = bitmap(2, 2, COLOR);
        Bitmap actual = bitmap(2, 2, 0xff405060);
        try {
            Class<?> owner = resourceOwner(png(expected));
            assertThrows(AssertionError.class, () ->
                    GoldenAssertions.compare(owner, RESOURCE, baseline, stem, actual, 0, 0d));
            Path oldDiff = artifact(result(), "diff");
            Path oldExpected = artifact(result(), "expected");
            nextRun();
            GoldenAssertions.compare(owner, RESOURCE, baseline, stem, expected, 0, 0d);
            assertFalse(Files.exists(oldDiff));
            assertEquals("matched", result().getString("status"));
            nextRun();
            assertThrows(AssertionError.class, () ->
                    GoldenAssertions.compare(resourceOwner(null), RESOURCE, baseline, stem, actual, 0, 0d));
            assertFalse(Files.exists(oldExpected));
            assertFalse(Files.exists(oldDiff));
            assertEquals("missing", result().getString("status"));
            assertArtifactsMatchTheirHashes(result());
        } finally {
            expected.recycle();
            actual.recycle();
        }
    }

    @Test public void unsafeResourceAndReportPathsCannotWriteArtifacts() throws Exception {
        Bitmap actual = bitmap(2, 2, COLOR);
        try {
            Class<?> owner = resourceOwner(png(actual));
            for (String invalid : new String[]{"/golden/../case.png", "/golden//case.png", "golden/case.png", "/golden/case.txt"})
                assertThrows(IllegalArgumentException.class, () ->
                        GoldenAssertions.compare(owner, invalid, baseline, stem, actual, 0, 0d));
            File outside = new File(temporary.getRoot(), "outside");
            assertThrows(IllegalArgumentException.class, () ->
                    GoldenAssertions.compare(owner, RESOURCE, baseline, outside, actual, 0, 0d));
            assertThrows(IllegalArgumentException.class, () ->
                    GoldenAssertions.compare(owner, RESOURCE, baseline, new File(root, "review/run"), actual, 0, 0d));
            Path redirected = root.toPath().resolve("redirect");
            Files.createSymbolicLink(redirected, temporary.getRoot().toPath());
            assertThrows(IOException.class, () -> GoldenAssertions.compare(owner, RESOURCE,
                    baseline, redirected.resolve("case").toFile(), actual, 0, 0d));
            assertFalse(new File(temporary.getRoot(), "outside-actual.png").exists());
            assertFalse(new File(temporary.getRoot(), "case-actual.png").exists());
            assertBaselineUntouched();
        } finally {
            actual.recycle();
        }
    }

    @Test public void concurrentComparisonsCannotPublishMixedArtifactsForTheSameCase() throws Exception {
        Bitmap expected = bitmap(2, 2, COLOR);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Class<?> owner = resourceOwner(png(expected));
            Future<?> match = workers.submit(() -> {
                GoldenAssertions.compare(owner, RESOURCE, baseline, stem, expected, 0, 0d);
                return null;
            });
            Future<?> repeated = workers.submit(() -> {
                GoldenAssertions.compare(owner, RESOURCE, baseline, stem, expected, 0, 0d);
                return null;
            });
            match.get();
            repeated.get();
            JSONObject result = result();
            assertArtifactsMatchTheirHashes(result);
            assertEquals("matched", result.getString("status"));
            assertEquals(0d, result.getDouble("changed_ratio"), 0d);
            assertTrue(result.isNull("diff"));
            assertBaselineUntouched();
        } finally {
            workers.shutdownNow();
            expected.recycle();
        }
    }

    @Test public void conflictingDuplicateCannotEraseTheFirstFailedComparison() throws Exception {
        Bitmap expected = bitmap(2, 2, COLOR);
        Bitmap changed = bitmap(2, 2, 0xff405060);
        try {
            Class<?> owner = resourceOwner(png(expected));
            assertThrows(AssertionError.class, () ->
                    GoldenAssertions.compare(owner, RESOURCE, baseline, stem, changed, 0, 0d));
            String recorded = result().toString();
            AssertionError duplicate = assertThrows(AssertionError.class, () ->
                    GoldenAssertions.compare(owner, RESOURCE, baseline, stem, expected, 0, 0d));
            assertTrue(duplicate.getMessage().contains("Conflicting duplicate"));
            assertEquals(recorded, result().toString());
            assertArtifactsMatchTheirHashes(result());
        } finally {
            expected.recycle();
            changed.recycle();
        }
    }

    @Test public void comparisonsOutsideABoundRunAreExplicitlyUnbound() throws Exception {
        Bitmap actual = bitmap(2, 2, COLOR);
        try {
            System.clearProperty("golden.review.runId");
            GoldenAssertions.compare(resourceOwner(png(actual)), RESOURCE, baseline, stem, actual, 0, 0d);
            assertEquals("unbound", result().getString("run_id"));
        } finally {
            actual.recycle();
        }
    }

    private JSONObject result() throws Exception {
        return new JSONObject(Files.readString(Path.of(stem + "-comparison.json")));
    }

    private static void nextRun() {
        System.setProperty("golden.review.runId", System.getProperty("golden.review.runId") + "-next");
    }

    private Path artifact(JSONObject result, String kind) throws Exception {
        String relative = result.getJSONObject(kind).getString("path");
        assertFalse(relative.startsWith("/"));
        Path output = root.toPath().resolve(relative).normalize();
        assertTrue(output.startsWith(root.toPath()));
        return output;
    }

    private void assertArtifactsMatchTheirHashes(JSONObject result) throws Exception {
        for (String kind : new String[]{"expected", "actual", "diff"}) {
            if (result.isNull(kind)) continue;
            assertEquals(result.getJSONObject(kind).getString("sha256"),
                    sha256(Files.readAllBytes(artifact(result, kind))));
        }
    }

    private void assertBaselineUntouched() throws IOException {
        assertEquals("baseline must never be written by a test", Files.readString(baseline.toPath()));
    }

    private static Bitmap bitmap(int width, int height, int color) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(color);
        return bitmap;
    }

    private static byte[] png(Bitmap bitmap) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes));
        return bytes.toByteArray();
    }

    private static byte[] withComment(byte[] original) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.write(original, 0, original.length - 12); // Insert a valid ancillary chunk before IEND.
        DataOutputStream output = new DataOutputStream(bytes);
        byte[] type = "tEXt".getBytes(StandardCharsets.US_ASCII);
        byte[] comment = "Comment\0original resource bytes".getBytes(StandardCharsets.US_ASCII);
        output.writeInt(comment.length);
        output.write(type);
        output.write(comment);
        CRC32 crc = new CRC32();
        crc.update(type);
        crc.update(comment);
        output.writeInt((int) crc.getValue());
        bytes.write(original, original.length - 12, 12);
        return bytes.toByteArray();
    }

    private static String sha256(byte[] bytes) throws Exception {
        StringBuilder text = new StringBuilder();
        for (byte value : MessageDigest.getInstance("SHA-256").digest(bytes))
            text.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
        return text.toString();
    }

    /** Each comparison gets a real Class resource lookup backed by isolated, synthetic bytes. */
    private static Class<?> resourceOwner(byte[] bytes) throws IOException {
        return resourceOwner(bytes, false);
    }

    private static Class<?> resourceOwner(byte[] bytes, boolean failRead) throws IOException {
        String className = ResourceOwner.class.getName();
        byte[] bytecode;
        try (InputStream stream = ResourceOwner.class.getResourceAsStream("GoldenAssertionsTest$ResourceOwner.class")) {
            bytecode = java.util.Objects.requireNonNull(stream).readAllBytes();
        }
        class ResourceLoader extends ClassLoader {
            ResourceLoader() { super(GoldenAssertionsTest.class.getClassLoader()); }
            Class<?> defineOwner() { return defineClass(className, bytecode, 0, bytecode.length); }
            @Override public InputStream getResourceAsStream(String name) {
                if (name.equals(RESOURCE.substring(1))) {
                    if (failRead) return new InputStream() {
                        @Override public int read() throws IOException {
                            throw new IOException("Synthetic resource read failure");
                        }
                    };
                    return bytes == null ? null : new ByteArrayInputStream(bytes);
                }
                return super.getResourceAsStream(name);
            }
        }
        return new ResourceLoader().defineOwner();
    }

    public static final class ResourceOwner { }

    private static void restoreProperty(String key, String previous) {
        if (previous == null) System.clearProperty(key); else System.setProperty(key, previous);
    }
}
