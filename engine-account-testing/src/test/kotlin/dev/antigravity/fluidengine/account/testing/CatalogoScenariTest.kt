package dev.antigravity.fluidengine.account.testing

import java.io.File
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * La pagina degli scenari e dei comandi di scena (`moduli/account-testing.md` della skill) dice il vero: ogni scenario
 * del corredo e ogni comando di [ChatScene] ci sono, e non ce ne sono di inventati. Gira solo nel build dell'engine,
 * dove c'è la skill (in un'app ospite la pagina non c'è, e la prova si salta).
 */
class CatalogoScenariTest {
  private val page = File("../skill/fluid-engine/references/moduli/account-testing.md")

  private val suites = listOf(
    ChatBaseContract::class.java, ChatFilesContract::class.java, ChatGroupsContract::class.java, ChatLiveContract::class.java,
    ChatSealContract::class.java, ChatBackupContract::class.java, ChatShapesContract::class.java,
  )

  /** I codici degli scenari, presi dai nomi delle prove (`B07 …` → `B07`). */
  private fun ids(): List<String> = suites.flatMap { c ->
    c.declaredMethods.filter { it.isAnnotationPresent(Test::class.java) }.map { it.name.substringBefore(' ') }
  }

  @Test
  fun `ogni scenario ha un codice solo`() {
    val all = ids()
    assertEquals(all.size, all.toSet().size)
    assertTrue(all.all { Regex("^[BFGLSKE]\\d{2}$").matches(it) })
  }

  @Test
  fun `la pagina elenca tutti gli scenari e tutti i comandi di scena`() {
    assumeTrue(page.exists())
    val text = page.readText()
    val missing = ids().filter { "`$it`" !in text }
    assertEquals("scenari che mancano nella pagina", emptyList<String>(), missing)
    val listed = Regex("`([BFGLSKE]\\d{2})`").findAll(text).map { it.groupValues[1] }.toSet()
    assertEquals("scenari nella pagina che non ci sono", emptyList<String>(), (listed - ids().toSet()).sorted())
    val commands = ChatScene::class.java.methods.filter { !Modifier.isStatic(it.modifiers) }
      .map { it.name.removePrefix("get").replaceFirstChar { c -> c.lowercase() }.substringBefore('$') }.toSet()
    val absent = commands.filter { "`$it" !in text }
    assertEquals("comandi di scena che mancano nella pagina", emptyList<String>(), absent.sorted())
  }
}
