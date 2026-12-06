package de.thonktank.autosecretary;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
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
    private static final Path EDITOR_PRIMITIVES = Path.of("src/main/kotlin/de/thonktank/autosecretary/"
            + "presentation/editor/TaskEditorComposePrimitives.kt");
    // This narrowly scoped source check catches direct dependencies, including qualified uses and
    // aliased imports. It is not a semantic purity check of arbitrary callbacks or helper bodies.
    private static final Pattern EDITOR_RUNTIME_ACCESS = Pattern.compile(
            "\\bandroid\\.|\\bandroidx\\.(?:activity|lifecycle)\\."
                    + "|\\b(?:java\\.(?:io|nio)|kotlin\\.io|androidx\\.datastore)\\."
                    + "|\\.domain\\.|\\.infrastructure\\."
                    + "|\\bandroidx\\.compose\\.ui\\.(?:focus|window|text\\.input)\\."
                    + "|\\b(?:LocalContext|LocalView|LocalWindowInfo|LocalSoftwareKeyboardController"
                    + "|LocalLifecycleOwner|Lifecycle|LifecycleOwner|SavedStateHandle|rememberSaveable"
                    + "|LaunchedEffect|DisposableEffect|SideEffect|produceState|rememberCoroutineScope"
                    + "|FocusRequester|focusRequester|onFocusChanged|onFocusEvent|focusTarget|focusable"
                    + "|KeyboardOptions|KeyboardActions|KeyboardType|ImeAction|WindowInsets|imePadding"
                    + "|BasicTextField|TextField|EditorInput|NumberInput|LocalEditorFocusedInputTag"
                    + "|SharedPreferences|DataStore|AppContainer|ApplicationUseCaseComposition"
                    + "|Dialog|DialogProperties|AlertDialog|DatePickerDialog|TimePickerDialog)\\b"
                    + "|\\b\\w*(?:ViewModel|StateOwner|UseCases|Repository|Dao|Coordinator|HostView|StateReducer)\\b");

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

    @Test public void editorPrimitivesDoNotAccessInputRuntimeOrFeatureOwners() throws Exception {
        assertEditorPrimitivesBoundary(EDITOR_PRIMITIVES);
    }

    @Test public void editorPrimitivesBoundaryRejectsDirectRuntimeAndStorageDependencies() throws Exception {
        String source = Files.readString(EDITOR_PRIMITIVES);
        Path probe = Files.createTempFile("editor-primitives-boundary-", ".kt");
        try {
            for (String dependency : List.of(
                    "import androidx.lifecycle.Lifecycle as EditorLifecycle",
                    "private val probe = androidx.lifecycle.Lifecycle.State.RESUMED",
                    "@Composable private fun probe() = androidx.compose.ui.platform.LocalWindowInfo.current",
                    "@Composable private fun probe() = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current",
                    "private val probe = androidx.compose.ui.focus.FocusRequester()",
                    "@Composable private fun probe() = LocalEditorFocusedInputTag.current",
                    "private fun probe(owner: de.thonktank.autosecretary.TaskEditorViewModel) = owner.state()",
                    "private val probe = de.thonktank.autosecretary.AppDatabase::class",
                    "private val probe = java.io.File(\"draft\")",
                    "private val probe = android.app.AlertDialog::class",
                    "@Composable private fun probe() { androidx.compose.runtime.LaunchedEffect(Unit) {} }")) {
                int insertion = dependency.startsWith("import ") ? source.indexOf('\n') + 1 : source.length();
                Files.writeString(probe, source.substring(0, insertion) + "\n" + dependency + "\n"
                        + source.substring(insertion));
                assertThrows(dependency, AssertionError.class, () -> assertEditorPrimitivesBoundary(probe));
            }
        } finally {
            Files.deleteIfExists(probe);
        }
    }

    private static void assertEditorPrimitivesBoundary(Path file) throws IOException {
        assertTrue(Files.isRegularFile(file));
        String source = Files.readString(file);
        assertFalse(file + " accesses concrete storage", STORAGE.matcher(source).find());
        var runtime = EDITOR_RUNTIME_ACCESS.matcher(source);
        if (runtime.find())
            throw new AssertionError(file + " accesses editor runtime or feature state: " + runtime.group());
    }
}
