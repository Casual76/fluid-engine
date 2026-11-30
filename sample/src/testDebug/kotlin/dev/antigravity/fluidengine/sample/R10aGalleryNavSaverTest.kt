package dev.antigravity.fluidengine.sample

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R10-A · La pila della galleria in un `Bundle` ([GalleryNav.Saver]): torna uguale, e un nome che la build non conosce
 * più si salta invece di far cadere la galleria.
 */
class R10aGalleryNavSaverTest {
  private val scope = SaverScope { true }

  @Test fun laPilaTornaUguale() {
    val nav = GalleryNav(GalleryNav.Launch)
    nav.openTab(RouteChrome)
    nav.open(GalleryPage.NewElements)
    val saved = with(GalleryNav.Saver) { scope.save(nav) }!!
    assertEquals(listOf("tab:material", "page:ToTry", "tab:chrome", "page:NewElements"), saved)
    val back = GalleryNav.Saver.restore(saved)!!
    assertEquals(nav.stack, back.stack)
    assertEquals(GalleryPage.NewElements, back.page)
    assertTrue("indietro torna alla scheda", back.back())
    assertEquals(GalleryEntry.Tab(RouteChrome), back.current)
  }

  @Test fun unNomeSconosciutoSiSalta() {
    val back = GalleryNav.Saver.restore(arrayListOf("tab:material", "page:PaginaCheNonCePiu", "page:Visori"))!!
    assertEquals(listOf(GalleryEntry.Tab(RouteMaterial), GalleryEntry.Page(GalleryPage.Visori)), back.stack)
    assertNull("niente di leggibile: la galleria parte dagli extra", GalleryNav.Saver.restore(arrayListOf("altro")))
  }

  @Test fun ogniPostoHaUnTestoCheTornaLoStessoPosto() {
    val entries = GalleryPage.entries.map { GalleryEntry.Page(it) } +
      listOf(RouteMaterial, RoutePlayground, RouteControls, RouteChrome, RouteSettings).map { GalleryEntry.Tab(it) }
    for (entry in entries) assertEquals(entry, galleryEntryOf(galleryEntryKey(entry)))
  }
}
