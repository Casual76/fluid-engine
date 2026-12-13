package dev.antigravity.fluidengine.sharein

import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.BadParcelableException
import android.os.Bundle
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.Parcelable
import android.provider.OpenableColumns
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** Provider esterno lecito usato nei test misti di M-149. */
class R38M149ExternalProvider : ContentProvider() {
  companion object {
    const val Authority = "com.esterno.r38m149"
    @Volatile var queries = 0
    fun uri(name: String): Uri = Uri.parse("content://$Authority/$name")
  }

  override fun onCreate() = true
  override fun getType(uri: Uri): String = "application/pdf"

  override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor =
    MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
      queries++
      addRow(arrayOf<Any?>(uri.lastPathSegment, 512L))
    }

  override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
    val file = File(context!!.cacheDir, "m149-${uri.lastPathSegment}").apply { if (!exists()) writeBytes(ByteArray(512) { 5 }) }
    return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
  }

  override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
  override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}

/**
 * R38 · M-149 (P1 sicurezza · Pampa Mail):
 * - gli Uri rifiutati (`file://`, provider dello stesso pacchetto) in una lista mista sono marcati esplicitamente come
 *   non concessi/rifiutati (mai `notGranted = false`, così anche chi copia da sé senza passare da `FluidShareIn.copy`
 *   li salta);
 * - la lettura di `EXTRA_TEXT`, `EXTRA_SUBJECT`, `EXTRA_PROCESS_TEXT` ed `EXTRA_STREAM` non lancia mai su extra di tipo
 *   sbagliato o corrotti (`BadParcelableException`, `ClassCastException`, `RuntimeException`);
 * - testi giganti oltre il tetto in `EXTRA_TEXT` / `EXTRA_SUBJECT` / `EXTRA_PROCESS_TEXT` vengono limitati.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38M149ShareInSafetyTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @Before fun setup() {
    Robolectric.setupContentProvider(R38M149ExternalProvider::class.java, R38M149ExternalProvider.Authority)
    R38M149ExternalProvider.queries = 0
  }

  private fun mixedIntent(good: Uri, bad: Uri): Intent {
    val list = arrayListOf(good, bad)
    return Intent(Intent.ACTION_SEND_MULTIPLE)
      .setType("*/*")
      .putParcelableArrayListExtra(Intent.EXTRA_STREAM, list)
      .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      .apply {
        clipData = ClipData.newRawUri("", good).apply { addItem(ClipData.Item(bad)) }
      }
  }

  @Test fun `file uri in lista mista e' segnalato come non concesso e rifiutato`() {
    val good = R38M149ExternalProvider.uri("fattura.pdf")
    val bad = Uri.parse("file:///data/data/${context.packageName}/shared_prefs/segreti.xml")
    val read = runBlocking { FluidShareIn.read(context, mixedIntent(good, bad)) }
    assertTrue("deve essere Files, era $read", read is FluidIncoming.Files)
    val files = (read as FluidIncoming.Files).files
    assertEquals(2, files.size)
    assertFalse("il file lecito e' concesso", files[0].notGranted)
    assertFalse("il file lecito non e' rifiutato", files[0].refused)
    assertTrue("file:// deve avere notGranted=true per chi copia da se'", files[1].notGranted)
    assertTrue("file:// deve avere refused=true per chi copia da se'", files[1].refused)
    assertTrue("fluidUnsafeUri pubblico riconosce file://", FluidShareIn.isUnsafeUri(context, bad))
    assertTrue(fluidUnsafeUri(context)(bad))
    assertFalse(fluidUnsafeUri(context)(good))
    assertEquals("solo il file lecito e' stato interrogato", 1, R38M149ExternalProvider.queries)
  }

  @Test fun `provider dello stesso pacchetto in lista mista e' segnalato come non concesso e rifiutato`() {
    val ownAuthority = "dev.interno.r38m149.privato"
    shadowOf(context.packageManager).addOrUpdateProvider(ProviderInfo().apply {
      authority = ownAuthority
      name = "dev.interno.r38m149.Privato"
      packageName = context.packageName
      applicationInfo = context.applicationInfo
    })
    val good = R38M149ExternalProvider.uri("allegato.pdf")
    val ownUri = Uri.parse("content://$ownAuthority/db/mail.sqlite")
    val read = runBlocking { FluidShareIn.read(context, mixedIntent(good, ownUri)) }
    assertTrue("deve essere Files, era $read", read is FluidIncoming.Files)
    val files = (read as FluidIncoming.Files).files
    assertEquals(2, files.size)
    assertFalse(files[0].notGranted)
    assertFalse(files[0].refused)
    assertTrue("un provider dello stesso pacchetto deve avere notGranted=true", files[1].notGranted)
    assertTrue("un provider dello stesso pacchetto deve avere refused=true", files[1].refused)
    assertTrue(FluidShareIn.isUnsafeUri(context, ownUri))
    assertEquals(1, R38M149ExternalProvider.queries)
  }

  @Test fun `R2 provider dello stesso pacchetto con maiuscole nell'authority viene riconosciuto come insicuro`() {
    val mixedAuthority = "org.Internal.SecretStore"
    shadowOf(context.packageManager).addOrUpdateProvider(ProviderInfo().apply {
      authority = mixedAuthority
      name = "org.Internal.SecretStoreProvider"
      packageName = context.packageName
      applicationInfo = context.applicationInfo
    })
    val good = R38M149ExternalProvider.uri("fattura.pdf")
    val directUri = Uri.parse("content://$mixedAuthority/token.db")
    val userPrefixedUri = Uri.parse("content://0@$mixedAuthority/token.db")

    assertTrue("authority mista propria deve essere insicura", FluidShareIn.isUnsafeUri(context, directUri))
    assertTrue("authority mista propria con 0@ deve essere insicura", FluidShareIn.isUnsafeUri(context, userPrefixedUri))
    assertTrue(fluidUnsafeUri(context)(directUri))

    val read = runBlocking { FluidShareIn.read(context, mixedIntent(good, directUri)) }
    assertTrue("deve essere Files, era $read", read is FluidIncoming.Files)
    val files = (read as FluidIncoming.Files).files
    assertEquals(2, files.size)
    assertFalse(files[0].notGranted)
    assertFalse(files[0].refused)
    assertTrue("provider proprio con maiuscole deve avere notGranted=true", files[1].notGranted)
    assertTrue("provider proprio con maiuscole deve avere refused=true", files[1].refused)
    assertEquals(1, R38M149ExternalProvider.queries)
  }

  @Test fun `extra di tipo errato su EXTRA_TEXT, EXTRA_SUBJECT ed EXTRA_STREAM non fanno crash`() {
    val wrongTypes = Intent(Intent.ACTION_SEND)
      .setType("text/plain")
      .putExtra(Intent.EXTRA_TEXT, 12345)
      .putExtra(Intent.EXTRA_SUBJECT, Bundle().apply { putInt("k", 1) })
      .putExtra(Intent.EXTRA_STREAM, "non-un-uri")
    val read = runBlocking { FluidShareIn.read(context, wrongTypes) }
    assertTrue("extra errati degradano ad Empty senza eccezioni, era $read", read is FluidIncoming.Unsupported)
    assertEquals(FluidShareInProblem.Empty, (read as FluidIncoming.Unsupported).problem)
  }

  @Test fun `extra corrotti che lanciano BadParcelableException su EXTRA_TEXT o EXTRA_SUBJECT non fanno crash`() {
    val throwingIntent = object : Intent(ACTION_SEND) {
      override fun getCharSequenceExtra(name: String?): CharSequence? {
        if (name == EXTRA_TEXT) throw BadParcelableException("Classe sconosciuta in EXTRA_TEXT")
        return super.getCharSequenceExtra(name)
      }

      override fun getStringExtra(name: String?): String? {
        if (name == EXTRA_SUBJECT) throw BadParcelableException("Classe sconosciuta in EXTRA_SUBJECT")
        return super.getStringExtra(name)
      }
    }.setType("text/plain")

    val read = runBlocking { FluidShareIn.read(context, throwingIntent) }
    assertTrue("un BadParcelableException non deve far cadere la ricezione", read is FluidIncoming.Unsupported)
  }

  @Test fun `extra corrotti su ACTION_PROCESS_TEXT non fanno crash`() {
    val throwingProcess = object : Intent(ACTION_PROCESS_TEXT) {
      override fun getCharSequenceExtra(name: String?): CharSequence? {
        if (name == EXTRA_PROCESS_TEXT) throw BadParcelableException("Corrotto")
        return super.getCharSequenceExtra(name)
      }

      override fun getBooleanExtra(name: String?, defaultValue: Boolean): Boolean {
        if (name == EXTRA_PROCESS_TEXT_READONLY) throw RuntimeException("Tipo sbagliato")
        return super.getBooleanExtra(name, defaultValue)
      }
    }
    val read = runBlocking { FluidShareIn.read(context, throwingProcess) }
    assertTrue(read is FluidIncoming.Unsupported)
  }

  @Test fun `testi giganti in EXTRA_TEXT ed EXTRA_SUBJECT rispettano il tetto di lunghezza`() {
    val hugeText = "A".repeat(400_000)
    val hugeSubject = "S".repeat(20_000)
    val intent = Intent(Intent.ACTION_SEND)
      .setType("text/plain")
      .putExtra(Intent.EXTRA_TEXT, hugeText)
      .putExtra(Intent.EXTRA_SUBJECT, hugeSubject)

    val read = runBlocking { FluidShareIn.read(context, intent) }
    assertTrue("deve essere Text, era $read", read is FluidIncoming.Text)
    val text = read as FluidIncoming.Text
    assertTrue("EXTRA_TEXT deve essere limitato sotto 400_000 caratteri, era ${text.text.length}", text.text.length <= FluidShareIn.MaxTextChars)
    assertNotNull(text.subject)
    assertTrue("EXTRA_SUBJECT deve essere limitato sotto 20_000 caratteri, era ${text.subject!!.length}", text.subject!!.length <= FluidShareIn.MaxSubjectChars)
  }

  @Test fun `un URL gigante in EXTRA_TEXT troncato non diventa un Link spezzato`() {
    val hugeUrl = "https://example.org/" + "x".repeat(400_000)
    val intent = Intent(Intent.ACTION_SEND)
      .setType("text/plain")
      .putExtra(Intent.EXTRA_TEXT, hugeUrl)
    val read = runBlocking { FluidShareIn.read(context, intent) }
    assertTrue("un URL oltre il tetto non deve diventare un Link troncato, era $read", read is FluidIncoming.Text)
    assertTrue((read as FluidIncoming.Text).text.length < hugeUrl.length)
  }

  @Test fun `testo gigante in ACTION_PROCESS_TEXT rispetta il tetto di lunghezza`() {
    val hugeSelection = "P".repeat(400_000)
    val intent = Intent(Intent.ACTION_PROCESS_TEXT)
      .putExtra(Intent.EXTRA_PROCESS_TEXT, hugeSelection)
    val read = runBlocking { FluidShareIn.read(context, intent) }
    assertTrue(read is FluidIncoming.Text)
    val text = read as FluidIncoming.Text
    assertTrue(text.selection)
    assertTrue("EXTRA_PROCESS_TEXT deve essere limitato, era ${text.text.length}", text.text.length <= FluidShareIn.MaxTextChars)
  }

  @Test fun `ACTION_VIEW con URL oltre il tetto restituisce TooLarge e il taglio non spezza coppie surrogate`() {
    val hugeView = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.org/" + "z".repeat(FluidShareIn.MaxUrlChars + 100)))
    val viewRead = runBlocking { FluidShareIn.read(context, hugeView) }
    assertTrue(viewRead is FluidIncoming.Unsupported)
    assertEquals(FluidShareInProblem.TooLarge, (viewRead as FluidIncoming.Unsupported).problem)

    // Coppia surrogate (emoji 😀 = 2 unità UTF-16) esattamente sul confine: non lascia un high surrogate spaiato.
    val emojiBoundary = "a".repeat(FluidShareIn.MaxTextChars - 1) + "😀" + "b"
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, emojiBoundary)
    val read = runBlocking { FluidShareIn.read(context, intent) } as FluidIncoming.Text
    assertEquals(FluidShareIn.MaxTextChars - 1, read.text.length)
    assertFalse(Character.isHighSurrogate(read.text.last()))
  }
}
