package dev.antigravity.fluidengine.sharein

import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import java.lang.reflect.Modifier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Un provider «altra app» che **fallisce** se qualcuno lo interroga: ogni chiamata si conta. R39 · E-157: nei nomi degli
 * arrivi rifiutati in blocco non deve mai passare una `query` al `ContentResolver`.
 */
class R39E157WatchedProvider : ContentProvider() {
  companion object {
    const val Authority = "com.esterno.r39e157"
    @Volatile var calls = 0
    fun uri(name: String): Uri = Uri.parse("content://$Authority/$name")
  }

  override fun onCreate() = true
  override fun getType(uri: Uri): String? { calls++; throw AssertionError("getType su $uri") }
  override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? {
    calls++
    throw AssertionError("query su $uri")
  }
  override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? { calls++; throw AssertionError("openFile su $uri") }
  override fun insert(uri: Uri, values: ContentValues?): Uri? { calls++; return null }
  override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int { calls++; return 0 }
  override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int { calls++; return 0 }
}

/**
 * R39 · E-157 (Pampa Archive, F3.4b M12): un arrivo in cui **nessun** Uri è concesso porta i nomi ripuliti in
 * [FluidIncoming.Unsupported.names], così la riga può dire «Non arrivati: prova-arrivo.bin (non sicuro)».
 *
 * Sicurezza: il nome viene **solo** da `uri.lastPathSegment` (mai una `query` al `ContentResolver`, mai un provider
 * chiamato), ripulito come `fluidDisplayName` (controlli e cambi di direzione del testo), senza percorsi, nei 255 byte di
 * Android e a un massimo di [FluidShareIn.MaxRefusedNames] nomi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R39E157RefusedNamesTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @Before fun setup() {
    Robolectric.setupContentProvider(R39E157WatchedProvider::class.java, R39E157WatchedProvider.Authority)
    R39E157WatchedProvider.calls = 0
  }

  private fun send(vararg uris: Uri, flags: Int = 0): Intent =
    if (uris.size == 1) Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, uris.single()).addFlags(flags)
    else Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris.toList())).addFlags(flags)

  private fun read(intent: Intent): FluidIncoming.Unsupported {
    val read = runBlocking { FluidShareIn.read(context, intent) }
    assertTrue("atteso Unsupported, era $read", read is FluidIncoming.Unsupported)
    return read as FluidIncoming.Unsupported
  }

  @Test fun `un file file-scheme rifiutato porta il suo nome`() {
    val out = read(send(Uri.parse("file:///storage/emulated/0/Download/prova-arrivo.bin")))
    assertEquals(FluidShareInProblem.UnsafeUri, out.problem)
    assertEquals("la causa resta lo schema, come prima", "file", out.detail)
    assertEquals(listOf("prova-arrivo.bin"), out.names)
  }

  @Test fun `piu' arrivi tutti rifiutati portano i nomi nell'ordine`() {
    val out = read(
      send(
        Uri.parse("file:///data/data/${context.packageName}/files/segreti.xml"),
        Uri.parse("file:///sdcard/foto.jpg"),
        Uri.parse("file:///sdcard/foto.jpg"),
      ),
    )
    assertEquals(FluidShareInProblem.UnsafeUri, out.problem)
    // Gli Uri uguali sono uno solo (come nella lista mista): lo stesso nome non si ripete.
    assertEquals(listOf("segreti.xml", "foto.jpg"), out.names)
  }

  @Test fun `un provider esterno senza permesso porta il nome e non viene mai interrogato`() {
    val out = read(send(R39E157WatchedProvider.uri("prova-arrivo.bin")))
    assertEquals(FluidShareInProblem.UnsafeUri, out.problem)
    assertEquals(listOf("prova-arrivo.bin"), out.names)
    assertEquals("nessuna query, nessuna apertura, nessun tipo chiesto al provider", 0, R39E157WatchedProvider.calls)
  }

  @Test fun `anche il provider concesso ma rifiutato in blocco non e' interrogato`() {
    // Un `content://` esterno ma senza la concessione di lettura (ne' flag ne' ClipData): rifiutato come in M-149.
    val uris = arrayOf(R39E157WatchedProvider.uri("uno.pdf"), R39E157WatchedProvider.uri("due.pdf"))
    val out = read(send(*uris))
    assertEquals(FluidShareInProblem.UnsafeUri, out.problem)
    assertEquals(listOf("uno.pdf", "due.pdf"), out.names)
    assertEquals(0, R39E157WatchedProvider.calls)
  }

  @Test fun `i nomi si ripuliscono come fluidDisplayName e non portano percorsi`() {
    val bidi = "fattura‮fdp.exe"
    val control = "riga1\nriga2\u0007.txt"
    val out = read(
      send(
        Uri.parse("file:///sdcard/" + Uri.encode(bidi)),
        Uri.parse("file:///sdcard/" + Uri.encode(control)),
        Uri.parse("file:///sdcard/a%2Fb%2F..%2F..%2Fpassw.txt"),
        Uri.parse("file:///sdcard/c%5Cd%5Cwin.ini"),
      ),
    )
    assertEquals(
      listOf("fattura_fdp.exe", "riga1_riga2_.txt", "passw.txt", "win.ini"),
      out.names,
    )
    for (name in out.names) {
      assertFalse("«$name» ha un carattere nascosto", name.any(::fluidIsHiddenNameChar))
      assertFalse("«$name» ha un percorso", '/' in name || '\\' in name)
    }
  }

  @Test fun `un nome lungo si ferma ai 255 byte di Android con l'estensione intera`() {
    val long = "a".repeat(400) + ".pdf"
    val emoji = "😀".repeat(120) + ".txt"
    val out = read(send(Uri.parse("file:///sdcard/$long"), Uri.parse("file:///sdcard/" + Uri.encode(emoji))))
    assertEquals(2, out.names.size)
    for (name in out.names) {
      assertTrue("«${name.take(20)}…» ha ${name.toByteArray().size} byte", name.toByteArray().size <= FluidShareInNameMaxBytes)
    }
    assertTrue(out.names[0].endsWith(".pdf"))
    assertTrue(out.names[1].endsWith(".txt"))
    // Nessuna coppia surrogata spezzata: il testo passa per UTF-8 e torna uguale.
    for (name in out.names) assertEquals(name, String(name.toByteArray(Charsets.UTF_8), Charsets.UTF_8))
  }

  @Test fun `un segmento senza nome non porta nome, senza fermare gli altri`() {
    val out = read(send(Uri.parse("file:///"), Uri.parse("file:///sdcard/ok.bin"), Uri.parse("file:///sdcard/.."), Uri.parse("file:///sdcard/%20%20")))
    assertEquals(FluidShareInProblem.UnsafeUri, out.problem)
    assertEquals("un nome che manca non e' un nome: niente stringhe vuote ne' punti interrogativi", listOf("ok.bin"), out.names)
  }

  @Test fun `i nomi sono al massimo MaxRefusedNames`() {
    val uris = (1..60).map { Uri.parse("file:///sdcard/f$it.bin") }
    val out = read(send(*uris.toTypedArray()))
    assertEquals(FluidShareIn.MaxRefusedNames, out.names.size)
    assertEquals("f1.bin", out.names.first())
  }

  @Test fun `il testo che accompagna un arrivo rifiutato non entra nei nomi`() {
    val intent = send(Uri.parse("file:///sdcard/solo.bin")).putExtra(Intent.EXTRA_TEXT, "Chiama il numero 0000 per il premio")
      .apply { clipData = ClipData.newRawUri("", Uri.parse("file:///sdcard/solo.bin")) }
    val out = read(intent)
    assertEquals(listOf("solo.bin"), out.names)
  }

  @Test fun `gli altri esiti di Unsupported non hanno nomi`() {
    val empty = runBlocking { FluidShareIn.read(context, Intent(Intent.ACTION_SEND)) } as FluidIncoming.Unsupported
    assertEquals(FluidShareInProblem.Empty, empty.problem)
    assertEquals(emptyList<String>(), empty.names)
    val notShare = runBlocking { FluidShareIn.read(context, Intent("com.esempio.ALTRA")) } as FluidIncoming.Unsupported
    assertEquals(emptyList<String>(), notShare.names)
  }

  @Test fun `un solo Uri content rifiutato di Apri con porta il nome`() {
    val view = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("file:///sdcard/Download/rapporto.pdf"), "application/pdf")
    val out = runBlocking { FluidShareIn.read(context, view) } as FluidIncoming.Unsupported
    assertEquals(FluidShareInProblem.UnsafeUri, out.problem)
    assertEquals(listOf("rapporto.pdf"), out.names)
  }

  @Test fun `il costruttore e le firme di prima restano`() {
    // R38: `Unsupported(problem)` e `Unsupported(problem, detail)`. Il bytecode di chi e' gia' compilato chiama il
    // costruttore a due parametri e quello con la maschera dei valori di serie: restano tutti e due.
    val ctors = FluidIncoming.Unsupported::class.java.declaredConstructors
    val params = ctors.map { it.parameterTypes.toList() }
    assertTrue("manca (problem, detail): $params", params.contains(listOf(FluidShareInProblem::class.java, String::class.java)))
    assertTrue(
      "manca (problem, detail, maschera, marcatore): $params",
      params.any { it.size == 4 && it[0] == FluidShareInProblem::class.java && it[1] == String::class.java && it[2] == Int::class.javaPrimitiveType },
    )
    assertTrue("manca la firma nuova (problem, detail, names): $params",
      params.contains(listOf(FluidShareInProblem::class.java, String::class.java, List::class.java)))
    assertTrue(ctors.filter { it.parameterCount == 2 }.all { Modifier.isPublic(it.modifiers) })
    // I getter di prima.
    assertNotNull(FluidIncoming.Unsupported::class.java.getMethod("getProblem"))
    assertNotNull(FluidIncoming.Unsupported::class.java.getMethod("getDetail"))
    // Le chiamate di prima compilano e danno nomi vuoti.
    val a = FluidIncoming.Unsupported(FluidShareInProblem.Empty)
    val b = FluidIncoming.Unsupported(FluidShareInProblem.UnsafeUri, "file")
    assertEquals(emptyList<String>(), a.names)
    assertEquals(emptyList<String>(), b.names)
    assertEquals("file", b.detail)
    // La chiamata nuova, in coda.
    assertEquals(listOf("x.bin"), FluidIncoming.Unsupported(FluidShareInProblem.UnsafeUri, "file", listOf("x.bin")).names)
  }
}
