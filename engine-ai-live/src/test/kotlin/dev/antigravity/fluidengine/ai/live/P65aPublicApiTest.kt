package dev.antigravity.fluidengine.ai.live

import java.io.File
import java.net.JarURLConnection
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P-65a · La riflessione sull'API pubblica di engine-ai-live: quali tipi sono pubblici (il resto e' interno: il dialetto di
 * Gemini, il client WebSocket, il ricampionamento), cosa offre la sessione, e che la chiave non esca da nessun metodo.
 */
class P65aPublicApiTest {
  private val pkg = "dev.antigravity.fluidengine.ai.live"

  /**
   * La visibilita' Kotlin di una classe, dai suoi metadati (`@kotlin.Metadata`, `d1`): una classe `internal` e' pubblica
   * nel bytecode, e kotlin-reflect non e' nell'albero delle prove. `d1` in modo UTF-8 e' un byte per carattere; dentro, la
   * tabella delle stringhe (delimitata) e poi il messaggio `Class`, il cui campo 1 sono le bandiere (6 di serie = pubblica,
   * finale, classe): la visibilita' sta nei bit 1–3, con 0 = internal, 3 = public.
   */
  private fun kotlinPublic(cls: Class<*>): Boolean {
    val metadata = cls.getAnnotation(Metadata::class.java) ?: return Modifier.isPublic(cls.modifiers)
    if (metadata.kind != 1) return false // facciate di file e altro: niente tipi
    val text = metadata.data1.joinToString("")
    require(text.isNotEmpty() && text[0] == '\u0000') { "metadati non in modo UTF-8" }
    val bytes = ByteArray(text.length - 1) { text[it + 1].code.toByte() }
    var i = 0
    fun varint(): Long {
      var shift = 0
      var result = 0L
      while (true) {
        val b = bytes[i++].toInt() and 0xFF
        result = result or ((b and 0x7F).toLong() shl shift)
        if (b and 0x80 == 0) return result
        shift += 7
      }
    }
    val table = varint().toInt() // la tabella delle stringhe (prima si legge la lunghezza, che sposta i)
    i += table
    val flags = if (i < bytes.size && bytes[i].toInt() == 0x08) { i++; varint().toInt() } else 6
    return Modifier.isPublic(cls.modifiers) && (flags shr 1) and 7 == 3
  }

  /** Le classi di primo livello del pacchetto, da una cartella o dal jar delle classi del modulo. */
  private fun topLevelClasses(): List<Class<*>> {
    val path = pkg.replace('.', '/')
    val url = javaClass.classLoader.getResource("$path/LiveKey.class")!!
    val names = if (url.protocol == "jar") {
      val jar = (url.openConnection() as JarURLConnection).jarFile
      jar.entries().toList().map { it.name }.filter { it.startsWith("$path/") && it.count { c -> c == '/' } == path.count { c -> c == '/' } + 1 }
        .map { it.substringAfterLast('/') }
    } else {
      File(url.toURI()).parentFile.listFiles()!!.map { it.name }
    }
    return names.filter { it.endsWith(".class") && '$' !in it }.map { Class.forName("$pkg.${it.removeSuffix(".class")}") }
  }

  @Test
  fun `i tipi pubblici sono questi, e solo questi`() {
    val public = topLevelClasses().filter { kotlinPublic(it) }.map { it.simpleName }.toSortedSet()
    val expected = sortedSetOf(
      // la sessione
      "LiveVoiceProvider", "LiveSessionConfig", "LiveSensitivity", "LiveVad", "LiveSession", "LiveState", "LiveEvent",
      "LiveWarning", "LiveCertainty", "LiveUsage", "LiveWho", "LiveTurn", "LiveSummary", "LiveRoute", "LivePause", "LiveEnd",
      // gli strumenti
      "LiveToolHandler", "LiveToolCall", "LiveToolReply", "LiveTools",
      // il cancello e l'apertura
      "LiveProviders", "LiveAvailability", "LiveRefusal", "LiveOpenException", "LiveKey", "LiveOptions", "LiveTokenMinter",
      // l'audio
      "LiveAudioIo", "LiveAudioReport", "EchoCancel", "PcmSpec", "PcmFrame",
      // il listino e i costi
      "LiveTariff", "LiveTariffBook", "LiveTariffOrigin", "LiveEstimate", "LiveNotice", "LiveCosts",
      // il trasporto (per i finti delle prove)
      "LiveTransport", "LiveSocket", "LiveHandshakeException",
    )
    assertEquals(expected, public)
    for (internal in listOf("GeminiLiveProvider", "GeminiLiveSession", "GeminiLiveProtocol", "GeminiLiveErrors", "LiveWebSocket", "LiveResampler", "LivePcm", "GeminiTokenMinter", "LiveSocketLimits", "LiveTls")) {
      assertTrue(internal, topLevelClasses().any { it.simpleName == internal })
      assertFalse("$internal non deve essere pubblico", public.contains(internal))
    }
  }

  @Test
  fun `la sessione offre stato, eventi, livelli e comandi, senza niente del servizio`() {
    // `close$default` e' il ponte che il compilatore scrive per il valore di serie di `close(reason)`.
    val methods = LiveSession::class.java.methods.map { it.name }.filter { '$' !in it }.toSortedSet()
    assertEquals(
      sortedSetOf(
        "getModel", "getState", "getEvents", "getInputLevel", "getOutputLevel", "setMuted", "interrupt", "setRoute", "activity",
        "pause", "resume", "close",
      ),
      methods,
    )
    LiveSession::class.java.methods.forEach { m ->
      (listOf(m.returnType) + m.parameterTypes).forEach { t ->
        assertFalse("${m.name} parla di ${t.simpleName}", t.simpleName.startsWith("Gemini") || t.name.contains("okhttp"))
      }
    }
  }

  @Test
  fun `la chiave non esce - LiveKey non ha metodi pubblici che la restituiscano`() {
    val readable = LiveKey::class.java.declaredMethods.filter { Modifier.isPublic(it.modifiers) && it.returnType == String::class.java }
    // `toString` e l'accesso interno (nome alterato dal compilatore Kotlin, non chiamabile da Kotlin fuori dal modulo).
    assertEquals(setOf("toString"), readable.map { it.name }.filter { '$' !in it }.toSet())
    assertTrue(LiveKey::class.java.declaredFields.all { Modifier.isPrivate(it.modifiers) })
    assertEquals("LiveKey(***)", LiveKey(FAKE_KEY).toString())
    // Nessun tipo pubblico ha un campo o un getter che si chiami come una chiave.
    topLevelClasses().filter { kotlinPublic(it) }.forEach { c ->
      c.methods.filter { '$' !in it.name }.forEach { m ->
        assertFalse("${c.simpleName}.${m.name}", m.name.lowercase().let { it == "getkey" || it == "getapikey" || it == "reveal" })
      }
    }
  }

  @Test
  fun `il punto d'ingresso e' LiveProviders - il servizio Gemini non si costruisce senza il cancello`() {
    assertFalse(kotlinPublic(Class.forName("$pkg.GeminiLiveProvider")))
    assertFalse(kotlinPublic(Class.forName("$pkg.GeminiLiveSession")))
    assertTrue(kotlinPublic(LiveProviders::class.java))
    val entry = LiveProviders::class.java.methods.map { it.name }.toSet()
    assertTrue(entry.containsAll(setOf("gate", "turnChain", "availability", "open", "price")))
  }
}
