package dev.antigravity.fluidengine.imelink

import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import androidx.compose.foundation.text.KeyboardOptions
import java.io.File
import java.net.JarURLConnection
import java.security.MessageDigest
import java.lang.reflect.Modifier
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.w3c.dom.Element

/**
 * R38 · K-13 · La riflessione sull'API pubblica del modulo v1 (i tipi, le firme che le app e la tastiera chiamano, i
 * valori del contratto) e il manifest (§ 1, § 5.2). Un tipo pubblico nuovo o sparito fa cadere la prova: l'API del
 * modulo ha lo stesso numero di versione del contratto, e cambia solo con lui.
 */
class K13ApiTest {

  private val pkg = "dev.antigravity.fluidengine.imelink"

  private val expectedPublicTypes = setOf(
    "FluidImeFieldKind", "FluidImeFieldKind\$Companion",
    "FluidImeLink", "FluidImeLinkComposeKt", "FluidImeLinkContract", "FluidImeLinkContractKt", "FluidImeLinkEditText",
    "FluidImeLinkKeyboard", "FluidImeLinkKeyboard\$Decision", "FluidImeLinkKeyboard\$LayoutMode", "FluidImeLinkKeyboard\$Reason",
    "FluidImeLinkTrust",
    "FluidKeyboardLook", "FluidKeyboardLook\$Bar", "FluidKeyboardLook\$Bed", "FluidKeyboardLook\$Companion",
    "FluidKeyboardLook\$Glow", "FluidKeyboardLook\$Glow\$Aurora", "FluidKeyboardLook\$Glow\$Tint", "FluidKeyboardLook\$GlowBy",
    "FluidKeyboardLook\$Mode", "FluidKeyboardLook\$Palette", "FluidKeyboardLook\$Reading", "FluidKeyboardLook\$Seam",
    "FluidKeyboardLook\$Status", "FluidKeyboardLook\$Style",
    "FluidVoiceCanvas", "FluidVoiceCanvas\$Companion", "FluidVoiceCanvas\$Zone",
    "FluidVoiceCommand", "FluidVoiceError", "FluidVoiceError\$Companion", "FluidVoiceKeyboardSession",
    "FluidVoiceKeyboardSession\$Outcome", "FluidVoiceLink", "FluidVoiceLink\$Listener", "FluidVoiceLinkContract",
    "FluidVoiceSettings", "FluidVoiceSettings\$Companion", "FluidVoiceSettings\$Source", "FluidVoiceSettingsContract",
    "FluidVoiceSettingsReader", "FluidVoiceState", "FluidVoiceState\$Companion",
  )

  private fun publicTypes(): Set<String> {
    // Le classi del modulo arrivano alle prove in un jar (bundleLibRuntimeToJarDebug), quelle delle prove in una
    // cartella, con lo stesso pacchetto: si guardano tutte e due.
    val path = pkg.replace('.', '/')
    val names = mutableListOf<String>()
    for (url in javaClass.classLoader!!.getResources(path).toList()) {
      when (url.protocol) {
        "file" -> File(url.toURI()).listFiles().orEmpty().forEach { names += it.name }
        "jar" -> (url.openConnection() as JarURLConnection).jarFile.entries().toList()
          .map { it.name }
          .filter { it.startsWith("$path/") && '/' !in it.removePrefix("$path/") }
          .forEach { names += it.removePrefix("$path/") }
      }
    }
    assertTrue("le classi del modulo devono esserci", names.any { it == "FluidKeyboardLook.class" })
    return names
      .filter { it.endsWith(".class") }
      .map { it.removeSuffix(".class") }
      .filterNot { "K13" in it || it == "R" || it.startsWith("R\$") || it.endsWith("\$DefaultImpls") || it.endsWith("\$WhenMappings") } // "K13": le classi delle prove; R: risorse AGP
      .filter { name ->
        val cls = Class.forName("$pkg.$name")
        !cls.isSynthetic && !cls.isAnonymousClass && Modifier.isPublic(cls.modifiers) &&
          generateSequence(cls.declaringClass) { it.declaringClass }.all { Modifier.isPublic(it.modifiers) }
      }
      .toSet()
  }

  @Test
  fun `i tipi pubblici del modulo v1`() {
    assertEquals(expectedPublicTypes.sorted(), publicTypes().sorted())
  }

