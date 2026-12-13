package dev.antigravity.fluidengine.viewer

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import java.io.File
import java.lang.reflect.Modifier
import kotlin.coroutines.Continuation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R38 · pacchetto 12 (`r38/visori`) · **BREAKING: no.** Le firme della R37 restano nel bytecode per chi è compilato contro
 * di lei e non si ricompila (regola 3 del piano: nessun controllo automatico, la prova è a mano):
 *
 * - `FluidViewerOptions` non è più una `data class` (quattro campi nuovi, E-136, E-138, E-140): il costruttore a nove campi,
 *   quello coi valori di serie (`$default` sintetico), `copy` a nove campi e il suo `copy$default`, `component1`…`component9`
 *   restano, e danno i valori di serie per i campi nuovi;
 * - i membri nuovi delle interfacce (`FluidViewerExtension.recognizedText`, E-125; `FluidPdfTextProvider.open` col
 *   descrittore, E-128) sono **metodi di serie della JVM**: il repo non imposta `-jvm-default` e Kotlin 2.2 genera i
 *   `default` (con `DefaultImpls` accanto). La prova vera è [R37ShapedImplementations], scritto in Java come la R37 lo
 *   vedeva: compila e gira solo se i membri nuovi hanno il corpo nella JVM, come serve a una classe già compilata.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38ViewerCompatTest {

  private val options = FluidViewerOptions::class.java
  /** Il tipo JVM di `relative` (una funzione `suspend` a due argomenti: `Function3` con la continuazione). */
  private val relativeType = FluidViewerOptions::class.java.getMethod("getRelative").returnType

  private val r37Fields = listOf<Class<*>>(Integer.TYPE, Integer.TYPE, java.lang.Long.TYPE, java.lang.Boolean.TYPE,
    java.lang.Long.TYPE, java.lang.Long.TYPE, java.lang.Boolean.TYPE, java.lang.Boolean.TYPE, relativeType)

  @Test fun `il costruttore della R37 a nove campi c'e', e lascia i campi nuovi di serie`() {
    val constructor = options.getConstructor(*r37Fields.toTypedArray())
    val made = constructor.newInstance(1024, 80, 4_000_000L, false, 5L, 6L, true, true, null)
    assertEquals(1024, made.textLimitBytes)
    assertFalse(made.animateImages)
    assertTrue(made.readOnly)
    assertNull("famiglie: tutte", made.families)
    assertTrue(made.familiesFromBytes)
    assertTrue(made.extensions)
    assertTrue(made.innerFiles)
  }

  @Test fun `il costruttore coi valori di serie della R37 (con la maschera) c'e'`() {
    val marker = Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")
    val defaults = options.declaredConstructors.map { it.parameterTypes.toList() }
    assertTrue("$defaults", defaults.contains(r37Fields + Integer.TYPE + marker))
  }

  @Test fun `copy della R37 a nove campi e il suo copy$default ci sono, e tengono i campi nuovi`() {
    val copy = options.getMethod("copy", *r37Fields.toTypedArray())
    val base = FluidViewerOptions(families = setOf("data"), familiesFromBytes = false, extensions = false, innerFiles = false)
    val copied = copy.invoke(base, 1, 2, 3L, true, 4L, 5L, false, false, null) as FluidViewerOptions
    assertEquals(1, copied.textLimitBytes)
    assertEquals("il copy di prima tiene i campi nuovi dell'oggetto", setOf("data"), copied.families)
    assertFalse(copied.familiesFromBytes)
    val copyDefault = options.declaredMethods.single { it.name == "copy\$default" && it.parameterTypes.size == 12 }
    assertTrue(Modifier.isStatic(copyDefault.modifiers))
    assertEquals(listOf<Class<*>>(options) + r37Fields + Integer.TYPE + Any::class.java, copyDefault.parameterTypes.toList())
  }

  @Test fun `component1 - component9 restano coi loro tipi, e i nuovi seguono`() {
    r37Fields.forEachIndexed { i, type -> assertEquals("component${i + 1}", type, options.getMethod("component${i + 1}").returnType) }
    val made = FluidViewerOptions(textLimitBytes = 7, relative = null)
    val (limit, _, _, _, _, _, _, _, relative, families, fromBytes, extensions, inner) = made
    assertEquals(7, limit)
    assertNull(relative)
    assertNull(families)
    assertTrue(fromBytes && extensions && inner)
  }

  @Test fun `uguaglianza e testo come la data class di prima`() {
    assertEquals(FluidViewerOptions(), FluidViewerOptions())
    assertEquals(FluidViewerOptions().hashCode(), FluidViewerOptions().hashCode())
    assertTrue(FluidViewerOptions().toString().startsWith("FluidViewerOptions(textLimitBytes="))
    assertFalse(FluidViewerOptions() == FluidViewerOptions(innerFiles = false))
  }

  @Test fun `i membri nuovi delle interfacce sono metodi di serie della JVM`() {
    val recognized = FluidViewerExtension::class.java.getMethod("recognizedText", FluidViewerFile::class.java, FluidViewerContent::class.java)
    assertTrue("recognizedText è default", recognized.isDefault)
    val byDescriptor = FluidPdfTextProvider::class.java.getMethod("open", Context::class.java, ParcelFileDescriptor::class.java,
      String::class.java, Continuation::class.java)
    assertTrue("open col descrittore è default", byDescriptor.isDefault)
    // E chi la R37 vedeva resta astratto come prima.
    assertTrue(Modifier.isAbstract(FluidPdfTextProvider::class.java.getMethod("open", Context::class.java, Uri::class.java,
      String::class.java, Continuation::class.java).modifiers))
  }

  @Test fun `un'estensione e un fornitore compilati come nella R37 funzionano con la R38`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val extension = R37ShapedImplementations.Extension()
    val file = FluidViewerFile(Uri.parse("content://prova/scansione.pdf"), "scansione.pdf", "application/pdf")
    val content = FluidViewerContent.Custom {}
    assertNull("di serie niente testo riconosciuto", extension.recognizedText(file, content))
    FluidViewerExtensions.install(extension)
    try {
      assertNull(FluidViewerExtensions.recognizedText(file, content))
    } finally {
      FluidViewerExtensions.uninstall("r37-java")
    }
    val pdf = File(context.cacheDir, "r38-compat.pdf").apply { writeBytes("%PDF-1.7\n%%EOF\n".toByteArray()) }
    ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
      val provider = R37ShapedImplementations.PdfProvider()
      assertNull("di serie il fornitore della R37 non legge il descrittore", provider.open(context, descriptor, null))
      // FluidViewerText.pdf col descrittore passa allora a «Leggi testo».
      val ocr = object : FluidPdfTextSource {
        override val pageCount = 1
        override suspend fun pageText(page: Int) = "testo sintetico"
      }
      val result = FluidViewerText.pdf(context, descriptor, maxChars = 100, ocr = ocr, providers = listOf(provider))
      assertEquals("[Pagina 1]\ntesto sintetico", result.text)
      assertNotNull(descriptor.fileDescriptor)
    }
  }
}
