package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationPrimaryAction
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.109 · M-114 di Pampa Mail: sul telefono in orizzontale (800 × 360 dp, densità 1) la barra laterale aperta a mano non
 * ci sta e scorre. Prima non c'era nessun segno che sotto ci fosse altro, e la casella scelta (l'ultima di «Lavoro»)
 * restava sotto il bordo.
 *
 * - **la casella scelta è in vista** appena la barra si apre: tutta dentro il vetro. Sulla base sta sotto il bordo;
 * - **la barretta compare e se ne va**: una striscia di 5 dp sul bordo di fine del vetro, mezzo secondo dopo l'apertura e
 *   tre secondi dopo, deve cambiare (c'è la barretta, poi non c'è più). Sulla base è uguale (nessun segno);
 * - **tutto ci sta, niente barretta** (una cartella sola, finestra alta 700 dp): la stessa striscia non cambia.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w800dp-h360dp-mdpi")
class F8p109SidebarLandscapeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val zones = listOf(
    FluidTabItem("posta", "Posta", FluidIcons.Inbox),
    FluidTabItem("raccolte", "Raccolte", FluidIcons.Layers),
    FluidTabItem("chat", "Chat", FluidIcons.Forum),
  )

  private fun groups(many: Boolean) = if (many) {
    listOf(
      FluidSidebarGroup(
        "Tutte le caselle",
        listOf(
          FluidSidebarItem("arrivo", "Posta in arrivo", FluidIcons.Inbox),
          FluidSidebarItem("inviati", "Inviati", FluidIcons.Folder),
          FluidSidebarItem("bozze", "Bozze", FluidIcons.Folder),
          FluidSidebarItem("cestino", "Cestino", FluidIcons.Folder),
        ),
      ),
      FluidSidebarGroup(
        "Lavoro",
        listOf(
          FluidSidebarItem("lavoro", "Posta in arrivo", FluidIcons.Inbox),
          FluidSidebarItem("progetti", "Progetti", FluidIcons.Folder),
          FluidSidebarItem("fatture", "Fatture", FluidIcons.Folder),
          FluidSidebarItem("archivio", "Archivio", FluidIcons.Folder),
        ),
      ),
    )
  } else {
    listOf(FluidSidebarGroup("Lavoro", listOf(FluidSidebarItem("archivio", "Archivio", FluidIcons.Folder))))
  }

  private fun show(many: Boolean) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }, systemBars = false) {
        FluidAdaptiveNavigation(
          zones, "posta", {},
          options = FluidAdaptiveNavigationOptions(
            primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) {},
            sidebar = FluidNavigationSidebar(groups(many), selectedKey = "archivio", title = "Cartelle"),
          ),
        ) { Box(Modifier.fillMaxSize()) { Text("Pagina") } }
      }
    }
    advance(1_200)
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun node(tag: String) =
    compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().first()

  private fun panel(): Rect = node("fluid-sidebar").boundsInRoot

  /** Apre la barra col ☰ (sotto gli 840 dp resta ripiegata). */
  private fun open() {
    compose.runOnIdle { node("fluid-sidebar-toggle").config[SemanticsActions.OnClick].action?.invoke() }
  }

  private fun capture(rect: Rect): IntArray {
    val region = android.graphics.Rect(rect.left.roundToInt(), rect.top.roundToInt(), rect.right.roundToInt(),
      rect.bottom.roundToInt())
    val bitmap = Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888)
    compose.runOnIdle {
      PixelCopy.request(compose.activity.window, region, bitmap, { assertEquals(PixelCopy.SUCCESS, it) },
        Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    bitmap.recycle()
    return pixels
  }

  /** La striscia sul bordo di fine del vetro, dove sta la barretta: 5 dp dentro il bordo, senza gli angoli. */
  private fun strip(): Rect = panel().let { Rect(it.right - 7f, it.top + 16f, it.right - 2f, it.bottom - 16f) }

  /** Quanti pixel cambiano fra due catture della stessa striscia. */
  private fun changed(a: IntArray, b: IntArray): Int = a.indices.count { i ->
    intArrayOf(16, 8, 0).sumOf { shift -> abs((a[i] shr shift and 0xff) - (b[i] shr shift and 0xff)) } > 24
  }

  @Test fun `in orizzontale la casella scelta e' in vista appena la barra si apre`() {
    show(many = true)
    open()
    advance(1_200)
    val glass = panel()
    val row = node("fluid-sidebar-section-archivio")
    val top = row.positionInRoot.y
    val bottom = top + row.size.height
    println("F8p109SidebarLandscape vetro ${glass.top}..${glass.bottom}, casella scelta $top..$bottom")
    assertTrue("la casella scelta finisce a $bottom, sotto il vetro che finisce a ${glass.bottom}", bottom <= glass.bottom + 0.5f)
    assertTrue("la casella scelta comincia a $top, sopra il vetro che comincia a ${glass.top}", top >= glass.top - 0.5f)
  }

  @Test fun `in orizzontale la barretta di scorrimento compare all'apertura e poi se ne va`() {
    show(many = true)
    open()
    advance(500)
    val strip = strip()
    val early = capture(strip)
    advance(3_000)
    val late = capture(strip)
    val count = changed(early, late)
    println("F8p109SidebarLandscape striscia $strip: $count pixel cambiati fra 0,5 s e 3,5 s")
    assertTrue("nessuna barretta sul bordo della barra che scorre ($count pixel cambiati)", count >= 30)
  }

  @Test @Config(qualifiers = "it-w800dp-h700dp-mdpi")
  fun `quando tutto ci sta non compare nessuna barretta`() {
    show(many = false)
    open()
    advance(500)
    val strip = strip()
    val early = capture(strip)
    advance(3_000)
    val late = capture(strip)
    val count = changed(early, late)
    println("F8p109SidebarLandscape poche cartelle: $count pixel cambiati fra 0,5 s e 3,5 s")
    assertTrue("una barretta anche se tutto ci sta ($count pixel cambiati)", count < 5)
  }
}
