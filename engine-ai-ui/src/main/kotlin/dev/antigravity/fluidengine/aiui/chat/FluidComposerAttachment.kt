package dev.antigravity.fluidengine.aiui.chat

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachment as UiComposerAttachment
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentStyle as UiComposerAttachmentStyle
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage

/** Lo stile dell'allegato, ora in engine-ui. */
@Deprecated(
  "Usa FluidComposerAttachmentStyle di engine-ui.",
  ReplaceWith("FluidComposerAttachmentStyle", "dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentStyle"),
)
typealias FluidComposerAttachmentStyle = UiComposerAttachmentStyle

/** Le misure dell'allegato, ora in engine-ui. */
@Deprecated(
  "Usa FluidComposerAttachmentDefaults di engine-ui.",
  ReplaceWith("FluidComposerAttachmentDefaults", "dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentDefaults"),
)
typealias FluidComposerAttachmentDefaults = dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentDefaults

/** L'allegato del composer, ora in engine-ui. */
@Deprecated(
  "Usa FluidComposerAttachment di engine-ui.",
  ReplaceWith(
    "FluidComposerAttachment(label, onRemove, modifier, style, removeDescription, onOpen, aspectRatio, preview)",
    "dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachment",
  ),
)
@Composable
fun FluidComposerAttachment(
  label: String,
  onRemove: () -> Unit,
  modifier: Modifier = Modifier,
  style: UiComposerAttachmentStyle = UiComposerAttachmentStyle.File,
  removeDescription: String = fluidLanguage().pick("Togli $label", "Remove $label"),
  onOpen: (() -> Unit)? = null,
  aspectRatio: Float? = null,
  preview: @Composable BoxScope.() -> Unit,
) {
  UiComposerAttachment(label, onRemove, modifier, style, removeDescription, onOpen, aspectRatio, preview)
}
