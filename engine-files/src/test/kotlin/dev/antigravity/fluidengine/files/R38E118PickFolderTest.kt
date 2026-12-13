package dev.antigravity.fluidengine.files

import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.Composer
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.lang.reflect.Method

/**
 * R38 · E-118 (`engine-files/FluidFileBrowser.kt`):
 * - `FluidFileBrowser(..., pickFolder: Boolean = false)` mantiene la firma JVM della R37 come `@Deprecated(HIDDEN)`;
 * - `FluidFileBrowserStrings.pickThisFolder` in italiano e inglese, con costruttore, `copy` e `component1..51` manuali
 *   che preservano le firme binarie della R37 a 50 campi;
 * - regole pure per la cartella corrente consegnata da «Scegli questa cartella» e per la selezione in modo cartella.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38E118PickFolderTest {
  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  @Test fun `FluidFileBrowser tiene la firma JVM della R37 e aggiunge pickFolder in coda`() {
    val methods = Class.forName("dev.antigravity.fluidengine.files.FluidFileBrowserKt").declaredMethods
      .filter { it.name == "FluidFileBrowser" && !it.name.endsWith("\$default") }
      .map(::realParams)
    val newest = methods.maxByOrNull { it.size }!!
    val r37 = newest.dropLast(1)
    assertEquals("la nuova firma ha 14 parametri", 14, newest.size)
    assertEquals("pickFolder e' un boolean in coda", java.lang.Boolean.TYPE, newest.last())
    assertEquals("la firma della R37 a 13 parametri resta nel bytecode", 1, methods.count { it == r37 })
  }

  @Test fun `FluidFileBrowserStrings tiene costruttore e copy a 50 campi della R37 e aggiunge pickThisFolder al 51esimo`() {
    val cls = FluidFileBrowserStrings::class.java
    val allCtors = cls.constructors.map { it.parameterTypes.toList() }
    val ctors = allCtors
      .filterNot { it.lastOrNull()?.name?.endsWith("DefaultConstructorMarker") == true }
    val newestCtor = ctors.maxByOrNull { it.size }!!
    assertEquals("51 campi nel costruttore nuovo", 51, newestCtor.size)
    assertEquals(String::class.java, newestCtor.last())
    assertTrue("costruttore a 50 campi della R37 preservato", newestCtor.dropLast(1) in ctors)

    // R1: anche il costruttore sintetico di default della R37 a 53 parametri JVM (50 campi + 2 int mask + DefaultConstructorMarker)
    // deve restare nel bytecode, altrimenti chiamate R37 con argomenti nominati/parziali vanno in NoSuchMethodError.
    val defaultCtors = allCtors.filter { it.lastOrNull()?.name?.endsWith("DefaultConstructorMarker") == true }
    val r37DefaultParams = newestCtor.dropLast(1) + listOf(Integer.TYPE, Integer.TYPE, defaultCtors.first().last())
    assertTrue("costruttore default R37 a 53 parametri JVM preservato", r37DefaultParams in defaultCtors)
    assertEquals("costruttore default nuovo a 54 parametri JVM", 54, defaultCtors.maxOf { it.size })

    val copies = cls.methods.filter { it.name == "copy" }.map { it.parameterTypes.toList() }
    val newestCopy = copies.maxByOrNull { it.size }!!
    assertEquals("51 campi in copy", 51, newestCopy.size)
    assertTrue("copy a 50 campi della R37 preservata", newestCopy.dropLast(1) in copies)

    val copyDefaults = cls.declaredMethods.filter { it.name == "copy\$default" }.map { it.parameterTypes.size }
    assertTrue("copy\$default R37 a 54 parametri JVM preservata: $copyDefaults", 54 in copyDefaults)
    assertTrue("copy\$default nuova a 55 parametri JVM presente: $copyDefaults", 55 in copyDefaults)

    for (n in 1..51) {
      assertNotNull("component$n deve esistere", cls.methods.firstOrNull { it.name == "component$n" })
    }
  }

  @Test fun `FluidFileBrowserStrings pickThisFolder in italiano, inglese, uguaglianza e copy`() {
    val it = FluidFileBrowserStrings()
    val en = FluidFileBrowserStrings.english()
    assertEquals("Scegli questa cartella", it.pickThisFolder)
    assertEquals("Choose this folder", en.pickThisFolder)
    assertEquals("Scegli questa cartella", it.component51())

    val custom = it.copy(pickThisFolder = "Usa qui")
    assertEquals("Usa qui", custom.pickThisFolder)
    assertNotEquals(it, custom)
    assertEquals(custom, it.copy(pickThisFolder = "Usa qui"))
    assertEquals(custom.hashCode(), it.copy(pickThisFolder = "Usa qui").hashCode())
    assertTrue(custom.toString().contains("pickThisFolder=Usa qui"))
    // Una copy che cambia solo un altro campo conserva pickThisFolder.
    assertEquals("Usa qui", custom.copy(open = "Conferma").pickThisFolder)
  }

  @Test fun `fluidCurrentFolderItem restituisce la cartella corrente per sottocartelle e radici`() {
    val rootDir = File.createTempFile("r38-e118", "").apply { delete(); mkdirs() }
    try {
      val source = FluidFileSources.appFolder(rootDir, id = "archivio", title = "Archivio")
      val scope = CoroutineScope(Dispatchers.Unconfined)
      val rootState = FluidFileFolderState(source, null, "Archivio", scope, FluidFileSort())
      val rootPicked = fluidCurrentFolderItem(rootState, cached = null)
      assertTrue(rootPicked.isFolder)
      assertEquals("", rootPicked.id)
      assertEquals("Archivio", rootPicked.name)
      assertEquals(Uri.fromFile(rootDir), rootPicked.uri)

      val cachedSub = FluidFileItem("Documenti/2026", "2026", isFolder = true, childCount = 4, uri = Uri.parse("content://archivio/doc/2026"))
      val subState = FluidFileFolderState(source, "Documenti/2026", "2026", scope, FluidFileSort())
      assertEquals(cachedSub, fluidCurrentFolderItem(subState, cached = cachedSub))

      val uncachedSub = fluidCurrentFolderItem(subState, cached = null)
      assertTrue(uncachedSub.isFolder)
      assertEquals("Documenti/2026", uncachedSub.id)
      assertEquals("2026", uncachedSub.name)
      assertEquals(Uri.fromFile(File(rootDir, "Documenti/2026")), uncachedSub.uri)

      // R5: le cartelle elencate da FluidAppFolderSource e FluidDocumentTreeSource hanno uri == null;
      // una volta navigate (e salvate in cached), fluidCurrentFolderItem deve comunque valorizzare l'URI vero.
      val realSubDir = File(rootDir, "Fatture").apply { mkdirs() }
      val listed = runBlocking { source.list(FluidFileQuery(folder = null)) }.items.single { it.name == "Fatture" }
      assertEquals(null, listed.uri)
      val realSubState = FluidFileFolderState(source, listed.id, listed.name, scope, FluidFileSort())
      val pickedSub = fluidCurrentFolderItem(realSubState, cached = listed)
      assertEquals(Uri.fromFile(realSubDir), pickedSub.uri)
      assertEquals(listed.childCount, pickedSub.childCount)

      val treeUri = DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "primary:Documents")
      val treeSource = FluidFileSources.documentTree(ApplicationProvider.getApplicationContext(), treeUri, "Documenti")
      val treeRootState = FluidFileFolderState(treeSource, null, "Documenti", scope, FluidFileSort())
      assertEquals(
        DocumentsContract.buildDocumentUriUsingTree(treeUri, "primary:Documents"),
        fluidCurrentFolderItem(treeRootState, cached = null).uri,
      )
      val treeCachedSub = FluidFileItem("primary:Documents/Work", "Work", isFolder = true, uri = null)
      val treeSubState = FluidFileFolderState(treeSource, "primary:Documents/Work", "Work", scope, FluidFileSort())
      assertEquals(
        DocumentsContract.buildDocumentUriUsingTree(treeUri, "primary:Documents/Work"),
        fluidCurrentFolderItem(treeSubState, cached = treeCachedSub).uri,
      )
    } finally {
      rootDir.deleteRecursively()
    }
  }

  @Test fun `in modo pickFolder sono selezionabili solo le cartelle e non i file`() {
    val file = FluidFileItem("f1", "nota.pdf", isFolder = false)
    val dir = FluidFileItem("d1", "Fatture", isFolder = true)
    assertTrue(fluidSelectableInMode(file, pickFolder = false))
    assertFalse(fluidSelectableInMode(dir, pickFolder = false))
    assertFalse(fluidSelectableInMode(file, pickFolder = true))
    assertTrue(fluidSelectableInMode(dir, pickFolder = true))
  }
}
