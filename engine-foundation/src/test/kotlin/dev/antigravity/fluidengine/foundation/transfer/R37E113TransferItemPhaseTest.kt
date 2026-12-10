package dev.antigravity.fluidengine.foundation.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R37 · E-113 (Pampa Archive) · `FluidTransferItem.phase`: il passo di un lavoro in piu' fasi («Passo 2 di 3»), che la
 * pagina «Trasferimenti» scrive **separato** dal sottotitolo.
 *
 * `FluidTransferItem` e' una `data class`: un campo in piu' cambia costruttore, `copy` e `componentN`. Qui si prova che
 * `phase` e' l'ultimo campo (i `componentN` di prima restano dove erano), che di serie e' null (tutto resta come prima) e
 * che le firme JVM della R36 — il costruttore a 23 campi, il suo ponte dei valori di serie, `copy` e `copy$default` —
 * ci sono ancora, per i binari gia' compilati, e lasciano la fase com'era.
 */
class R37E113TransferItemPhaseTest {

  private fun item(phase: String? = null) =
    FluidTransferItem("convert", "Documento.docx", FluidTransferDirection.Copy, FluidTransferState.Running, 10L, 40L,
      subtitle = "Conversione in PDF", phase = phase)

  @Test fun `senza fase la riga e' quella di prima`() {
    val plain = FluidTransferItem("a", "File", FluidTransferDirection.Download, FluidTransferState.Running, 10L, 40L)
    assertNull(plain.phase)
    assertEquals(0.25f, plain.progress!!, 0f)
    assertNull(FluidTransferItem("b", "File", FluidTransferDirection.Download, FluidTransferState.Running).progress)
  }

  @Test fun `la fase si scrive col costruttore e con copy, e non tocca il resto`() {
    val phased = item("Passo 2 di 3")
    assertEquals("Passo 2 di 3", phased.phase)
    assertEquals("Conversione in PDF", phased.subtitle)
    assertEquals(0.25f, phased.progress!!, 0f)
    val moved = phased.copy(phase = "Passo 3 di 3")
    assertEquals("Passo 3 di 3", moved.phase)
    assertEquals(phased.copy(phase = "Passo 3 di 3"), moved)
    assertNull(phased.copy(phase = null).phase)
    // `copy` senza la fase la lascia dov'era.
    assertEquals("Passo 2 di 3", phased.copy(title = "Altro.docx").phase)
  }

  @Test fun `la fase conta per l'uguaglianza`() {
    assertEquals(item("Passo 1 di 3"), item("Passo 1 di 3"))
    assertNotEquals(item("Passo 1 di 3"), item("Passo 2 di 3"))
    assertNotEquals(item(null), item("Passo 1 di 3"))
  }

  // --- Le firme JVM della R36 --------------------------------------------------------------------------------------

  private val long = Long::class.javaPrimitiveType!!
  private val boxedLong = Long::class.javaObjectType
  private val int = Int::class.javaPrimitiveType!!
  private val boolean = Boolean::class.javaPrimitiveType!!

  /** I tipi dei 23 campi della R36, nell'ordine del costruttore. */
  private val r36Types: List<Class<*>> = listOf(
    String::class.java, // id
    String::class.java, // title
    FluidTransferDirection::class.java, // direction
    FluidTransferState::class.java, // state
    long, // bytesDone
    long, // bytesTotal
    long, // bytesPerSecond
    boxedLong, // remainingMillis
    String::class.java, // subtitle
    FluidTransferFailure::class.java, // failure
    List::class.java, // waitingFor
    boolean, // canForce
    boolean, // resumable
    int, // attempts
    boolean, // wifiOnly
    boolean, // chargingOnly
    long, // createdAtMillis
    boxedLong, // finishedAtMillis
    int, // filesDone
    int, // filesTotal
    boolean, // canPause
    boolean, // canCancel
    String::class.java, // waitingPhrase
  )

  private val cls = FluidTransferItem::class.java

  @Test fun `il costruttore della R36 a 23 campi c'e' ancora sul JVM e lascia la fase vuota`() {
    val constructor = cls.getDeclaredConstructor(*r36Types.toTypedArray())
    assertTrue("pubblico", java.lang.reflect.Modifier.isPublic(constructor.modifiers))
    val made = constructor.newInstance(
      "id", "Titolo", FluidTransferDirection.Upload, FluidTransferState.Paused, 5L, 50L, 7L, 9L, "Sotto", null, emptyList<Any>(),
      true, false, 3, true, true, 11L, 12L, 4, 8, false, false, "Aspetto",
    )
    assertEquals("Titolo", made.title)
    assertEquals(FluidTransferState.Paused, made.state)
    assertEquals(9L, made.remainingMillis)
    assertEquals("Sotto", made.subtitle)
    assertEquals(12L, made.finishedAtMillis)
    assertEquals("Aspetto", made.waitingPhrase)
    assertEquals(8, made.filesTotal)
    assertNull("la fase di un costruttore vecchio e' vuota", made.phase)
  }

  @Test fun `il ponte dei valori di serie del costruttore della R36 c'e' ancora`() {
    val marker = Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")
    assertNotNull(cls.getDeclaredConstructor(*r36Types.toTypedArray(), int, marker))
  }

  @Test fun `la copy della R36 c'e' ancora, e non perde la fase`() {
    val copy = cls.getDeclaredMethod("copy", *r36Types.toTypedArray())
    assertEquals(cls, copy.returnType)
    val base = item("Passo 2 di 3")
    val copied = copy.invoke(
      base, base.id, "Nuovo titolo", base.direction, base.state, base.bytesDone, base.bytesTotal, base.bytesPerSecond,
      base.remainingMillis, base.subtitle, base.failure, base.waitingFor, base.canForce, base.resumable, base.attempts,
      base.wifiOnly, base.chargingOnly, base.createdAtMillis, base.finishedAtMillis, base.filesDone, base.filesTotal,
      base.canPause, base.canCancel, base.waitingPhrase,
    ) as FluidTransferItem
    assertEquals("Nuovo titolo", copied.title)
    assertEquals("Passo 2 di 3", copied.phase)
  }

  @Test fun `il ponte dei valori di serie della copy della R36 c'e' ancora`() {
    val types = listOf<Class<*>>(cls) + r36Types + listOf(int, Any::class.java)
    assertNotNull(cls.getDeclaredMethod("copy\$default", *types.toTypedArray()))
  }

  @Test fun `i componentN dal 1 al 23 sono quelli di prima, e il 24 e' la fase`() {
    r36Types.forEachIndexed { index, type ->
      val method = cls.getDeclaredMethod("component${index + 1}")
      assertEquals("component${index + 1}", type, method.returnType)
    }
    assertEquals(String::class.java, cls.getDeclaredMethod("component24").returnType)
    assertEquals("Passo 2 di 3", item("Passo 2 di 3").component24())
  }

  @Test fun `il costruttore nuovo ha 24 campi e la fase e' l'ultimo`() {
    val visible = cls.declaredConstructors.filter { it.parameterCount == 24 }
    assertEquals(1, visible.size)
    assertEquals(String::class.java, visible.single().parameterTypes.last())
    assertEquals("phase", cls.declaredFields.map { it.name }.last { it != "\$stable" })
  }
}
