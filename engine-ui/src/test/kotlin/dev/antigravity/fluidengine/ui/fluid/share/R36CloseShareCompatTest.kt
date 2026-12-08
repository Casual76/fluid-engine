package dev.antigravity.fluidengine.ui.fluid.share

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import dev.antigravity.fluidengine.ui.fluid.FluidStories
import dev.antigravity.fluidengine.ui.fluid.FluidStoriesLabels
import dev.antigravity.fluidengine.ui.fluid.FluidStoriesState
import dev.antigravity.fluidengine.ui.fluid.FluidStory
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.OpenInNew
import java.lang.reflect.Method
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * R36 · Compatibilità sorgente e binaria di `FluidStories`, `FluidShareSheet` e `FluidShareActions.openInDefaultApp`
 * con la R35 (il blocco della review): la firma R35 è di nuovo **visibile** (non `HIDDEN`, quindi non sintetica nel
 * bytecode) e una lambda in coda R35 vuol dire ancora quello che voleva dire.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it")
class R36CloseShareCompatTest {

  private class RecordingContext(base: Context, private val events: MutableList<String>) : ContextWrapper(base) {
    override fun startActivity(intent: Intent) {
      events += "start:${intent.action}"
    }
  }

  /** I parametri veri di un composable: quelli prima del `Composer` che aggiunge il compilatore di Compose. */
  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  private fun isLambda(type: Class<*>): Boolean = Function::class.java.isAssignableFrom(type)

  @Test
  fun `R35 FluidStories ha ancora il suo metodo JVM, pubblico e non sintetico`() {
    val owner = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidStoriesKt")
    val r35Prefix = listOf(
      Boolean::class.javaPrimitiveType, List::class.java, Function0::class.java, Modifier::class.java,
      FluidStoriesState::class.java, String::class.java, String::class.java, Boolean::class.javaPrimitiveType,
      FluidStoriesLabels::class.java,
    )
    val r35 = owner.declaredMethods.filter { method ->
      val params = realParams(method)
      method.name == "FluidStories" && params.size == 10 && params.subList(0, 9) == r35Prefix &&
        isLambda(params[9]) && params[9] != Function0::class.java
    }
    assertEquals("un solo metodo con la firma R35: ${owner.declaredMethods.filter { it.name == "FluidStories" }}", 1, r35.size)
    val method = r35.single()
    assertFalse("la firma R35 non deve essere sintetica (DeprecationLevel.HIDDEN)", method.isSynthetic)
    assertTrue(java.lang.reflect.Modifier.isPublic(method.modifiers))
    assertTrue(java.lang.reflect.Modifier.isStatic(method.modifiers))
  }

  @Test
  fun `R35 FluidShareSheet ha ancora il suo metodo JVM, pubblico e non sintetico`() {
    val owner = Class.forName("dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheetKt")
    val r35Prefix = listOf(
      FluidShareItem::class.java, Function0::class.java, List::class.java, FluidShareOptions::class.java,
      FluidShareTrust::class.java, List::class.java, FluidShareLabels::class.java, FluidShareCopyOptions::class.java,
      Function1::class.java,
    )
    val r35 = owner.declaredMethods.filter { method ->
      val params = realParams(method)
      method.name == "FluidShareSheet" && params.size == 10 && params.subList(0, 9) == r35Prefix &&
        isLambda(params[9]) && params[9] != Function0::class.java
    }
    assertEquals("un solo metodo con la firma R35: ${owner.declaredMethods.filter { it.name == "FluidShareSheet" }}", 1, r35.size)
    val method = r35.single()
    assertFalse("la firma R35 non deve essere sintetica (DeprecationLevel.HIDDEN)", method.isSynthetic)
    assertTrue(java.lang.reflect.Modifier.isPublic(method.modifiers))
    assertTrue(java.lang.reflect.Modifier.isStatic(method.modifiers))
  }

  @Test
  fun `R35 openInDefaultApp ha ancora il suo metodo JVM, pubblico e non sintetico`() {
    val method = FluidShareActions::class.java.getMethod(
      "openInDefaultApp",
      Context::class.java,
      String::class.java,
      ImageVector::class.java,
      String::class.java,
      Function1::class.java,
    )
    assertEquals(FluidShareAction::class.java, method.returnType)
    assertFalse("la firma R35 non deve essere sintetica (DeprecationLevel.HIDDEN)", method.isSynthetic)
    assertTrue(java.lang.reflect.Modifier.isPublic(method.modifiers))
  }

