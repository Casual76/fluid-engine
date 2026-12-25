package dev.antigravity.fluidglass.world

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi

/** Le famiglie di sabbia: il numero e' quello che lo shader legge in `uS0.x`. */
internal enum class SandKind(val code: Int, val flag: String) {
  Plain(0, "NUDA"), Title(1, "TITOLO"), Clock(2, "CIFRE"), Dune(3, "DUNA"), Place(4, "LUOGO"),
}

/**
 * Le scorciatoie, una per ogni strada del piano (sezioni 5 e 10). I valori di serie sono la resa piena.
 *
 * @param heightDivisor l'altezza si calcola in un'immagine con un pixel ogni 2 (o 3) dello schermo.
 * @param shadowSteps passi dell'ombra portata: 9 o 5.
 * @param noiseLevels livelli di rumore: 2, o 1.
 * @param patchOnly quando si muove solo il vetro, si ridisegna il riquadro attorno: il resto resta in un'immagine gia' pronta.
 *   Sul Tab S9 e sull'S25 ha perso piu' fotogrammi della resa intera (22/12/2026): resta solo per il banco.
 * @param scale risoluzione della sabbia rispetto allo schermo: 1, oppure meno e poi ingrandita.
 * @param singleProgram un programma solo per tutte le scene invece di uno per scena: meno compilazioni, piu' lavoro per pixel.
 * @param flat solo per misurare: niente sabbia, il suo colore. @param frozen solo per misurare: la sabbia di un passo si calcola una volta e resta
 *   quella, senza solchi attorno al vetro. @param stones solo per misurare: di quanti vetri tiene conto.
 */
data class SandOptions(
  val heightDivisor: Int = 2,
  val shadowSteps: Int = 9,
  val noiseLevels: Int = 2,
  val patchOnly: Boolean = false,
  val scale: Float = 1f,
  val singleProgram: Boolean = false,
  val flat: Boolean = false,
  val frozen: Boolean = false,
  val stones: Int = 8,
) {
  companion object {
    /** Oltre questi pixel la sabbia si calcola a tre quarti e si ingrandisce. Il Galaxy S25 ne ha 2,5 milioni, il Tab S9 4,1. */
    private const val ManyPixels = 3_200_000

    /** La resa di serie per una finestra: conta quanti pixel ci sono da calcolare, non se e' un telefono o un tablet. */
    fun forWindow(widthPx: Int, heightPx: Int): SandOptions = SandOptions(scale = if (widthPx.toLong() * heightPx > ManyPixels) .75f else 1f)
  }
}

/** Che cosa deve saper fare un programma. Dipende solo dai passi e dalle scorciatoie: cosi' si prepara prima. */
internal data class SandProgramKey(
  val kinds: Set<SandKind>,
  val front: Boolean,
  val trace: Boolean,
  val ripples: Boolean,
  val noiseLevels: Int,
  val shadowSteps: Int,
) {
  fun flags(): Set<String> = buildSet {
    kinds.forEach { add(it.flag) }
    add(if (front) "FRONTE" else "SOLA")
    add(if (noiseLevels >= 2) "DUE" else "UNO")
    if (kinds.any { it.code < 3 }) add("PIANA")
    if (trace) add("TRACCIA")
    if (ripples) add("ONDE")
    if (trace || kinds.any { it == SandKind.Title || it == SandKind.Clock || it == SandKind.Place }) add("SCRITTE")
  }
}

internal object SandSource {
  /** Tiene le righe fra `#se NOME` e `#fine` solo se NOME c'e'. Il gemello in Python e' `componi` di `banco.py`. */
  fun compose(text: String, flags: Set<String>, shadowSteps: Int): String {
    val out = StringBuilder(text.length)
    val open = ArrayDeque<Boolean>()
    text.lineSequence().forEach { line ->
      when {
        line.startsWith("#se ") -> open.addLast(line.substring(4).trim() in flags)
        line == "#fine" -> open.removeLast()
        open.all { it } -> out.append(line).append('\n')
      }
    }
    check(open.isEmpty()) { "#se senza #fine" }
    val step = (90000 / shadowSteps).toString().padStart(5, '0')
    return out.toString().replace("@OMBRE@", shadowSteps.toString()).replace("@PASSO_OMBRA@", step.dropLast(4) + "." + step.takeLast(4))
  }

  private val declaration = Regex("(?m)^uniform \\w+ ([^;]+);")

  /** I nomi dichiarati: Android rifiuta un uniform che il programma non ha. */
  fun names(source: String): Set<String> =
    declaration.findAll(source).flatMap { it.groupValues[1].split(',') }.map { it.trim().substringBefore('[') }.toSet()
}

/** Uno shader compilato, che ignora gli ingressi che non ha. Si scrive e si disegna nello stesso passaggio, dal filo principale. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class SandShader(body: String, key: SandProgramKey) {
  private val source = SandSource.compose(SandCommonAgsl + body, key.flags(), key.shadowSteps)
  private val names = SandSource.names(source)
  private val bound = HashMap<String, Bitmap>()
  val shader = RuntimeShader(source)

  fun set(name: String, x: Float) { if (name in names) shader.setFloatUniform(name, x) }
  fun set(name: String, x: Float, y: Float) { if (name in names) shader.setFloatUniform(name, x, y) }
  fun set(name: String, x: Float, y: Float, z: Float, w: Float) { if (name in names) shader.setFloatUniform(name, x, y, z, w) }
  fun set(name: String, values: FloatArray) { if (name in names) shader.setFloatUniform(name, values) }

  /** Un'immagine di numeri: letta cosi' com'e', senza conversioni di colore. */
  fun set(name: String, bitmap: Bitmap, linear: Boolean = true, repeat: Boolean = false) {
    // Un'immagine che cresce (il solco del dito) e' sempre la stessa ma con dentro altro: si ricollega ogni volta.
    if (name !in names || (bound[name] === bitmap && !bitmap.isMutable)) return
    bound[name] = bitmap
    val tile = if (repeat) Shader.TileMode.REPEAT else Shader.TileMode.CLAMP
    val input = BitmapShader(bitmap, tile, tile)
    input.filterMode = if (linear) BitmapShader.FILTER_MODE_LINEAR else BitmapShader.FILTER_MODE_NEAREST
    shader.setInputBuffer(name, input)
  }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class SandProgram(val key: SandProgramKey) {
  val height = SandShader(SandHeightAgsl, key)
  val light = SandShader(SandLightAgsl, key)
}
