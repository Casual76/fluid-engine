package dev.antigravity.fluidengine.sample

import java.net.URL
import java.net.URLClassLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Test

/**
 * R10-A · Perché la galleria perdeva la scena dopo la ricreazione vera (Home, processo ucciso, riapertura: turno A del Tab
 * S9, 29/11). Dalla R9 le pagine della galleria passano da `FluidTabPages`, che mette ogni pagina sotto `key(pagina)`. Lo
 * stato salvato di una scena (`rememberSaveable`: il visore aperto, il foglio di condivisione, il testo di «Segnala un
 * problema») si ritrova per la chiave composta della posizione, e la chiave composta contiene `hashCode()` della pagina.
 * `GalleryEntry.Page` è una data class con dentro un enum, e l'`hashCode()` di un enum è quello dell'oggetto: in un
 * processo nuovo è un altro numero, la chiave composta cambia e lo stato salvato non si ritrova. Nella stessa JVM (le prove
 * con `recreate()`) il numero resta uguale e il difetto non si vede.
 *
 * Qui il «processo nuovo» è un caricatore di classi nuovo: le classi della pila della galleria caricate da capo, con
 * costanti di enum nuove, come le carica Android dopo `am kill`. La chiave di una pagina deve avere lo stesso `hashCode()`.
 */
class R10aGalleryKeyTest {

  /** Carica da capo le classi della galleria che cominciano con [Prefix]; il resto (Kotlin, Compose) dal genitore. */
  private class FreshProcess(parent: ClassLoader) : URLClassLoader(arrayOf(location()), parent) {
    override fun loadClass(name: String, resolve: Boolean): Class<*> = synchronized(this) {
      if (name.startsWith(Prefix)) {
        (findLoadedClass(name) ?: findClass(name)).also { if (resolve) resolveClass(it) }
      } else {
        super.loadClass(name, resolve)
      }
    }

    companion object {
      const val Prefix = "dev.antigravity.fluidengine.sample.Gallery"

      fun location(): URL = GalleryEntry::class.java.protectionDomain.codeSource.location
    }
  }

  private fun pageClass(loader: ClassLoader): Class<*> = Class.forName("dev.antigravity.fluidengine.sample.GalleryPage", true, loader)

  /** L'`hashCode()` di `GalleryEntry.Page(GalleryPage.<page>)` con le classi di [loader]. */
  private fun pageHash(loader: ClassLoader, page: String): Int {
    val pages = pageClass(loader)
    val constant = pages.getField(page).get(null)
    val entry = Class.forName("dev.antigravity.fluidengine.sample.GalleryEntry\$Page", true, loader)
      .getConstructor(pages)
      .newInstance(constant)
    return entry.hashCode()
  }

  private fun tabHash(loader: ClassLoader, route: String): Int =
    Class.forName("dev.antigravity.fluidengine.sample.GalleryEntry\$Tab", true, loader)
      .getConstructor(String::class.java)
      .newInstance(route)
      .hashCode()

  @Test fun laChiaveDiUnaPaginaHaLoStessoHashCodeInUnProcessoNuovo() {
    val here = GalleryEntry::class.java.classLoader!!
    FreshProcess(here).use { first ->
      FreshProcess(here).use { second ->
        assertNotSame("le classi della galleria sono caricate da capo", pageClass(here), pageClass(first))
        for (page in listOf("NewElements", "Visori", "ToTry", "LongLists", "DynamicElements")) {
          val now = pageHash(here, page)
          assertEquals("$page in un processo nuovo", now, pageHash(first, page))
          assertEquals("$page in un altro processo ancora", now, pageHash(second, page))
        }
        // Le schede sono stringhe: uguali da sempre (è il controllo che il caricatore nuovo non cambi da sé i numeri).
        assertEquals(tabHash(here, RouteChrome), tabHash(first, RouteChrome))
      }
    }
  }

  @Test fun lUguaglianzaDelleChiaviNonCambia() {
    assertEquals(GalleryEntry.Page(GalleryPage.NewElements), GalleryEntry.Page(GalleryPage.NewElements))
    assertEquals(GalleryEntry.Page(GalleryPage.NewElements).hashCode(), GalleryEntry.Page(GalleryPage.NewElements).hashCode())
    assertNotEquals(GalleryEntry.Page(GalleryPage.NewElements), GalleryEntry.Page(GalleryPage.Visori))
    assertNotEquals(GalleryEntry.Page(GalleryPage.NewElements), GalleryEntry.Tab(RouteChrome))
  }
}
