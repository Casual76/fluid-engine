package dev.antigravity.fluidengine.vault

import java.io.File
import java.lang.reflect.Modifier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R38 · K-08 E1 · Le firme di prima restano (nessun BREAKING): `VaultLabels` col campo nuovo, `FluidVault.create` col
 * `context`, e un `when` completo su `VaultException` scritto prima della R38 che compila ancora.
 */
class R38K08VaultCompatTest {
  @get:Rule val tmp = TemporaryFolder()

  private val labels = VaultLabels::class.java
  private val strings17 = List(17) { String::class.java }
  private val int = Int::class.javaPrimitiveType!!
  private val marker = Class.forName("kotlin.jvm.internal.DefaultConstructorMarker")

  @Test fun `il costruttore di VaultLabels a 17 frasi c'e' ancora, e userLocked prende quella di serie`() {
    val old = labels.getDeclaredConstructor(*strings17.toTypedArray())
    assertTrue(Modifier.isPublic(old.modifiers))
    val made = old.newInstance(*Array(17) { "f$it" }) as VaultLabels
    assertEquals("f0", made.unlockTitle)
    assertEquals("f16", made.corrupt)
    assertEquals(VaultLabels().userLocked, made.userLocked)
    assertNotNull(labels.getDeclaredConstructor(*strings17.toTypedArray(), int, marker))
  }

  @Test fun `la copy di VaultLabels a 17 frasi c'e' ancora e tiene userLocked`() {
    val copy = labels.getDeclaredMethod("copy", *strings17.toTypedArray())
    val base = VaultLabels.English
    val copied = copy.invoke(base, *Array(17) { "c$it" }) as VaultLabels
    assertEquals("c11", copied.keystoreError)
    assertEquals(VaultLabels.English.userLocked, copied.userLocked)
    assertNotNull(labels.getDeclaredMethod("copy\$default", labels, *strings17.toTypedArray(), int, Any::class.java))
  }

  @Test fun `i componentN dall'1 al 17 sono quelli di prima, il 18 e' userLocked`() {
    for (i in 1..17) assertEquals(String::class.java, labels.getDeclaredMethod("component$i").returnType)
    assertEquals(VaultLabels().userLocked, VaultLabels().component18())
  }

  @Test fun `FluidVault create senza context c'e' ancora sul JVM e funziona`() {
    val companion = FluidVault.Companion::class.java
    val types = arrayOf(
      File::class.java, VaultKeystore::class.java, String::class.java, labels, Function0::class.java,
      CoroutineScope::class.java, CoroutineDispatcher::class.java, int,
    )
    val old = companion.getDeclaredMethod("create", *types)
    assertTrue(Modifier.isPublic(old.modifiers))
    assertNotNull(companion.getDeclaredMethod("create\$default", companion, *types, int, Any::class.java))
    val vault = FluidVault.create(tmp.newFolder("v"), MemoryVaultKeystore(), labels = VaultLabels())
    assertTrue(vault.userUnlocked())
  }

  @Test fun `Unavailable si costruisce come prima, e UserLocked ne e' un caso`() {
    val unavailable = VaultException.Unavailable::class.java
    assertNotNull(unavailable.getDeclaredConstructor(VaultUnavailability::class.java, Throwable::class.java))
    assertNotNull(unavailable.getDeclaredConstructor(VaultUnavailability::class.java, Throwable::class.java, int, marker))
    val locked: VaultException = VaultException.UserLocked()
    assertTrue(locked is VaultException.Unavailable)
    assertEquals(VaultUnavailability.KeystoreError, (locked as VaultException.Unavailable).reason)
    // Un `when` completo scritto prima della R38: compila senza un ramo nuovo e manda UserLocked a «riprova».
    val before = when (locked) {
      is VaultException.Locked -> "chiusa"
      is VaultException.Invalidated -> "persa"
      is VaultException.NeedsAuthentication -> "autenticazione"
      is VaultException.Corrupt -> "danneggiata"
      is VaultException.Unavailable -> "riprova"
    }
    assertEquals("riprova", before)
  }
}
