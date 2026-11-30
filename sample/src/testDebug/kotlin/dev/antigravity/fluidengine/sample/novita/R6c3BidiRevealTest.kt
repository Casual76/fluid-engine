@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.ui.fluid.FluidRevealingText
import dev.antigravity.fluidengine.ui.fluid.FluidTextArrival
import dev.antigravity.fluidengine.ui.fluid.LocalFluidRevealProbe
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import java.util.Locale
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
 * R6-C3 (review R6 W3, Sol 2) · Il testo che arriva su una riga **mista**: italiano ed ebraico sulla stessa riga, il
 * paragrafo da sinistra a destra e il tratto ebraico da destra a sinistra. Fino alla R6-C3 il ritaglio del testo vero
 * andava dall'inizio della riga al «fronte» (il primo carattere non ancora a fuoco) nel verso del paragrafo, e le celle dei
 * caratteri in volo dal bordo di un carattere a quello del successivo: nel tratto ebraico il fronte cade dall'altra parte,
 * e il ritaglio nascondeva la lettera già letta e mostrava in anticipo quelle in arrivo.
 *
 * La prova guarda i **pixel** (PixelCopy), come quelle di M7: la riga «ABC א» è già in vista, arriva «בג» nello stesso
 * aggiornamento, e fotogramma per fotogramma si misura l'inchiostro sopra ogni lettera, dove il layout la mette.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class R6c3BidiRevealTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advance(millis: Long) = repeat(((millis + 15) / 16).toInt()) { frame() }

  private fun show(content: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidMotionPolicyProvider(FluidMotionPolicy.Default) {
          Box(Modifier.background(Color.White).padding(24.dp)) { content() }
        }
      }
    }
  }

  /** La finestra di un fotogramma; l'inchiostro è quanto è scuro un pixel (0 bianco, 1 nero). */
  private class Shot(private val image: Bitmap) {
    fun ink(r: Rect): Float {
      val l = r.left.toInt().coerceIn(0, image.width)
      val t = r.top.toInt().coerceIn(0, image.height)
      val rr = kotlin.math.ceil(r.right).toInt().coerceIn(l, image.width)
      val b = kotlin.math.ceil(r.bottom).toInt().coerceIn(t, image.height)
      if (rr <= l || b <= t) return 0f
      val row = IntArray(rr - l)
      var sum = 0f
      for (y in t until b) {
        image.getPixels(row, 0, row.size, l, y, row.size, 1)
        for (c in row) {
          val luma = (android.graphics.Color.red(c) + android.graphics.Color.green(c) + android.graphics.Color.blue(c)) / (3f * 255f)
          sum += (1f - luma).coerceIn(0f, 1f)
        }
      }
      return sum
    }
  }

  /** Come le prove di M7: una ridisegnata forzata, poi `PixelCopy` della finestra intera. */
  private fun shot(): Shot {
    val window = compose.activity.window
    val view = window.decorView
    val node = android.graphics.RenderNode("R6C3")
    node.setPosition(0, 0, view.width, view.height)
    val canvas = node.beginRecording()
    try { view.draw(canvas) } finally { node.endRecording() }
    val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return Shot(image)
  }

  private class Placed {
    var layout: TextLayoutResult? = null
    var origin: Offset = Offset.Zero

    /** La colonna del carattere [index] sul layout di adesso, alta quanto la riga più [padY] sopra e sotto. */
    fun box(index: Int, padY: Float): Rect {
      val b = layout!!.getBoundingBox(index)
      return Rect(b.left + origin.x, b.top + origin.y - padY, b.right + origin.x, b.bottom + origin.y + padY)
    }
  }

  @Test fun `una riga mista che si allunga non nasconde la lettera letta e non mostra prima quelle in arrivo`() {
    val placed = Placed()
    val text = mutableStateOf("ABC א")
    // Il tempo di ogni lettera nuova, fotogramma per fotogramma: −1 in attesa, da 0 a 1 in volo.
    val progress = HashMap<Int, Float>()
    show {
      CompositionLocalProvider(
        LocalFluidRevealProbe provides { tracker, now ->
          if (now != Long.MIN_VALUE) {
            progress.clear()
            for (t in tracker.revealing) progress[t.start] = t.progress(now)
          }
        },
      ) {
        FluidRevealingText(
          AnnotatedString(text.value),
          TextStyle(fontSize = 32.sp),
          Color.Black,
          Modifier.onGloballyPositioned { placed.origin = it.positionInWindow() },
          onTextLayout = { placed.layout = it },
          arrival = FluidTextArrival.Streaming,
        )
      }
    }
    advance(400)
    // «ABC א» è già dentro (il primo testo non si anima); ora arriva il resto della parola ebraica.
    text.value = "ABC אבג"
    class Row(val ms: Int, val alef: Float, val incoming: Float, val bet: Float, val gimel: Float)
    val rows = ArrayList<Row>()
    val pad = 12f
    for (i in 1..60) {
      frame()
      val s = shot()
      val layout = placed.layout!!
      if (layout.layoutInput.text.text != "ABC אבג") continue
      rows += Row(
        i * 16,
        s.ink(placed.box(4, pad)),
        s.ink(placed.box(5, pad)) + s.ink(placed.box(6, pad)),
        progress[5] ?: 1f,
        progress[6] ?: 1f,
      )
    }
    val final = shot()
    val layout = placed.layout!!
    val alefBox = placed.box(4, pad)
    val betBox = placed.box(5, pad)
    val gimelBox = placed.box(6, pad)
    val alefFull = final.ink(alefBox)
    val incomingFull = final.ink(betBox) + final.ink(gimelBox)
    val table = rows.joinToString("\n") {
      "%4d ms  א %6.1f  בג %6.1f  ב %5.2f  ג %5.2f".format(Locale.ROOT, it.ms, it.alef, it.incoming, it.bet, it.gimel)
    }
    println(
      "R6-C3 · riga mista: א ${alefBox.left}..${alefBox.right}, ב ${betBox.left}..${betBox.right}, " +
        "ג ${gimelBox.left}..${gimelBox.right}; a fine corsa א $alefFull, בג $incomingFull\n$table",
    )
    // Il layout riordina davvero: nel tratto ebraico la prima lettera sta a destra delle altre.
    assertTrue("il tratto ebraico va da destra a sinistra: א ${alefBox.left}, ב ${betBox.left}, ג ${gimelBox.left}",
      alefBox.left > betBox.left && betBox.left > gimelBox.left)
    assertTrue("le lettere si disegnano: א $alefFull, בג $incomingFull", alefFull > 20f && incomingFull > 20f)
    assertTrue("la riga nuova si è vista: ${rows.size} fotogrammi", rows.size >= 20)
    // Finché tutte e due aspettano: la lettera letta è intera, quelle in arrivo non si vedono.
    val waiting = rows.filter { it.bet < 0f && it.gimel < 0f }
    assertTrue("c'è un'attesa da guardare\n$table", waiting.isNotEmpty())
    for (r in waiting) {
      assertTrue("${r.ms} ms: la lettera già letta è sparita (${r.alef} su $alefFull)\n$table", r.alef >= 0.85f * alefFull)
      assertTrue("${r.ms} ms: la lettera letta è disegnata due volte (${r.alef} su $alefFull)\n$table", r.alef <= 1.2f * alefFull)
      assertTrue("${r.ms} ms: le lettere in arrivo si vedono prima del loro arrivo (${r.incoming} su $incomingFull)\n$table",
        r.incoming <= 0.08f * incomingFull)
    }
    // Per tutto l'arrivo la lettera letta resta: l'alone di quelle in volo può solo aggiungere.
    for (r in rows) {
      assertTrue("${r.ms} ms: la lettera già letta si spegne (${r.alef} su $alefFull)\n$table", r.alef >= 0.85f * alefFull)
    }
    // Mentre arrivano crescono, e alla fine ci sono intere: nessuna resta fuori dal suo disegno.
    val flying = rows.filter { it.bet in 0f..0.999f }
    assertTrue("ב vola per qualche fotogramma\n$table", flying.size >= 5)
    assertTrue("a metà corsa ב si vede\n$table", rows.any { it.bet in 0.5f..0.9f && it.incoming >= 0.2f * incomingFull })
  }
}
