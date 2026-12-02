package dev.antigravity.fluidengine.viewer.scene

import android.os.ParcelFileDescriptor
import dev.antigravity.fluidengine.viewer.FluidViewerException
import java.io.InputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F8.52 · Le frasi degli errori di un modello seguono le parole in uso, e le famiglie dei tipi si leggono in inglese. */
// F8.53: la prova legge le parole italiane di serie; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], qualifiers = "it-rIT")
class F8p52SceneErrorsEnglishTest {
  @After fun tearDown() {
    // F8.53: torna a «segue la lingua»; rimettere `FluidSceneStrings()` la inchioderebbe in italiano per le prove dopo.
    FluidSceneStrings::class.java.getDeclaredField("explicit").apply { isAccessible = true }.set(null, null)
  }

  private fun message(name: String, input: ByteArray): String = runBlocking {
    val source = object : FluidSceneSource {
      override val name = name
      override suspend fun open(): InputStream = input.inputStream()
      override suspend fun openRelative(path: String): InputStream? = null
      override suspend fun seekable(): ParcelFileDescriptor = error("Non serve un descrittore")
    }
    val failure = runCatching { openFluidSceneModel(source) }.exceptionOrNull() as FluidViewerException
    failure.message.orEmpty()
  }

  @Test fun `un modello rotto lo dice nella lingua delle parole`() {
    val broken = "{\"asset\":{\"version\":\"2.0\"},\"buffers\":[{\"uri\":\"manca.bin\",\"byteLength\":4}]}".toByteArray()
    val inputs = listOf("rotto.glb" to ByteArray(20), "manca.gltf" to broken, "strano.xyz" to ByteArray(4))
    val italian = inputs.map { (name, bytes) -> message(name, bytes) }
    FluidSceneStrings.current = FluidSceneStrings.english()
    val english = inputs.map { (name, bytes) -> message(name, bytes) }
    for ((before, after) in italian.zip(english)) {
      assertTrue("la frase non cambia: «$before»", before != after)
      assertTrue("segni dell'italiano in «$after»", after.none { it in "«»àèìòù" })
    }
  }
}
