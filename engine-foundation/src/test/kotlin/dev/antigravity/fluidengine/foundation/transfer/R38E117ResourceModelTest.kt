package dev.antigravity.fluidengine.foundation.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** R38 · E-117 · I tipi puri dei pacchetti di risorse: le regole delle voci, del catalogo e del consenso. */
class R38E117ResourceModelTest {
  private val sha = "a".repeat(64)

  private fun rejects(block: () -> Unit) = assertTrue(runCatching(block).exceptionOrNull() is IllegalArgumentException)

  @Test fun `una voce vuole percorso relativo, impronta, peso e https`() {
    val ok = FluidResourceFile("alignment_tokenizer/tokenizer.json", sha.uppercase(), 10L, "https://example.org/r/1/x")
    assertEquals("l'impronta si tiene minuscola", sha, ok.sha256)
    rejects { FluidResourceFile("../fuori", sha, 10L, "https://example.org/x") }
    rejects { FluidResourceFile("/assoluto", sha, 10L, "https://example.org/x") }
    rejects { FluidResourceFile("a\\b", sha, 10L, "https://example.org/x") }
    rejects { FluidResourceFile("a//b", sha, 10L, "https://example.org/x") }
    rejects { FluidResourceFile("a", "abc", 10L, "https://example.org/x") }
    rejects { FluidResourceFile("a", sha, 0L, "https://example.org/x") }
    rejects { FluidResourceFile("a", sha, 10L, "http://example.org/x") }
    // http solo verso il telefono stesso (il server finto delle prove).
    FluidResourceFile("a", sha, 10L, "http://127.0.0.1:4321/x")
    FluidResourceFile("a", sha, 10L, "http://localhost/x")
    FluidResourceFile("a", sha, 10L, "http://[::1]:80/x")
    rejects { FluidResourceFile("a", sha, 10L, "http://127.0.0.1.example.org/x") }
  }

  @Test fun `Hugging Face vuole un commit intero, mai un ramo`() {
    val commit = "0123456789abcdef0123456789abcdef01234567"
    val file = FluidResourceFile.huggingFace("pampa/esempio", commit, "dir/a.onnx", sha, 5L)
    assertEquals("https://huggingface.co/pampa/esempio/resolve/$commit/dir/a.onnx", file.url)
    rejects { FluidResourceFile.huggingFace("pampa/esempio", "main", "a.onnx", sha, 5L) }
    rejects { FluidResourceFile.huggingFace("esempio", commit, "a.onnx", sha, 5L) }
  }

  @Test fun `pacchetto e catalogo`() {
    val a = FluidResourceFile("a", sha, 10L, "https://example.org/a")
    val b = FluidResourceFile("b", "b".repeat(64), 20L, "https://example.org/b")
    val pack = FluidResourcePack("motori", "Motori", "1", "GPL-2.0-only", listOf(a, b))
    assertEquals(30L, pack.sizeBytes)
    assertNull(pack.file("c"))
    rejects { FluidResourcePack("Motori", "Motori", "1", "MIT", listOf(a)) }
    rejects { FluidResourcePack("motori", "Motori", "1", "MIT", emptyList()) }
    rejects { FluidResourcePack("motori", "Motori", "1", " ", listOf(a)) }
    rejects { FluidResourcePack("motori", "Motori", "1", "MIT", listOf(a, a)) }
    val other = FluidResourcePack("altro", "Altro", "1", "MIT", listOf(FluidResourceFile("x/a", sha, 10L, "https://example.org/a2")))
    val catalog = FluidResourceCatalog(listOf(pack, other))
    assertEquals(setOf(sha, "b".repeat(64)), catalog.fingerprints)
    assertEquals("il file in comune conta una volta", 30L, catalog.sizeBytes)
    rejects { FluidResourceCatalog(listOf(pack, pack)) }
    val wrongSize = FluidResourcePack("rotto", "Rotto", "1", "MIT", listOf(FluidResourceFile("a", sha, 11L, "https://example.org/a")))
    rejects { FluidResourceCatalog(listOf(pack, wrongSize)) }
  }

  @Test fun `il consenso copre al piu' il peso accettato`() {
    val consent = FluidResourceConsent.givenByUser(acceptedBytes = 100L)
    assertTrue(consent.covers(100L))
    assertFalse(consent.covers(101L))
    assertFalse(consent.mobileData)
    rejects { FluidResourceConsent.givenByUser(0L) }
  }

  @Test fun `gli stati si rileggono per nome`() {
    for (state in FluidResourcePackState.all) assertEquals(state, FluidResourcePackState.named(state.name))
    assertEquals(FluidResourcePackState.Missing, FluidResourcePackState.named("sconosciuto"))
    val status = FluidResourcePackStatus("p", FluidResourcePackState.Damaged, 10L, 30L, listOf("a"))
    assertEquals(20L, status.bytesMissing)
  }
}
