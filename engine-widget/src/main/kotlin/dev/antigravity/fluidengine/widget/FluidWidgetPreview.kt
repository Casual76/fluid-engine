package dev.antigravity.fluidengine.widget

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import dev.antigravity.fluidengine.foundation.FluidLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.withContext

/**
 * Una taglia di widget, come nella galleria dei widget di iPhone: piccola, media, grande.
 *
 * Le misure di serie sono quelle di Apple per un iPhone da 393×852 pt (HIG «Widgets», Specifications: piccolo 158×158,
 * medio 338×158, grande 338×354; fiducia alta, tabella letta alla lettera nel JSON della pagina il 26/11/2026). Un punto di iOS e un
 * dp di Android sono quasi la stessa cosa su un telefono, e un telefono da 411 dp come il Galaxy S25 ha celle di quella
 * misura sulla griglia 4×5 di One UI. La misura vera la decide il launcher quando il widget è sulla Home: qui serve a
 * mostrarlo come sarà, disposto **alla sua misura** e solo rimpicciolito se la colonna è più stretta.
 *
 * @property label il nome della taglia («Medio»).
 * @property columns, rows le celle della griglia della Home (2×2, 4×2, 4×4).
 * @property provider il provider di questa taglia, se l'app ne ha uno per taglia. Android non sa chiedere al launcher
 * una taglia (`requestPinAppWidget` mette il widget alla sua misura di serie): con un provider per taglia la richiesta
 * mette quella giusta; senza, la vetrina dice che la taglia si cambia sulla Home.
 * @throws IllegalArgumentException se la misura non e' positiva o le celle sono meno di una (R3: prima l'anteprima cadeva
 * dopo, nella disposizione della pagina).
 */
@Immutable
data class FluidWidgetSize(
  val label: String,
  val width: Dp,
  val height: Dp,
  val columns: Int,
  val rows: Int,
  val provider: ComponentName? = null,
) {
  init {
    require(width > 0.dp && height > 0.dp) { "la taglia «$label» ha una misura che non c'e': $width × $height" }
    require(columns >= 1 && rows >= 1) { "la taglia «$label» occupa almeno una cella: $columns × $rows" }
  }

  /** La misura come [DpSize]. */
  val dpSize: DpSize get() = DpSize(width, height)

  companion object {
    private val ItalianSizes: List<FluidWidgetSize> by lazy {
      listOf(
        FluidWidgetSize("Piccolo", 158.dp, 158.dp, 2, 2),
        FluidWidgetSize("Medio", 338.dp, 158.dp, 4, 2),
        FluidWidgetSize("Grande", 338.dp, 354.dp, 4, 4),
      )
    }

    private val EnglishSizes: List<FluidWidgetSize> by lazy {
      listOf(
        FluidWidgetSize("Small", 158.dp, 158.dp, 2, 2),
        FluidWidgetSize("Medium", 338.dp, 158.dp, 4, 2),
        FluidWidgetSize("Large", 338.dp, 354.dp, 4, 4),
      )
    }

    /**
     * F8.53 · Le tre taglie di iPhone, nell'ordine della galleria, coi nomi nella lingua [language]: «Piccolo», «Medio»,
     * «Grande» in italiano, «Small», «Medium», «Large» in inglese (i nomi della galleria dei widget di iPhone).
     */
    @JvmStatic
    fun all(language: FluidLanguage): List<FluidWidgetSize> = if (language == FluidLanguage.Italian) ItalianSizes else EnglishSizes

    /** La piccola (2×2), col nome nella lingua del processo (F8.53, [FluidLanguage.current]). */
    val Small: FluidWidgetSize get() = All[0]

    /** La media (4×2), col nome nella lingua del processo. */
    val Medium: FluidWidgetSize get() = All[1]

    /** La grande (4×4), col nome nella lingua del processo. */
    val Large: FluidWidgetSize get() = All[2]

    /**
     * Le tre taglie di iPhone, nell'ordine della galleria. Dalla F8.53 i nomi seguono la lingua del processo
     * ([FluidLanguage.current]): italiani su un telefono in italiano, inglesi negli altri; [all] per una lingua scelta.
     */
    val All: List<FluidWidgetSize> get() = all(FluidLanguage.current)
  }
}

/** Come si mostra l'anteprima di un widget. */
sealed interface FluidWidgetPreview {
  /**
   * Il contenuto Glance del widget, lo stesso che il widget passa a `provideContent`: Glance lo compone alla taglia
   * scelta (`LocalSize` è quella) e la vetrina mostra le `RemoteViews` vere, come le mostrerebbe il launcher.
   */
  class Glance(val content: @Composable () -> Unit) : FluidWidgetPreview

