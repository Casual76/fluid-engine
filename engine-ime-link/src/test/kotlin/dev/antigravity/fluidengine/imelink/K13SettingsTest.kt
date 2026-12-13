package dev.antigravity.fluidengine.imelink

import android.app.Application
import android.content.ContentProvider
import android.content.ContentResolver
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Looper
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistDictation
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowContentResolver

/**
 * `registerContentObserver` come lo fa il sistema da Android 8 per le app con `targetSdk >= 26`
 * (`ContentService.registerContentObserver` → `checkContentProviderAccess`): se l'autorita' non si risolve o manca il
 * permesso di lettura, `SecurityException`. Robolectric di suo non controlla niente.
 */
@Implements(ContentResolver::class)
class K13StrictResolver : ShadowContentResolver() {
  @Implementation
  public override fun registerContentObserver(uri: Uri, notifyForDescendents: Boolean, observer: ContentObserver) {
    if (forceDenyObserve) {
      forcedDenials += 1
      throw SecurityException("Permission Denial: system refused observer for ${uri.authority}")
    }
    val app = RuntimeEnvironment.getApplication()
    val info = app.packageManager.resolveContentProvider(uri.authority.orEmpty(), 0)
      ?: throw SecurityException("Failed to find provider ${uri.authority} for user 0; expected to find a valid ContentProvider for this authority")
    val permission = info.readPermission
    if (permission != null && app.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
      throw SecurityException("Permission Denial: opening provider ${info.name} requires $permission")
    }
    super.registerContentObserver(uri, notifyForDescendents, observer)
  }

  companion object {
    var forceDenyObserve = false
    var forcedDenials = 0
  }
}

/** Il provider della tastiera, finto: costruisce le righe coi cursori del modulo, come farà la tastiera vera. */
class K13FakeVoiceProvider : ContentProvider() {
  companion object {
    var settings: FluidVoiceSettings? = null
    var words: List<String> = emptyList()
    var denied = false
    var broken = false
    val queried = mutableListOf<Uri>()
  }

  override fun onCreate(): Boolean = true

  override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
    queried += uri
    if (denied) throw SecurityException("READ_VOICE_SETTINGS")
    if (broken) return null
    return when (uri.path) {
      "/settings/1" -> FluidVoiceSettingsContract.settingsCursor(settings!!)
      "/vocabulary/1" -> FluidVoiceSettingsContract.vocabularyCursor(words)
      else -> null
    }
  }

  override fun getType(uri: Uri): String? = null
  override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException("sola lettura")
  override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException("sola lettura")
  override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
    throw UnsupportedOperationException("sola lettura")
}

/**
 * R38 · K-13 · Le impostazioni della voce (§ 5): il provider finto, il permesso negato, il provider assente o di
 * un'app che non è la tastiera, prima dello sblocco, `notifyChange`, la revisione, i valori fuori dalle regole.
 */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [K13ShadowSigningPackageManager::class, K13StrictResolver::class])
class K13SettingsTest {

  private val context: Application = ApplicationProvider.getApplicationContext()
  private val defaults = FluidVoiceSettings.defaults(Locale.ITALIAN)

  private val keyboardSettings = FluidVoiceSettings(
    revision = 42,
    language = "it",
    languages = listOf("it", "en", "de"),
    style = "custom",
    customInstruction = "Scrivi in modo asciutto.",
    silenceMs = 15_000,
    vocabulary = emptyList(),
  )

  @Before
  fun setUp() {
    K13StrictResolver.forceDenyObserve = false
    K13StrictResolver.forcedDenials = 0
    K13FakeVoiceProvider.settings = keyboardSettings
    K13FakeVoiceProvider.words = listOf("Pampa", "Aria", "ClasseViva")
    K13FakeVoiceProvider.denied = false
    K13FakeVoiceProvider.broken = false
    K13FakeVoiceProvider.queried.clear()
  }

  private fun installKeyboard(pkg: String = "dev.pampa.keyboard", signed: Boolean = true) {
    val authority = FluidVoiceSettingsContract.authorityOf(pkg)
    K13Packages.install(pkg, if (signed) K13Certs.pampa else K13Certs.debug, providerAuthority = authority)
    Robolectric.setupContentProvider(K13FakeVoiceProvider::class.java, authority)
  }

  private fun grant() = shadowOf(context).grantPermissions(FluidVoiceSettingsContract.ReadPermission)

