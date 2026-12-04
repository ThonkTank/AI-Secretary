package de.thonktank.autosecretary;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.Test;

/** Checks presentation code that shares the Android module with concrete database adapters. */
public final class ArchitectureBoundaryTest {
    private static final Set<String> DATABASE_WIRING = Set.of(
            "AppDatabase.java", "AppContainer.java", "ApplicationUseCaseComposition.java");
    private static final Set<String> PRESENTATION_PACKAGES = Set.of("presentation", "ui", "editor", "widget");
    private static final Pattern STORAGE = Pattern.compile(
            "androidx\\.room\\.|\\.data\\.local\\.|\\bAppDatabase\\b|\\bcontainer\\.database\\b");

    @Test public void presentationDoesNotAccessRoomOrLocalStorage() throws Exception {
        for (String language : List.of("java", "kotlin")) {
            Path root = Path.of("src/main", language, "de/thonktank/autosecretary");
            assertTrue(Files.isDirectory(root));
            try (var sources = Files.walk(root)) {
                for (Path file : sources.filter(Files::isRegularFile).toList()) {
                    Path name = root.relativize(file);
                    boolean isPresentation = name.getNameCount() == 1
                            ? !DATABASE_WIRING.contains(name.toString())
                            : PRESENTATION_PACKAGES.contains(name.getName(0).toString());
                    if (isPresentation && (file.toString().endsWith(".java") || file.toString().endsWith(".kt")))
                        assertFalse(file + " accesses concrete storage", STORAGE.matcher(Files.readString(file)).find());
                }
            }
        }
    }
}