  @Test
  fun `R35 openInDefaultApp con la lambda in coda la usa come onNoOtherApp`() {
    val events = mutableListOf<String>()
    val ctx = RecordingContext(RuntimeEnvironment.getApplication(), events)
    val item = FluidShareItem.file(Uri.parse("content://dev.prova.file/documento.pdf"), "documento.pdf", "application/pdf")
    var notices = 0

    // La forma R35 con la lambda in coda che ignora l'oggetto: deve restare `onNoOtherApp`, non l'hook di lancio.
    val action = FluidShareActions.openInDefaultApp(ctx) { notices++ }
    action.onClick(item)

    assertEquals("nessun'altra app apre il PDF: la lambda in coda e' l'avviso", 1, notices)
    assertTrue("niente avvii: $events", events.isEmpty())
  }

  @Test
  fun `R35 openInDefaultApp con la lambda in coda e il parametro riceve l'oggetto`() {
    val events = mutableListOf<String>()
    val ctx = RecordingContext(RuntimeEnvironment.getApplication(), events)
    val item = FluidShareItem.file(Uri.parse("content://dev.prova.file/documento.pdf"), "documento.pdf", "application/pdf")
    val received = mutableListOf<FluidShareItem>()

    FluidShareActions.openInDefaultApp(ctx) { shared -> received += shared }.onClick(item)
    // Anche per posizione, con la lambda fra le parentesi (la firma R35 intera).
    FluidShareActions.openInDefaultApp(ctx, "Apri", FluidIcons.OpenInNew, "Nessuna", { received += it }).onClick(item)

    assertEquals(listOf(item, item), received)
    assertTrue("niente avvii: $events", events.isEmpty())
  }

  @Test
  fun `R36 le firme nuove hanno il parametro nuovo senza valore di serie, prima della lambda in coda R35`() {
    val stories = Class.forName("dev.antigravity.fluidengine.ui.fluid.FluidStoriesKt").declaredMethods
      .filter { it.name == "FluidStories" }
      .map { realParams(it) }
    assertTrue(
      "FluidStories(..., hapticOnChange, onFinished, labels, actions): $stories",
      stories.any { it.size == 11 && it[8] == Function0::class.java && it[9] == FluidStoriesLabels::class.java },
    )
    val sheets = Class.forName("dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheetKt").declaredMethods
      .filter { it.name == "FluidShareSheet" }
      .map { realParams(it) }
    assertTrue(
      "FluidShareSheet(..., onShared, onBeforeExternalLaunch, people): $sheets",
      sheets.any { it.size == 11 && it[2] == List::class.java && it[8] == Function1::class.java && it[9] == Function0::class.java },
    )
    val open = FluidShareActions::class.java.getMethod(
      "openInDefaultApp",
      Context::class.java,
      String::class.java,
      ImageVector::class.java,
      Function0::class.java,
      String::class.java,
      Function1::class.java,
    )
    assertFalse(open.isSynthetic)
  }
}

/**
 * R36 · Ogni forma R35 compila ancora e va alla firma R35 (la firma nuova vuole il parametro nuovo, che qui non c'è);
 * le forme col parametro nuovo vanno alla firma nuova. Nessuna è ambigua: il parametro nuovo sta dove una chiamata R35
 * per posizione passa un valore che una lambda o `null` non possono essere ([FluidStoriesLabels], una `String`) o dove la
 * R35 vuole una lambda a due parametri (`people`).
 */