  @Test
  fun `dalla tastiera, con vocabolario e revisione`() {
    installKeyboard()
    grant()
    val reader = FluidVoiceSettingsReader(context, defaults)
    assertTrue(reader.isNewRevision(42))
    val s = reader.read()
    assertEquals(FluidVoiceSettings.Source.Keyboard, s.source)
    assertTrue(s.fromKeyboard)
    assertEquals(keyboardSettings.copy(vocabulary = listOf("Pampa", "Aria", "ClasseViva")), s)
    assertEquals(42L, reader.lastRevision)
    assertFalse(reader.isNewRevision(42))
    assertTrue(reader.isNewRevision(43))
    assertEquals(
      listOf(FluidVoiceSettingsContract.settingsUri(), FluidVoiceSettingsContract.vocabularyUri()),
      K13FakeVoiceProvider.queried,
    )
    // Nei registri niente valori.
    assertEquals("FluidVoiceSettings(source=Keyboard, revision=42)", s.toString())
    assertFalse(s.toString().contains("Pampa") || s.toString().contains("asciutto"))
  }

  @Test
  fun `permesso negato - valori di serie, senza nemmeno chiedere`() {
    installKeyboard()
    val s = FluidVoiceSettingsReader(context, defaults).read()
    assertEquals(FluidVoiceSettings.Source.PermissionDenied, s.source)
    assertEquals(defaults.copy(source = FluidVoiceSettings.Source.PermissionDenied), s)
    assertEquals(emptyList<Uri>(), K13FakeVoiceProvider.queried)
    // Il provider dice no (la seconda serratura, la firma per uid): lo stesso.
    grant()
    K13FakeVoiceProvider.denied = true
    assertEquals(FluidVoiceSettings.Source.PermissionDenied, FluidVoiceSettingsReader(context, defaults).read().source)
  }

  @Test
  fun `provider assente, o di chi non e' la tastiera Pampa`() {
    grant()
    assertEquals(FluidVoiceSettings.Source.NoKeyboard, FluidVoiceSettingsReader(context, defaults).read().source)
    // La .debug firmata con la chiave di debug non vale.
    installKeyboard("dev.pampa.keyboard.debug", signed = false)
    val reader = FluidVoiceSettingsReader(context, defaults)
    assertNull(reader.trustedAuthority())
    assertEquals(FluidVoiceSettings.Source.NoKeyboard, reader.read().source)
    assertEquals(emptyList<Uri>(), K13FakeVoiceProvider.queried)
    assertNull(reader.lastRevision)
  }

  @Test
  fun `un'altra app che si prende l'autorita' non si legge`() {
    grant()
    K13Packages.install("com.malevola", K13Certs.pampa, providerAuthority = FluidVoiceSettingsContract.Authority)
    Robolectric.setupContentProvider(K13FakeVoiceProvider::class.java, FluidVoiceSettingsContract.Authority)
    assertEquals(FluidVoiceSettings.Source.NoKeyboard, FluidVoiceSettingsReader(context, defaults).read().source)
    assertEquals(emptyList<Uri>(), K13FakeVoiceProvider.queried)
  }

  @Test
  fun `la variante di prova firmata Pampa vale se e' la sola`() {
    grant()
    installKeyboard("dev.pampa.keyboard.debug")
    val reader = FluidVoiceSettingsReader(context, defaults)
    assertEquals(FluidVoiceSettingsContract.DebugAuthority, reader.trustedAuthority())
    assertEquals(FluidVoiceSettings.Source.Keyboard, reader.read().source)
  }

  @Test
  fun `prima dello sblocco - valori di serie`() {
    installKeyboard()
    grant()
    shadowOf(context.getSystemService(UserManager::class.java)).setUserUnlocked(false)
    assertEquals(FluidVoiceSettings.Source.Locked, FluidVoiceSettingsReader(context, defaults).read().source)
    assertEquals(emptyList<Uri>(), K13FakeVoiceProvider.queried)
  }

  @Test
  fun `il provider che non risponde bene`() {
    installKeyboard()
    grant()
    K13FakeVoiceProvider.broken = true
    assertEquals(FluidVoiceSettings.Source.Unavailable, FluidVoiceSettingsReader(context, defaults).read().source)
  }

  @Test
  fun `valori fuori dalle regole - si tiene il buono`() {
    installKeyboard()
    grant()
    K13FakeVoiceProvider.settings = FluidVoiceSettings(7, "en", listOf("de", "x y", "en", "fr", "日本"), "poesia", "ignorata", 5_000, emptyList())
    K13FakeVoiceProvider.words = listOf("  Pampa ", "", "x".repeat(65), "y".repeat(64)) + List(3_000) { "parola$it" }
    val s = FluidVoiceSettingsReader(context, defaults).read()
    assertEquals("en", s.language)
    assertEquals(listOf("en", "de", "fr"), s.languages) // la principale per prima, i tag sbagliati via (BCP-47 e' ASCII)
    assertEquals("auto", s.style)
    assertNull(s.customInstruction) // solo con custom
    assertEquals(8_000, s.silenceMs)
    // I tetti di K-01: 400 parole, ognuna di al piu' 64 caratteri.
    assertEquals(400, s.vocabulary.size)
    assertEquals(listOf("Pampa", "y".repeat(64)), s.vocabulary.take(2))
    // L'istruzione personalizzata ha il suo tetto.
    K13FakeVoiceProvider.settings = keyboardSettings.copy(customInstruction = "a".repeat(600))
    assertEquals(500, FluidVoiceSettingsReader(context, defaults).read().customInstruction!!.length)
    // Il taglio cade su un confine di carattere: un'emoji alla posizione 500 non si spezza.
    K13FakeVoiceProvider.settings = keyboardSettings.copy(customInstruction = "a".repeat(499) + "\uD83D\uDE00" + "b")
    val cut = FluidVoiceSettingsReader(context, defaults).read().customInstruction!!
    assertEquals("a".repeat(499), cut)
    assertFalse(Character.isHighSurrogate(cut.last()))
  }

