package de.thonktank.autosecretary;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/** Read-only comparisons; independently reviewable artifacts are published before a failure. */
public final class GoldenAssertions {
    private static final ConcurrentHashMap<Path, Object> LOCKS = new ConcurrentHashMap<>();

    private GoldenAssertions() { }

    /** The baseline argument is retained for existing callers; comparisons never write it. */
    public static void compare(Class<?> owner, String resource, File baseline, File reportStem,
                               Bitmap actual, int channelTolerance,
                               double maximumChangedRatio) throws Exception {
        compare(owner, resource, baseline, reportStem, actual, channelTolerance,
                maximumChangedRatio, true);
    }

    public static void compareReadOnly(Class<?> owner, String resource, File baseline,
                                       File reportStem, Bitmap actual, int channelTolerance,
                                       double maximumChangedRatio) throws Exception {
        compare(owner, resource, baseline, reportStem, actual, channelTolerance,
                maximumChangedRatio, false);
    }

    private static void compare(Class<?> owner, String resource, File baseline, File reportStem,
                                Bitmap actual, int channelTolerance,
                                double maximumChangedRatio, boolean updateAllowed) throws Exception {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(baseline, "baseline");
        Objects.requireNonNull(actual, "actual");
        String id = resourceId(resource);
        if (channelTolerance < 0 || channelTolerance > 255 || !Double.isFinite(maximumChangedRatio)
                || maximumChangedRatio < 0 || maximumChangedRatio > 1)
            throw new IllegalArgumentException("Invalid golden comparison tolerance");
        Path root = Path.of(System.getProperty("golden.review.root", "build/reports/goldens"))
                .toAbsolutePath().normalize();
        Path stem = Objects.requireNonNull(reportStem, "reportStem").toPath().toAbsolutePath().normalize();
        requireOutput(root, stem);
        // JVM and file locks keep repeated comparisons of the same case from mixing artifacts.
        synchronized (LOCKS.computeIfAbsent(stem, ignored -> new Object())) {
            Files.createDirectories(stem.getParent());
            Path lock = artifact(stem, "lock");
            requireOutput(root, lock);
            try (FileChannel channel = FileChannel.open(lock, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 FileLock ignored = channel.lock()) {
                compareLocked(owner, resource, id, root, stem, actual,
                        channelTolerance, maximumChangedRatio, updateAllowed);
            }
        }
    }

    private static void compareLocked(Class<?> owner, String resource, String id, Path root,
                                      Path stem, Bitmap actual, int tolerance, double maximumRatio,
                                      boolean updateAllowed) throws Exception {
        String runId = System.getProperty("golden.review.runId", "unbound");
        Path sidecar = artifact(stem, "comparison.json");
        requireOutput(root, sidecar);
        if (Files.isRegularFile(sidecar)) {
            JSONObject previous = new JSONObject(Files.readString(sidecar));
            if (runId.equals(previous.optString("run_id"))
                    && !sameComparison(previous, owner, resource, id, actual, tolerance, maximumRatio, updateAllowed))
                throw new AssertionError("Conflicting duplicate golden comparison " + id
                        + "; the original review artifacts were preserved");
        }
        // An interrupted comparison must not leave a valid-looking old result or triplet behind.
        for (String kind : new String[]{"comparison.json", "actual.png", "expected.png", "diff.png"}) {
            Path output = artifact(stem, kind);
            requireOutput(root, output);
            Files.deleteIfExists(output);
        }
        JSONObject metadata = new JSONObject()
                .put("schema_version", 1).put("run_id", runId).put("id", id)
                .put("test_class", owner.getName()).put("update_allowed", updateAllowed)
                .put("channel_tolerance", tolerance).put("maximum_changed_ratio", maximumRatio)
                .put("actual_width", actual.getWidth()).put("actual_height", actual.getHeight())
                .put("expected_width", JSONObject.NULL).put("expected_height", JSONObject.NULL)
                .put("baseline_sha256", JSONObject.NULL).put("changed_ratio", JSONObject.NULL)
                .put("expected", JSONObject.NULL).put("diff", JSONObject.NULL)
                .put("actual", writeArtifact(root, artifact(stem, "actual.png"), png(actual)));
        byte[] source;
        try (InputStream stream = owner.getResourceAsStream(resource)) {
            if (stream == null) {
                publish(root, sidecar, metadata, "missing");
                throw new AssertionError("Missing golden " + resource + "; inspect its review artifact");
            }
            source = stream.readAllBytes();
        } catch (IOException error) {
            publish(root, sidecar, metadata, "unreadable");
            throw new AssertionError("Unreadable golden " + resource, error);
        }
        // Preserve the resource bytes, including PNG metadata, rather than re-encoding the bitmap.
        metadata.put("baseline_sha256", sha256(source));
        metadata.put("expected", writeArtifact(root, artifact(stem, "expected.png"), source));
        Bitmap expected;
        try {
            expected = BitmapFactory.decodeByteArray(source, 0, source.length);
        } catch (RuntimeException error) {
            publish(root, sidecar, metadata, "unreadable");
            throw new AssertionError("Unreadable golden " + resource, error);
        }
        if (expected == null) {
            publish(root, sidecar, metadata, "unreadable");
            throw new AssertionError("Unreadable golden " + resource);
        }
        try {
            int expectedWidth = expected.getWidth();
            int expectedHeight = expected.getHeight();
            metadata.put("expected_width", expectedWidth).put("expected_height", expectedHeight);
            boolean sameSize = expectedWidth == actual.getWidth() && expectedHeight == actual.getHeight();
            int width = Math.min(expectedWidth, actual.getWidth());
            int height = Math.min(expectedHeight, actual.getHeight());
            int[] expectedPixels = new int[width * height];
            int[] actualPixels = new int[width * height];
            expected.getPixels(expectedPixels, 0, width, 0, 0, width, height);
            actual.getPixels(actualPixels, 0, width, 0, 0, width, height);
            int[] differencePixels = actualPixels.clone();
            int changed = 0;
            for (int index = 0; index < actualPixels.length; index++) {
                if (!changed(expectedPixels[index], actualPixels[index], tolerance)) continue;
                differencePixels[index] = 0xffff00ff;
                changed++;
            }
            double ratio = sameSize ? changed / (double) Math.max(1, width * height) : 1d;
            boolean mismatch = !sameSize || ratio > maximumRatio;
            metadata.put("changed_ratio", ratio);
            if (mismatch) {
                Bitmap difference = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                try {
                    difference.setPixels(differencePixels, 0, width, 0, 0, width, height);
                    metadata.put("diff", writeArtifact(root, artifact(stem, "diff.png"), png(difference)));
                } finally {
                    difference.recycle();
                }
            }
            publish(root, sidecar, metadata, mismatch ? "mismatch" : "matched");
            if (mismatch)
                throw new AssertionError(stem.getFileName() + " golden difference was " + ratio
                        + " (expected " + expectedWidth + "x" + expectedHeight
                        + ", actual " + actual.getWidth() + "x" + actual.getHeight() + ")");
        } finally {
            expected.recycle();
        }
    }

    private static String resourceId(String resource) {
        if (resource == null || !resource.startsWith("/golden/") || !resource.endsWith(".png"))
            throw new IllegalArgumentException("Expected an absolute /golden/ PNG resource");
        String id = resource.substring("/golden/".length());
        requireSegments(id);
        return id;
    }

    private static boolean sameComparison(JSONObject previous, Class<?> owner, String resource,
                                           String id, Bitmap actual, int tolerance, double maximumRatio,
                                           boolean updateAllowed) throws Exception {
        if (!id.equals(previous.optString("id")) || !owner.getName().equals(previous.optString("test_class"))
                || updateAllowed != previous.optBoolean("update_allowed")
                || tolerance != previous.optInt("channel_tolerance")
                || Double.compare(maximumRatio, previous.optDouble("maximum_changed_ratio")) != 0
                || !sha256(png(actual)).equals(previous.getJSONObject("actual").getString("sha256"))) return false;
        try (InputStream stream = owner.getResourceAsStream(resource)) {
            return stream == null ? previous.isNull("baseline_sha256")
                    : sha256(stream.readAllBytes()).equals(previous.optString("baseline_sha256"));
        }
    }

    private static void requireSegments(String relative) {
        for (String part : relative.split("/", -1))
            if (part.isEmpty() || part.equals(".") || part.equals("..") || !part.matches("[A-Za-z0-9._-]+"))
                throw new IllegalArgumentException("Unsafe golden path: " + relative);
    }

    private static void requireOutput(Path root, Path output) throws IOException {
        if (!output.startsWith(root) || output.equals(root))
            throw new IllegalArgumentException("Golden artifact is outside the review root: " + output);
        String relative = root.relativize(output).toString().replace(File.separatorChar, '/');
        requireSegments(relative);
        if (relative.equals("review") || relative.startsWith("review/"))
            throw new IllegalArgumentException("Golden artifacts may not replace review metadata");
        for (Path path = output; path != null; path = path.getParent())
            if (Files.isSymbolicLink(path)) throw new IOException("Symlink in golden output path: " + path);
    }

    private static boolean changed(int expected, int actual, int tolerance) {
        if (tolerance == 0) return expected != actual;
        return Math.max(Math.abs(((expected >>> 16) & 255) - ((actual >>> 16) & 255)),
                Math.max(Math.abs(((expected >>> 8) & 255) - ((actual >>> 8) & 255)),
                        Math.abs((expected & 255) - (actual & 255)))) > tolerance;
    }

    private static Path artifact(Path stem, String kind) {
        return stem.resolveSibling(stem.getFileName() + "-" + kind);
    }

    private static byte[] png(Bitmap bitmap) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes))
            throw new IOException("Unable to encode golden PNG");
        return bytes.toByteArray();
    }

    private static JSONObject writeArtifact(Path root, Path output, byte[] bytes) throws Exception {
        write(root, output, bytes);
        return new JSONObject().put("path", root.relativize(output).toString().replace(File.separatorChar, '/'))
                .put("sha256", sha256(bytes));
    }

    private static void publish(Path root, Path output, JSONObject metadata, String status) throws Exception {
        metadata.put("status", status);
        write(root, output, (metadata.toString(2) + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private static void write(Path root, Path output, byte[] bytes) throws IOException {
        requireOutput(root, output);
        Files.createDirectories(output.getParent());
        Path pending = Files.createTempFile(output.getParent(), ".golden-", ".tmp");
        try {
            Files.write(pending, bytes);
            try {
                Files.move(pending, output, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(pending, output, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    private static String sha256(byte[] bytes) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder text = new StringBuilder(64);
        for (byte value : digest) text.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
        return text.toString();
    }
}
