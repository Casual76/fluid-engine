package dev.antigravity.fluidengine.wear.tiles

import android.content.ComponentName
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.LayoutElementBuilders as Layout
import androidx.wear.protolayout.material3.materialScope
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R39CV10TileTest {
  private val status = FluidWearStatus("ore", "Lezione", "10:00", progress = 0.5f, updatedAtMillis = 1, staleAfterMillis = 2)
  private fun tile(content: FluidTileContent): Layout.Box {
    val device = DeviceParametersBuilders.DeviceParameters.Builder()
      .setScreenWidthDp(192).setScreenHeightDp(192).setScreenDensity(2f).setFontScale(1f)
      .setScreenShape(DeviceParametersBuilders.SCREEN_SHAPE_ROUND).build()
    return materialScope(RuntimeEnvironment.getApplication(), device, allowDynamicTheme = false) {
      fluidTile(content)
    } as Layout.Box
  }

  @Test fun allaScadenzaSparisceAncheIlProgressoNelModello() {
    assertEquals(0.5f, FluidTileContent.of(status, 1).progress)
    assertNull(FluidTileContent.of(status, 2).progress)
  }

  @Test fun unaCopiaScadutaNonDisegnaLanello() {
    val current = FluidTileContent.of(status, 1)
    assertEquals(2, tile(current).contents.size)
    assertEquals(1, tile(current.copy(stale = true)).contents.size)
  }

  @Test fun linkSoloSulTastoDiBordo() {
    val activity = ComponentName("dev.esempio", "dev.esempio.Agenda")
    val link = "agenda://oggi/3"
    val action = FluidTileAction("Apri", activity, deepLink = link)
    val clicks = mutableMapOf<String, ActionBuilders.Action>()
    fun visit(element: Layout.LayoutElement) {
      val modifiers = when (element) {
        is Layout.Box -> element.modifiers.also { element.contents.forEach(::visit) }
        is Layout.Column -> element.modifiers.also { element.contents.forEach(::visit) }
        is Layout.Row -> element.modifiers.also { element.contents.forEach(::visit) }
        else -> null
      }
      val click = modifiers?.clickable
      click?.onClick?.let { clicks[click.id] = it }
    }
    visit(tile(FluidTileContent.of(status, 2, action)))
    val target = (clicks.getValue(action.id) as ActionBuilders.LaunchAction).androidActivity!!
    assertEquals(activity.className, target.className)
    val extra = target.keyToExtraMapping.getValue(FluidTileAction.DeepLinkExtra) as ActionBuilders.AndroidStringExtra
    assertEquals(link, extra.value)
    assertTrue(clicks.toString(), clicks["fluid-tile"] is ActionBuilders.LoadAction)
    assertTrue(FluidTileAction("Riprova").toAction() is ActionBuilders.LoadAction)
  }
}