@Composable
@Suppress("unused", "UNUSED_ANONYMOUS_PARAMETER", "DEPRECATION")
private fun R36CloseCompatCompileCheck(
  stories: List<FluidStory>,
  state: FluidStoriesState,
  labels: FluidStoriesLabels,
  item: FluidShareItem?,
  context: Context,
  icon: ImageVector,
) {
  // FluidStories · R35 per nome.
  FluidStories(visible = true, stories = stories, onDismissRequest = {})
  FluidStories(visible = true, stories = stories, onDismissRequest = {}, title = "T", actions = { _ -> })
  // FluidStories · R35 tutta per posizione, l'ultima lambda fra le parentesi (col parametro, senza, o null).
  FluidStories(true, stories, {}, Modifier, state, "T", "P", false, labels, { story -> })
  FluidStories(true, stories, {}, Modifier, state, "T", "P", false, labels, { })
  FluidStories(true, stories, {}, Modifier, state, null, null, false, labels, null)
  FluidStories(true, stories, {}, Modifier, state, null, null, false, labels)
  // FluidStories · R35 con la lambda in coda (resta `actions`).
  FluidStories(true, stories, {}) { story -> }
  FluidStories(true, stories, {}) { }
  FluidStories(true, stories, {}, Modifier, state, "T", "P", false, labels) { _ -> }
  // FluidStories · R36 col parametro nuovo.
  FluidStories(visible = true, stories = stories, onDismissRequest = {}, onFinished = {})
  FluidStories(visible = true, stories = stories, onDismissRequest = {}, onFinished = null)
  FluidStories(visible = true, stories = stories, onDismissRequest = {}, onFinished = {}) { story -> }
  FluidStories(true, stories, {}, Modifier, state, "T", "P", false, onFinished = {})
  FluidStories(true, stories, {}, Modifier, state, "T", "P", false, {}, labels, { _ -> })

  // FluidShareSheet · R35 per nome e per posizione, l'ultima lambda fra le parentesi o null.
  FluidShareSheet(item, {})
  FluidShareSheet(item = item, onDismissRequest = {}, onShared = {})
  FluidShareSheet(
    item, {}, emptyList(), FluidShareOptions(), FluidShareTrust.SameSigner, emptyList(), FluidShareLabels(), null, {}, null,
  )
  FluidShareSheet(
    item, {}, emptyList(), FluidShareOptions(), FluidShareTrust.SameSigner, emptyList(), FluidShareLabels(), null,
    { outcome -> }, { shared, close -> },
  )
  // FluidShareSheet · R35 con la lambda in coda (resta `people`).
  FluidShareSheet(item, {}) { shared, close -> }
  FluidShareSheet(item = item, onDismissRequest = {}, onShared = {}) { _, _ -> }
  // FluidShareSheet · la firma superata con la sorgente.
  FluidShareSheet(item, {}, null)
  // FluidShareSheet · R36 col parametro nuovo.
  FluidShareSheet(item = item, onDismissRequest = {}, onBeforeExternalLaunch = {})
  FluidShareSheet(item = item, onDismissRequest = {}, onBeforeExternalLaunch = {}) { shared, close -> }
  FluidShareSheet(
    item, {}, emptyList(), FluidShareOptions(), FluidShareTrust.SameSigner, emptyList(), FluidShareLabels(), null, {}, {},
    null,
  )

  // FluidShareActions.openInDefaultApp · R35 per nome e per posizione, l'ultima lambda fra le parentesi o null.
  FluidShareActions.openInDefaultApp(context)
  FluidShareActions.openInDefaultApp(context, "Apri")
  FluidShareActions.openInDefaultApp(context, "Apri", noOtherApp = "Nessuna", onNoOtherApp = { shared -> })
  FluidShareActions.openInDefaultApp(context, "Apri", icon, "Nessuna", { shared -> })
  FluidShareActions.openInDefaultApp(context, "Apri", icon, "Nessuna", { })
  FluidShareActions.openInDefaultApp(context, "Apri", icon, "Nessuna", null)
  // FluidShareActions.openInDefaultApp · R35 con la lambda in coda (resta `onNoOtherApp`).
  FluidShareActions.openInDefaultApp(context) { shared -> }
  FluidShareActions.openInDefaultApp(context) { }
  // FluidShareActions.openInDefaultApp · R36 col parametro nuovo.
  FluidShareActions.openInDefaultApp(context, onBeforeExternalLaunch = {})
  FluidShareActions.openInDefaultApp(context, "Apri", onBeforeExternalLaunch = {}) { shared -> }
  FluidShareActions.openInDefaultApp(context, "Apri", icon, {}, "Nessuna", { shared -> })
  FluidShareActions.openInDefaultApp(context, onBeforeExternalLaunch = {}, onNoOtherApp = null)
}
