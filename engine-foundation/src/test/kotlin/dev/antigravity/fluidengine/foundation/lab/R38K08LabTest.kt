package dev.antigravity.fluidengine.foundation.lab

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · K-08 E3 · `FluidLab.create(deviceProtected = true)`: le scelte nella memoria protetta dal dispositivo dell'app,
 * che c'è anche prima del primo sblocco; mai `getSharedPreferences` sulla memoria normale, che a quell'ora lancia.
 * Sulla JVM con contesti finti (la libreria Android dei test dà solo i costruttori).
 */
class R38K08LabTest {
  private val editor = FluidExperiment("nuovo-editor", "Nuovo editor", "Sintetico.")

  /** Le preferenze in memoria, con chi le ha chieste. */
  private class MemoryPreferences : SharedPreferences {
    val values = HashMap<String, Any?>()
    override fun getAll(): Map<String, *> = HashMap(values)
    override fun getString(key: String?, defValue: String?) = values[key] as? String ?: defValue
    override fun getStringSet(key: String?, defValues: MutableSet<String>?) = defValues
    override fun getInt(key: String?, defValue: Int) = values[key] as? Int ?: defValue
    override fun getLong(key: String?, defValue: Long) = values[key] as? Long ?: defValue
    override fun getFloat(key: String?, defValue: Float) = values[key] as? Float ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean) = values[key] as? Boolean ?: defValue
    override fun contains(key: String?) = key in values
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
      private val changes = HashMap<String, Any?>()
      private var clear = false
      private fun put(key: String, value: Any?): SharedPreferences.Editor {
        changes[key] = value
        return this
      }
      override fun putString(key: String, value: String?) = put(key, value)
      override fun putStringSet(key: String, values: MutableSet<String>?) = put(key, values)
      override fun putInt(key: String, value: Int) = put(key, value)
      override fun putLong(key: String, value: Long) = put(key, value)
      override fun putFloat(key: String, value: Float) = put(key, value)
      override fun putBoolean(key: String, value: Boolean) = put(key, value)
      override fun remove(key: String) = put(key, null)
      override fun clear(): SharedPreferences.Editor {
        clear = true
        return this
      }
      override fun commit(): Boolean { apply(); return true }
      override fun apply() {
        if (clear) values.clear()
        changes.forEach { (k, v) -> if (v == null) values.remove(k) else values[k] = v }
      }
    }
  }

  /** Un contesto finto: [label] dice quale memoria è, e ogni richiesta di preferenze si scrive in [asked]. */
  private class FakeContext(val label: String, val asked: MutableList<String>) : ContextWrapper(null) {
    var app: Context? = null
    var protectedStorage: FakeContext? = null
    val preferences = HashMap<String, MemoryPreferences>()
    override fun getApplicationContext(): Context? = app
    override fun createDeviceProtectedStorageContext(): Context = protectedStorage!!
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
      asked += "$label:$name"
      if (label == "ce-bloccata") throw IllegalStateException("SharedPreferences in credential encrypted storage are not available until after user is unlocked")
      return preferences.getOrPut(name) { MemoryPreferences() }
    }
  }

  private fun contexts(ceLabel: String = "ce"): Triple<FakeContext, FakeContext, MutableList<String>> {
    val asked = mutableListOf<String>()
    val ce = FakeContext(ceLabel, asked)
    val de = FakeContext("de", asked)
    ce.app = ce
    de.app = ce // L'applicationContext di un contesto DE è l'Application, che è CE (la trappola di K-08 § 3).
    ce.protectedStorage = de
    de.protectedStorage = de
    return Triple(ce, de, asked)
  }

  @Test fun `con deviceProtected le scelte stanno nella memoria protetta, anche prima del primo sblocco`() {
    val (ce, de, asked) = contexts(ceLabel = "ce-bloccata")
    val lab = FluidLab.create(ce, listOf(editor), deviceProtected = true)
    lab.setEnabled(editor, true)
    assertEquals(listOf("de:fluid-lab"), asked)
    assertEquals(true, de.preferences.getValue("fluid-lab").values["nuovo-editor"])
    // Un processo nuovo, ancora bloccato: la scelta c'è.
    assertTrue(FluidLab.create(ce, listOf(editor), deviceProtected = true).isEnabled(editor))
  }

  @Test fun `passare il contesto protetto non basta e non serve`() {
    val (_, de, asked) = contexts()
    FluidLab.create(de, listOf(editor))
    assertEquals("di serie la memoria normale, anche da un contesto DE", listOf("ce:fluid-lab"), asked)
    asked.clear()
    FluidLab.create(de, listOf(editor), fileName = "prove", deviceProtected = true)
    assertEquals(listOf("de:prove"), asked)
  }

  @Test fun `di serie resta la memoria normale, come prima`() {
    val (ce, _, asked) = contexts()
    val lab = FluidLab.create(ce, listOf(editor))
    lab.setEnabled(editor, true)
    assertEquals(listOf("ce:fluid-lab"), asked)
    assertEquals(true, ce.preferences.getValue("fluid-lab").values["nuovo-editor"])
  }

  @Test fun `la firma di prima c'e' ancora sul JVM, col suo ponte dei valori di serie`() {
    val companion = FluidLab.Companion::class.java
    val old = companion.getDeclaredMethod("create", Context::class.java, List::class.java, String::class.java)
    assertTrue(Modifier.isPublic(old.modifiers))
    assertEquals(FluidLab::class.java, old.returnType)
    assertNotNull(companion.getDeclaredMethod(
      "create\$default", companion, Context::class.java, List::class.java, String::class.java, Int::class.javaPrimitiveType, Any::class.java,
    ))
    val (ce, _, asked) = contexts()
    old.invoke(FluidLab.Companion, ce, listOf(editor), "vecchia")
    assertEquals(listOf("ce:vecchia"), asked)
    val fresh = companion.getDeclaredMethod("create", Context::class.java, List::class.java, String::class.java, Boolean::class.javaPrimitiveType)
    assertFalse(fresh.isSynthetic)
  }
}
