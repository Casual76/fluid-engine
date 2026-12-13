package dev.antigravity.fluidengine.ai.keys

import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderAdmissionDenied
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.SelectionRevision
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R38 · P-85 · Riproduce il deadlock AB-BA reale di `ModelCatalogStore` col Main Thread:
 * un chiamante su un dispatcher single-thread (`Main`) acquisisce `writes` / `publication` e sospende su
 * `Dispatchers.IO`; mentre l'I/O gira (o è pronto a rientrare su `Main` per rilasciare il `Mutex`),
 * un secondo chiamante sullo stesso thread `Main` contende sullo stesso `Mutex` (es. via `runBlocking` /
 * `forSelection` / `save`). Prima del fix il `Mutex` resta bloccato in attesa del rientro su `Main` → timeout.
 * Dopo il fix tutti i `Mutex` vengono acquisiti e rilasciati interamente su `Dispatchers.IO`.
 */
class R38P85CatalogDeadlockTest {
  @get:Rule val folder = TemporaryFolder()

  private val router = ProviderId.OPENROUTER
  private val catA = ModelCatalogue(
    chat = listOf(ModelInfo("nvidia/nemotron-3.5-lightning:free", "Nemotron", ModelKind.CHAT, free = true)),
    stt = listOf(ModelInfo("fish-audio/transcribe-2-pro:free", "Fish", ModelKind.STT, free = true)),
  )
  private val catB = ModelCatalogue(
    chat = listOf(ModelInfo("openrouter/free", "Free Router", ModelKind.CHAT, free = true)),
    stt = emptyList(),
  )

  private fun seedColdDiskCache(catalogue: ModelCatalogue): File {
    val writerDir = folder.newFolder()
    runBlocking { ModelCatalogStore(writerDir).save(router, catalogue) }
    val coldDir = folder.newFolder()
    File(writerDir, "models-openrouter.json").copyTo(File(coldDir, "models-openrouter.json"))
    return coldDir
  }

  private fun withFakeMain(block: (java.util.concurrent.ExecutorService, kotlinx.coroutines.ExecutorCoroutineDispatcher) -> Unit) {
    val executor = Executors.newSingleThreadExecutor { Thread(it, "fake-main") }
    val dispatcher = executor.asCoroutineDispatcher()
    try {
      block(executor, dispatcher)
    } finally {
      dispatcher.close()
      executor.shutdownNow()
      executor.awaitTermination(5, TimeUnit.SECONDS)
    }
  }

  @Test
  fun loadOnMainDoesNotDeadlockConcurrentForSelectionOnMain() = withFakeMain { executor, main ->
    val store = ModelCatalogStore(seedColdDiskCache(catA))
    val snapshot = AiKeyStore.Snapshot("fixture", "fp", 1L, "rev-1", AiKeyBilling.Unknown)
    val scope = CoroutineScope(SupervisorJob() + main)
    try {
      val future = executor.submit<ModelCatalogue?> {
        // Parte sincrona su fake-main: prima del fix acquisisce `writes` su fake-main e sospende in withContext(IO).
        val first = scope.launch(main, start = CoroutineStart.UNDISPATCHED) {
          store.load(router)
        }
        try {
          // Secondo chiamante che blocca fake-main contendendo su `writes` via `forSelection`.
          runBlocking {
            withTimeout(2_000) { store.forSelection(router, snapshot) }
          }
        } finally {
          first.cancel()
        }
      }
      val loaded = future.get(5, TimeUnit.SECONDS)
      assertEquals(catA, loaded)
    } finally {
      scope.cancel()
    }
  }

  @Test
  fun writeOnMainDoesNotDeadlockConcurrentForSelectionAndKeepsRevisionAtomic() = withFakeMain { executor, main ->
    val store = ModelCatalogStore(folder.newFolder())
    val snapshot = AiKeyStore.Snapshot("fixture", "fp", 1L, "rev-1", AiKeyBilling.Unknown)
    val revisionBefore = SelectionRevision.Read(listOf(store.revisions.getValue(router)))
    val scope = CoroutineScope(SupervisorJob() + main)
    try {
      val future = executor.submit<Pair<ModelCatalogue?, kotlinx.coroutines.Job>> {
        val writer = scope.launch(main, start = CoroutineStart.UNDISPATCHED) {
          store.write(router, catA, ticket = 1L, retryMain = null, verification = "rev-1")
        }
        val selected = runBlocking {
          withTimeout(2_000) { store.forSelection(router, snapshot) }
        }
        selected to writer
      }
      val (selected, writer) = future.get(5, TimeUnit.SECONDS)
      runBlocking { withTimeout(2_000) { writer.join() } }
      // `forSelection` è completato senza deadlock e dopo la scrittura il catalogo e la revisione sono coerenti.
      assertEquals(catA, runBlocking { store.forSelection(router, snapshot) })
      if (selected != null) assertEquals(catA, selected)
      // `revisions.changing` deve aver incrementato la revisione e rilasciato il contatore `writers`.
      val staleError = runCatching { revisionBefore.check() }.exceptionOrNull()
      assertEquals("selection_changed", (staleError as? ProviderAdmissionDenied)?.reason)
      SelectionRevision.Read(listOf(store.revisions.getValue(router))).check()
    } finally {
      scope.cancel()
    }
  }

  @Test
  fun saveOnMainDoesNotDeadlockConcurrentSaveOnMain() = withFakeMain { executor, main ->
    val store = ModelCatalogStore(folder.newFolder())
    val scope = CoroutineScope(SupervisorJob() + main)
    try {
      val future = executor.submit<kotlinx.coroutines.Job> {
        val first = scope.launch(main, start = CoroutineStart.UNDISPATCHED) {
          store.save(router, catA)
        }
        runBlocking {
          withTimeout(2_000) { store.save(router, catB) }
        }
        first
      }
      val first = future.get(5, TimeUnit.SECONDS)
      runBlocking { withTimeout(2_000) { first.join() } }
      val finalCatalogue = runBlocking { store.load(router) }
      assertNotNull(finalCatalogue)
      assertTrue(finalCatalogue == catA || finalCatalogue == catB)
    } finally {
      scope.cancel()
    }
  }

  @Test
  fun queuedForSelectionOnMainDoesNotStarveBlockingCallerOnMain() = withFakeMain { executor, main ->
    val store = ModelCatalogStore(seedColdDiskCache(catA))
    val snapshot = AiKeyStore.Snapshot("fixture", "fp", 1L, "rev-1", AiKeyBilling.Unknown)
    val scope = CoroutineScope(SupervisorJob() + main)
    try {
      val future = executor.submit<Triple<ModelCatalogue?, kotlinx.coroutines.Job, kotlinx.coroutines.Job>> {
        val loader = scope.launch(main, start = CoroutineStart.UNDISPATCHED) {
          store.load(router)
        }
        val queued = scope.launch(main, start = CoroutineStart.UNDISPATCHED) {
          store.forSelection(router, snapshot)
        }
        val direct = runBlocking {
          withTimeout(2_000) { store.forSelection(router, snapshot) }
        }
        Triple(direct, loader, queued)
      }
      val (direct, loader, queued) = future.get(5, TimeUnit.SECONDS)
      runBlocking {
        withTimeout(2_000) {
          loader.join()
          queued.join()
        }
      }
      assertEquals(catA, direct)
    } finally {
      scope.cancel()
    }
  }
}
