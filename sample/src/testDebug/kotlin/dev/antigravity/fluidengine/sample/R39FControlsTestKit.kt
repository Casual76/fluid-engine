package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.Rect as AndroidRect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import java.time.Duration
import org.junit.rules.TestRule
import org.robolectric.Shadows.shadowOf

/**
 * R39-F · Gli aiuti comuni delle prove dei controlli (A11-E18, M-152, M-167, FY-79, P-84, M-154, M-155): i fotogrammi a
 * mano, il nodo di accessibilità vero (quello che leggono TalkBack e i controlli ATF) e la trasparenza di un nodo.
 */
internal object R39FControlsTestKit {

  /** Un fotogramma: le notifiche dello snapshot, l'orologio di Compose e il looper di Robolectric. */
  fun <A : ComponentActivity> AndroidComposeTestRule<out TestRule, A>.frame() {
    Snapshot.sendApplyNotifications()
    mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  fun <A : ComponentActivity> AndroidComposeTestRule<out TestRule, A>.frames(count: Int) = repeat(count) { frame() }

  /** La `AndroidComposeView` della finestra della prova. */
  fun composeView(activity: ComponentActivity): View =
    generateSequence(listOf<View>(activity.window.decorView)) { level ->
      level.flatMap { v -> if (v is ViewGroup) (0 until v.childCount).map { v.getChildAt(it) } else emptyList() }
        .takeIf { it.isNotEmpty() }
    }.flatten().first { it.javaClass.simpleName == "AndroidComposeView" }

  /**
   * Il nodo di accessibilità di [node] come lo costruisce Compose per TalkBack (`AccessibilityNodeInfo`), o null se Compose
   * non lo dà (il nodo non è nell'albero di accessibilità: coperto, fuori dalla finestra, o senza confini).
   */
  fun accessibilityInfo(activity: ComponentActivity, node: SemanticsNode): AccessibilityNodeInfoCompat? {
    val view = composeView(activity)
    val provider = ViewCompat.getAccessibilityDelegate(view)?.getAccessibilityNodeProvider(view) ?: return null
    return provider.createAccessibilityNodeInfo(node.id)
  }

  /** I confini sullo schermo di un nodo di accessibilità. */
  fun AccessibilityNodeInfoCompat.screenBounds(): AndroidRect = AndroidRect().also { getBoundsInScreen(it) }

  /**
   * La finestra com'è disegnata adesso (`PixelCopy`, come le prove del vetro): `captureToImage` aspetta il riposo di
   * Compose, che coi fotogrammi a mano e il vetro vivo non arriva.
   */
  fun windowShot(activity: ComponentActivity): Bitmap {
    val window = activity.window
    val view = window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, bitmap, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    check(result == PixelCopy.SUCCESS) { "PixelCopy: $result" }
    return bitmap
  }

  /**
   * Quanto varia la luminanza (0–1) nel riquadro [bounds] (coordinate della radice Compose) di [shot]: zero se il
   * riquadro è di un colore solo (un'etichetta che non si disegna), molto di più dove ci sono lettere.
   */
  fun luminanceRange(activity: ComponentActivity, shot: Bitmap, bounds: Rect): Float {
    val origin = IntArray(2).also { composeView(activity).getLocationInWindow(it) }
    var min = 1f
    var max = 0f
    val left = (bounds.left.toInt() + origin[0]).coerceIn(0, shot.width)
    val right = (bounds.right.toInt() + origin[0]).coerceIn(0, shot.width)
    val top = (bounds.top.toInt() + origin[1]).coerceIn(0, shot.height)
    val bottom = (bounds.bottom.toInt() + origin[1]).coerceIn(0, shot.height)
    for (x in left until right) for (y in top until bottom) {
      val c = shot.getPixel(x, y)
      val l = (0.2126f * ((c shr 16) and 0xFF) + 0.7152f * ((c shr 8) and 0xFF) + 0.0722f * (c and 0xFF)) / 255f
      if (l < min) min = l
      if (l > max) max = l
    }
    return if (max < min) 0f else max - min
  }

  /** Se Compose considera [node] trasparente (uno strato con opacità 0 sul suo cammino): `visibleToUser` falso. */
  fun isTransparent(node: SemanticsNode): Boolean =
    node.javaClass.declaredMethods.first { it.name.startsWith("isTransparent") && it.parameterCount == 0 }
      .apply { isAccessible = true }.invoke(node) as Boolean
}