  @Test
  fun `i tetti del vocabolario sono quelli di K-01`() {
    assertEquals(AiAssistDictation.MaxVocabularyWords, FluidVoiceSettingsContract.MaxVocabularyWords)
    assertEquals(AiAssistDictation.MaxWordChars, FluidVoiceSettingsContract.MaxWordLength)
  }

  @Test
  fun `con tutte e due le tastiere si legge quella attiva`() {
    grant()
    installKeyboard("dev.pampa.keyboard")
    installKeyboard("dev.pampa.keyboard.debug")
    K13Packages.setActiveIme(context, "dev.pampa.keyboard.debug")
    val reader = FluidVoiceSettingsReader(context, defaults)
    assertEquals(FluidVoiceSettingsContract.DebugAuthority, reader.trustedAuthority())
    reader.read()
    assertEquals(FluidVoiceSettingsContract.DebugAuthority, K13FakeVoiceProvider.queried.first().authority)
    // Con un'altra tastiera attiva: l'ordine fisso, prima quella vera.
    K13Packages.setActiveIme(context, "com.altra.tastiera")
    assertEquals(FluidVoiceSettingsContract.Authority, reader.trustedAuthority())
  }

  @Test
  fun `notifyChange - l'osservatore sente i cambi della tastiera vera, finche' non si chiude`() {
    // Sul telefono di un utente c'e' solo la tastiera vera: la .debug non c'e', e osservarla farebbe cadere l'app.
    installKeyboard()
    grant()
    var changes = 0
    val reader = FluidVoiceSettingsReader(context, defaults)
    val handle = reader.observe { changes++ }
    context.contentResolver.notifyChange(FluidVoiceSettingsContract.settingsUri(), null)
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(1, changes)
    context.contentResolver.notifyChange(FluidVoiceSettingsContract.vocabularyUri(), null)
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(2, changes)
    handle.close()
    context.contentResolver.notifyChange(FluidVoiceSettingsContract.settingsUri(), null)
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(2, changes)
  }

  @Test
  fun `observe non fa mai cadere l'app - senza tastiera, senza permesso, provider che rifiuta`() {
    val reader = FluidVoiceSettingsReader(context, defaults)
    var changes = 0
    // Nessuna tastiera.
    reader.observe { changes++ }.close()
    // La tastiera c'e' ma il permesso no (l'app installata prima della tastiera, § 5.2).
    installKeyboard()
    val handle = reader.observe { changes++ }
    context.contentResolver.notifyChange(FluidVoiceSettingsContract.settingsUri(), null)
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(0, changes)
    handle.close()
    // Col permesso arrivato si richiama observe, e funziona.
    grant()
    // M2: rifiuto del sistema in registerContentObserver dopo i pre-controlli (es. revoca o diniego di ContentService).
    K13StrictResolver.forceDenyObserve = true
    val refused = reader.observe { changes++ }
    assertEquals(1, K13StrictResolver.forcedDenials)
    context.contentResolver.notifyChange(FluidVoiceSettingsContract.settingsUri(), null)
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(0, changes)
    refused.close()
    K13StrictResolver.forceDenyObserve = false

    reader.observe { changes++ }.use {
      context.contentResolver.notifyChange(FluidVoiceSettingsContract.settingsUri(), null)
      shadowOf(Looper.getMainLooper()).idle()
    }
    assertEquals(1, changes)
  }

  @Test
  fun `le serie del modulo`() {
    val d = FluidVoiceSettings.defaults(Locale.ITALIAN)
    assertEquals(-1L, d.revision)
    assertEquals("it", d.language)
    assertEquals(listOf("it"), d.languages)
    assertEquals("auto", d.style)
    assertEquals(8_000, d.silenceMs)
    assertEquals(emptyList<String>(), d.vocabulary)
    assertEquals(listOf("auto", "clean", "chat", "email", "notes", "custom"), FluidVoiceSettingsContract.Styles)
    assertEquals("content://dev.pampa.keyboard.voice/settings/1", FluidVoiceSettingsContract.settingsUri().toString())
    assertEquals("content://dev.pampa.keyboard.debug.voice/vocabulary/1", FluidVoiceSettingsContract.vocabularyUri(FluidVoiceSettingsContract.DebugAuthority).toString())
  }
}
