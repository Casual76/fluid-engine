package dev.antigravity.fluidengine.sharein

import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream

/**
 * Un'altra app finta che tiene un file «privato»: conta quante volte qualcuno la interroga e la apre, per dire che un Uri
 * rifiutato non si tocca nemmeno.
 */
class F8p88PrivateApp : ContentProvider() {
  companion object {
    const val Authority = "com.altra.app.privata"
    @Volatile var queries = 0
    @Volatile var opens = 0
    fun uri(name: String): Uri = Uri.parse("content://$Authority/$name")
  }

  override fun onCreate() = true
  override fun getType(uri: Uri): String = "image/jpeg"

  override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
    queries++
    return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf<Any?>(uri.lastPathSegment, 1024L)) }
  }

  override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
    opens++
    val file = File(context!!.cacheDir, "privata-${uri.lastPathSegment}").apply { if (!exists()) writeBytes(ByteArray(1024) { 7 }) }
    if (uri.lastPathSegment == "manca") throw FileNotFoundException()
    return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
  }

  override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
  override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}

/**
 * F8.88 · I tre punti della review di F3.4b di Pampa Archive, con Uri e flussi finti:
 * - E-57 · il «deputato confuso»: si legge solo un Uri che chi ha condiviso poteva farci leggere, e l'autorità si
 *   normalizza come in Android (`userId@`) col proprietario vero del provider;
 * - E-58 · un flusso più corto del peso dichiarato non è arrivato, un errore del descrittore si vede, i nomi stanno nei
 *   255 byte UTF-8;
 * - E-59 · lo spazio libero si guarda prima e durante la copia, e la sessione nella cache si toglie quando l'attività si
 *   chiude davvero senza salvare.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p88ShareInSafetyTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @Before fun start() {
    Robolectric.setupContentProvider(F8p88PrivateApp::class.java, F8p88PrivateApp.Authority)
    F8p88PrivateApp.queries = 0
    F8p88PrivateApp.opens = 0
  }

  private fun send(uri: Uri) = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)

  private fun withGrant(intent: Intent, vararg uris: Uri): Intent = intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).also {
    it.clipData = ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { u -> addItem(ClipData.Item(u)) } }
  }

  private fun read(intent: Intent, callerUid: Int = FluidShareIn.UnknownCaller): FluidIncoming =
    runBlocking { FluidShareIn.read(context, intent, FluidShareInPolicy(), callerUid) }

  // --- E-57 · Il deputato confuso -----------------------------------------------------------------------------------

  @Test fun anUriWithoutAnExplicitGrantIsNeverAskedNorOpened() {
    // Un'app che non può leggere il file passa solo l'Uri in EXTRA_STREAM: niente ClipData, niente concessione.
    val bare = read(send(F8p88PrivateApp.uri("segreto.jpg")))
    assertEquals(FluidShareInProblem.UnsafeUri, (bare as FluidIncoming.Unsupported).problem)
    // Il flag senza l'Uri nel ClipData non basta: su EXTRA_STREAM Android non ha controllato niente.
    val flagOnly = read(send(F8p88PrivateApp.uri("segreto.jpg")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    assertTrue(flagOnly is FluidIncoming.Unsupported)
    // Nel ClipData senza il flag nemmeno.
    val clipOnly = read(send(F8p88PrivateApp.uri("segreto.jpg")).also { it.clipData = ClipData.newRawUri("", F8p88PrivateApp.uri("segreto.jpg")) })
    assertTrue(clipOnly is FluidIncoming.Unsupported)
    assertEquals("mai interrogato", 0, F8p88PrivateApp.queries)
    assertEquals("mai aperto", 0, F8p88PrivateApp.opens)
  }

  @Test fun anExplicitGrantInTheClipDataIsRead() {
    val uri = F8p88PrivateApp.uri("foto.jpg")
    val incoming = read(withGrant(send(uri), uri)) as FluidIncoming.Files
    assertEquals("foto.jpg", incoming.files.single().name)
    assertFalse(incoming.files.single().notGranted)
    // «Apri con»: il dato dell'intent con la concessione.
    val view = read(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    assertTrue(view is FluidIncoming.Files)
    assertTrue(read(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/jpeg")) is FluidIncoming.Unsupported)
  }

  @Test fun amongManyOnlyTheGrantedArriveAndTheOthersSayWhy() {
    val ok = F8p88PrivateApp.uri("concessa.jpg")
    val sneaky = F8p88PrivateApp.uri("infilata.jpg")
    // Il ClipData concede solo la prima; la seconda è infilata in EXTRA_STREAM.
    val intent = withGrant(Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(ok, sneaky)), ok)
    val incoming = read(intent) as FluidIncoming.Files
    assertEquals(listOf(false, true), incoming.files.map { it.notGranted })
    assertEquals("solo la concessa si interroga", 1, F8p88PrivateApp.queries)
    val copies = runBlocking { FluidShareIn.copy(context, incoming.files, FluidShareInPolicy()) }
    assertEquals(listOf(null, FluidShareInProblem.UnsafeUri), copies.map { it.problem })
    assertEquals("solo la concessa si apre", 1, F8p88PrivateApp.opens)
  }

  @Test fun aKnownCallerIsCheckedOnItsOwnUid() {
    val uri = F8p88PrivateApp.uri("foto.jpg")
    val intent = withGrant(send(uri), uri)
    // Con l'UID di chi ha condiviso (Android 14, identità condivisa) si controlla checkUriPermission su di lui quando
    // l'intent è privo di concessione esplicita.
    val denied = fluidCallerGrant(send(uri), 10123) { _, _ -> PackageManager.PERMISSION_DENIED }
    assertFalse(denied(uri))
    val allowed = fluidCallerGrant(send(uri), 10123) { u, uid -> if (u == uri && uid == 10123) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED }
    assertTrue("il suo permesso basta, anche senza ClipData", allowed(uri))
    val broken = fluidCallerGrant(send(uri), 10123) { _, _ -> throw SecurityException() }
    assertFalse("un controllo che lancia rifiuta", broken(uri))
    // Senza UID: solo le concessioni esplicite.
    assertTrue(fluidCallerGrant(intent, FluidShareIn.UnknownCaller) { _, _ -> PackageManager.PERMISSION_DENIED }(uri))
    assertFalse(fluidCallerGrant(null, 10123) { _, _ -> PackageManager.PERMISSION_GRANTED }(uri))
    // Fuori da un'attività (e prima di Android 14) chi ha condiviso non si sa.
    assertEquals(FluidShareIn.UnknownCaller, fluidLaunchedFromUid(context))
  }

  @Test fun aKnownProviderOwnerCanUseAnExplicitGrantEvenWhenPermissionCheckDenies() {
    val uri = F8p88PrivateApp.uri("foto.jpg")
    val ownerUid = 10123
    shadowOf(context.packageManager).addOrUpdateProvider(ProviderInfo().apply {
      name = F8p88PrivateApp::class.java.name
      authority = F8p88PrivateApp.Authority
      packageName = "com.altra.app"
      applicationInfo = ApplicationInfo().apply {
        packageName = "com.altra.app"
        uid = ownerUid
      }
      exported = false
      grantUriPermissions = true
    })
    val caller = object : ContextWrapper(context) {
      override fun checkUriPermission(uri: Uri, pid: Int, uid: Int, modeFlags: Int): Int {
        assertEquals(-1, pid)
        assertEquals(ownerUid, uid)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, modeFlags)
        return PackageManager.PERMISSION_DENIED
      }
    }
    val result = runBlocking {
      FluidShareIn.read(caller, withGrant(send(uri), uri), callerUid = ownerUid)
    }
    assertTrue("l'arrivo con la concessione esplicita deve essere Files, era ${result::class.simpleName}",
      result is FluidIncoming.Files)
    assertEquals("foto.jpg", (result as FluidIncoming.Files).files.single().name)
    assertEquals(1, F8p88PrivateApp.queries)
  }

  @Test fun aKnownCallerWithoutPermissionOrAMatchingGrantIsRefused() {
    val uri = F8p88PrivateApp.uri("estraneo.jpg")
    val caller = object : ContextWrapper(context) {
      override fun checkUriPermission(uri: Uri, pid: Int, uid: Int, modeFlags: Int) = PackageManager.PERMISSION_DENIED
    }
    val intent = withGrant(send(uri), F8p88PrivateApp.uri("diverso.jpg"))
    // La concessione appartiene all'altro URI e il solo flag non rende leggibile quello estraneo.
    val denied = fluidCallerGrant(intent, 10123) { _, _ -> PackageManager.PERMISSION_DENIED }
    assertFalse(denied(uri))
    val rejected = runBlocking {
      FluidShareIn.read(caller, send(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), callerUid = 10123)
    }
    assertEquals(FluidShareInProblem.UnsafeUri, (rejected as FluidIncoming.Unsupported).problem)
    assertEquals("non sicuro", problemText(rejected.problem, FluidShareInLabels()))
    assertEquals(0, F8p88PrivateApp.queries)
    assertEquals(0, F8p88PrivateApp.opens)
  }

  @Test fun whenEveryUriIsUnsafeTheStatusShowsOnlyTheLocalizedRejection() {
    val state = FluidShareInState(FluidShareInPolicy()).apply {
      incoming = FluidIncoming.Unsupported(FluidShareInProblem.UnsafeUri, "content://share.example/private/nota.pdf")
      phase = FluidShareInPhase.Nothing
    }
    assertEquals("Non arrivati: non sicuro", statusText(state, FluidShareInLabels(), failed = false))
    assertEquals("Not received: not safe", statusText(state, FluidShareInLabels.english(), failed = false))
  }

  @Test fun theAuthorityIsNormalizedAndTheRealOwnerDecides() {
    assertEquals("media", fluidAuthority(Uri.parse("content://10@media/external/images/media/5")))
    assertEquals("com.altra.app", fluidAuthority(Uri.parse("content://COM.Altra.App/x")))
    val own = context.packageName
    assertTrue("il prefisso dell'utente non nasconde l'app stessa", fluidIsOwnUri(Uri.parse("content://10@$own.file/x"), own))
    val pm = shadowOf(context.packageManager)
    // Un provider nostro con un nome qualsiasi, chiesto con l'utente davanti: nostro.
    pm.addOrUpdateProvider(ProviderInfo().apply {
      authority = "dev.prova.archivio.interno"
      name = "dev.prova.archivio.Interno"
      packageName = own
      applicationInfo = context.applicationInfo
    })
    // Un provider di un'altra app con un nome che comincia come il nostro pacchetto: suo, non nostro.
    pm.addOrUpdateProvider(ProviderInfo().apply {
      authority = "$own.altrui"
      name = "com.altra.app.Provider"
      packageName = "com.altra.app"
      applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = "com.altra.app" }
    })
    val unsafe = fluidUnsafeUri(context, FluidShareInPolicy())
    assertTrue(unsafe(Uri.parse("content://0@dev.prova.archivio.interno/db")))
    assertTrue(unsafe(Uri.parse("content://DEV.prova.archivio.interno/db")))
    assertFalse("il proprietario vero, non il prefisso", unsafe(Uri.parse("content://$own.altrui/x")))
    assertTrue("senza un proprietario noto il prefisso resta, e rifiuta", unsafe(Uri.parse("content://$own.sconosciuto/x")))
    assertFalse("fidata", fluidUnsafeUri(context, FluidShareInPolicy(trustedAuthorities = setOf("dev.prova.archivio.interno")))(Uri.parse("content://10@dev.prova.archivio.interno/db")))
  }

  // --- E-58 · La copia ------------------------------------------------------------------------------------------------

  private val folder get() = FluidShareInFiles.newSession(context)

  private fun file(name: String, size: Long?) = FluidIncomingFile(Uri.parse("content://com.altra.app.finta/$name"), "application/octet-stream", name, size)

  private fun stream(bytes: Int, declared: Long? = null, error: IOException? = null) =
    FluidIncomingStream(ByteArrayInputStream(ByteArray(bytes) { 1 }), declared) { if (error != null) throw error }

  private fun copy(files: List<FluidIncomingFile>, into: File, io: FluidCopyIo, policy: FluidShareInPolicy = FluidShareInPolicy()) =
    runBlocking { fluidCopyIncoming(io, files, policy, into, {}) }

  @Test fun aStreamShorterThanDeclaredDidNotArrive() {
    val into = folder
    // 3 KB su 20 dichiarati dall'altra app, senza eccezioni.
    val short = copy(listOf(file("tagliato.bin", 20L * 1024)), into, FluidCopyIo({ stream(3 * 1024) }, { Long.MAX_VALUE })).single()
    assertEquals(FluidShareInProblem.Unreadable, short.problem)
    // La lunghezza detta dal descrittore vale lo stesso, anche se l'altra app non dice il peso.
    val byDescriptor = copy(listOf(file("corto.bin", null)), into, FluidCopyIo({ stream(3 * 1024, declared = 10L * 1024) }, { Long.MAX_VALUE })).single()
    assertEquals(FluidShareInProblem.Unreadable, byDescriptor.problem)
    // Intero: arriva.
    val whole = copy(listOf(file("intero.bin", 3L * 1024)), into, FluidCopyIo({ stream(3 * 1024, declared = 3L * 1024) }, { Long.MAX_VALUE })).single()
    assertTrue(whole.ok)
    // F8.100 (E-74) · Accanto alle copie c'è l'indice dell'engine, che comincia col punto e non è una copia.
    assertEquals("i file a metà si tolgono", listOf("intero.bin"), into.listFiles()!!.map { it.name }.filter { !it.startsWith(".") })
  }

  @Test fun anErrorOfTheDescriptorIsNotAFile() {
    val into = folder
    val broken = copy(listOf(file("rotto.bin", null)), into, FluidCopyIo({ stream(2048, error = IOException("Remote error: rotto")) }, { Long.MAX_VALUE })).single()
    assertEquals(FluidShareInProblem.Unreadable, broken.problem)
    assertTrue(into.listFiles()!!.isEmpty())
    // Il descrittore vero di un provider: lo apre col descrittore e controlla l'errore alla fine (un file vero: nessuno).
    val real = runBlocking { FluidShareIn.copy(context, listOf(FluidIncomingFile(F8p88PrivateApp.uri("vera.jpg"), "image/jpeg", "vera.jpg", 1024L)), FluidShareInPolicy(), into) }
    assertTrue(real.single().ok)
  }

  @Test fun namesFitIn255BytesWithTheirExtensionAndSuffix() {
    val long = "東京の写真".repeat(30) + ".jpeg" // 150 caratteri, 450 byte
    val name = fluidIncomingName(file(long, 1L), 0)
    assertTrue("${fluidUtf8Bytes(name)} byte", fluidUtf8Bytes(name) <= FluidShareInNameMaxBytes - FluidShareInSuffixReserveBytes)
    assertTrue(name.endsWith(".jpeg"))
    val used = HashSet<String>()
    assertEquals(name, fluidUniqueName(name, used))
    val second = fluidUniqueName(name, used)
    assertTrue(second.endsWith(" (2).jpeg"))
    assertTrue(fluidUtf8Bytes(second) <= FluidShareInNameMaxBytes)
    // Al limite, un nome di 255 byte esatti col suffisso si accorcia prima del suffisso.
    val edge = "a".repeat(250) + ".pdf"
    val edgeUsed = hashSetOf(edge.lowercase())
    val edgeSecond = fluidUniqueName(edge, edgeUsed)
    assertTrue(edgeSecond.endsWith(" (2).pdf"))
    assertEquals(FluidShareInNameMaxBytes, fluidUtf8Bytes(edgeSecond))
    // Un carattere fuori dal piano di base (due unità UTF-16) non si spezza.
    val emoji = "😀".repeat(100) + ".png"
    val fitted = fluidFitName(emoji, 255)
    assertTrue(fluidUtf8Bytes(fitted) <= 255)
    assertTrue(fitted.endsWith(".png"))
    assertTrue("nessuna metà di coppia: $fitted", fitted.dropLast(4).codePoints().allMatch { it == 0x1F600 })
  }

  // --- E-59 · Lo spazio libero e la cache ---------------------------------------------------------------------------

  @Test fun withoutSpaceTheFileIsNotEvenOpened() {
    var opened = 0
    val io = FluidCopyIo({ opened++; stream(1024) }, { 10L * 1024 * 1024 })
    val copy = copy(listOf(file("foto.jpg", 1024L)), folder, io).single()
    assertEquals(FluidShareInProblem.NoSpace, copy.problem)
    assertEquals(0, opened)
  }

  @Test fun anEndlessStreamStopsWhenTheSpaceRunsOut() {
    val into = folder
    // Un flusso senza fine e senza peso dichiarato; lo spazio va sotto il margine dopo il primo controllo.
    val endless = object : InputStream() {
      override fun read(): Int = 1
      override fun read(b: ByteArray, off: Int, len: Int): Int { b.fill(1, off, off + len); return len }
    }
    var checks = 0
    val io = FluidCopyIo({ FluidIncomingStream(endless, null) {} }, { if (checks++ == 0) Long.MAX_VALUE else 1024L })
    val copy = copy(listOf(file("infinito.bin", null)), into, io, FluidShareInPolicy(maxFileBytes = Long.MAX_VALUE / 4, maxTotalBytes = Long.MAX_VALUE / 2)).single()
    assertEquals(FluidShareInProblem.NoSpace, copy.problem)
    assertTrue("il file a metà si toglie", into.listFiles()!!.isEmpty())
    assertTrue("ci si ferma al primo controllo: $checks", checks == 2)
    // Il motivo ha le sue parole.
    assertEquals("spazio finito", problemText(FluidShareInProblem.NoSpace, FluidShareInLabels()))
    assertEquals("out of space", problemText(FluidShareInProblem.NoSpace, FluidShareInLabels.english()))
  }

  @Test fun aDiskFullErrorIsNoSpace() {
    assertTrue(fluidIsNoSpace(IOException("write failed: ENOSPC (No space left on device)")))
    assertTrue(fluidIsNoSpace(IOException("x", IOException("No space left on device"))))
    assertFalse(fluidIsNoSpace(IOException("Broken pipe")))
  }

  private fun session(folder: File, cleanOnClose: Boolean, phase: FluidShareInPhase): ViewModelStore {
    val store = ViewModelStore()
    val vm = ViewModelProvider(store, object : ViewModelProvider.Factory {
      @Suppress("UNCHECKED_CAST")
      override fun <T : ViewModel> create(modelClass: Class<T>): T = FluidShareInSession() as T
    })[FluidShareInSession::class.java]
    vm.folder = folder
    vm.cleanOnClose = cleanOnClose
    vm.state = FluidShareInState(FluidShareInPolicy()).also { it.phase = phase }
    return store
  }

  private fun awaitGone(file: File): Boolean {
    val end = System.currentTimeMillis() + 5_000
    while (file.exists() && System.currentTimeMillis() < end) Thread.sleep(10)
    return !file.exists()
  }

  @Test fun theCacheSessionGoesAwayWhenTheActivityReallyClosesWithoutSaving() {
    val unsaved = FluidShareInFiles.newSession(context).apply { File(this, "foto.jpg").writeText("x") }
    // La sessione finisce solo quando l'attività si chiude davvero (una rotazione la tiene).
    session(unsaved, cleanOnClose = true, phase = FluidShareInPhase.Ready).clear()
    assertTrue("tolta subito, non dopo 24 ore", awaitGone(unsaved))

    val saved = FluidShareInFiles.newSession(context).apply { File(this, "foto.jpg").writeText("x") }
    session(saved, cleanOnClose = true, phase = FluidShareInPhase.Saved).clear()
    Thread.sleep(200)
    assertTrue("salvato: le copie sono dell'app", saved.exists())

    val appFolder = FluidShareInFiles.newSession(File(context.filesDir, "arrivi-app")).apply { File(this, "foto.jpg").writeText("x") }
    session(appFolder, cleanOnClose = false, phase = FluidShareInPhase.Ready).clear()
    Thread.sleep(200)
    assertTrue("nella cartella dell'app (E-55) la pulizia è sua", appFolder.exists())
  }
}
