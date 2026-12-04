package de.thonktank.autosecretary

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComposeThemeBoundaryTest {
    @Test
    fun editorAndManagementUseTheAppTheme() {
        val root = File("src/main/kotlin/de/thonktank/autosecretary/presentation")
        val colorLiteral = Regex("0x[0-9a-fA-F]{6,8}")
        for (feature in listOf("editor", "management")) {
            val sources = File(root, feature).walkTopDown().filter { it.extension == "kt" }.toList()
            assertTrue(feature, sources.isNotEmpty())
            for (file in sources) {
                val source = file.readText()
                assertFalse(file.path, source.contains("androidx.compose.material"))
                assertFalse(file.path, colorLiteral.containsMatchIn(source))
            }
        }
    }
}