  /** Le `RemoteViews` di un widget non Glance, costruite dall'app per la taglia. */
  class Remote(val build: (context: Context, size: DpSize) -> RemoteViews) : FluidWidgetPreview

  /** Un'immagine preparata (l'anteprima del provider, `previewImage`), adattata alla taglia. */
  class Image(@DrawableRes val drawable: Int) : FluidWidgetPreview
}

/**
 * Un widget dell'app nella vetrina.
 *
 * @property provider il provider del widget (la sottoclasse di `GlanceAppWidgetReceiver` o di `AppWidgetProvider`).
 * @property title il nome del widget («Agenda»).
 * @property description una frase su cosa mostra.
 * @property preview l'anteprima ([FluidWidgetPreview]).
 * @property sizes le taglie, nell'ordine; di serie le tre di iPhone, coi nomi nella lingua del processo (F8.53).
 */
@Immutable
data class FluidWidgetEntry(
  val provider: ComponentName,
  val title: String,
  val description: String,
  val preview: FluidWidgetPreview,
  val sizes: List<FluidWidgetSize> = FluidWidgetSize.All,
) {
  init {
    require(sizes.isNotEmpty()) { "un widget ha almeno una taglia" }
  }
}

/**
 * L'anteprima vera di [entry] alla taglia [size]: disposta alla sua misura in dp e rimpicciolita solo se lo spazio è più
 * stretto (mai ingrandita). Non si tocca (è un'anteprima: i tocchi non arrivano al widget) e per TalkBack è un'immagine
 * sola con [contentDescription].
 *
 * Un contenuto che lancia (legge uno stato che sul telefono c'è e in vetrina no, RemoteViews che non si applicano) lascia
 * l'anteprima **vuota**, alla sua misura: la pagina resta (R3; prima cadeva la composizione intera).
 *
 * **Fuori dal filo principale** (R4). La composizione di Glance e il gonfiaggio delle viste vanno in sottofondo, su un filo
 * solo per tutte le anteprime ([PreviewWork]): sul filo principale resta l'aggancio. Prima tutte e due giravano sul principale (`GlanceRemoteViews.compose` resta sul dispatcher di chi chiama)
 * e una pagina della vetrina che entrava costava, sul Tab S9, un buco di 63–82 ms fra due fotogrammi. Il contenuto di
 * [FluidWidgetPreview.Glance] gira quindi in sottofondo, come nel widget vero (Glance compone nel suo lavoro in
 * sottofondo); un contenuto che lì lancia (legge qualcosa che vale solo sul filo principale) si ricompone sul principale,
 * come prima, e lo stesso le viste che in sottofondo non si applicano. Le `RemoteViews` di [FluidWidgetPreview.Remote]
 * l'app le costruisce sul filo principale, come in `onUpdate`, e si gonfiano in sottofondo anche loro. Finché l'anteprima
 * non arriva il riquadro resta vuoto, alla sua misura.
 */
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
@Composable
fun FluidWidgetPreviewBox(
  entry: FluidWidgetEntry,
  size: FluidWidgetSize,
  contentDescription: String,
  modifier: Modifier = Modifier,
) {
  BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
    val scale = fluidWidgetPreviewScale(size.dpSize, maxWidth)
    Box(
      Modifier
        .size(size.width * scale, size.height * scale)
        // Il tag prima: dentro clearAndSetSemantics sarebbe cancellato con il resto.
        .testTag(FluidWidgetShowcaseTags.preview(size.label))
        .clearAndSetSemantics { this.contentDescription = contentDescription },
      contentAlignment = Alignment.Center,
    ) {
      Box(
        Modifier
          .requiredSize(size.width, size.height)
          .graphicsLayer {
            scaleX = scale
            scaleY = scale
          },
      ) {
        when (val preview = entry.preview) {
          is FluidWidgetPreview.Image -> Image(
            painter = painterResource(preview.drawable),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.requiredSize(size.width, size.height),
          )
          is FluidWidgetPreview.Glance -> {
            val context = LocalContext.current
            val views by produceState<RemoteViews?>(null, preview, size.dpSize) {
              value = composeGlance(context, size.dpSize, preview.content)
            }
            views?.let { RemoteViewsHost(it, size) }
          }
          is FluidWidgetPreview.Remote -> {
            val context = LocalContext.current
            val views by produceState<RemoteViews?>(null, preview, size.dpSize) {
              value = previewOrNull { preview.build(context, size.dpSize) }
            }
            views?.let { RemoteViewsHost(it, size) }
          }
        }
      }
    }
  }
}

/**
 * R4 · Il filo delle anteprime: la composizione di Glance e il gonfiaggio delle `RemoteViews`, una cosa alla volta per
 * tutto il processo. Uno solo, non tutti quelli di `Default`: la vetrina prepara insieme le taglie di ogni scheda, e
 * più fili accesi insieme toglierebbero i core al filo principale e al RenderThread proprio mentre la pagina entra.
 */
