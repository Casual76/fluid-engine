package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.assist.testing.FakeAiAssistImageEditor
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.JsonObject

/**
 * R38 · P-32 · Il banco delle prove della modifica delle foto: la galleria (col suo provider dei file vero, in memoria),
 * PampAI (l'ospite col pezzo [AiAssistImageEditHost], il registro dei risultati in una cartella, le ricevute durevoli) e il
 * collegamento senza Binder. Le ricevute, l'indice e la cartella si passano a un banco nuovo per fingere il riavvio di PampAI.
 */
internal object P32 {
  const val Gallery = "dev.pampa.mycloudgallery"
  const val Keyboard = AiAssistPolicy.KeyboardPackage
  const val Notes = "dev.pampa.pampanotes"
  const val PampAI = "dev.pampa.pampai"
  val pampai = AiAssistHostInfo(PampAI, "$PampAI.ai.assist", 10_100)
  val uids = mapOf(Gallery to 10_300, Keyboard to 10_200, Notes to 10_400)
  fun caller(pkg: String) = AiAssistCaller(pkg, AiAssistPolicy.DEFAULT[pkg]?.name ?: pkg)

  /** I sì della galleria e della tastiera: l'app e le foto. */
  fun consents(vararg pkgs: String = arrayOf(Gallery, Keyboard)): InMemoryAiAssistConsentStore = InMemoryAiAssistConsentStore().apply {
    for (p in pkgs) {
      setAppConsent(p, AiAssistConsentState.Allowed)
      setNeedConsent(p, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
    }
    setAppConsent(Notes, AiAssistConsentState.Allowed)
  }

  // ── le immagini delle prove (sintetiche) ─────────────────────────────────────────────────────────────────────

  /** Un'immagine con un motivo che cambia da pixel a pixel: un pixel fuori posto si vede. */
  fun pattern(w: Int, h: Int): (Int, Int) -> Int = { x, y -> (0xFF shl 24) or (((x * 7) and 0xFF) shl 16) or (((y * 5) and 0xFF) shl 8) or ((x + y) and 0xFF) }

  /** Rumore (con un seme fisso): non si comprime. */
  fun noise(seed: Long = 7L): (Int, Int) -> Int { val r = java.util.Random(seed); return { _, _ -> 0xFF000000.toInt() or r.nextInt(0x1000000) } }

  fun raster(w: Int, h: Int, color: (Int, Int) -> Int): AiAssistRaster {
    val px = IntArray(w * h)
    for (y in 0 until h) for (x in 0 until w) px[y * w + x] = color(x, y)
    return AiAssistRaster(w, h, px)
  }

  fun png(w: Int, h: Int, color: (Int, Int) -> Int = pattern(w, h)): ByteArray = TestImageCodec.encode(raster(w, h, color), AiAssistFileTypes.Png, 100)

  fun jpeg(w: Int, h: Int, color: (Int, Int) -> Int = pattern(w, h)): ByteArray = TestImageCodec.encode(raster(w, h, color), AiAssistFileTypes.Jpeg, 95)

  /** Una maschera PNG in scala di grigi (tipo di colore 0): bianco (255) dentro [inside], nero fuori. */
  fun mask(w: Int, h: Int, inside: (Int, Int) -> Boolean): ByteArray =
    TestImageCodec.pngGray(w, h) { x, y -> if (inside(x, y)) 255 else 0 }

  /** Un JPEG con l'APP1 Exif che dice solo l'orientamento [orientation] (6 = ruotata di 90° in senso orario). */
  fun withOrientation(jpeg: ByteArray, orientation: Int): ByteArray {
    val tiff = byteArrayOf(
      'M'.code.toByte(), 'M'.code.toByte(), 0, 42, 0, 0, 0, 8,
      0, 1, // una voce
      0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation.toByte(), 0, 0,
      0, 0, 0, 0,
    )
    val payload = "Exif".toByteArray() + byteArrayOf(0, 0) + tiff
    val len = payload.size + 2
    val app1 = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (len shr 8).toByte(), (len and 0xFF).toByte()) + payload
    return jpeg.copyOfRange(0, 2) + app1 + jpeg.copyOfRange(2, jpeg.size)
  }

  /** L'intestazione di un PNG che dichiara [w]×[h] (per i 50 MP): il resto non serve, si ferma prima di decodificare. */
  fun pngHeaderOnly(w: Int, h: Int): ByteArray = TestImageCodec.signature + TestImageCodec.chunk("IHDR", TestImageCodec.int(w) + TestImageCodec.int(h) + byteArrayOf(8, 6, 0, 0, 0)) + ByteArray(64)

