package de.thonktank.autosecretary.update;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

public final class UpdateArchitectureBoundaryTest {
    @Test public void updateLayersOnlyKnowAllowedDependencies() throws Exception {
        for (String language : List.of("java", "kotlin")) {
            Path root = updateSources(language);
            assertNoSourceText(root.resolve("domain"), List.of(
                    "import android.", "import androidx.", "import org.json.",
                    ".update.application.", ".update.infrastructure.", ".update.presentation."));
            assertNoSourceText(root.resolve("application"), List.of(
                    "import android.", "import androidx.", "import org.json.",
                    ".update.infrastructure.", ".update.presentation."));
            assertNoSourceText(root.resolve("presentation"), List.of(
                    ".update.infrastructure.", ".data.", ".infrastructure.", "import android."));
            assertNoSourceText(root.resolve("infrastructure"), List.of(".update.presentation."));
        }
    }

    @Test public void updateTypesLiveInOneOfTheFourExplicitLayers() throws Exception {
        var layers = java.util.Set.of("domain", "application", "infrastructure", "presentation");
        var seen = new java.util.HashSet<String>();
        for (String language : List.of("java", "kotlin")) {
            Path root = updateSources(language);
            if (!Files.isDirectory(root)) continue;
            try (Stream<Path> sources = Files.walk(root)) {
                for (Path source : sources.filter(UpdateArchitectureBoundaryTest::isSource).toList()) {
                    Path name = root.relativize(source);
                    String layer = name.getName(0).toString();
                    assertTrue(source + " must belong to an update layer", layers.contains(layer));
                    seen.add(layer);
                }
            }
        }
        org.junit.Assert.assertEquals(layers, seen);
    }

    @Test public void updateUnitTestsDoNotPollOrSleep() throws Exception {
        for (String language : List.of("java", "kotlin")) {
            Path tests = Path.of("src/test", language, "de/thonktank/autosecretary/update");
            assertNoSourceText(tests, List.of("Thread." + "sleep", "void " + "await("));
        }
    }

    private static boolean isSource(Path path) {
        return path.toString().endsWith(".java") || path.toString().endsWith(".kt");
    }

    private static void assertNoSourceText(Path directory, List<String> forbidden)
            throws IOException {
        if (!Files.isDirectory(directory)) return;
        try (Stream<Path> sources = Files.walk(directory)) {
            for (Path source : sources.filter(UpdateArchitectureBoundaryTest::isSource).toList()) {
                String text = Files.readString(source, StandardCharsets.UTF_8);
                for (String value : forbidden)
                    assertFalse(source + " must not depend on " + value, text.contains(value));
            }
        }
    }

    private static Path updateSources(String language) {
        return Path.of("src/main", language, "de/thonktank/autosecretary/update");
    }
}
