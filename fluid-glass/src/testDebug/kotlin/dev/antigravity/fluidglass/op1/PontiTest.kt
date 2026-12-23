@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.op1

import androidx.compose.ui.geometry.Offset
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsRenderPlan
import dev.antigravity.fluidengine.ui.fluidphysics.buildRestPlan
import dev.antigravity.fluidengine.ui.fluidphysics.physicsFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidglass.guide.Bridges
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** La legge del ponte, copiata dall'engine perche' li' e' interna: se l'engine la cambia, questa prova cade. Di OP2. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi")
class PontiTest {
  @Test fun `il raccordo e' quello dell'engine, numero per numero`() {
    val random = Random(4); val mine = Bridges(); val plan = PhysicsRenderPlan(); val field = GlassFieldPlan()
    repeat(4000) { n ->
      val pieces = List(2 + random.nextInt(7)) { FluidForm.circle(Offset(random.nextFloat() * 400f, random.nextFloat() * 400f), 20f + random.nextFloat() * 60f) }
      val blend = 10f + random.nextFloat() * 70f
      buildRestPlan(plan, FluidForm.Group(pieces, blend, restFused = true)); physicsFieldPlan(plan, 1f, field); mine.read(pieces, blend)
      assertArrayEquals("caso $n", field.blend.copyOf(pieces.size), mine.blends.copyOf(pieces.size), .01f)
    }
  }
}