  @Test
  fun `le firme che le app e la tastiera chiamano`() {
    val look = FluidKeyboardLook::class.java
    look.getMethod("token")
    FluidKeyboardLook.Companion::class.java.getMethod("read", String::class.java)
    FluidKeyboardLook.Companion::class.java.getMethod("privateImeOptions", look, Boolean::class.javaPrimitiveType, String::class.java)
    FluidKeyboardLook.Companion::class.java.getMethod("otherTokens", String::class.java)

    val voice = FluidVoiceLink::class.java
    voice.getMethod("setState", FluidVoiceState::class.java, FluidVoiceError::class.java)
    voice.getMethod("sendLevel", Float::class.javaPrimitiveType)
    voice.getMethod("onPrivateImeCommand", String::class.java, Bundle::class.java)
    voice.getMethod("getIncognito")
    voice.getMethod("getSession")
    voice.getMethod("getState")

    val link = FluidImeLink::class.java
    link.getMethod("keyboardOptions", KeyboardOptions::class.java)
    link.getMethod("bind", EditText::class.java)
    link.getMethod("unbind")
    link.getMethod("onCreateInputConnection", EditorInfo::class.java, InputConnection::class.java, View::class.java)
    link.getMethod("onPrivateImeCommand", String::class.java, Bundle::class.java)
    link.getMethod("setLook", look)
    link.getMethod("setNoPersonalizedLearning", Boolean::class.javaPrimitiveType)

    val compose = Class.forName("$pkg.FluidImeLinkComposeKt").methods.map { it.name }.toSet()
    assertTrue(compose.containsAll(setOf("rememberFluidImeLink", "rememberFluidVoiceLink", "FluidImeLinkHost")))

    val keyboard = FluidVoiceKeyboardSession::class.java.methods.map { it.name }.toSet()
    assertTrue(keyboard.containsAll(setOf("start", "listen", "stop", "cancel", "settingsChanged", "onAppPrivateCommand", "tick", "nextDeadline", "end", "getLevel", "getSuggestionsPaused", "getAppNotResponding")))
    assertTrue(FluidImeLinkKeyboard::class.java.methods.any { it.name == "decide" && it.parameterTypes.first() == android.inputmethodservice.InputMethodService::class.java })

    val reader = FluidVoiceSettingsReader::class.java.methods.map { it.name }.toSet()
    assertTrue(reader.containsAll(setOf("read", "observe", "isNewRevision", "trustedAuthority", "getLastRevision")))
  }

  @Test
  fun `i valori del contratto, in un posto solo`() {
    assertEquals(1, FluidImeLinkContract.ContractVersion)
    assertEquals("1.1", FluidImeLinkContract.ModuleVersion)
    assertEquals(1024, FluidImeLinkContract.MaxLookTokenLength)
    assertEquals("825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43", FluidImeLinkTrust.PampaCertSha256)
    assertEquals("dev.pampa.voice=1", FluidVoiceLinkContract.Token)
    assertEquals(
      listOf("query", "listen", "stop", "cancel", "settings", "canvas").map { "dev.pampa.voice.$it" },
      FluidVoiceCommand.entries.map { it.action },
    )
    assertEquals("dev.pampa.voice.state", FluidVoiceLinkContract.State)
    assertEquals("dev.pampa.voice.level", FluidVoiceLinkContract.Level)
    assertEquals("dev.pampa.voice.canvas", FluidVoiceLinkContract.Canvas)
    assertEquals(listOf("idle", "listening", "processing", "done", "error"), FluidVoiceState.entries.map { it.wire })
    assertEquals(listOf("mic_denied", "busy", "network", "no_speech", "too_long", "unavailable"), FluidVoiceError.entries.map { it.wire })
    assertEquals(20, FluidVoiceLinkContract.MaxLevelsPerSecond)
    assertEquals(1_000L, FluidVoiceLinkContract.ListenReplyTimeoutMillis)
    assertEquals(500L, FluidVoiceLinkContract.LevelSilenceMillis)
    assertEquals(10_000L, FluidVoiceLinkContract.ListeningSilenceTimeoutMillis)
    assertEquals("dev.pampa.keyboard.permission.READ_VOICE_SETTINGS", FluidVoiceSettingsContract.ReadPermission)
    assertEquals(FluidVoiceSettingsContract.Authority, FluidVoiceSettingsContract.authorityOf(FluidImeLinkTrust.KeyboardPackage))
    assertEquals(FluidVoiceSettingsContract.DebugAuthority, FluidVoiceSettingsContract.authorityOf(FluidImeLinkTrust.KeyboardDebugPackage))
  }

