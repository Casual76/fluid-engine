package dev.antigravity.fluidengine.update

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.AppUpdateInstallState
import dev.antigravity.fluidengine.foundation.AvailableAppUpdate
import dev.antigravity.fluidengine.net.EngineHttp
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R39.5 · Il nome del file di un aggiornamento arriva dal catalogo, e finiva in un percorso così com'era: con un `..` lo
 * scaricamento scriveva sopra un file dell'app. Portata dalla R40 (E-303, `R40UpdateReviewTest`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], qualifiers = "it")
class R395UpdateFileNameTest {
  private val app = ApplicationProvider.getApplicationContext<Application>()
  private val update = AvailableAppUpdate("1.2", "", "v1.2", "app.apk", "https://example.invalid/app.apk", 3)
  private val directory = File(app.cacheDir, "engine_updates")

  /** Dove il trasporto finto è stato mandato a scrivere; non scrive niente. */
  private val targets = mutableListOf<File>()
  private val installer = AndroidAppUpdateInstaller(app, object : EngineHttp() {
    override suspend fun download(
      url: String,
      target: File,
      expectedBytes: Long,
      headers: Map<String, String>,
      onProgress: (Float, Long, Long) -> Unit,
    ): File = target.also { targets += it }
  })

  @Before fun clean() {
    directory.deleteRecursively()
  }

  @Test fun `un nome che porta fuori dalla cartella si rifiuta prima di scaricare`() = runBlocking {
    for (name in listOf("../../files/note.db", "a/b", "a\\b", "a..b", ".", "..", "c:test", "a\u0000b", "a\nb")) {
      assertTrue(name, runCatching { installer.download(update.copy(apkAsset = name)) }.isFailure)
      assertTrue("versione $name", runCatching { installer.download(update.copy(apkAsset = "", version = name)) }.isFailure)
    }
    assertEquals("il trasporto non è mai partito", emptyList<File>(), targets)
  }

  /** Prima cadevano a scaricamento finito, con dentro il percorso della cartella. */
  @Test fun `un nome che il telefono non sa scrivere si rifiuta prima di scaricare`() = runBlocking {
    val names = listOf("a".repeat(252) + ".apk", "è".repeat(130) + ".apk", " ")
    for (name in names) {
      val e = runCatching { installer.download(update.copy(apkAsset = name, version = " ")) }.exceptionOrNull()
      assertEquals("$name", "Impossibile salvare l’aggiornamento con questo nome.", e?.message)
    }
    assertTrue(File(directory, "app.apk").mkdirs())
    assertEquals("Impossibile salvare l’aggiornamento con questo nome.", runCatching { installer.download(update) }.exceptionOrNull()?.message)
    assertEquals(emptyList<File>(), targets)
    installer.download(update.copy(apkAsset = "a".repeat(251) + ".apk"))
    assertEquals("255 byte ci stanno", 1, targets.size)
  }

  @Test fun `un collegamento nella cartella degli aggiornamenti non si segue`() = runBlocking {
    val other = File(app.cacheDir, "altro.db").apply { writeText("dati") }
    directory.mkdirs()
    Files.createSymbolicLink(File(directory, "app.apk").toPath(), other.toPath())
    assertTrue(runCatching { installer.download(update) }.isFailure)
    assertEquals(emptyList<File>(), targets)
    assertEquals("dati", other.readText())
  }

  @Test fun `chi aggiorna vede una frase, non un percorso`() = runBlocking {
    shadowOf(app.packageManager).setCanRequestPackageInstalls(true)
    val error = installer.install(update.copy(apkAsset = "../note.db")).toList().last() as AppUpdateInstallState.Error
    assertEquals("Impossibile salvare l’aggiornamento con questo nome.", error.message)
  }

  @Test fun `i nomi di sempre vanno dove andavano`() = runBlocking {
    val names = listOf("app.apk", "Fluid Weather 2.4.1 (arm64).apk", "app-1.2-beta.3+5.apk")
    names.forEach { installer.download(update.copy(apkAsset = it)) }
    installer.download(update.copy(apkAsset = ""))
    assertEquals(names + "update-1.2.apk", targets.map { it.name })
    assertTrue(targets.all { it.parentFile!!.canonicalFile == directory.canonicalFile })
  }
}
