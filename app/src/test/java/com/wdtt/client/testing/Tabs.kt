package com.wdtt.client.testing

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText

/**
 * The tab of the tab bar with this label, not the title of the screen of the same name: the
 * screens stay composed beside the shown one, so «Обход» or «Настройки» is there twice. On
 * New Year days the label is the description of the tab's figure.
 */
fun SemanticsNodeInteractionsProvider.tab(label: String) = onNode(
    (hasText(label) or hasContentDescription(label)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab),
)

/**
 * The scrollable list of the screen in view: the lists of the kept screens beside it are
 * composed too, out of view.
 */
fun SemanticsNodeInteractionsProvider.shownList(): androidx.compose.ui.test.SemanticsNodeInteraction {
    val all = onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction())
    val i = all.fetchSemanticsNodes().indexOfFirst { it.boundsInRoot.left > -1f && it.boundsInRoot.left < it.boundsInRoot.width / 2f }
    return all[i.coerceAtLeast(0)]
}