  fun decode(bytes: ByteArray): AiAssistRaster = TestImageCodec.decode(bytes, Long.MAX_VALUE)

  fun solid(w: Int, h: Int, argb: Int): ByteArray = png(w, h) { _, _ -> argb }

  const val Red = 0xFFFF0000.toInt()
}

/**
 * Il codec delle prove, in Kotlin puro (sul PC il classpath di Android non ha ImageIO): **PNG veri** (8 bit, RGBA o grigio,
 * senza filtri) e un **«JPEG» sintetico** che ha la forma che conta per l'engine (SOI, i segmenti, SOF0 con la misura, SOS,
 * EOI) e i pixel compressi senza perdita dopo SOS. Nessun metadato scritto: un EXIF c'e' solo se la prova lo mette.
 */
internal object TestImageCodec : AiAssistImageCodec {
  val signature = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A)

  fun int(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())

  fun chunk(type: String, data: ByteArray): ByteArray {
    val crc = java.util.zip.CRC32().apply { update(type.toByteArray()); update(data) }
    return int(data.size) + type.toByteArray() + data + int(crc.value.toInt())
  }

  private fun deflate(raw: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    java.util.zip.DeflaterOutputStream(out).use { it.write(raw) }
    return out.toByteArray()
  }

  private fun inflate(data: ByteArray): ByteArray = java.util.zip.InflaterInputStream(ByteArrayInputStream(data)).readBytes()

  fun pngGray(w: Int, h: Int, value: (Int, Int) -> Int): ByteArray {
    val raw = ByteArrayOutputStream()
    for (y in 0 until h) { raw.write(0); for (x in 0 until w) raw.write(value(x, y)) }
    return signature + chunk("IHDR", int(w) + int(h) + byteArrayOf(8, 0, 0, 0, 0)) + chunk("IDAT", deflate(raw.toByteArray())) + chunk("IEND", ByteArray(0))
  }

  override fun encode(raster: AiAssistRaster, mime: String, quality: Int): ByteArray {
    val (w, h) = raster.width to raster.height
    if (mime == AiAssistFileTypes.Png) {
      val raw = ByteArrayOutputStream()
      for (y in 0 until h) {
        raw.write(0)
        for (x in 0 until w) {
          val p = raster.pixels[y * w + x]
          raw.write((p shr 16) and 0xFF); raw.write((p shr 8) and 0xFF); raw.write(p and 0xFF); raw.write((p ushr 24) and 0xFF)
        }
      }
      return signature + chunk("IHDR", int(w) + int(h) + byteArrayOf(8, 6, 0, 0, 0)) + chunk("IDAT", deflate(raw.toByteArray())) + chunk("IEND", ByteArray(0))
    }
    val raw = ByteArrayOutputStream()
    for (p in raster.pixels) { raw.write((p shr 16) and 0xFF); raw.write((p shr 8) and 0xFF); raw.write(p and 0xFF) }
    val sof = byteArrayOf(0xFF.toByte(), 0xC0.toByte(), 0, 17, 8, (h shr 8).toByte(), h.toByte(), (w shr 8).toByte(), w.toByte(), 3, 1, 0x11, 0, 2, 0x11, 1, 3, 0x11, 1)
    val sos = byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0, 2)
    return byteArrayOf(0xFF.toByte(), 0xD8.toByte()) + sof + sos + deflate(raw.toByteArray()) + byteArrayOf(0xFF.toByte(), 0xD9.toByte())
  }

  override fun decode(bytes: ByteArray, maxPixels: Long): AiAssistRaster {
    if (bytes.size > 8 && bytes.copyOfRange(0, 8).contentEquals(signature)) return decodePng(bytes)
    if (bytes.size > 4 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) return decodeJpeg(bytes)
    throw IOException("immagine illeggibile")
  }

  private fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
  private fun u32(b: ByteArray, i: Int) = (u16(b, i) shl 16) or u16(b, i + 2)

  private fun decodePng(b: ByteArray): AiAssistRaster {
    var i = 8
    var w = 0; var h = 0; var type = 6
    val idat = ByteArrayOutputStream()
    while (i + 8 <= b.size) {
      val len = u32(b, i)
      val t = String(b, i + 4, 4, Charsets.ISO_8859_1)
      if (t == "IHDR") { w = u32(b, i + 8); h = u32(b, i + 12); type = b[i + 17].toInt() }
      if (t == "IDAT") idat.write(b, i + 8, len)
      if (t == "IEND") break
      i += 12 + len
    }
    val raw = inflate(idat.toByteArray())
    val ch = when (type) { 0 -> 1; 2 -> 3; 4 -> 2; else -> 4 }
    val px = IntArray(w * h)
    var k = 0
    for (y in 0 until h) {
      if (raw[k++].toInt() != 0) throw IOException("filtro non sostenuto")
      for (x in 0 until w) {
        val v = IntArray(ch) { raw[k + it].toInt() and 0xFF }
        k += ch
        px[y * w + x] = when (type) {
          0 -> (0xFF shl 24) or (v[0] shl 16) or (v[0] shl 8) or v[0]
          4 -> (v[1] shl 24) or (v[0] shl 16) or (v[0] shl 8) or v[0]
          2 -> (0xFF shl 24) or (v[0] shl 16) or (v[1] shl 8) or v[2]
          else -> (v[3] shl 24) or (v[0] shl 16) or (v[1] shl 8) or v[2]
        }
      }
    }
    return AiAssistRaster(w, h, px)
  }

  private fun decodeJpeg(b: ByteArray): AiAssistRaster {
    var i = 2
    var w = 0; var h = 0
    while (i + 4 <= b.size) {
      val marker = b[i + 1].toInt() and 0xFF
      val len = u16(b, i + 2)
      if (marker == 0xC0) { h = u16(b, i + 5); w = u16(b, i + 7) }
      if (marker == 0xDA) { i += 2 + len; break }
      i += 2 + len
    }
    val raw = inflate(b.copyOfRange(i, b.size - 2))
    val px = IntArray(w * h) { (0xFF shl 24) or ((raw[it * 3].toInt() and 0xFF) shl 16) or ((raw[it * 3 + 1].toInt() and 0xFF) shl 8) or (raw[it * 3 + 2].toInt() and 0xFF) }
    return AiAssistRaster(w, h, px)
  }
}

