package dev.antigravity.fluidengine.ui.fluid

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsShadowCache
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * P-71, dopo il ricontrollo (R1; porta `RicontrolloP71Test` del revisore) ·
 * 1) il bitmap di `PhysicsShadowCache` contro il codice di prima (copiato qui alla lettera), byte per byte, per raggi finiti
 *    su geometrie rappresentative;
 * 2) la chiave della cache dell'ombra;
 * 3) nessun NaN o infinito arriva alla catena del raggio;
 * 4) il raggio a metà del MORPH con 1024 dp: dall'origine, e **dalla sorgente**, dove `FluidSourceJourney.drive` riceveva il
 *    raggio grezzo (2688 px al ritorno contro un mezzo lato di 262,5). Ora riceve [fluidPopoverJourneyRadiusPx], il raggio
 *    gia' limitato a metà del lato corto, come la lastra d'arrivo e il seme. Il difetto non si vedeva (ogni consumatore
 *    limita a metà lato), ma il raggio che parte dal popover e' ora lo stesso dappertutto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class P71JourneyRadiusTest {

  /** `PhysicsShadowCache.obtain` di 385b1766, senza la cache: il raggio va a Skia com'e'. */
  private fun oldShadow(paneWidth: Float, paneHeight: Float, cornerRadius: Float, blur: Float): Bitmap? {
    if (paneWidth < 1f || paneHeight < 1f || blur < 1f) return null
    val pad = blur * 2f
    val scale = 0.5f
    val bitmap = Bitmap.createBitmap(
      (((paneWidth + pad * 2f) * scale).toInt()).coerceAtLeast(2),
      (((paneHeight + pad * 2f) * scale).toInt()).coerceAtLeast(2),
      Bitmap.Config.ARGB_8888,
    )
    val canvas = android.graphics.Canvas(bitmap)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
      color = android.graphics.Color.BLACK
      maskFilter = android.graphics.BlurMaskFilter((blur * scale).coerceAtLeast(1f), android.graphics.BlurMaskFilter.Blur.NORMAL)
    }
    canvas.drawRoundRect(pad * scale, pad * scale, (pad + paneWidth) * scale, (pad + paneHeight) * scale,
      cornerRadius * scale, cornerRadius * scale, paint)
    return bitmap
  }

  private fun bytes(b: Bitmap): ByteArray = ByteBuffer.allocate(b.byteCount).also { b.copyPixelsToBuffer(it) }.array()

  private data class Case(val name: String, val w: Float, val h: Float, val r: Float)

  @Test fun ombraIdenticaPerOgniRaggioFinito() {
    val report = StringBuilder()
    var compared = 0
    var differ = 0
    for (density in listOf(2.0f, 2.625f, 3.0f)) {
      fun c(name: String, w: Float, h: Float, r: Float) = Case(name, w * density, h * density, r * density)
      val cases = listOf(
        c("popover 280x200 r22", 280f, 200f, 22f),
        c("popover 340x480 r22", 340f, 480f, 22f),
        c("popover 620x300 r32", 620f, 300f, 32f),
        c("popover 280x44 r22 (mezzo lato esatto)", 280f, 44f, 22f),
        c("popover 280x40 r22 (oltre mezzo lato)", 280f, 40f, 22f),
        c("popover 280x200 r1024 (tetto)", 280f, 200f, 1024f),
        c("popover 280x200 r2000", 280f, 200f, 2000f),
        c("popover 280x200 r100.01", 280f, 200f, 100.01f),
        c("notifica 380x76 r20", 380f, 76f, 20f),
        c("notifica 380x30 r20 (oltre mezzo lato)", 380f, 30f, 20f),
        c("barra 412x64 r32 (capsula)", 412f, 64f, 32f),
        c("barra 412x64 r40", 412f, 64f, 40f),
        c("pillola 120x44 r22", 120f, 44f, 22f),
        c("capsula 200x56 r28.5", 200f, 56f, 28.5f),
        c("quadrato 56x56 r28 (cerchio)", 56f, 56f, 28f),
        c("quadrato 56x56 r40", 56f, 56f, 40f),
        c("foglio 412x640 r38", 412f, 640f, 38f),
        c("drawer 320x915 r0", 320f, 915f, 0f),
        c("drawer 320x915 r28", 320f, 915f, 28f),
        c("menu 250x300 r22", 250f, 300f, 22f),
        c("frazionario 280.37x199.71 r22.3", 280.37f, 199.71f, 22.3f),
        c("negativo 280x200 r-5", 280f, 200f, -5f),
        c("sottile 300x1 r10", 300f, 1f / density, 10f),
      )
      for (case in cases) for (blurDp in listOf(4f, 12f, 20f, 24f, 32.5f)) {
        val blur = blurDp * density
        val old = oldShadow(case.w, case.h, case.r, blur)
        val new = PhysicsShadowCache().obtain(case.w, case.h, case.r, blur)?.asAndroidBitmap()
        compared++
        val same = when {
          old == null || new == null -> old == null && new == null
          old.width != new.width || old.height != new.height -> false
          else -> bytes(old).contentEquals(bytes(new.copy(Bitmap.Config.ARGB_8888, false)))
        }
        if (!same) {
          differ++
          report.append("DIVERSO d=$density ${case.name} blur=${blurDp}dp\n")
        }
      }
    }
    println("P71-OMBRA confronti=$compared diversi=$differ\n$report")
    assertEquals(report.toString(), 0, differ)
  }

  @Test fun chiaveDellaCacheNessunaVoceNuova() {
    val cache = PhysicsShadowCache()
    val a = cache.obtain(735f, 525f, 57.75f, 52f)
    assertSame("stessi argomenti, stessa immagine", a, cache.obtain(735f, 525f, 57.75f, 52f))
    val cap = cache.obtain(735f, 525f, 2688f, 52f)
    assertSame("due raggi oltre mezzo lato sono una voce sola", cap, cache.obtain(735f, 525f, 5000f, 52f))
    assertSame("anche l'infinito", cap, cache.obtain(735f, 525f, Float.POSITIVE_INFINITY, 52f))
    assertSame("e il mezzo lato esatto", cap, cache.obtain(735f, 525f, 262.5f, 52f))
    val zero = cache.obtain(735f, 525f, 0f, 52f)
    assertSame("NaN = zero, nessuna voce nuova", zero, cache.obtain(735f, 525f, Float.NaN, 52f))
    assertSame("negativo = zero", zero, cache.obtain(735f, 525f, -3f, 52f))
  }

  @Test fun nessunNaNONonFinitoArrivaAllaCatena() {
    val inputs = listOf(null, Dp.Unspecified, Dp(Float.NaN), Dp(-Float.NaN), Dp.Infinity, -Dp.Infinity, Dp(Float.MAX_VALUE),
      Dp(-Float.MAX_VALUE), 0.dp, Dp(-0f), 1023.99.dp, 1024.dp, 1024.01.dp)
    val panes = listOf(Rect(0f, 0f, 735f, 525f), Rect(0f, 0f, 1f, 1f), Rect.Zero, Rect(0f, 0f, 1628f, 115f))
    val out = StringBuilder()
    for (i in inputs) {
      val dp = fluidPopoverRadiusOrDefault(i)
      assertTrue("$i -> $dp", dp.value.isFinite() && dp.value >= 0f && dp.value <= 1024f)
      for (d in listOf(1f, 2.625f, 3.5f)) {
        val px = dp.value * d
        for (p in panes) {
          val rest = fluidPopoverRestRadiusPx(px, p)
          assertTrue("$i $p -> $rest", rest.isFinite() && rest >= 0f && rest <= p.minDimension / 2f)
        }
      }
      out.append("$i -> $dp; ")
    }
    println("P71-RISOLTI $out")
  }

  /**
   * Il raggio a metà del MORPH. density 2.625 (S25), pannello 280x200 dp (mezzo lato 100 dp), richiesto 1024 dp.
   * - dall'origine: `fluidPopoverMorphSlab` fra la lastra dell'ancora e la lastra d'arrivo (`endSlab` del codice, col raggio
   *   gia' limitato da `fluidPopoverRestRadiusPx`), contro un'interpolazione verso il raggio grezzo (l'ipotesi da escludere);
   * - dalla sorgente: `fluidModalSourceSlab` con la lastra d'arrivo come la costruisce `FluidSourceJourney.drive` (raggio
   *   GREZZO, 1024 dp in px) contro la stessa con il mezzo lato reale; andata e ritorno.
   */
  @Test fun raggioAMetaDelMorph() {
    val d = 2.625f
    val pane = Rect(40f, 600f, 40f + 280f * d, 600f + 200f * d)
    val requestedPx = 1024f * d
    val half = pane.minDimension / 2f
    val restPx = fluidPopoverRestRadiusPx(requestedPx, pane)
    assertEquals(half, restPx, 0f)
    val anchor = Rect(60f, 480f, 60f + 120f * d, 480f + 44f * d)
    val sb = StringBuilder("P71-MORPH mezzo lato pannello=${half}px\n")

    // Dall'origine geometrica (anchor over: partenza col raggio limitato a mezzo lato dell'ancora).
    val start = FluidForm.Slab(anchor, FluidCornerRadii.all(requestedPx.coerceAtMost(anchor.minDimension / 2f)))
    val endCode = FluidForm.Slab(pane, FluidCornerRadii.all(restPx))
    val endRaw = FluidForm.Slab(pane, FluidCornerRadii.all(requestedPx))
    var maxDeltaOrigin = 0f
    for (t in listOf(0.1f, 0.25f, 0.5f, 0.75f, 0.9f)) {
      val code = fluidPopoverMorphSlab(start, endCode, t, t, t, 1080f, 6f * d)
      val raw = fluidPopoverMorphSlab(start, endRaw, t, t, t, 1080f, 6f * d)
      val h = code.frame.minDimension / 2f
      maxDeltaOrigin = maxOf(maxDeltaOrigin, kotlin.math.abs(code.cornerRadii.topLeft - raw.cornerRadii.topLeft))
      sb.append("origine t=$t mezzo lato corrente=${h} raggio codice=${code.cornerRadii.topLeft} (${code.cornerRadii.topLeft / h}) " +
        "raggio se grezzo=${raw.cornerRadii.topLeft} (${raw.cornerRadii.topLeft / h})\n")
    }
    // Dalla sorgente: un tasto 44x44 dp con angolo 12 dp, come una lastra.
    val sourceRect = Rect(80f, 500f, 80f + 44f * d, 500f + 44f * d)
    val src = FluidForm.Slab(sourceRect, FluidCornerRadii.all(12f * d))
    // Il raggio che il popover da' a `FluidSourceJourney.drive` (FluidGlassModalPopover, il viaggio dalla sorgente).
    val endJourney = FluidForm.Slab(pane, FluidCornerRadii.all(fluidPopoverJourneyRadiusPx(requestedPx, pane)))
    val endIdeal = FluidForm.Slab(pane, FluidCornerRadii.all(half))
    var maxDeltaSource = 0f
    for (returning in listOf(false, true)) for (i in 1..39) {
      val p = i / 40f
      val a = fluidModalSourceSlab(src, endJourney, p, returning)
      val b = fluidModalSourceSlab(src, endIdeal, p, returning)
      val delta = listOf(
        a.cornerRadii.topLeft - b.cornerRadii.topLeft, a.cornerRadii.topRight - b.cornerRadii.topRight,
        a.cornerRadii.bottomRight - b.cornerRadii.bottomRight, a.cornerRadii.bottomLeft - b.cornerRadii.bottomLeft,
      ).maxOf { kotlin.math.abs(it) }
      assertEquals("la cornice e' la stessa", a.frame, b.frame)
      if (delta > 0f || i % 8 == 0) {
        val h = a.frame.minDimension / 2f
        sb.append("sorgente ${if (returning) "ritorno" else "andata"} p=$p mezzo lato=$h grezzo=${a.cornerRadii.topLeft} ideale=${b.cornerRadii.topLeft} delta=$delta\n")
      }
      maxDeltaSource = maxOf(maxDeltaSource, delta)
    }
    sb.append("MAX delta origine=${maxDeltaOrigin}px sorgente=${maxDeltaSource}px\n")
    println(sb)
    assertEquals("dall'origine il raggio e' quello limitato", 0f, maxDeltaOrigin, 0f)
    assertEquals("dalla sorgente, andata e ritorno, il raggio e' quello limitato", 0f, maxDeltaSource, 0f)
    assertEquals(half, fluidPopoverJourneyRadiusPx(requestedPx, pane), 0f)
    assertEquals(half, fluidPopoverJourneyRadiusPx(Float.POSITIVE_INFINITY, pane), 0f)
    assertEquals(0f, fluidPopoverJourneyRadiusPx(Float.NaN, pane), 0f)
  }
}
