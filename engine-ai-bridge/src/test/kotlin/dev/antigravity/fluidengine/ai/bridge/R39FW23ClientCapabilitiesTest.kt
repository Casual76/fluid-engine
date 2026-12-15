package dev.antigravity.fluidengine.ai.bridge

import android.content.pm.ProviderInfo
import android.os.Bundle
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolCard
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class R39FW23ClientCapabilitiesTest {
  private companion object {
    const val SIMPLE = "fluidweather://open/nowcast"
    const val GPS = "$SIMPLE?placeId=gps"
  }

  private object Weather : AiToolGroup {
    override val id = "meteo"
    override val statusKey = "weather"
    override val hint = "Pioggia"
  }

  class Host : AiToolHostProvider<RemoteCall>() {
    val executions = mutableListOf<RemoteCall>()
    val deliveries = mutableListOf<RemoteCall>()
    var adapt = true
    override fun domain() = "meteo"
    override fun appLabel() = "Meteo"
    override suspend fun context(call: RemoteCall) = call
    override fun registry() = ToolRegistry(listOf(tool(false), tool(true)), listOf(Weather))

    private fun tool(slow: Boolean) = object : AiTool<RemoteCall> {
      override val name = if (slow) "lungo" else "breve"
      override val group = Weather
      override val description = "Previsioni"
      override val parameters = Schema.obj(emptyMap())
      override val longRunning = slow
      override suspend fun run(args: JsonObject, ctx: RemoteCall): ToolOutput {
        executions += ctx
        val fields = BridgeProtocol.parse("""{"place":"Qui","from":"10:05","stepMinutes":5,"rainMmH":[0,0.6,1.2]}""")!!
        val card = ToolCard("weather", "nowcast", 1, fields, GPS)
        return ToolOutput("Pioggia", result = ToolResultDetails(ToolOutcome.COMPLETED, card = card))
      }
    }

    override fun cardForClient(call: RemoteCall, card: ToolCard): ToolCard {
      deliveries += call
      return if (adapt && BridgeProtocol.CAP_CARD_VIEWS !in call.clientCapabilities) card.copy(open = SIMPLE)
      else super.cardForClient(call, card)
    }
  }

  private val app = RuntimeEnvironment.getApplication()
  private val authority = app.packageName + BridgeProtocol.AUTHORITY_SUFFIX
  private val args = JsonObject(emptyMap())
  private val modern = BridgeProtocol.agreementOf(BridgeProtocol.negotiate(BridgeProtocol.negotiationRequest())).toJson()
  private val old = BridgeNegotiation(2, setOf(BridgeProtocol.CAP_TYPED_RESULTS, BridgeProtocol.CAP_OPERATION_ID)).toJson()
  private lateinit var host: Host

  @Before fun prepara() {
    val info = ProviderInfo().apply {
      name = Host::class.java.name
      packageName = app.packageName
      authority = this@R39FW23ClientCapabilitiesTest.authority
      exported = true
    }
    host = Robolectric.buildContentProvider(Host::class.java).create(info).get()
  }

  private fun send(method: String, request: JsonObject, extra: JsonObject): RemoteResult {
    val bundle = Bundle().apply { putString(BridgeProtocol.KEY_JSON, JsonObject(request + extra).toString()) }
    val reply = host.call(method, null, bundle)
    return checkNotNull(BridgeProtocol.resultOf(BridgeProtocol.parse(reply.getString(BridgeProtocol.KEY_JSON))))
  }

  private fun start(extra: JsonObject, name: String = "breve") = send(
    BridgeProtocol.METHOD_RUN, BridgeProtocol.runRequest(name, args, false, "richiesta", "en"), extra,
  )

  private suspend fun status(id: String, extra: JsonObject): RemoteResult.Status = withTimeout(10_000) {
    var reply: RemoteResult.Status
    do {
      reply = send(BridgeProtocol.METHOD_STATUS, BridgeProtocol.statusRequest(id), extra) as RemoteResult.Status
      if (reply.state == BridgeProtocol.STATE_RUNNING) delay(10)
    } while (reply.state == BridgeProtocol.STATE_RUNNING)
    assertEquals(BridgeProtocol.STATE_DONE, reply.state)
    reply
  }

  @Test fun ilClienteRealeInviaLeCapacitaConcordate() = runBlocking {
    val client = AiToolClient(app)
    assertNotNull(client.catalog(RemoteHost(app.packageName, authority, "Meteo")))
    val reply = client.run(authority, "breve", args, false, "chiamata", "it") as RemoteResult.Done
    assertEquals(BridgeProtocol.CAPABILITIES, host.executions.single().clientCapabilities)
    assertEquals(GPS, reply.result?.card?.open)
  }

  @Test fun runScegliePerOgniClienteSenzaEreditareIlPrecedente() {
    assertEquals(GPS, (start(modern) as RemoteResult.Done).result?.card?.open)
    assertEquals(SIMPLE, (start(old) as RemoteResult.Done).result?.card?.open)
    assertNull((start(args) as RemoteResult.Done).result)
    assertEquals(listOf(BridgeProtocol.CAPABILITIES, setOf("typed_results", "operation_identity"), emptySet()),
      host.executions.map { it.clientCapabilities })
  }

  @Test fun ilPonteDaSoloNonRiscriveLaDestinazione() {
    host.adapt = false
    assertEquals(GPS, (start(old) as RemoteResult.Done).result?.card?.open)
  }

  @Test fun arrayMalformatoOProtocolloSbagliatoNonAbilitanoNulla() {
    for (wire in listOf(
      """{"protocol":2}""",
      """{"protocol":2,"capabilities":"card_views"}""",
      """{"protocol":2,"capabilities":["typed_results","card_views",false]}""",
      """{"protocol":2,"capabilities":["typed_results",null]}""",
      """{"protocol":2,"capabilities":["typed_results",""]}""",
      """{"protocol":"2","capabilities":["typed_results"]}""",
      """{"protocol":1,"capabilities":["typed_results","card_views"]}""",
      """{"capabilities":["typed_results","card_views"]}""",
    )) {
      val reply = start(BridgeProtocol.parse(wire)!!) as RemoteResult.Done
      assertEquals(wire, emptySet<String>(), host.executions.last().clientCapabilities)
      assertNull(wire, reply.result)
    }
  }

  @Test fun ignoraLeCapacitaSconosciuteEScartaIDuplicati() {
    start(BridgeProtocol.parse("""{"protocol":2,"capabilities":["typed_results","futura","typed_results"]}""")!!)
    assertEquals(setOf("typed_results"), host.executions.single().clientCapabilities)
  }

  @Test fun statusRileggeLeCapacitaSenzaRieseguireIlLavoro() = runBlocking {
    val job = start(old, "lungo") as RemoteResult.Job
    assertEquals(GPS, status(job.jobId, modern).result?.card?.open)
    assertEquals(SIMPLE, status(job.jobId, old).result?.card?.open)
    assertNull(status(job.jobId, args).result)
    val bad = BridgeProtocol.parse("""{"protocol":2,"capabilities":["typed_results",{}]}""")!!
    assertNull(status(job.jobId, bad).result)
    assertEquals(GPS, status(job.jobId, modern).result?.card?.open)
    assertEquals(setOf("typed_results", "operation_identity"), host.executions.single().clientCapabilities)
    assertEquals(
      listOf(BridgeProtocol.CAPABILITIES, setOf("typed_results", "operation_identity"), emptySet(), emptySet(), BridgeProtocol.CAPABILITIES),
      host.deliveries.map { it.clientCapabilities },
    )
    assertEquals("richiesta", host.deliveries.first().requestId)
    assertEquals("en", host.deliveries.first().language)
  }

  @Test fun firmeECopiaDellaVersionePrecedente() {
    val cls = RemoteCall::class.java
    val string = String::class.java
    val types = arrayOf(string, string, Boolean::class.javaPrimitiveType!!, string)
    val legacy = cls.getConstructor(*types).newInstance(null, "it", true, "id")
    assertEquals(emptySet<String>(), legacy.clientCapabilities)
    types.forEachIndexed { index, type -> assertEquals(type, cls.getMethod("component${index + 1}").returnType) }
    val copy = cls.getMethod("copy", *types)
    val defaults = cls.getMethod("copy\$default", cls, *types, Int::class.javaPrimitiveType!!, Any::class.java)
    start(modern)
    val call = host.executions.single()
    val (pkg, language, confirmed, id, caps) = call
    assertEquals(call, RemoteCall(pkg, language, confirmed, id, caps))
    assertEquals(call.hashCode(), call.copy().hashCode())
    assertEquals(legacy, RemoteCall(null, "it", true, "id"))
    assertEquals(call.copy(language = "it"), copy.invoke(call, call.callingPackage, "it", call.confirmed, call.requestId))
    val cloned = defaults.invoke(null, call, null, "it", false, null, 13, null) as RemoteCall
    assertEquals("it", cloned.language)
    assertEquals(BridgeProtocol.CAPABILITIES, cloned.clientCapabilities)
  }
}