internal val PreviewWork: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1)

/** [PreviewWork] come `Executor`, per il gonfiaggio delle viste ([PreviewFrame]). */
private val PreviewInflation = PreviewWork.asExecutor()

/**
 * R4 · Le `RemoteViews` di un contenuto Glance alla taglia [size], o null se il contenuto lancia: composte su
 * [PreviewWork]. Un contenuto che lì lancia (legge qualcosa che vale solo sul filo principale) si ricompone sul
 * principale, come prima di R4: la vetrina non rompe un'anteprima che prima si vedeva. Il risultato torna sempre dal
 * filo principale (`Dispatchers.Main.immediate`: sul telefono si è già lì e non costa un giro), perché chi lo scrive in
 * uno stato lo scriva da lì: con un dispatcher che non riporta indietro (le prove Compose) il seguito di `withContext`
 * resterebbe sul filo delle anteprime.
 */
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
private suspend fun composeGlance(context: Context, size: DpSize, content: @Composable () -> Unit): RemoteViews? {
  val made = previewOrNull { withContext(PreviewWork) { GlanceRemoteViews().compose(context, size, content = content).remoteViews } }
  return withContext(Dispatchers.Main.immediate) {
    made ?: previewOrNull { GlanceRemoteViews().compose(context, size, content = content).remoteViews }
  }
}

/** Le RemoteViews dell'anteprima, o null se il contenuto dell'app lancia; l'annullo della coroutine passa. */
private suspend fun previewOrNull(make: suspend () -> RemoteViews): RemoteViews? = try {
  make()
} catch (e: CancellationException) {
  throw e
} catch (_: Exception) {
  null
}

/**
 * Quanto rimpicciolire un widget largo [widget] per stare in [available]: 1 se ci sta, mai più di 1. Pura, per le prove.
 */
fun fluidWidgetPreviewScale(widget: DpSize, available: Dp): Float =
  if (available.value <= 0f || widget.width.value <= 0f) 1f else (available / widget.width).coerceAtMost(1f)

@Composable
private fun RemoteViewsHost(views: RemoteViews, size: FluidWidgetSize) {
  AndroidView(
    factory = { PreviewFrame(it) },
    update = { it.show(views) },
    modifier = Modifier.requiredSize(size.width, size.height),
  )
}

/**
 * Il telaio dell'anteprima: applica le `RemoteViews` come farebbe l'host del launcher, ferma i tocchi (un'anteprima non
 * apre niente) e nasconde l'albero a TalkBack (la descrizione è del contenitore Compose).
 *
 * R4 · Le applica in sottofondo ([PreviewWork]), come fa `AsyncLayoutInflater`: `RemoteViews.apply` gonfia e regola le
 * viste su un genitore staccato, e sul filo principale resta l'aggancio. (Il gonfiaggio a metà dei launcher,
 * `RemoteViews.applyAsync`, non è un'API pubblica.) Se in sottofondo le viste non si applicano (un'azione che vuole il
 * filo principale, come un adattatore di lista col suo `Intent`), si riprova sul principale, come prima di R4.
 */
@SuppressLint("ViewConstructor")
internal class PreviewFrame(context: Context) : FrameLayout(context) {
  private var shown: RemoteViews? = null
  private val main = Handler(Looper.getMainLooper())

  init {
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
  }

  /**
   * Mostra [views]; le stesse `RemoteViews` non si riapplicano. Le viste di prima restano finché arrivano le nuove.
   * RemoteViews che non si applicano lasciano il telaio vuoto.
   */
  fun show(views: RemoteViews) {
    if (views === shown) return
    shown = views
    PreviewInflation.execute {
      // Un genitore staccato, solo per le LayoutParams: il telaio vero si tocca dal filo principale.
      val inflated = runCatching { views.apply(context, FrameLayout(context)) }.getOrNull()
      main.post {
        if (shown !== views) return@post
        removeAllViews()
        (inflated ?: runCatching { views.apply(context, this) }.getOrNull())?.let { put(it) }
      }
    }
  }

  /**
   * Aggancia [view] e, se il telaio ha già la sua misura, la dispone subito a quella misura: le viste arrivano fra due
   * fotogrammi, e chi guarda il telaio (TalkBack, una prova) le trova già disposte, come quando si gonfiavano dentro
   * `update`. È la stessa disposizione che farebbe il passaggio dopo.
   */
  private fun put(view: View) {
    addView(view)
    if (width > 0 && height > 0) {
      measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
      )
      layout(left, top, right, bottom)
    }
  }

  override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = true

  @SuppressLint("ClickableViewAccessibility")
  override fun onTouchEvent(event: MotionEvent?): Boolean = false
}
