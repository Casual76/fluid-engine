package dev.antigravity.fluidengine.notify

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import androidx.core.app.RemoteInput
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.live.FluidLiveKind
import dev.antigravity.fluidengine.foundation.live.FluidLiveOrigin
import dev.antigravity.fluidengine.foundation.live.FluidLiveUpdate
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBroadcastPendingResult

/**
 * R38 · M-160 (Pampa Mail F6.6): `FluidNotifyReceiver` protegge con `goAsync()` e timeout di sicurezza (`8 s`,
 * `pending.finish()` garantito una sola volta) tutte le azioni utente (`ActionMessageAction`, `ActionReply`,
 * `ActionMessageDismissed`, `ActionReminderAction`, `ActionLiveAction`, `ActionLiveDismissed`) e aspetta il nuovo
 * callback facoltativo `FluidNotifyConfig.onEventAsync` prima di chiudere il `PendingResult`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "it")
class R38M160NotifyGoAsyncTest {
  private lateinit var app: Application
  private val posta = FluidNotifyChannel("posta", "Posta", "Nuovi messaggi")

  @Before
  fun setUp() {
    FluidNotifyTesting.reset()
    app = ApplicationProvider.getApplicationContext()
  }

  @After
  fun tearDown() = FluidNotifyTesting.reset()

  private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

  private fun newPendingResult(): Pair<BroadcastReceiver.PendingResult, ShadowBroadcastPendingResult> {
    val create = ShadowBroadcastPendingResult::class.java.getDeclaredMethod(
      "create",
      Int::class.javaPrimitiveType,
      String::class.java,
      Bundle::class.java,
      Boolean::class.javaPrimitiveType,
    )
    create.isAccessible = true
    val pr = create.invoke(null, 0, null, null, false) as BroadcastReceiver.PendingResult
    val shadow = Shadow.extract<ShadowBroadcastPendingResult>(pr)
    return pr to shadow
  }

  private fun setReceiverPendingResult(receiver: BroadcastReceiver, pr: BroadcastReceiver.PendingResult?) {
    val m = BroadcastReceiver::class.java.getDeclaredMethod("setPendingResult", BroadcastReceiver.PendingResult::class.java)
    m.isAccessible = true
    m.invoke(receiver, pr)
  }

  private fun getReceiverPendingResult(receiver: BroadcastReceiver): BroadcastReceiver.PendingResult? {
    val m = BroadcastReceiver::class.java.getDeclaredMethod("getPendingResult")
    m.isAccessible = true
    return m.invoke(receiver) as BroadcastReceiver.PendingResult?
  }

  private fun deliverWithPending(intent: Intent): Pair<FluidNotifyReceiver, ShadowBroadcastPendingResult> {
    val receiver = FluidNotifyReceiver()
    val (pr, shadow) = newPendingResult()
    setReceiverPendingResult(receiver, pr)
    receiver.onReceive(app, intent)
    return receiver to shadow
  }

  @Test
  fun tutteLeSeiAzioniDelRicevitoreAcquisisconoGoAsyncEChiudonoPendingResult() {
    val syncEvents = ArrayList<FluidNotifyEvent>()
    val notify = FluidNotify.install(app, FluidNotifyConfig(channels = listOf(posta), onEvent = { syncEvents += it }))
    notify.liveUpdates.publish(
      FluidLiveUpdate("live-1", FluidLiveKind.Navigation, "Viaggio", origin = FluidLiveOrigin.Followed),
    )
    idle()

    val replyIntent = Intent(FluidNotifyReceiver.ActionReply)
      .putExtra(FluidNotifyReceiver.ExtraId, "m-reply")
    RemoteInput.addResultsToIntent(
      arrayOf(RemoteInput.Builder(FluidNotify.ReplyKey).build()),
      replyIntent,
      Bundle().apply { putCharSequence(FluidNotify.ReplyKey, "Ok grazie") },
    )

    val intents = listOf(
      Intent(FluidNotifyReceiver.ActionMessageAction)
        .putExtra(FluidNotifyReceiver.ExtraId, "m1")
        .putExtra(FluidNotifyReceiver.ExtraKey, "archive"),
      replyIntent,
      Intent(FluidNotifyReceiver.ActionMessageDismissed),
      Intent(FluidNotifyReceiver.ActionReminderAction)
        .putExtra(FluidNotifyReceiver.ExtraId, "r1")
        .putExtra(FluidNotifyReceiver.ExtraKey, "done"),
      Intent(FluidNotifyReceiver.ActionLiveAction)
        .putExtra(FluidNotifyReceiver.ExtraId, "live-1")
        .putExtra(FluidNotifyReceiver.ExtraKey, FluidLiveUnfollowKey)
        .putExtra(FluidNotifyReceiver.ExtraSession, notify.session)
        .putExtra(FluidNotifyReceiver.ExtraEpoch, 1L),
      Intent(FluidNotifyReceiver.ActionLiveDismissed)
        .putExtra(FluidNotifyReceiver.ExtraId, "live-1")
        .putExtra(FluidNotifyReceiver.ExtraEpoch, 1L),
    )

    intents.forEach { intent ->
      val (receiver, pending) = deliverWithPending(intent)
      idle()
      assertTrue("${intent.action} deve chiamare goAsync()", shadowOf(receiver).wentAsync())
      assertNull("${intent.action} deve aver consumato il pendingResult con goAsync()", getReceiverPendingResult(receiver))
      assertTrue("${intent.action} deve completare pending.finish()", pending.future.isDone)
    }

    assertTrue(syncEvents.any { it is FluidNotifyEvent.Action && it.messageId == "m1" && it.key == "archive" })
    assertTrue(syncEvents.any { it is FluidNotifyEvent.Reply && it.messageId == "m-reply" && it.text == "Ok grazie" })
    assertTrue(syncEvents.any { it is FluidNotifyEvent.ReminderAction && it.reminderId == "r1" && it.key == "done" })
    assertTrue(syncEvents.any { it is FluidNotifyEvent.Unfollowed && it.liveId == "live-1" })
    assertTrue(syncEvents.any { it is FluidNotifyEvent.LiveDismissed && it.liveId == "live-1" })
  }

  @Test
  fun attendeOnEventAsyncPrimaDiChiamarePendingFinishEMantieneOnEventSincrono() {
    val gate = CompletableDeferred<Unit>()
    val syncReceived = ArrayList<FluidNotifyEvent>()
    val asyncReceived = ArrayList<FluidNotifyEvent>()
    var asyncFinished = false

    FluidNotify.install(
      app,
      FluidNotifyConfig(
        channels = listOf(posta),
        onEvent = { syncReceived += it },
        onEventAsync = { event ->
          asyncReceived += event
          gate.await()
          asyncFinished = true
        },
      ),
    )

    val intent = Intent(FluidNotifyReceiver.ActionMessageAction)
      .putExtra(FluidNotifyReceiver.ExtraId, "m-async")
      .putExtra(FluidNotifyReceiver.ExtraKey, "copy-otp")
    val (receiver, pending) = deliverWithPending(intent)
    idle()

    assertTrue("goAsync() deve essere acquisito", shadowOf(receiver).wentAsync())
    assertEquals("onEvent sincrono deve comunque aver ricevuto l'evento", 1, syncReceived.size)
    assertEquals("onEventAsync deve essere partito", 1, asyncReceived.size)
    assertFalse("onEventAsync è ancora sospeso", asyncFinished)
    assertFalse("pending.finish() NON deve essere chiamato prima del completamento di onEventAsync", pending.future.isDone)

    gate.complete(Unit)
    idle()

    assertTrue("onEventAsync deve aver completato il lavoro", asyncFinished)
    assertTrue("pending.finish() deve essere chiamato appena onEventAsync completa", pending.future.isDone)

    // Anche avanzando oltre il timeout di sicurezza non ci deve essere alcun doppio finish().
    idle(FluidNotify.DefaultReceiverTimeoutMs + 1_000L)
    assertTrue(pending.future.isDone)
  }

  @Test
  fun timeoutDiSicurezzaAnnullaOnEventAsyncBloccatoEChiudePendingUnaVoltaSola() {
    var cancelled = false
    val notify = FluidNotify.install(
      app,
      FluidNotifyConfig(
        channels = listOf(posta),
        onEventAsync = {
          try {
            awaitCancellation()
          } catch (e: CancellationException) {
            cancelled = true
            throw e
          }
        },
      ),
    )

    val intent = Intent(FluidNotifyReceiver.ActionMessageAction)
      .putExtra(FluidNotifyReceiver.ExtraId, "m-hang")
      .putExtra(FluidNotifyReceiver.ExtraKey, "slow")
    val (receiver, pending) = deliverWithPending(intent)
    idle(notify.receiverTimeoutMs - 100L)

    assertTrue(shadowOf(receiver).wentAsync())
    assertFalse("prima del timeout pending resta aperto", pending.future.isDone)
    assertFalse("prima del timeout la coroutine non è annullata", cancelled)

    idle(100L)
    assertTrue("allo scadere del timeout pending.finish() deve essere garantito", pending.future.isDone)
    assertTrue("allo scadere del timeout il job bloccato deve essere annullato", cancelled)

    // Ulteriore avanzamento: nessun crash da doppio finish().
    idle(5_000L)
    assertTrue(pending.future.isDone)
  }

  @Test
  fun eccezioneInOnEventAsyncSiaSincronaCheDopoSospensioneChiudeComunquePending() {
    val gate = CompletableDeferred<Unit>()
    val calls = AtomicInteger(0)
    FluidNotify.install(
      app,
      FluidNotifyConfig(
        channels = listOf(posta),
        onEventAsync = { event ->
          val n = calls.incrementAndGet()
          if (n == 1) {
            throw IllegalStateException("errore immediato su $event")
          } else {
            gate.await()
            throw IllegalStateException("errore dopo sospensione su $event")
          }
        },
      ),
    )

    // 1) Eccezione sincrona prima di sospendere.
    val (_, pendingSyncThrow) = deliverWithPending(
      Intent(FluidNotifyReceiver.ActionMessageAction)
        .putExtra(FluidNotifyReceiver.ExtraId, "m-err-1")
        .putExtra(FluidNotifyReceiver.ExtraKey, "k1"),
    )
    idle()
    assertTrue("eccezione immediata in onEventAsync non deve bloccare pending.finish()", pendingSyncThrow.future.isDone)

    // 2) Eccezione dopo una sospensione (verifica anche che lo scope sia ancora vivo grazie a SupervisorJob).
    val (_, pendingAsyncThrow) = deliverWithPending(
      Intent(FluidNotifyReceiver.ActionMessageAction)
        .putExtra(FluidNotifyReceiver.ExtraId, "m-err-2")
        .putExtra(FluidNotifyReceiver.ExtraKey, "k2"),
    )
    idle()
    assertFalse(pendingAsyncThrow.future.isDone)
    gate.complete(Unit)
    idle()
    assertTrue("eccezione dopo sospensione in onEventAsync deve comunque chiudere pending.finish()", pendingAsyncThrow.future.isDone)
    assertEquals(2, calls.get())
  }

  @Test
  fun earlyEventsNonBloccanoPendingFinishEArrivanoSiaAOnEventCheAOnEventAsyncAllInstall() {
    // Processo freddo prima di FluidNotify.install: pending.finish() non resta bloccato.
    val (receiver, pending) = deliverWithPending(
      Intent(FluidNotifyReceiver.ActionMessageAction)
        .putExtra(FluidNotifyReceiver.ExtraId, "m-early")
        .putExtra(FluidNotifyReceiver.ExtraKey, "mark-read"),
    )
    idle()
    assertTrue(shadowOf(receiver).wentAsync())
    assertTrue("senza install pending.finish() deve chiudersi subito senza attendere un install futuro", pending.future.isDone)

    val syncEvents = ArrayList<FluidNotifyEvent>()
    val asyncEvents = ArrayList<FluidNotifyEvent>()
    FluidNotify.install(
      app,
      FluidNotifyConfig(
        channels = listOf(posta),
        onEvent = { syncEvents += it },
        onEventAsync = { asyncEvents += it },
      ),
    )
    idle()

    assertEquals(1, syncEvents.size)
    assertEquals(1, asyncEvents.size)
    assertEquals("m-early", (asyncEvents.single() as FluidNotifyEvent.Action).messageId)
  }

  @Test
  fun fluidNotifyConfigPreservaCostruttoriPrecedentiA6E7ParametriNelBytecode() {
    val ctors = FluidNotifyConfig::class.java.constructors
      .map { it.parameterTypes.toList() }
      .filterNot { it.lastOrNull()?.name?.endsWith("DefaultConstructorMarker") == true }
    assertTrue("manca costruttore R37 a 6 parametri", ctors.any { it.size == 6 })
    assertTrue("manca costruttore R38 MG-14 a 7 parametri", ctors.any { it.size == 7 && it.last() == java.lang.Boolean.TYPE })
    assertTrue("manca costruttore R38 M-160/M-161 a 9 parametri", ctors.any { it.size == 9 })

    val ctor7 = FluidNotifyConfig::class.java.getConstructor(
      List::class.java,
      Int::class.javaPrimitiveType,
      Integer::class.java,
      FluidNotifyLabels::class.java,
      Function1::class.java,
      Class::class.java,
      Boolean::class.javaPrimitiveType,
    )
    val built = ctor7.newInstance(emptyList<FluidNotifyChannel>(), 0, null, FluidNotifyLabels(), { _: FluidNotifyEvent -> }, Activity::class.java, true)
    assertTrue(built.liveOnly)
    assertNull(built.onEventAsync)
    assertNull(built.onBeforeOpenSettings)
  }
}
