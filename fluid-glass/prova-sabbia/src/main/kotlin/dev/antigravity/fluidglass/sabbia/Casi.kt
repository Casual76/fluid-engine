package dev.antigravity.fluidglass.sabbia

import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.world.SandOptions

/** Che cosa si muove durante un caso. */
enum class Moto { Vetro, Fronte, Ingresso, Raccolta, Luogo, Vuoto, Nero }

/** Una scena da misurare. */
data class Caso(val nome: String, val da: Step, val a: Step, val moto: Moto)

/** La finestra: tutto lo schermo, oppure 360 x 780 dp a densita' 3 (1080 x 2340 pixel veri) in mezzo allo schermo in piedi. */
enum class Formato { Intero, Telefono }

/** Un giro di misure: gli stessi casi, con una resa, una finestra, con o senza la goccia vera dell'engine. Prima, [pausa] secondi a schermo nero. */
class Giro(val nome: String, val formato: Formato, val opzioni: SandOptions, val vetro: Boolean, val casi: List<Caso>, val secondi: Float = 5f, val pausa: Int = 0)

object Casi {
  val vuoto = Caso("vuoto", Step.Drop, Step.Drop, Moto.Vuoto)
  val nero = Caso("pausa", Step.Drop, Step.Drop, Moto.Nero)
  private val passi = listOf(
    Caso("1 titolo", Step.Drop, Step.Drop, Moto.Vetro), Caso("2 sole", Step.Sun, Step.Sun, Moto.Vetro), Caso("3 ombra", Step.Shade, Step.Shade, Moto.Vetro),
    Caso("4 gocce", Step.Split, Step.Split, Moto.Vetro), Caso("5 disegno", Step.Draw, Step.Draw, Moto.Vetro), Caso("6 lancio", Step.Throw, Step.Throw, Moto.Vetro),
    Caso("7 luoghi", Step.Place, Step.Place, Moto.Vetro), Caso("7 luogo aperto", Step.Place, Step.Place, Moto.Luogo), Caso("8 comando", Step.Collect, Step.Collect, Moto.Vetro),
    Caso("9 fine", Step.Engine, Step.Engine, Moto.Vetro),
  )
  private val passaggi = listOf(
    Caso("1>2", Step.Drop, Step.Sun, Moto.Fronte), Caso("2>3", Step.Sun, Step.Shade, Moto.Fronte), Caso("3>4", Step.Shade, Step.Split, Moto.Fronte),
    Caso("4>5", Step.Split, Step.Draw, Moto.Fronte), Caso("5>6", Step.Draw, Step.Throw, Moto.Fronte), Caso("6>7", Step.Throw, Step.Place, Moto.Fronte),
    Caso("7 si entra", Step.Place, Step.Place, Moto.Ingresso), Caso("8 si raccoglie", Step.Collect, Step.Collect, Moto.Raccolta), Caso("8>9", Step.Collect, Step.Engine, Moto.Fronte),
  )
  val tutti = listOf(vuoto) + passi + passaggi
  private val scelti = tutti.filter { it.nome in setOf("1 titolo", "2 sole", "4 gocce", "6 lancio", "7 luogo aperto", "1>2", "2>3", "7 si entra", "8 si raccoglie") }

  /** Ogni scorciatoia da sola, poi le strade del piano messe insieme. */
  val scorciatoie = listOf(
    "altezza a un terzo" to SandOptions(heightDivisor = 3), "cinque ombre" to SandOptions(shadowSteps = 5), "un rumore" to SandOptions(noiseLevels = 1),
    "solo il riquadro" to SandOptions(patchOnly = true), "risoluzione 0,75" to SandOptions(scale = .75f), "programma unico" to SandOptions(singleProgram = true),
    "proposta" to SandOptions(shadowSteps = 5, patchOnly = true, scale = .75f),
    "tutte tranne la risoluzione" to SandOptions(heightDivisor = 3, shadowSteps = 5, noiseLevels = 1, patchOnly = true),
  )

  private const val Pausa = 120

  /** Tutta la serata in un avvio: 0 prova, 1 base, 1 bis, 2 telefono, 3 vetro, 4 scorciatoie. Due minuti di nero prima di ogni giro. */
  private fun sessione(): List<Giro> = giri("prova") + listOf(
    Giro("base", Formato.Intero, SandOptions(), false, tutti, pausa = Pausa), Giro("base bis", Formato.Intero, SandOptions(), false, tutti, pausa = Pausa),
    Giro("telefono", Formato.Telefono, SandOptions(), false, tutti, pausa = Pausa), Giro("vetro", Formato.Intero, SandOptions(), true, tutti, pausa = Pausa),
  ) + scorciatoie.mapIndexed { i, (n, o) -> Giro(n, Formato.Intero, o, false, scelti, pausa = if (i == 0) Pausa else 0) }

  fun giri(quali: String): List<Giro> = quali.split(',').flatMap { q ->
    when (q.trim()) {
      "sessione" -> sessione()
      "base" -> listOf(Giro("base", Formato.Intero, SandOptions(), false, tutti))
      "telefono" -> listOf(Giro("telefono", Formato.Telefono, SandOptions(), false, tutti))
      "vetro" -> listOf(Giro("vetro", Formato.Intero, SandOptions(), true, tutti))
      "vetrotelefono" -> listOf(Giro("vetro telefono", Formato.Telefono, SandOptions(), true, tutti))
      "scorciatoie" -> scorciatoie.map { (n, o) -> Giro(n, Formato.Intero, o, false, scelti) }
      "prova" -> listOf(Giro("prova", Formato.Intero, SandOptions(), false, listOf(vuoto, tutti[4]), 2f))
      else -> emptyList()
    }
  }
}
