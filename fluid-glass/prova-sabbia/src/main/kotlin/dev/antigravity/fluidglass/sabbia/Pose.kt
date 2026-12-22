package dev.antigravity.fluidglass.sabbia

import dev.antigravity.fluidglass.contract.Step

/** Un vetro della pagina, in dp della sabbia: centro, misure, angolo, ponte. */
class Posa(val x: Float, val y: Float, val w: Float, val h: Float, val r: Float, val b: Float)

/** Dove stanno i vetri nella pagina di riferimento, letti da li': telefono 360 x 780, tablet sdraiato 1205 x 753. */
object Pose {
  val telefono: Map<Step, List<Posa>> = mapOf(
    Step.Drop to listOf(Posa(284.7f, 352.5f, 134.6f, 134.6f, 67.3f, 0f)),
    Step.Sun to listOf(Posa(56.2f, 258.4f, 66f, 66f, 33f, 0f)),
    Step.Shade to listOf(Posa(180f, 234f, 236f, 80f, 40f, 0f)),
    Step.Split to listOf(Posa(145.3f, 285.5f, 112f, 112f, 56f, 0f), Posa(284.4f, 195f, 88f, 88f, 44f, 22f), Posa(194.3f, 358.9f, 70f, 70f, 35f, 22f), Posa(133.1f, 352.8f, 54f, 54f, 27f, 22f), Posa(235.1f, 352.8f, 60f, 60f, 30f, 22f)),
    Step.Draw to listOf(Posa(280.8f, 366f, 96f, 96f, 48f, 0f), Posa(274.3f, 391.3f, 51f, 51f, 25.5f, 24f), Posa(267.8f, 414.7f, 42f, 42f, 21f, 24f), Posa(261.4f, 435.5f, 33f, 33f, 16.5f, 24f), Posa(251.6f, 459.9f, 24f, 24f, 12f, 24f)),
    Step.Throw to listOf(Posa(244.8f, 234f, 97.2f, 118.8f, 48.6f, 0f), Posa(257.9f, 254.3f, 91.8f, 91.8f, 45.9f, 20f), Posa(271f, 274.6f, 75.6f, 75.6f, 37.8f, 20f), Posa(284.1f, 294.8f, 59.4f, 59.4f, 29.7f, 20f), Posa(297.2f, 315.1f, 43.2f, 43.2f, 21.6f, 20f)),
    Step.Place to listOf(Posa(116f, 196.6f, 184f, 184f, 92f, 0f), Posa(244f, 369.7f, 184f, 184f, 92f, 0f), Posa(110.5f, 538.2f, 173f, 173f, 86.5f, 0f)),
    Step.Collect to listOf(Posa(180f, 323.7f, 312.5f, 312.5f, 156.2f, 0f), Posa(180f, 408.1f, 235.9f, 60.2f, 30.1f, 0f)),
    Step.Engine to listOf(Posa(180f, 316.9f, 312f, 249.6f, 30f, 0f), Posa(143f, 395.7f, 210f, 64f, 32f, 0f), Posa(290f, 395.7f, 64f, 64f, 32f, 0f)),
  )
  val tablet: Map<Step, List<Posa>> = mapOf(
    Step.Drop to listOf(Posa(1050.6f, 288.6f, 275.5f, 275.5f, 137.7f, 0f)),
    Step.Sun to listOf(Posa(290.8f, 253.4f, 96f, 96f, 48f, 0f)),
    Step.Shade to listOf(Posa(602.5f, 225.9f, 300f, 96f, 48f, 0f)),
    Step.Split to listOf(Posa(560.9f, 307f, 134.4f, 134.4f, 67.2f, 0f), Posa(843.5f, 203.3f, 105.6f, 105.6f, 52.8f, 22f), Posa(619.6f, 395.2f, 84f, 84f, 42f, 22f), Posa(546.2f, 387.8f, 64.8f, 64.8f, 32.4f, 22f), Posa(668.6f, 387.8f, 72f, 72f, 36f, 22f)),
    Step.Draw to listOf(Posa(891.7f, 397.5f, 112.3f, 112.3f, 56.2f, 0f), Posa(871.6f, 430.8f, 59.7f, 59.7f, 29.8f, 24f), Posa(861.6f, 446.6f, 49.1f, 49.1f, 24.6f, 24f), Posa(841.5f, 475.8f, 38.6f, 38.6f, 19.3f, 24f), Posa(821.4f, 500.7f, 28.1f, 28.1f, 14f, 24f)),
    Step.Throw to listOf(Posa(819.4f, 225.9f, 115.2f, 140.8f, 57.6f, 0f), Posa(859.9f, 266.6f, 108.8f, 108.8f, 54.4f, 20f), Posa(900.4f, 307.2f, 89.6f, 89.6f, 44.8f, 20f), Posa(940.9f, 347.9f, 70.4f, 70.4f, 35.2f, 20f), Posa(981.4f, 388.5f, 51.2f, 51.2f, 25.6f, 20f)),
    Step.Place to listOf(Posa(250.6f, 316.3f, 308.7f, 308.7f, 154.4f, 0f), Posa(602.5f, 316.3f, 308.7f, 308.7f, 154.4f, 0f), Posa(954.4f, 316.3f, 308.7f, 308.7f, 154.4f, 0f)),
    Step.Collect to listOf(Posa(602.5f, 282.4f, 406.6f, 406.6f, 203.3f, 0f), Posa(602.5f, 392.2f, 307f, 78.3f, 39.1f, 0f)),
    Step.Engine to listOf(Posa(340.2f, 288.6f, 568.4f, 301.2f, 30f, 0f), Posa(301.2f, 387.2f, 454.4f, 68f, 34f, 0f), Posa(572.4f, 387.2f, 68f, 68f, 34f, 0f)),
  )

  /** Il tratto del passo 5, uguale nei due formati a meno delle misure: da 0 a 1 lungo il disegno. */
  fun tratto(u: Float, largo: Boolean, w: Float, h: Float): Pair<Float, Float> {
    val x0 = w * .24f; val y0 = h * (if (largo) .52f else .50f); val lungo = w * (if (largo) .50f else .54f)
    return x0 + u * lungo to y0 - kotlin.math.sin(u * Math.PI.toFloat() * 1.95f) * h * (if (largo) .22f else .155f) - u * (if (largo) 20f else h * .055f)
  }
}
