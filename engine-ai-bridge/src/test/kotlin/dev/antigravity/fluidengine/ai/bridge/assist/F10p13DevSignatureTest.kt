package dev.antigravity.fluidengine.ai.bridge.assist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * F10.13 · La firma di sviluppo nei due versi (§ 20 della bozza di F9.13). L'ospite **di sviluppo** (la PampAI di prova
 * della galleria) accetta `dev.pampa.archive.debug` firmata con `pampa.jks`, e solo quella; un ospite vero rifiuta tutto
 * cio' che non ha la sua firma. Il cliente di sviluppo dell'archivio si fida dell'ospite della galleria, quello vero no.
 * Il cancello e' [AiAssistCallerGate], lo stesso che usa `AiAssistHostProvider.call`.
 */
class F10p13DevSignatureTest {

  private val pampa = AiAssistPolicy.PampaCertSha256
  private val other = "00".repeat(32)
  private val archive = AiAssistPolicy.ArchiveDevPackage

  private fun gate(devBuild: Boolean, sameSignature: Boolean, packages: Array<String>?, certs: Map<String, Set<String>>): String =
    AiAssistCallerGate.check(sameSignature, packages, AiAssistPolicy(devBuild = devBuild)) { certs[it].orEmpty() }

  private fun accepts(devBuild: Boolean, pkg: String, cert: String, sameSignature: Boolean = false): Boolean =
    try { gate(devBuild, sameSignature, arrayOf(pkg), mapOf(pkg to setOf(cert))); true } catch (e: SecurityException) { false }

  @Test fun `l'ospite di sviluppo accetta dev_pampa_archive_debug con l'impronta di pampa_jks`() {
    assertEquals(archive, gate(devBuild = true, sameSignature = false, packages = arrayOf(archive), certs = mapOf(archive to setOf(pampa))))
    // L'impronta si confronta anche scritta coi due punti o in maiuscolo, come la stampa keytool.
    assertTrue(accepts(devBuild = true, pkg = archive, cert = pampa.chunked(2).joinToString(":").uppercase()))
    // Il resto passa come sempre: tabella, ambito, sì.
    assertEquals(setOf(AiAssistPolicy.ScopeAnswer, AiAssistPolicy.ScopeFile), AiAssistPolicy(devBuild = true).entryFor(archive)!!.scopes)
  }

  @Test fun `rifiuta lo stesso pacchetto con un'altra firma, e un altro pacchetto con quella firma`() {
    assertTrue("lo stesso pacchetto, un'altra firma", !accepts(devBuild = true, pkg = archive, cert = other))
    assertTrue("un altro pacchetto con la firma di pampa.jks", !accepts(devBuild = true, pkg = "dev.prova.estranea", cert = pampa))
    // Nemmeno la build vera dell'archivio con pampa.jks entra per questa strada: l'elenco ha solo la .debug.
    assertTrue(!accepts(devBuild = true, pkg = "dev.pampa.archive", cert = pampa))
  }

  @Test fun `un ospite vero rifiuta tutto cio' che non ha la sua firma`() {
    assertTrue(!accepts(devBuild = false, pkg = archive, cert = pampa))
    assertTrue(!accepts(devBuild = false, pkg = "dev.prova.estranea", cert = other))
    // Chi ha la sua firma passa come prima.
    assertEquals("dev.pampa.archive", gate(devBuild = false, sameSignature = true, packages = arrayOf("dev.pampa.archive"), certs = emptyMap()))
    // E l'elenco non vale nemmeno se un ospite vero lo riceve per sbaglio.
    assertTrue(!AiAssistPolicy(devBuild = false).acceptsDevSigner(archive, setOf(pampa)))
    // Un uid condiviso (due pacchetti) non passa mai, nemmeno con la stessa firma.
    try { gate(devBuild = true, sameSignature = false, packages = arrayOf(archive, "dev.altro"), certs = mapOf(archive to setOf(pampa))); fail("uid condiviso") } catch (e: SecurityException) { }
    try { gate(devBuild = false, sameSignature = true, packages = arrayOf("a", "b"), certs = emptyMap()); fail("uid condiviso") } catch (e: SecurityException) { }
    try { gate(devBuild = true, sameSignature = false, packages = null, certs = emptyMap()); fail("nessun pacchetto") } catch (e: SecurityException) { }
  }

  @Test fun `l'archivio non autorizzato riceve not_authorized e nient'altro`() {
    // Un ospite vero: la .debug non e' in tabella; scope e assist_chat dicono solo questo.
    val real = AiAssistHost(executor = ScriptedExecutor { _, _ -> }, consents = InMemoryAiAssistConsentStore(), policy = AiAssistPolicy(devBuild = false))
    val caller = AiAssistCaller(archive, "Pampa Archive")
    val scope = real.scope(caller, AiAssistProtocol.scopeRequest(4))
    assertEquals(setOf("error"), scope.keys)
    assertEquals(AiAssistError.NotAuthorized, scope.errorCode())
    assertEquals(setOf("error"), real.chat(caller, AiAssistProtocol.chatRequest("chatDiProva0000000001")).keys)
  }

  /** Il PackageManager visto dal cliente, a mano. */
  private class Probe(val certs: Map<String, Set<String>>, val same: Set<String> = emptySet()) : AiAssistLocator.Probe {
    override fun installed(packageName: String): Boolean = packageName in certs
    override fun provider(packageName: String, authority: String): Pair<Int, Int>? = 4 to 10_500
    override fun sameSignature(packageName: String): Boolean = packageName in same
    override fun certificates(packageName: String): Set<String> = certs[packageName].orEmpty()
  }

  @Test fun `il cliente di sviluppo accetta l'ospite della galleria, quello vero no`() {
    val gallery = AiAssistClientConfig.GalleryDebugPackage
    val probe = Probe(mapOf(gallery to setOf(AiAssistClientConfig.GalleryDebugCertSha256)))
    val config = AiAssistClientConfig.galleryHost()
    val found = AiAssistLocator(config, devBuild = true, probe = probe).locate()
    assertEquals(gallery, (found as AiAssistClient.Located.Found).host.packageName)
    // La build vera dell'archivio ignora l'elenco: la galleria, firmata d'altri, «non c'è».
    assertTrue(AiAssistLocator(config.copy(devBuild = false), devBuild = false, probe = probe).locate() is AiAssistClient.Located.Missing)
    // Una galleria con un'altra firma non passa nemmeno in sviluppo.
    assertTrue(AiAssistLocator(config, devBuild = true, probe = Probe(mapOf(gallery to setOf(other)))).locate() is AiAssistClient.Located.Missing)
    // Una seconda macchina: la sua impronta si aggiunge.
    val laptop = "ab".repeat(32)
    assertTrue(AiAssistLocator(AiAssistClientConfig.galleryHost(extraCertificates = setOf(laptop)), devBuild = true, probe = Probe(mapOf(gallery to setOf(laptop)))).locate() is AiAssistClient.Located.Found)
    // Il cliente di serie (senza elenco) in sviluppo vuole la stessa firma, come prima.
    assertTrue(AiAssistLocator(AiAssistClientConfig(devHostPackage = gallery), devBuild = true, probe = probe).locate() is AiAssistClient.Located.Missing)
    // La bench della galleria.
    assertEquals(AiAssistClientConfig.GalleryBenchPackage, AiAssistClientConfig.galleryHost(bench = true).devHostPackage)
  }
}
