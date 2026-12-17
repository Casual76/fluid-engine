package dev.antigravity.fluidengine.sample

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isHeading

/**
 * Il titolo piccolo della barra di `FluidScreen`, e quello grande nella pagina. R39 · A11-E7: da agganciato il piccolo è
 * un'intestazione anche lui, quindi «non è un'intestazione» non basta più a riconoscerlo.
 */
internal val isDockedTitle: SemanticsMatcher = hasTestTag("fluid-titolo:agganciato")
internal val isLargeTitle: SemanticsMatcher = isHeading() and !isDockedTitle

internal val SemanticsNode.dockedTitle: Boolean get() = isDockedTitle.matches(this)
internal val SemanticsNode.largeTitle: Boolean get() = isLargeTitle.matches(this)
