package de.thonktank.autosecretary

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToKey
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** Existing Compose test dependency, scoped to the large-catalog journey only. */
class ComposeCatalogViewport : TestRule {
    private val rule = createEmptyComposeRule()

    override fun apply(base: Statement, description: Description): Statement =
        if (description.methodName == "openAllFilterAndExpandInLargeCatalog")
            rule.apply(base, description)
        else base

    fun scrollToKey(key: String) {
        rule.onNodeWithTag("today:list").performScrollToKey(key)
    }
}
