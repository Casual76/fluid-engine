package dev.antigravity.fluidengine.ui.fluid.transfer

import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferControls
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferOverview
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivity
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityHostState
import dev.antigravity.fluidengine.ui.fluid.activity.FluidActivityLabels
import org.junit.Assert.assertEquals
import org.junit.Test

/** Le quattro firme della pagina sono in R39ISignaturesTest. Qui la riga, la pillola e il preset. */
class R39E170TransferSignaturesTest {
  @Test fun rigaEPillolaRestanoChiamabiliComePrima() {
    val page = Class.forName("dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransfersPageKt")
    val controls = FluidTransferControls::class.java
    val callback = Function0::class.java
    val int = Int::class.javaPrimitiveType!!
    val masks = arrayOf(Composer::class.java, int, int)
    val row = page.getMethod("FluidTransferRow", FluidTransferItem::class.java, controls, Modifier::class.java, callback, *masks)
    val pill = page.getMethod("FluidTransferActivity", FluidActivityHostState::class.java, FluidTransferOverview::class.java,
      controls, callback, String::class.java, *masks)
    assertEquals(Void.TYPE, row.returnType)
    assertEquals(Void.TYPE, pill.returnType)

    val text = String::class.java
    val bool = Boolean::class.javaPrimitiveType!!
    val preset = FluidActivity.Companion::class.java.getMethod("transfer", text, callback, text, bool, text, bool,
      callback, callback, callback, callback, FluidActivityLabels::class.java, ImageVector::class.java, bool)
    assertEquals(FluidActivity::class.java, preset.returnType)
  }
}
