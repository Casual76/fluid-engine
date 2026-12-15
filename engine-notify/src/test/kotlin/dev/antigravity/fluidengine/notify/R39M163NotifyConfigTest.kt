package dev.antigravity.fluidengine.notify

import android.app.Activity
import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
import java.lang.reflect.Constructor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R39 · M-163 (Pampa Mail, ENG-F6-02), terzo punto. `FluidNotifyConfig.usesLiveUpdates` (di serie `true`, come oggi): la
 * configurazione, le firme di prima (i costruttori a 6, 7 e 9 parametri restano nel bytecode) e il flag che sopravvive a
 * `removeChannelGroup`. Android 14 (sdk 34): gira anche dove non c'è un JDK 21. Quello che il flag fa vedere sulle impostazioni
 * (la riga e il controllo «live») è su Android 16 in `R39M163NotifyLiveUpdatesAndroid16Test`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "it")
class R39M163NotifyConfigTest {
  private lateinit var app: Application

  @Before
  fun setUp() {
    FluidNotifyTesting.reset()
    app = ApplicationProvider.getApplicationContext()
  }

  @After
  fun tearDown() = FluidNotifyTesting.reset()

  @Test
  fun `di serie il flag vale true e con false resta false`() {
    assertTrue(FluidNotifyConfig().usesLiveUpdates)
    assertFalse(FluidNotifyConfig(usesLiveUpdates = false).usesLiveUpdates)
  }

  @Test
  fun `il flag resta dopo che un gruppo di canali e' stato tolto`() {
    val group = FluidNotifyChannelGroup("conto-a", "Conto A")
    val notify = FluidNotify.install(
      app,
      FluidNotifyConfig(
        channels = listOf(
          FluidNotifyChannel("a-msg", "Messaggi", "Quando arriva un messaggio", group = group),
          FluidNotifyChannel("solo", "Altro", "Altro ancora"),
        ),
        usesLiveUpdates = false,
      ),
    )
    notify.removeChannelGroup("conto-a")
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("il gruppo e' uscito dalla configurazione", listOf("solo"), notify.config.channels.map { it.id })
    assertFalse("e la configurazione nuova non ha riacceso i Live Update", notify.config.usesLiveUpdates)
  }

  // --- le firme di prima ------------------------------------------------------------------------------------------

  private val r38Params: List<Class<*>> = listOf(
    List::class.java, Int::class.javaPrimitiveType!!, Integer::class.java, FluidNotifyLabels::class.java,
    Function1::class.java, Class::class.java, Boolean::class.javaPrimitiveType!!, Function2::class.java, Function0::class.java,
  )

  private fun constructors(): List<Constructor<*>> = FluidNotifyConfig::class.java.declaredConstructors.toList()

  @Test
  fun `il costruttore R38 a nove parametri resta nel bytecode, con la sua versione dei valori di serie`() {
    val old = constructors().filter { it.parameterTypes.toList() == r38Params }
    assertEquals("un solo costruttore con la firma R38: ${constructors().map { it.parameterTypes.toList() }}", 1, old.size)
    assertTrue(java.lang.reflect.Modifier.isPublic(old.single().modifiers))
    // Con i valori di serie il compilatore genera un costruttore a parte, con la maschera e il marcatore.
    val withDefaults = constructors().filter { ctor ->
      val types = ctor.parameterTypes.toList()
      types.size == r38Params.size + 2 && types.subList(0, r38Params.size) == r38Params &&
        types[r38Params.size] == Int::class.javaPrimitiveType
    }
    assertEquals("il costruttore R38 con la maschera dei valori di serie", 1, withDefaults.size)
  }

  @Test
  fun `il costruttore nuovo porta usesLiveUpdates in coda, e i vecchi a sei e sette parametri restano`() {
    assertEquals(
      "un solo costruttore con la firma nuova",
      1,
      constructors().count { it.parameterTypes.toList() == r38Params + Boolean::class.javaPrimitiveType!! },
    )
    val six = listOf(
      List::class.java, Int::class.javaPrimitiveType!!, Integer::class.java, FluidNotifyLabels::class.java,
      Function1::class.java, Class::class.java,
    )
    assertEquals(1, constructors().count { it.parameterTypes.toList() == six })
    assertEquals(1, constructors().count { it.parameterTypes.toList() == six + Boolean::class.javaPrimitiveType!! })
  }

  @Test
  fun `le chiamate scritte per la R38 compilano e danno i valori di serie`() {
    val a = FluidNotifyConfig(channels = emptyList(), liveOnly = true, onEventAsync = null, onBeforeOpenSettings = null)
    assertTrue(a.usesLiveUpdates)
    val b = FluidNotifyConfig(emptyList(), 0, null, FluidNotifyLabels(), {}, Activity::class.java)
    assertTrue(b.usesLiveUpdates)
    val c = FluidNotifyConfig(emptyList(), 0, null, FluidNotifyLabels(), {}, Activity::class.java, liveOnly = false)
    assertTrue(c.usesLiveUpdates)
  }
}
