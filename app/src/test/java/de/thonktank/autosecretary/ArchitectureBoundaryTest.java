package de.thonktank.autosecretary;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.Test;

/** The Android presentation and persistence packages still share a compiler module. */
public final class ArchitectureBoundaryTest {
    @Test public void presentationDoesNotImportRoomOrLocalStorage() throws Exception {
        for (String language : List.of("java", "kotlin")) {
            Path presentation = Path.of("src/main", language, "de/thonktank/autosecretary/presentation");
            assertTrue(Files.isDirectory(presentation));
            try (Stream<Path> sources = Files.walk(presentation)) {
                for (Path source : sources.filter(Files::isRegularFile).toList()) {
                    for (String line : Files.readAllLines(source)) {
                        String value = line.trim();
                        if (!value.startsWith("import ")) continue;
                        assertFalse(source + " imports a Room type", value.contains("androidx.room."));
                        assertFalse(source + " imports local storage", value.contains(".data.local."));
                    }
                }
            }
        }
    }
}
