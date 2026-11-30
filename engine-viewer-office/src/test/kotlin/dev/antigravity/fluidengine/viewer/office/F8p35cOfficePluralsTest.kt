package dev.antigravity.fluidengine.viewer.office

import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F8.35c · Le informazioni di una cartella di lavoro con un foglio solo dicono «1 foglio», non «1 fogli». */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class F8p35cOfficePluralsTest {
  @Test fun `una cartella di lavoro con un foglio solo`() = runBlocking {
    val file = File("src/test/resources/corpus/Celle-100000.xlsx")
    FluidViewerRegistry.open(RuntimeEnvironment.getApplication(), FluidViewerSource.of(file)).use { document ->
      document.failure?.let { throw AssertionError(it.message, it) }
      val facts = document.officeInfo().facts
      assertTrue(facts.toString(), "1 foglio" in facts)
    }
  }
}