  @Test
  fun `il modulo dipende solo da Android e Compose`() {
    // Nel build: nessun modulo dell'engine, tranne engine-ai-bridge solo per le prove (la parita' dei tetti di K-01), e solo se il modulo c'e' (E-279).
    val gradle = listOf(File("build.gradle"), File("engine-ime-link/build.gradle")).first { it.exists() }.readLines()
    val engineDeps = gradle.filter { "project(':engine-" in it }.map { it.trim() }
    assertEquals(listOf("if (hasAiBridge) testImplementation project(':engine-ai-bridge')"), engineDeps)
    // Nel codice compilato: nessun riferimento ai pacchetti di engine-ai, engine-ai-ui, engine-ai-bridge, engine-ui.
    val forbidden = listOf("dev/antigravity/fluidengine/ai/", "dev/antigravity/fluidengine/aiui/", "dev/antigravity/fluidengine/ui/")
    val classes = publicTypes() + listOf("FluidImeLinkComposeKt", "FluidImeLink", "FluidVoiceLink", "FluidVoiceSettingsReader")
    for (name in classes) {
      val bytes = javaClass.classLoader!!.getResourceAsStream("${pkg.replace('.', '/')}/$name.class")!!.use { it.readBytes() }
      val text = String(bytes, Charsets.ISO_8859_1)
      for (f in forbidden) assertTrue("$name cita $f", f !in text)
    }
  }

  @Test
  fun `la copia di riferimento del contratto e' identica all'originale`() {
    val name = "skill/fluid-engine/references/contratti/k13-tastiera-su-misura-v1.md"
    val file = listOf(File("../$name"), File(name)).first { it.exists() }
    val bytes = file.readBytes()
    val header = "-->\n".toByteArray()
    val start = (0..bytes.size - header.size).first { i -> header.indices.all { bytes[i + it] == header[it] } } + header.size
    val text = bytes.copyOfRange(start, bytes.size)
    // Il testo sotto l'intestazione e' quello della Fluid Keyboard (main bfe01b81), byte per byte.
    assertEquals(27_953, text.size)
    assertEquals(
      "bf188db52ab21382c077c3c2c73594309338a669ed1cc978779fa96781e8b4e0",
      MessageDigest.getInstance("SHA-256").digest(text).joinToString("") { "%02x".format(it) },
    )
    val head = String(bytes, 0, start, Charsets.UTF_8)
    assertTrue(head.contains("Fluid-keyboard, ramo main, commit bfe01b81"))

    // Copia di riferimento v1.1 (versione 3 della Fluid Keyboard, 13/12/2026), byte per byte.
    val v11Name = "skill/fluid-engine/references/contratti/k13-tastiera-su-misura-v1.1.md"
    val v11File = listOf(File("../$v11Name"), File(v11Name)).first { it.exists() }
    val v11Bytes = v11File.readBytes()
    val v11Start = (0..v11Bytes.size - header.size).first { i -> header.indices.all { v11Bytes[i + it] == header[it] } } + header.size
    val v11Text = v11Bytes.copyOfRange(v11Start, v11Bytes.size)
    assertEquals(37_503, v11Text.size)
    assertEquals(
      "f72d5c8b3d19b9cc5c8fce4d5847f1e30c9d81242608d5d2f11e9a3ae31da30d",
      MessageDigest.getInstance("SHA-256").digest(v11Text).joinToString("") { "%02x".format(it) },
    )
  }

  @Test
  fun `il manifest - le queries delle tastiere e il solo uses-permission`() {
    val file = listOf(File("src/main/AndroidManifest.xml"), File("engine-ime-link/src/main/AndroidManifest.xml")).first { it.exists() }
    val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(file)
    val android = "http://schemas.android.com/apk/res/android"
    fun names(tag: String) = (0 until doc.getElementsByTagName(tag).length).map { (doc.getElementsByTagName(tag).item(it) as Element).getAttributeNS(android, "name") }
    assertEquals(FluidImeLinkTrust.KeyboardPackages, names("package"))
    assertEquals(1, doc.getElementsByTagName("queries").length)
    assertEquals(listOf(FluidVoiceSettingsContract.ReadPermission), names("uses-permission"))
    // La dichiarazione del permesso la fa solo la tastiera (§ 5.2).
    assertEquals(0, doc.getElementsByTagName("permission").length)
    assertEquals(0, doc.getElementsByTagName("application").length)
  }
}
