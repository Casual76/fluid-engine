package dev.antigravity.fluidglass.sabbia

import android.app.Activity
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.world.SandOptions
import dev.antigravity.fluidglass.world.SandWorld
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * La misura automatica. Per ogni caso: mezzo secondo di avvio (contato a parte: li' cadono le compilazioni), cinque di movimento
 * con la curva fissa, due da fermo. Scrive a mano a mano, cosi' una corsa interrotta non perde quello che ha gia' misurato.
 */
class Misura(private val activity: Activity, private val banco: Banco, private val finestraPiena: Boolean, private val mondo: () -> Pair<SandWorld, IntSize>?) {
  private val cartella = File(activity.getExternalFilesDir(null) ?: activity.filesDir, "misure").apply { mkdirs() }
  private val ora = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
  private val file = File(cartella, "sabbia-$ora.csv")
  private val crudi = File(cartella, "sabbia-$ora-fotogrammi.csv")
  private val carichi = File(cartella, "sabbia-$ora-carico.csv")
  private val velocita = Velocita(File(cartella, "sabbia-$ora-velocita.txt"))
  private val metri = Metri(activity.window)

  /** Compare solo quando tutto e' finito: dice quale file guardare. Il log puo' girare, questo resta. */
  private val fine = File(cartella, "FINE.txt")

  private fun riga(s: String) { file.appendText(s + "\n"); Log.i(Etichetta, s) }

  /** Vuoto se si puo' misurare, altrimenti perche' no. Lo spazio desktop del tablet apre le app in finestra: li' i numeri non valgono. */
  private fun impedimento(formato: Formato): String? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return "Android ${Build.VERSION.SDK_INT}: il tempo della scheda grafica c'e' da Android 12"
    if (activity.isInMultiWindowMode && !finestraPiena) return "l'app e' in una finestra (spazio desktop o schermo diviso)"
    val wm = activity.windowManager; val qui = wm.currentWindowMetrics.bounds; val tutto = wm.maximumWindowMetrics.bounds
    if (qui != tutto) return "la finestra e' $qui, lo schermo $tutto"
    val r = activity.resources.displayMetrics; val modo = activity.display?.mode
    if (modo != null && minOf(modo.physicalWidth, modo.physicalHeight) != minOf(qui.width(), qui.height())) return "lo schermo disegna a ${qui.width()}x${qui.height()}, il pannello e' ${modo.physicalWidth}x${modo.physicalHeight}"
    val largo = SabbiaActivity.largo(activity)
    if (formato == Formato.Intero && largo != qui.width() > qui.height()) return if (largo) "lo schermo e' in piedi: serve sdraiato" else "lo schermo e' sdraiato: serve in piedi"
    if (formato == Formato.Telefono && (qui.width() < 1080 || qui.height() < 2340)) return "1080x2340 non ci sta in ${qui.width()}x${qui.height()} (densita' ${r.density})"
    if (!activity.hasWindowFocus()) return "qualcosa copre l'app"
    return null
  }

  /** Che cosa va saputo leggendo quella riga. */
  private fun nota(coperta: Boolean) = listOfNotNull(if (activity.isInMultiWindowMode) "FINESTRA PIENA" else null, if (coperta) "COPERTA" else null).joinToString(" ")

  private fun gradi(): Float = (activity.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
  private fun calore(): String {
    val p = activity.getSystemService(PowerManager::class.java); val margine = if (Build.VERSION.SDK_INT >= 30) p.getThermalHeadroom(0) else Float.NaN
    return "${gradi().testo(1)};${p.currentThermalStatus};${if (margine.isNaN()) "" else margine.testo()}"
  }

  suspend fun corri(giri: List<Giro>, minutiCalore: Int, sceltaCalore: String) {
    metri.parti(); fine.delete(); val legge = velocita.parti()
    try {
      delay(1500) // la rotazione e le barre che se ne vanno
      riga("# ${Build.MODEL}; Android ${Build.VERSION.SDK_INT}; ${Build.DISPLAY}; $ora")
      val m = activity.display?.mode; val b = activity.windowManager.let { if (Build.VERSION.SDK_INT >= 30) it.currentWindowMetrics.bounds else null }
      riga("# pannello ${m?.physicalWidth}x${m?.physicalHeight} a ${m?.refreshRate?.testo(1)} Hz; finestra ${b?.width()}x${b?.height()} pixel; densita' ${activity.resources.displayMetrics.density}; finestra divisa ${activity.isInMultiWindowMode}")
      riga("# velocita' della scheda grafica: ${if (legge) "la legge l'app" else "Android non la fa leggere all'app, serve il campionatore da adb"}")
      riga(Testata); crudi.appendText("giro;caso;vsync_ns;gpu_ms;principale_ms;resa_ms;totale_ms\n")
      for (g in giri) giro(g)
      if (minutiCalore > 0) calore(minutiCalore, sceltaCalore)
      riga("# FINE")
      fine.writeText("# FINE\n${file.name}\n")
    } finally { metri.chiudi(); velocita.chiudi() }
  }

  /** Da quale carico partire: quello che e' bastato alla scena prima. */
  private var indice = 0

  private suspend fun prepara(g: Giro) {
    indice = 0
    // Serve la sabbia in vista, non il caso vuoto: e' lei che compila i programmi preparati, uno per fotogramma.
    banco.caso = Casi.tutti[1]; banco.t = 0f; banco.opzioni = g.opzioni; banco.formato = g.formato; banco.vetro = g.vetro
    SabbiaActivity.orienta(activity, g.formato)
    delay(1500)
    mondo()?.let { (w, s) -> Step.entries.forEach { w.prepare(it, s) } }
    delay(4000)
  }

  private suspend fun giro(g: Giro) {
    if (g.pausa > 0) { riga("# pausa di ${g.pausa} secondi prima di «${g.nome}»"); banco.caso = Casi.nero; delay(g.pausa * 1000L) }
    prepara(g)
    for (c in g.casi) {
      val no = impedimento(g.formato)
      if (no != null) { riga("${g.nome};${c.nome};NON MISURATO: $no"); continue }
      if (g.carico) carico(g, c) else caso(g, c)
    }
  }

  private fun opzioni(o: SandOptions) = "1/${o.heightDivisor} ${o.shadowSteps}o ${o.noiseLevels}r${if (o.patchOnly) " riquadro" else ""} x${o.scale.testo()}${if (o.singleProgram) " unico" else ""}"

  /** Secondi dal 1970 dell'istante [vsync]: lo stesso orologio di `EPOCHREALTIME` nella shell, cosi' un campionatore esterno si aggancia da solo. */
  private fun epoca(vsync: Long) = String.format(Locale.ROOT, "%.3f", System.currentTimeMillis() / 1e3 - (System.nanoTime() - vsync) / 1e9)

  /**
   * Il lavoro vero di una scena. Disegnata molte volte di fila, la scheda non riposa mai e Android la porta alla velocita' massima: allora il tempo
   * fra un fotogramma e l'altro e' tutto lavoro. Nella differenza fra due carichi quello che non e' sabbia si cancella. Quante volte serva
   * dipende dal dispositivo: si parte da poche e si sale finche' lo schermo non rallenta.
   * Vale solo se gia' il primo carico rallenta lo schermo.
   */
  private suspend fun carico(g: Giro, c: Caso) {
    if (!carichi.exists()) carichi.appendText("giro;caso;resa;pixel;volte;passo_ms;volte_2;passo_2_ms;lavoro_ms;vale;inizio_1;fine_1;inizio_2;fine_2;nota\n")
    val size = mondo()?.second ?: IntSize.Zero; val periodo = 1000f / (activity.display?.refreshRate ?: 120f); val quando = ArrayList<String>(); var coperta = false
    /** Quanto dura un fotogramma con la scena disegnata [k] volte, dopo [attesa] secondi per far accelerare la scheda. */
    suspend fun passo(k: Int, attesa: Float, secondi: Float, segna: Boolean): Float {
      mondo()?.first?.load(k); banco.t = c.picco ?: 0f; banco.caso = c
      val inizio = withFrameNanos { it }; val via = inizio + (attesa * 1e9f).toLong(); val stop = via + (secondi * 1e9f).toLong()
      while (true) {
        val n = withFrameNanos { it }; if (n >= stop) break
        val t = (n - inizio) / 1e9f; banco.t = if (c.picco == null) t else c.picco + .03f * kotlin.math.sin(t * 9f)
        if (!activity.hasWindowFocus()) coperta = true
      }
      delay(250)
      if (segna) { quando += epoca(via); quando += epoca(stop) }
      val v = metri.fra(via, stop).map { it.vsync }.sorted()
      return if (v.size > 2) (v.last() - v.first()) / 1e6f / (v.size - 1) else 0f
    }
    while (indice < Casi.volte.lastIndex && passo(Casi.volte[indice], .35f, .35f, false) < periodo * 1.3f) indice++
    val k1 = Casi.volte[indice]; val k2 = Casi.seconda(k1)
    val uno = passo(k1, .9f, 1.7f, true); val due = passo(k2, .5f, 1.9f, true); mondo()?.first?.load(1)
    val s = listOf(g.nome, c.nome, opzioni(g.opzioni), "${size.width}x${size.height}", k1, uno.testo(), k2, due.testo(), ((due - uno) / (k2 - k1)).testo(), if (uno > periodo * 1.15f) "si" else "no: schermo ancora pieno", quando.joinToString(";"), nota(coperta)).joinToString(";")
    carichi.appendText(s + "\n"); Log.i(Etichetta, s); metri.dimentica(Long.MAX_VALUE)
    if (uno > periodo * 4f && indice > 0) indice--
  }

  private suspend fun caso(g: Giro, c: Caso) {
    val caldo = calore(); val size = mondo()?.second ?: IntSize.Zero
    banco.t = 0f; banco.caso = c
    val inizio = withFrameNanos { it }; val via = inizio + 500_000_000L; val fineMoto = via + (g.secondi * 1e9f).toLong()
    var coperta = false
    while (true) { val n = withFrameNanos { it }; if (n >= fineMoto) break; banco.t = (n - inizio) / 1e9f; if (!activity.hasWindowFocus()) coperta = true }
    // Fermo: nessuno scrive piu' niente. I primi 300 ms servono a finire quello che era gia' in coda.
    delay(2300)
    val mossi = metri.fra(via, fineMoto); val avvio = metri.fra(inizio, via); val fermi = metri.fra(fineMoto + 300_000_000L, fineMoto + 2_300_000_000L)
    val gpu = Riassunto(mossi.filter { it.gpu >= 0f }.map { it.gpu }); val p = Riassunto(mossi.map { it.principale }); val r = Riassunto(mossi.map { it.resa }); val t = Riassunto(mossi.map { it.totale })
    val hz = activity.display?.refreshRate ?: 0f; val ritmo = Ritmo(mossi.map { it.vsync }, 1000f / hz.coerceAtLeast(1f))
    riga(listOf(g.nome, c.nome, opzioni(g.opzioni), if (g.vetro) "si" else "no", "${size.width}x${size.height}", hz.testo(1), ritmo.hz.testo(1), mossi.size,
      gpu.mediana.testo(), gpu.p95.testo(), gpu.massimo.testo(), gpu.oltre(4f), gpu.oltre(5f), gpu.oltre(8.3f),
      p.mediana.testo(), p.p95.testo(), p.massimo.testo(), r.mediana.testo(), r.p95.testo(), r.massimo.testo(), t.mediana.testo(), t.p95.testo(), t.massimo.testo(), t.oltre(8.3f),
      ritmo.saltati, (avvio.maxOfOrNull { it.totale } ?: 0f).testo(), fermi.size, caldo, calore(), nota(coperta), epoca(via), epoca(fineMoto), fermi.joinToString(" ") { ((it.vsync - fineMoto) / 1_000_000L).toString() }).joinToString(";"))
    crudi.appendText(mossi.joinToString("") { "${g.nome};${c.nome};${it.vsync};${it.gpu.testo(3)};${it.principale.testo(3)};${it.resa.testo(3)};${it.totale.testo(3)}\n" })
    metri.dimentica(fineMoto + 2_300_000_000L)
  }

  /** Una scena sola per minuti interi, senza pause: una riga ogni dieci secondi. */
  private suspend fun calore(minuti: Int, scelta: String) {
    val c = Casi.tutti.firstOrNull { it.nome == scelta } ?: Casi.tutti.first { it.nome == "2 sole" }
    val s = mondo()?.second ?: IntSize.Zero; val g = Giro("calore", Formato.Intero, SandOptions.forWindow(s.width, s.height), false, listOf(c)); prepara(g)
    impedimento(g.formato)?.let { riga("calore;${c.nome};NON MISURATO: $it"); return }
    riga("# calore: «${c.nome}» per $minuti minuti, ${opzioni(g.opzioni)}"); riga("secondi;gpu_mediana;gpu_95;gpu_massimo;gpu_oltre_4;totale_mediana;totale_95;fotogrammi;hz_veri;gradi;stato;margine;coperta")
    banco.t = 0f; banco.caso = c
    val inizio = withFrameNanos { it }; var pezzo = inizio; var coperta = false; val fineMoto = inizio + minuti * 60_000_000_000L
    while (true) {
      val n = withFrameNanos { it }; if (n >= fineMoto) break
      banco.t = (n - inizio) / 1e9f; if (!activity.hasWindowFocus()) coperta = true
      if (n - pezzo >= 10_000_000_000L) {
        // Le ultime righe arrivano dopo: si legge la finestra di dieci secondi finita mezzo secondo fa.
        val f = metri.fra(pezzo - 500_000_000L, n - 500_000_000L); val gpu = Riassunto(f.filter { it.gpu >= 0f }.map { it.gpu }); val t = Riassunto(f.map { it.totale })
        riga(listOf((n - inizio) / 1_000_000_000L, gpu.mediana.testo(), gpu.p95.testo(), gpu.massimo.testo(), gpu.oltre(4f), t.mediana.testo(), t.p95.testo(), f.size, Ritmo(f.map { it.vsync }, 8.33f).hz.testo(1), calore(), nota(coperta)).joinToString(";"))
        metri.dimentica(n - 500_000_000L); pezzo = n; coperta = false
      }
    }
    banco.caso = Casi.vuoto
  }

  companion object {
    const val Etichetta = "SabbiaMisura"
    const val Testata = "giro;caso;resa;goccia;pixel;hz;hz_veri;fotogrammi;gpu_mediana;gpu_95;gpu_massimo;gpu_oltre_4;gpu_oltre_5;gpu_oltre_8,3;" +
      "principale_mediana;principale_95;principale_massimo;resa_mediana;resa_95;resa_massimo;totale_mediana;totale_95;totale_massimo;totale_oltre_8,3;" +
      "saltati;avvio_massimo;fermi;gradi_prima;stato_prima;margine_prima;gradi_dopo;stato_dopo;margine_dopo;nota;inizio;fine;fermi_dopo_ms"
  }
}
