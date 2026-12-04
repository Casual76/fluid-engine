package dev.antigravity.fluidengine.diagnostics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineConfig
import dev.antigravity.fluidengine.foundation.lab.FluidExperiment
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * F8.92 · Le funzioni sperimentali accese entrano nei rapporti della diagnostica: solo le chiavi, al momento del crash e
 * nei fotogrammi del giorno. Sul telefono ci sono sempre; verso il server solo con `sendExperiments` (un Worker di prima
 * rifiuterebbe il campo).
 */
@RunWith(RobolectricTestRunner::class)
class F8p92ExperimentsDiagnosticsTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val posts = ArrayList<String>()
  private lateinit var directory: File

  private val soloist = FluidExperiment("soloist", "Soloist", "Spotify's official player.")
  private val editor = FluidExperiment("nuovo-editor", "New editor", "The 4.1 editor.")

  private fun diagnostics(sendExperiments: Boolean) = FluidDiagnostics.create(
    context,
    FluidDiagnosticsConfig(appName = "Prova", endpoint = "https://diagnostica.example/v1/reports", sendExperiments = sendExperiments),
    transport = { _, body -> posts += String(body); 200 },
    clock = { 1_795_702_800_000L },
    io = Dispatchers.Unconfined,
    directory = directory,
  )

  @Before
  fun setUp() {
    directory = File(context.cacheDir, "diagnostica-f8p92").apply { deleteRecursively() }
    context.getSharedPreferences(FluidDiagnostics.PreferencesName, Context.MODE_PRIVATE).edit().clear().commit()
  }

  @After
  fun tearDown() {
    FluidDiagnostics.resetForTesting()
    directory.deleteRecursively()
  }

  private fun lab(): FluidLab = FluidLab(listOf(soloist, editor), FluidLabStore.inMemory(), LocalDate.of(2026, 12, 3))

  @Test
  fun `il crash dice cosa era acceso, e non parte verso un Worker di prima`() = runBlocking {
    val lab = lab()
    val d = diagnostics(sendExperiments = false)
    d.includeExperiments(lab)
    lab.setEnabled(soloist, true)
    d.recordCrash(IllegalStateException("x"), mainThread = true)
    // Spenta da remoto: il crash dopo non la dice più (non era accesa).
    lab.applyRemote(EngineConfig(flags = mapOf("experiment.soloist.off" to true)))
    lab.setEnabled(editor, true)
    d.recordCrash(IllegalStateException("y"), mainThread = false)

    val records = d.queue.records()
    assertEquals(listOf("soloist"), records[0].experiments)
    assertEquals(listOf("nuovo-editor"), records[1].experiments)
    // Sul telefono il JSON (la pagina «Dati di diagnostica») le porta, e la coda le rilegge.
    assertEquals("soloist", records[0].toJson()["experiments"]!!.jsonArray.single().jsonPrimitive.content)
    assertEquals(listOf("soloist"), FluidDiagnosticsRecord.fromJsonString(records[0].toJsonString())!!.experiments)

    d.setConsent(true)
    val sent = Json.parseToJsonElement(posts.single()).jsonObject["reports"]!!.jsonArray
    assertEquals(2, sent.size)
    assertTrue("di serie il campo non parte", sent.all { it.jsonObject["experiments"] == null })
  }

  @Test
  fun `con sendExperiments il campo parte, e senza funzioni accese non c'e'`() = runBlocking {
    val lab = lab()
    val d = diagnostics(sendExperiments = true)
    d.includeExperiments(lab)
    d.recordCrash(IllegalStateException("niente acceso"), mainThread = true)
    lab.setEnabled(soloist, true)
    lab.setEnabled(editor, true)
    d.recordCrash(IllegalStateException("due accese"), mainThread = true)
    d.setConsent(true)
    val sent = Json.parseToJsonElement(posts.single()).jsonObject["reports"]!!.jsonArray
    assertNull("senza funzioni accese il campo non c'è", sent[0].jsonObject["experiments"])
    assertEquals(
      listOf("nuovo-editor", "soloist"),
      sent[1].jsonObject["experiments"]!!.jsonArray.map { it.jsonPrimitive.content },
    )
  }

  @Test
  fun `i fotogrammi del giorno sommano le funzioni viste`() {
    val lab = lab()
    val d = diagnostics(sendExperiments = false)
    d.includeExperiments(lab)
    val frames = FluidPageFrames("note", "2026-11-26", 100, 3, 0, 0, 40, 1_600, 30, List(FluidFrameBuckets.Count) { 0L })
    lab.setEnabled(soloist, true)
    d.queue.mergeFrames(d.source, 1L, listOf(frames), d.queue.clearVersion, d.currentExperiments())
    lab.setEnabled(soloist, false)
    lab.setEnabled(editor, true)
    d.queue.mergeFrames(d.source, 2L, listOf(frames), d.queue.clearVersion, d.currentExperiments())
    val record = d.queue.records().single()
    assertEquals(200L, record.frames!!.frames)
    assertEquals(listOf("nuovo-editor", "soloist"), record.experiments)
  }

  @Test
  fun `solo nomi in codice, al massimo sedici, e niente senza Laboratorio`() {
    assertEquals(listOf("a", "b"), FluidDiagnosticsRecord.experimentKeys(listOf("b", "Diario di Marta", "a", "b", "")))
    assertEquals(FluidDiagnosticsRecord.MaxExperiments, FluidDiagnosticsRecord.experimentKeys((1..30).map { "f$it" }).size)
    val d = diagnostics(sendExperiments = false)
    assertTrue("senza Laboratorio nessuna funzione", d.currentExperiments().isEmpty())
    d.recordCrash(IllegalStateException("x"), mainThread = true)
    assertFalse(d.queue.records().single().toJson().containsKey("experiments"))
  }
}