/** Il lavoro accelerato finto di PampAI: ricorda le richieste, sa rifiutarle (quota finita) o non farle partire. */
internal class FakeWork : AiAssistImageEditWork {
  val enqueued = ArrayList<Pair<String, String>>()
  var accept = true
  /** Falso: il lavoro si accoda ma Android non lo fa partire (la prova lo lancia a mano con `runWork`). */
  var start = true
  var part: AiAssistImageEditHost? = null
  var scope: CoroutineScope? = null

  override fun enqueue(packageName: String, opId: String): Boolean {
    enqueued += packageName to opId
    if (!accept) return false
    if (start) {
      val p = part!!
      scope!!.launch { p.runWork(packageName, opId) }
    }
    return true
  }
}

/** La galleria e la sua PampAI, nello stesso banco. */
internal class P32Kit(
  test: TestScope,
  val dir: File,
  val editor: FakeAiAssistImageEditor = FakeAiAssistImageEditor(),
  val receipts: AiAssistImageEditReceipts = InMemoryAiAssistImageEditReceipts(),
  val index: AiAssistResultIndex = InMemoryAiAssistResultIndex(),
  val consents: AiAssistConsentStore = P32.consents(),
  val policy: AiAssistPolicy = AiAssistPolicy(),
  val limits: AiAssistImageEditLimits = AiAssistImageEditLimits(),
  val work: FakeWork? = null,
  withPart: Boolean = true,
  /** Il processo di PampAI: cancellarlo e' «PampAI uccisa». */
  val process: CoroutineScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(test.testScheduler)),
  /** REVISIONE: il codec (di serie quello delle prove). */
  val codec: AiAssistImageCodec = TestImageCodec,
) {
  private val scheduler = test.testScheduler
  val now: () -> Long = { 1_764_000_000_000L + scheduler.currentTime }
  val grants = ArrayList<Pair<String, String>>()
  val revokes = ArrayList<Pair<String, String>>()
  val timers = ManualTimers { scheduler.currentTime }

  /** Il provider dei file della galleria (vero, in memoria) e dell'altra app. */
  val sides = listOf(P32.Gallery, P32.Keyboard, P32.Notes).associateWith { pkg ->
    AiAssistAttachmentRegistry(
      authority = "$pkg.ai.attach",
      schedule = { d, t -> timers.schedule(d, t) },
      run = { it() },
    )
  }
  var offered = 0
  val opened = ArrayList<String>()

  /** PampAI legge l'indirizzo dal provider dell'app (lo stesso registro), col suo uid. */
  val reader: AiAssistFileReader = object : AiAssistFileReader {
    override fun providerOwner(authority: String): String? = authority.removeSuffix(".ai.attach").takeIf { authority.endsWith(".ai.attach") && it in sides }

    override fun open(uri: String): AiAssistIncoming {
      opened += uri
      val side = sides.values.firstOrNull { it.tokenOf(uri) != null } ?: throw FileNotFoundException()
      val token = side.tokenOf(uri) ?: throw FileNotFoundException()
      return side.open(token, P32.pampai.uid) { val p = TestPipe(24 shl 20); p.incoming() to p }
    }
  }

  val results = AiAssistResultRegistry(
    "${P32.PampAI}.ai.result", File(dir, "results"), index, uidOf = { P32.uids[it] },
    grant = { p, u -> grants += p to u }, revoke = { p, u -> revokes += p to u }, clock = now,
  ).also { it.sweep(startup = true) }

  val temps = DirectoryAiAssistImageTemps(File(dir, "image-edit/in"))

  val part: AiAssistImageEditHost? = if (!withPart) null else AiAssistImageEditHost(
    editor = editor, reader = reader, temps = temps, receipts = receipts, work = work, codec = codec, limits = limits,
    scope = process, clock = { scheduler.currentTime }, wallClock = now, io = StandardTestDispatcher(scheduler),
  ).also { p -> work?.let { it.part = p; it.scope = process } }

  val host = AiAssistHost(
    ScriptedExecutor { _, _ -> }, consents, policy, scope = process, clock = { scheduler.currentTime }, wallClock = now,
    io = StandardTestDispatcher(scheduler), texts = AiAssistTextChats(InMemoryAiAssistChatStore()), results = results,
    parts = listOfNotNull(part),
  )

  /** I metodi che sono passati sul filo e tutto quello che e' passato (le richieste, le risposte, gli invii). */
  val methods = ArrayList<String>()
  val wire = ArrayList<String>()
  /** I canali di ritorno vivi: falso = l'app e' morta. */
  var appAlive = true

  /** PampAI morta: ogni chiamata fallisce, come un Binder morto. */
  var hostDead = false

  fun client(pkg: String = P32.Gallery): AiAssistClient {
    val caller = P32.caller(pkg)
    val side = sides.getValue(pkg)
    return AiAssistClient(
      AiAssistClientConfig(), { AiAssistClient.Located.Found(P32.pampai) },
      AiAssistConnector {
        object : AiAssistConnection {
          override fun close() {}
          override fun call(method: String, json: JsonObject, onBatch: ((String) -> Unit)?, onHostDied: (() -> Unit)?): AiAssistReply {
            methods += method
            wire += json.toString()
            if (hostDead) return AiAssistReply.Failed
            val out = when (method) {
              AiAssistProtocol.METHOD_NEGOTIATE -> AiAssistHostProvider.dispatchImportOrNegotiate(method, host, pkg, json.toString(), null)
              AiAssistProtocol.METHOD_SCOPE -> host.scope(caller, json)
              else -> AiAssistHostProvider.dispatchExtension(method, host, caller, json, onBatch?.let { send ->
                AiAssistListener { batch -> if (!appAlive) false else { wire += batch; send(batch); true } }
              }).response
            }
            wire += out.toString()
            return AiAssistReply.Ok(out)
          }
        }
      },
      StandardTestDispatcher(scheduler),
      attacher = object : AiAssistAttacher {
        override fun offer(source: AiAssistFileSource, host: AiAssistHostInfo): AiAssistAttachmentHandle {
          offered++
          return side.offer(source, host.packageName, host.uid, 60_000L, 60_000L)
        }
      },
    )
  }

  /** Il file del risultato [ref], aperto come lo aprirebbe il provider per l'uid di [pkg]. */
  fun open(ref: AiAssistResultRef, pkg: String = P32.Gallery): ByteArray = results.open(ref.id, P32.uids.getValue(pkg)).readBytes()

  fun tempsEmpty(): Boolean = File(dir, "image-edit/in").listFiles().orEmpty().isEmpty()
}

/** Una richiesta della galleria con [image] (PNG di serie) e, se c'e', la maschera. */
internal fun imageRequest(
  image: ByteArray,
  w: Int,
  h: Int,
  mime: String = AiAssistFileTypes.Png,
  mask: ByteArray? = null,
  maskW: Int = w,
  maskH: Int = h,
  instruction: String = "togli la persona sullo sfondo",
  output: String = AiAssistImageEdit.OutputSame,
  untrusted: Boolean = false,
  origin: String = AiAssistOrigin.Foreground,
  opId: String = AiAssistImageEdit.newOpId(),
  sensitive: Boolean = false,
) = AiAssistImageEditRequest(
  instruction = instruction,
  image = AiAssistImageEditInput(AiAssistFileSource.bytes(image, sensitive), mime, image.size.toLong(), w, h),
  mask = mask?.let { AiAssistImageEditInput(AiAssistFileSource.bytes(it), AiAssistFileTypes.Png, it.size.toLong(), maskW, maskH) },
  output = output,
  untrusted = untrusted,
  origin = origin,
  language = "it",
  opId = opId,
)
