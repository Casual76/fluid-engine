package dev.antigravity.fluidengine.ui.fluid.toolbar

import android.app.Activity
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
import android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
import android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
import android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED
import android.view.WindowManager.LayoutParams.SOFT_INPUT_IS_FORWARD_NAVIGATION
import android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * F9.16c · La finestra resta ferma anche quando Android ricalcola da sé il modo della tastiera ([FluidFieldWindowLease]).
 *
 * Una finestra nata senza un modo dichiarato (un'Activity Compose di serie) lo fa scegliere ad Android, e Android lo
 * risceglie a ogni cambio di visibilità di una sua vista: quando l'app lascia il primo piano e ci torna, la vista radice
 * viene nascosta e rimostrata. Senza la cura il modo portato dal campo (`adjustNothing`) tornava `adjustPan`, e il campo
 * che sale con la tastiera da sé contava la tastiera due volte (Tab S9, 30 novembre 2026, «Chiedi ad Aria»).
 *
 * Si guarda il modo che il `ViewRootImpl` manda al window manager (la sua copia `mWindowAttributes`), non quello della
 * `Window`: è quello che decide se la finestra si sposta.
 *
 * E all'uscita il campo rimette il modo di prima anche dove prima non ci riusciva: in un'app senza modo (zero, che
 * `Window.setSoftInputMode` non scrive) e dopo che Android ha tolto dagli attributi il segno dell'arrivo
 * (`isForwardNavigation`). Senza, il modo del campo restava nella finestra, e il campo dopo lo prendeva per quello
 * dell'app: non teneva più ferma la finestra.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FluidFieldWindowLeaseTest {

  private val controller = Robolectric.buildActivity(Activity::class.java).create()
  private val activity: Activity get() = controller.get()
  private lateinit var view: View

  private fun frames(count: Int = 4) = repeat(count) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }

  /** La finestra in scena con una vista di contenuto, come quella di Compose. [mode] è il modo dichiarato dall'app. */
  private fun show(mode: Int? = null) {
    if (mode != null) activity.window.setSoftInputMode(mode)
    view = View(activity)
    activity.setContentView(view)
    controller.start().resume().visible()
    frames()
  }

  private fun sent(): Int {
    val viewRoot = activity.window.decorView.parent
    val field = viewRoot.javaClass.getDeclaredField("mWindowAttributes").apply { isAccessible = true }
    return (field.get(viewRoot) as WindowManager.LayoutParams).softInputMode and SOFT_INPUT_MASK_ADJUST
  }

  private fun window(): Int = activity.window.attributes.softInputMode and SOFT_INPUT_MASK_ADJUST

  /** L'app lascia il primo piano e ci torna: Android nasconde e rimostra la vista radice (`ActivityThread.updateVisibility`). */
  private fun awayAndBack() {
    activity.window.decorView.visibility = View.INVISIBLE
    frames()
    activity.window.decorView.visibility = View.VISIBLE
    frames()
  }

  private fun acquire(of: View = view) {
    FluidFieldWindowLease.acquire(activity.window, of)
    frames()
  }

  private fun release(of: View = view) {
    FluidFieldWindowLease.release(activity.window, of)
    frames()
  }

  @Test fun `senza campo Android sceglie da solo il modo che sposta la finestra`() {
    show()
    assertEquals("la premessa: una finestra senza modo dichiarato e senza contenitori che scorrono", SOFT_INPUT_ADJUST_PAN, sent())
    awayAndBack()
    assertEquals(SOFT_INPUT_ADJUST_PAN, sent())
    assertFalse(view.isScrollContainer)
  }

  @Test fun `col campo il modo non torna adjustPan quando l'app torna in primo piano`() {
    show()
    acquire()
    assertEquals(SOFT_INPUT_ADJUST_NOTHING, window())
    assertEquals("il modo arriva al window manager", SOFT_INPUT_ADJUST_NOTHING, sent())
    awayAndBack()
    assertEquals("la Window non cambia", SOFT_INPUT_ADJUST_NOTHING, window())
    assertEquals("Android ricalcola: con la vista dichiarata «fa posto da sé» sceglie adjustResize, non adjustPan",
      SOFT_INPUT_ADJUST_RESIZE, sent())
    awayAndBack()
    assertEquals("anche la seconda volta", SOFT_INPUT_ADJUST_RESIZE, sent())
  }

  @Test fun `uscito il campo la vista torna com'era e Android sceglie di nuovo da sé`() {
    show()
    acquire()
    assertTrue(view.isScrollContainer)
    release()
    assertFalse("la dichiarazione dura quanto il campo", view.isScrollContainer)
    assertEquals("e la Window torna senza modo, com'era", SOFT_INPUT_ADJUST_UNSPECIFIED, window())
    awayAndBack()
    assertEquals("senza campo il modo è di nuovo quello di Android", SOFT_INPUT_ADJUST_PAN, sent())
  }

  @Test fun `due campi nella stessa finestra - la finestra resta ferma finché esce l'ultimo`() {
    show()
    acquire()
    acquire()
    release()
    assertTrue("ne resta uno", view.isScrollContainer)
    awayAndBack()
    assertEquals(SOFT_INPUT_ADJUST_RESIZE, sent())
    release()
    assertFalse(view.isScrollContainer)
  }

  @Test fun `il campo rimette il modo di prima anche dopo che Android ha tolto il segno dell'arrivo`() {
    // Al lancio Android aggiunge agli attributi `isForwardNavigation`; al primo ritorno in primo piano lo toglie e li
    // rimanda al window manager (`ActivityThread.handleResumeActivity`).
    show(SOFT_INPUT_IS_FORWARD_NAVIGATION)
    acquire()
    assertEquals(SOFT_INPUT_IS_FORWARD_NAVIGATION or SOFT_INPUT_ADJUST_NOTHING, activity.window.attributes.softInputMode)
    val attributes = activity.window.attributes
    attributes.softInputMode = attributes.softInputMode and SOFT_INPUT_IS_FORWARD_NAVIGATION.inv()
    activity.windowManager.updateViewLayout(activity.window.decorView, attributes)
    awayAndBack()
    release()
    assertEquals("uscito il campo, il modo dell'app torna: nessuno", 0, activity.window.attributes.softInputMode)
    // Il campo dopo tiene di nuovo ferma la finestra: non prende il suo vecchio modo per quello dell'app.
    awayAndBack()
    assertEquals(SOFT_INPUT_ADJUST_PAN, sent())
    acquire()
    assertTrue(view.isScrollContainer)
    assertEquals(SOFT_INPUT_ADJUST_NOTHING, sent())
    awayAndBack()
    assertEquals(SOFT_INPUT_ADJUST_RESIZE, sent())
    release()
  }

  @Test fun `una vista che faceva già posto da sé lo fa anche dopo`() {
    show()
    view.isScrollContainer = true
    acquire()
    release()
    assertTrue("non era del campo: resta", view.isScrollContainer)
  }

  @Test fun `un'app che dichiara il suo modo non viene toccata`() {
    show(SOFT_INPUT_ADJUST_RESIZE)
    acquire()
    assertEquals(SOFT_INPUT_ADJUST_RESIZE, window())
    assertFalse("il modo dell'app non si ricalcola: non serve dichiarare niente", view.isScrollContainer)
    awayAndBack()
    assertEquals(SOFT_INPUT_ADJUST_RESIZE, sent())
    release()
    assertEquals(SOFT_INPUT_ADJUST_RESIZE, window())
  }

  // --- Il modo riportato al ritorno (questa parte non c'è sul codice di prima) ----------------------------------------

  @Test fun `tornata in primo piano il modo del campo torna al window manager`() {
    show()
    acquire()
    awayAndBack()
    assertEquals("dopo il ricalcolo di Android", SOFT_INPUT_ADJUST_RESIZE, sent())
    FluidFieldWindowLease.refresh(activity.window, view)
    frames()
    assertEquals("alla ripresa torna quello del campo", SOFT_INPUT_ADJUST_NOTHING, sent())
    release()
    awayAndBack()
    FluidFieldWindowLease.refresh(activity.window, view)
    frames()
    assertEquals("senza campo non si riporta niente", SOFT_INPUT_ADJUST_PAN, sent())
  }
}
