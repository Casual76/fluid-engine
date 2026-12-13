@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

package dev.antigravity.fluidengine.ui.fluid

import android.view.KeyEvent
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.view.NestedScrollingChild3
import androidx.core.view.NestedScrollingChildHelper
import androidx.core.view.ViewCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

// La vista chiusa di FluidWebContent: le impostazioni che chiudono JS, rete, storage e navigazione, il client
// che consegna ogni richiesta all'app, i tocchi e la misura dell'altezza. Finche' il documento e' aperto la
// vista e' di chi la monta (il composable in FluidWebContent.kt); con release() passa a WebViewClosing
// (FluidWebPlatform.kt), che ne spegne il renderer e la distrugge. Il profilo lo riceve da ClosedProfiles.

/** Nessun riferimento alla vista esce dall'implementazione: impostazioni non sovrascrivibili dall'app. */
// ViewConstructor chiede i costruttori (Context[, AttributeSet]) che servono a chi gonfia la vista da XML o la
// mostra nell'editor dei layout. Questa classe e' interna al modulo e la crea solo la factory di FluidWebContent, con
// `darkening` che decide il tema del Context prima che WebView lo legga: quei costruttori non avrebbero chiamanti.
@SuppressLint("ViewConstructor")
internal open class ClosedWebView(context: Context, darkening: Boolean) : WebView(ContextThemeWrapper(context,
  if (darkening) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)),
  NestedScrollingChild3 {
  var released = false
    private set
  var internalScroll = false

  /**
   * R38 · E-139 (revisione C2) · Il contenuto di un visore sigillato (`FluidViewerPolicy.sealed`): la vista non apre il menu
   * della selezione (l'`ActionMode` di Copia, Condividi, Seleziona tutto: `startActionMode` dà null) e scarta le
   * scorciatoie di copia e taglio della tastiera (Ctrl/Meta + C, X, Insert; i tasti Copia e Taglia), qualunque cosa dica il
   * CSS della pagina. JavaScript è già spento. Lo scrive `FluidWebContent` dalla regola della composizione.
   */
  var sealed = false

  override fun startActionMode(callback: android.view.ActionMode.Callback?): android.view.ActionMode? =
    if (sealed) null else super.startActionMode(callback)

  override fun startActionMode(callback: android.view.ActionMode.Callback?, type: Int): android.view.ActionMode? =
    if (sealed) null else super.startActionMode(callback, type)

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    if (sealed && fluidSealedWebKey(event.keyCode, event.isCtrlPressed || event.isMetaPressed)) return true
    return super.dispatchKeyEvent(event)
  }

  private var profileName: String? = null
  private var reportHeight: (Int) -> Unit = {}
  private var lastHeight = 0
  private var reportLink: (FluidWebLink) -> Unit = {}
  private var reportLongLink: (FluidWebLink) -> Unit = {}
  private var touchX = 0f
  private var touchY = 0f
  private var lastTouchRawY = 0f
  private var downViewTopY = 0f
  private var nestedScrollShiftY = 0f
  private var moved = false
  private var pinching = false
  private var parentScrolledInGesture = false
  private var webScrolledInGesture = false
  private var pendingHeight = false
  private var darkAppearance: Boolean? = null
  private val main = Handler(Looper.getMainLooper())
  private var childHelper: NestedScrollingChildHelper? = null
  private val scrollConsumed = IntArray(2)
  private val scrollOffset = IntArray(2)
  private val postConsumed = IntArray(2)
  private val postOffset = IntArray(2)
  private var velocityTracker: VelocityTracker? = null

  init {
    isNestedScrollingEnabled = true
  }

  private fun nestedHelper(): NestedScrollingChildHelper =
    childHelper ?: NestedScrollingChildHelper(this).also { childHelper = it }

  override fun setNestedScrollingEnabled(enabled: Boolean) {
    nestedHelper().isNestedScrollingEnabled = enabled
  }

  override fun isNestedScrollingEnabled(): Boolean = nestedHelper().isNestedScrollingEnabled

  override fun startNestedScroll(axes: Int): Boolean = nestedHelper().startNestedScroll(axes)

  override fun startNestedScroll(axes: Int, type: Int): Boolean = nestedHelper().startNestedScroll(axes, type)

  override fun stopNestedScroll() = nestedHelper().stopNestedScroll()

  override fun stopNestedScroll(type: Int) = nestedHelper().stopNestedScroll(type)

  override fun hasNestedScrollingParent(): Boolean = nestedHelper().hasNestedScrollingParent()

  override fun hasNestedScrollingParent(type: Int): Boolean = nestedHelper().hasNestedScrollingParent(type)

  override fun dispatchNestedScroll(
    dxConsumed: Int,
    dyConsumed: Int,
    dxUnconsumed: Int,
    dyUnconsumed: Int,
    offsetInWindow: IntArray?,
  ): Boolean = nestedHelper().dispatchNestedScroll(dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed, offsetInWindow)

  override fun dispatchNestedScroll(
    dxConsumed: Int,
    dyConsumed: Int,
    dxUnconsumed: Int,
    dyUnconsumed: Int,
    offsetInWindow: IntArray?,
    type: Int,
  ): Boolean = nestedHelper().dispatchNestedScroll(dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed, offsetInWindow, type)

  override fun dispatchNestedScroll(
    dxConsumed: Int,
    dyConsumed: Int,
    dxUnconsumed: Int,
    dyUnconsumed: Int,
    offsetInWindow: IntArray?,
    type: Int,
    consumed: IntArray,
  ) = nestedHelper().dispatchNestedScroll(dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed, offsetInWindow, type, consumed)

  override fun dispatchNestedPreScroll(
    dx: Int,
    dy: Int,
    consumed: IntArray?,
    offsetInWindow: IntArray?,
  ): Boolean = nestedHelper().dispatchNestedPreScroll(dx, dy, consumed, offsetInWindow)

  override fun dispatchNestedPreScroll(
    dx: Int,
    dy: Int,
    consumed: IntArray?,
    offsetInWindow: IntArray?,
    type: Int,
  ): Boolean = nestedHelper().dispatchNestedPreScroll(dx, dy, consumed, offsetInWindow, type)

  override fun dispatchNestedFling(velocityX: Float, velocityY: Float, consumed: Boolean): Boolean =
    nestedHelper().dispatchNestedFling(velocityX, velocityY, consumed)

  override fun dispatchNestedPreFling(velocityX: Float, velocityY: Float): Boolean =
    nestedHelper().dispatchNestedPreFling(velocityX, velocityY)

  @androidx.annotation.OptIn(markerClass = [WebSettingsCompat.ExperimentalSpeculativeLoading::class])
  fun configure(
    html: ByteArray,
    request: (FluidWebRequest) -> FluidWebResponse,
    link: (FluidWebLink) -> Unit,
    longLink: (FluidWebLink) -> Unit,
    onPaint: () -> Unit,
    onFailure: (FluidWebFailure) -> Unit,
    onHeight: (Int) -> Unit,
  ) {
    // Fallisce chiuso prima di ogni altra cosa: senza profili isolati non nasce una vista meno isolata.
    profileName = ClosedProfiles.isolate(this)
    reportHeight = onHeight
    reportLink = link
    reportLongLink = longLink
    alpha = 0f
    isSaveEnabled = false
    importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    settings.apply {
      javaScriptEnabled = false
      javaScriptCanOpenWindowsAutomatically = false
      allowFileAccess = false
      allowContentAccess = false
      allowFileAccessFromFileURLs = false
      allowUniversalAccessFromFileURLs = false
      domStorageEnabled = false
      databaseEnabled = false
      saveFormData = false
      savePassword = false
      setGeolocationEnabled(false)
      setSupportMultipleWindows(false)
      mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
      safeBrowsingEnabled = false
      blockNetworkLoads = true
      cacheMode = WebSettings.LOAD_NO_CACHE
      userAgentString = FluidWebContentDefaults.UserAgent
      mediaPlaybackRequiresUserGesture = true
      useWideViewPort = true
      loadWithOverviewMode = true
      displayZoomControls = false
    }
    // Di serie e' gia' spento: lo si dichiara, cosi' un provider che cambiasse il valore non apre
    // precaricamenti e prerender decisi dal documento.
    if (WebViewFeature.isFeatureSupported(WebViewFeature.SPECULATIVE_LOADING)) {
      WebSettingsCompat.setSpeculativeLoadingStatus(settings, WebSettingsCompat.SPECULATIVE_LOADING_DISABLED)
    }
    setNetworkAvailable(false)
    removeJavascriptInterface("searchBoxJavaBridge_")
    removeJavascriptInterface("accessibility")
    removeJavascriptInterface("accessibilityTraversal")
    setDownloadListener { _, _, _, _, _ -> }
    webChromeClient = object : WebChromeClient() {
      override fun onPermissionRequest(request: PermissionRequest) = request.deny()
      override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) =
        callback.invoke(origin, false, false)
      override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
        callback.onReceiveValue(null)
        return true
      }
    }
    val root = "https://${UUID.randomUUID()}.invalid/document"
    val rootServed = AtomicBoolean(false)
    webViewClient = object : WebViewClient() {
      override fun shouldInterceptRequest(view: WebView, resource: WebResourceRequest): WebResourceResponse {
        if (resource.isForMainFrame && resource.url.toString() == root && rootServed.compareAndSet(false, true)) {
          return response("text/html", "UTF-8", ByteArrayInputStream(html))
        }
        if (resource.isForMainFrame) return blocked()
        return try {
          when (val result = request(FluidWebRequest(resource.url, resource.method, resource.isForMainFrame))) {
            FluidWebResponse.Block -> blocked()
            is FluidWebResponse.Serve -> response(result.mimeType, result.encoding, result.body())
          }
        } catch (_: Exception) { blocked() }
      }
      override fun shouldOverrideUrlLoading(view: WebView, resource: WebResourceRequest): Boolean {
        if (resource.isForMainFrame && resource.hasGesture()) {
          requestLink(resource.url.toString(), reportLink)
        }
        return true
      }
      override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = true
      override fun onPageCommitVisible(view: WebView, url: String) {
        if (url != root || released) return
        postVisualStateCallback(0, object : VisualStateCallback() {
          override fun onComplete(requestId: Long) {
            if (!released) { alpha = 1f; onPaint(); invalidate() }
          }
        })
      }
      override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        // Arriva solo a un documento ancora aperto: il renderer e' morto da se' (un crash, o il sistema a
        // corto di memoria). Chi chiude un documento passa prima da release(), che cambia client: la morte
        // chiesta dal contenitore va a WebViewClosing, mai qui.
        onFailure(FluidWebFailure.RendererGone)
        release(rendererGone = true)
        return true
      }
    }
    setOnLongClickListener {
      if (moved) return@setOnLongClickListener true
      moved = true
      requestLink(null, reportLongLink)
      true // Nessun menu di piattaforma puo' aprire la destinazione autonomamente.
    }
    loadUrl(root)
  }

  fun updateAppearance(zoom: Int, darkening: Boolean, pinch: Boolean) {
    if (settings.textZoom != zoom) settings.textZoom = zoom
    settings.setSupportZoom(pinch)
    settings.builtInZoomControls = pinch
    if (darkAppearance != darkening) {
      darkAppearance = darkening
      // Il tema Compose puo' essere diverso da quello XML dell'Activity: WebView legge isLightTheme
      // dal proprio Context. Si aggiorna la configurazione senza ricaricare HTML o risorse.
      (context as ContextThemeWrapper).setTheme(if (darkening) android.R.style.Theme_Material_NoActionBar
        else android.R.style.Theme_Material_Light_NoActionBar)
      val config = Configuration(resources.configuration)
      config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
        if (darkening) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
      super.onConfigurationChanged(config)
    }
    if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
      WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, darkening)
    } else if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
      WebSettingsCompat.setForceDark(settings, if (darkening) WebSettingsCompat.FORCE_DARK_ON else WebSettingsCompat.FORCE_DARK_OFF)
    }
  }

  private fun requestLink(fallback: String?, action: (FluidWebLink) -> Unit) {
    val handler = Handler(Looper.getMainLooper()) { message ->
      if (!released) {
        val url = message.data.getString("url").takeUnless { it.isNullOrBlank() } ?: fallback
        if (!url.isNullOrBlank()) action(FluidWebLink(url, message.data.getString("title")?.takeIf { it.isNotBlank() }))
      }
      true
    }
    requestFocusNodeHref(handler.obtainMessage())
  }

  // ClickableViewAccessibility vuole che la logica di un clic riconosciuto in onTouchEvent stia in performClick.
  // Qui non si riconosce nessun clic: il metodo gestisce il nested scroll verso Compose (M-34) e passa l'evento
  // a WebView, che gestisce da se' i tocchi e le azioni di accessibilita' sui nodi della pagina. I link arrivano
  // all'app da shouldOverrideUrlLoading, non da qui.
  //
  // M-34 (R36) · Quando il genitore ha preso una parte del gesto, la WebView riceve **ogni** evento successivo dello
  // stesso gesto (MOVE anche senza delta, UP, CANCEL) spostato dello stesso scarto ([gestureShiftY]): tornare alle
  // coordinate grezze a meta' gesto la farebbe saltare indietro di quanto ha scorso il genitore.
  // Il delta del dito si misura sullo schermo (rawY), non nelle coordinate della vista: la lista di Compose sposta la
  // vista solo al layout che segue la consegna (offsetInWindow resta zero), e nelle coordinate locali l'evento dopo
  // vedeva il dito fermo e cedeva al genitore un passo si' e uno no: la lista seguiva il dito a meta' velocita'.
  @SuppressLint("ClickableViewAccessibility")
  override fun onTouchEvent(event: MotionEvent): Boolean {
    if (released) return false
    if (internalScroll) {
      val vEvent = MotionEvent.obtain(event)
      try {
        vEvent.setLocation(event.rawX, event.rawY)
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
          velocityTracker?.clear() ?: run { velocityTracker = VelocityTracker.obtain() }
        }
        velocityTracker?.addMovement(vEvent)
      } finally {
        vEvent.recycle()
      }
    }
    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        touchX = event.x
        touchY = event.y
        lastTouchRawY = event.rawY
        downViewTopY = event.rawY - event.y
        nestedScrollShiftY = 0f
        moved = false
        pinching = false
        parentScrolledInGesture = false
        webScrolledInGesture = false
        if (internalScroll) {
          val nestedStarted = startNestedScroll(ViewCompat.SCROLL_AXIS_VERTICAL, ViewCompat.TYPE_TOUCH)
          // Con un genitore nested-scroll (AndroidViewHolder -> LazyColumn di FluidScreen), la WebView tiene
          // il flusso dei tocchi e cede prima al genitore tramite dispatchNestedPreScroll / dispatchNestedScroll
          // (M-34), cosi' FluidLargeTitle si compatta e l'intestazione scorre via prima dello scorrimento interno.
          parent?.requestDisallowInterceptTouchEvent(
            nestedStarted || canScrollVertically(1) || canScrollVertically(-1),
          )
        } else {
          parent?.requestDisallowInterceptTouchEvent(false)
        }
      }
      MotionEvent.ACTION_POINTER_DOWN -> {
        pinching = true
        moved = true
        stopNestedScroll(ViewCompat.TYPE_TOUCH)
        parent?.requestDisallowInterceptTouchEvent(true)
      }
      MotionEvent.ACTION_MOVE -> {
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        val dxFromDown = event.x - touchX
        val dyFromDown = event.y - touchY
        if (abs(dxFromDown) > slop || abs(dyFromDown) > slop) {
          moved = true
          cancelLongPress()
        }
        if (pinching) {
          parent?.requestDisallowInterceptTouchEvent(true)
        } else if (!internalScroll) {
          parent?.requestDisallowInterceptTouchEvent(false)
        } else if (hasNestedScrollingParent(ViewCompat.TYPE_TOUCH)) {
          if (!parentScrolledInGesture && !webScrolledInGesture &&
            abs(dxFromDown) > slop && abs(dxFromDown) > abs(dyFromDown) &&
            !canScrollHorizontally(if (dxFromDown < 0f) 1 else -1)
          ) {
            stopNestedScroll(ViewCompat.TYPE_TOUCH)
            parent?.requestDisallowInterceptTouchEvent(false)
            return deliverShifted(event, gestureShiftY(event))
          }
          val dy = (lastTouchRawY - event.rawY).roundToInt()
          if (dy != 0) {
            scrollConsumed[0] = 0
            scrollConsumed[1] = 0
            scrollOffset[0] = 0
            scrollOffset[1] = 0
            dispatchNestedPreScroll(0, dy, scrollConsumed, scrollOffset, ViewCompat.TYPE_TOUCH)
            var remainingDy = dy - scrollConsumed[1]
            var parentConsumedY = scrollConsumed[1]

            val step = fluidWebNestedScrollStep(
              remainingDy = remainingDy,
              canScrollDown = canScrollVertically(1),
              canScrollUp = canScrollVertically(-1),
              webScrollY = scrollY,
            )
            if (step.dispatchPostUnconsumedY != 0) {
              postConsumed[0] = 0
              postConsumed[1] = 0
              postOffset[0] = 0
              postOffset[1] = 0
              // M-34 (R36) · In discesa il genitore (la lista) scorre per primo; ma se la lista e' gia' in fondo, il
              // bordo elastico di FluidScreen non deve inghiottire il resto finche' la pagina web ha ancora strada:
              // lo dice qui, solo per la durata di questa consegna (sincrona).
              val claimsForward = fluidWebClaimsForward(step.dispatchPostUnconsumedY, canScrollVertically(1))
              if (claimsForward) nestedForwardClaim(true)
              try {
                dispatchNestedScroll(
                  0,
                  step.webConsumedBeforePostY,
                  0,
                  step.dispatchPostUnconsumedY,
                  postOffset,
                  ViewCompat.TYPE_TOUCH,
                  postConsumed,
                )
              } finally {
                if (claimsForward) nestedForwardClaim(false)
              }
              parentConsumedY += postConsumed[1]
              remainingDy -= postConsumed[1]
            }

            lastTouchRawY = event.rawY
            nestedScrollShiftY += parentConsumedY
            if (parentConsumedY != 0) {
              parentScrolledInGesture = true
              moved = true
              cancelLongPress()
            }
            if (remainingDy != 0 && canScrollVertically(if (remainingDy > 0) 1 else -1)) {
              webScrolledInGesture = true
            }
            return deliverShifted(event, gestureShiftY(event))
          }
        } else {
          parent?.requestDisallowInterceptTouchEvent(
            internalScroll && canScrollVertically(if (event.y < touchY) 1 else -1),
          )
        }
      }
      MotionEvent.ACTION_UP -> {
        val hadNested = internalScroll && hasNestedScrollingParent(ViewCompat.TYPE_TOUCH)
        val tracker = velocityTracker
        velocityTracker = null
        try {
          if (hadNested) {
            val parentOwnsFling = fluidWebParentOwnsFling(
              velocityY = if (tracker != null) {
                tracker.computeCurrentVelocity(1000, ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat())
                -tracker.yVelocity
              } else {
                0f
              },
              parentScrolledInGesture = parentScrolledInGesture,
              webScrolledInGesture = webScrolledInGesture,
              webScrollY = scrollY,
            )
            if (tracker != null && (parentScrolledInGesture || webScrolledInGesture)) {
              val velocityY = -tracker.yVelocity
              val minFling = ViewConfiguration.get(context).scaledMinimumFlingVelocity.toFloat()
              if (abs(velocityY) >= minFling) {
                if (!dispatchNestedPreFling(0f, velocityY)) {
                  dispatchNestedFling(0f, velocityY, !parentOwnsFling)
                }
              } else if (parentOwnsFling) {
                if (!dispatchNestedPreFling(0f, 0f)) {
                  dispatchNestedFling(0f, 0f, false)
                }
              }
            }
            stopNestedScroll(ViewCompat.TYPE_TOUCH)
            if (parentScrolledInGesture && !webScrolledInGesture) {
              // Il gesto era tutto del genitore: la WebView lo chiude senza clic, nelle stesse coordinate spostate.
              return deliverShifted(event, gestureShiftY(event), overrideAction = MotionEvent.ACTION_CANCEL)
            }
          }
        } finally {
          tracker?.recycle()
        }
      }
      MotionEvent.ACTION_CANCEL -> {
        stopNestedScroll(ViewCompat.TYPE_TOUCH)
        velocityTracker?.recycle()
        velocityTracker = null
      }
      // Chromium aggiorna l'ancora focalizzata al rilascio. Cancellare ACTION_UP quando non c'e' stato
      // solo scroll del genitore impedirebbe sia requestFocusNodeHref sia shouldOverrideUrlLoading.
    }
    return deliverShifted(event, gestureShiftY(event))
  }

  /**
   * M-34 (R36) · Lo scarto verticale con cui la WebView vede [event]: quanto il genitore ha preso nel gesto
   * ([nestedScrollShiftY]) e, dopo che il genitore ha scorso, quanto la vista stessa si e' spostata sullo schermo dal DOWN
   * (letto dall'evento: `rawY - y` e' la sua cima). Chi sposta la vista con lo scorrimento (la lista, dopo il layout) la
   * porta dietro al dito: quello spostamento e' gia' nelle coordinate locali e non va contato due volte. Cosi' la pagina
   * vede il dito dove l'ha posato finche' scorre il genitore, comunque e quando la vista si muova. Senza scorrimento del
   * genitore lo scarto e' zero e l'evento passa com'e'.
   */
  private fun gestureShiftY(event: MotionEvent): Float =
    nestedScrollShiftY + if (parentScrolledInGesture) (event.rawY - event.y) - downViewTopY else 0f

  /**
   * M-34 (R36) · Consegna [event] a WebView spostato di [shiftY] in verticale (lo scarto accumulato dal genitore nel
   * gesto), con [overrideAction] se serve chiuderlo come `ACTION_CANCEL`. Senza scarto e senza azione diversa l'evento
   * passa com'e'.
   */
  private fun deliverShifted(event: MotionEvent, shiftY: Float, overrideAction: Int? = null): Boolean {
    if (shiftY == 0f && overrideAction == null) return deliverToWeb(event)
    val adjusted = MotionEvent.obtain(event)
    try {
      if (overrideAction != null) adjusted.action = overrideAction
      if (shiftY != 0f) adjusted.offsetLocation(0f, shiftY)
      return deliverToWeb(adjusted)
    } finally {
      adjusted.recycle()
    }
  }

  /** Il passaggio dell'evento a WebView: un punto solo, che le prove possono osservare. */
  internal open fun deliverToWeb(event: MotionEvent): Boolean = super.onTouchEvent(event)

  /**
   * M-34 (R36) · Chi ascolta la rivendicazione della pagina web durante il post-scroll in discesa (in produzione il
   * bordo elastico di `FluidScreen`, vedi [FluidEdgeOverscrollState.nestedChildClaimsForward]).
   */
  var nestedForwardClaim: (Boolean) -> Unit = {}

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    val measured = floor(contentHeight.toDouble() * scale.toDouble()).coerceIn(0.0, Int.MAX_VALUE.toDouble()).toInt()
    // contentHeight include almeno la viewport, arrotondata a pixel CSS. Riconvertirla con
    // ceil fa crescere la viewport di un pixel a ogni draw. Ignora il solo errore di un pixel CSS.
    val rounding = ceil(scale.toDouble()).toInt().coerceAtLeast(1)
    if (measured > 0 && (lastHeight == 0 || kotlin.math.abs(measured - lastHeight) > rounding) && !pendingHeight) {
      pendingHeight = true
      main.post {
        pendingHeight = false
        if (!released) { lastHeight = measured; reportHeight(measured) }
      }
    }
  }

  /** Chiude la vista: da qui in poi non riporta piu' nulla, e [WebViewClosing] ne spegne il renderer.
   *
   * [rendererGone] e' vero quando il renderer e' gia' morto da se': non c'e' piu' nulla da terminare, e il
   * profilo non verra' piu' riusato.
   */
  fun release(rendererGone: Boolean = false) {
    if (released) return
    released = true
    stopNestedScroll(ViewCompat.TYPE_TOUCH)
    velocityTracker?.recycle()
    velocityTracker = null
    nestedForwardClaim = {}
    main.removeCallbacksAndMessages(null)
    reportHeight = {}
    reportLink = {}
    reportLongLink = {}
    // Senza fuoco nella catena removeView non chiede il fuoco alla radice: vedi ReleaseViewFocusElement.
    if (hasFocus()) parent?.clearChildFocus(this)
    (parent as? ViewGroup)?.removeView(this)
    stopLoading()
    webChromeClient = null
    setOnLongClickListener(null)
    val profile = profileName
    profileName = null
    WebViewClosing(this, profile, rendererGone).start()
  }
}

internal data class FluidWebNestedScrollStep(
  val webConsumedBeforePostY: Int,
  val dispatchPostUnconsumedY: Int,
)

/**
 * M-34 · Ripartizione verticale dello scorrimento interno di [ClosedWebView] rispetto al genitore Compose:
 * - verso il basso (`remainingDy > 0`): cede prima al genitore (es. `LazyColumn` di `FluidScreen`), cosi'
 *   `FluidLargeTitle` si compatta e l'intestazione scorre via prima che la WebView scorra il proprio documento;
 * - verso l'alto (`remainingDy < 0`): consuma prima lo `scrollY` interno della WebView e cede il residuo al
 *   genitore appena la WebView torna in cima (`scrollY == 0`).
 */
internal fun fluidWebNestedScrollStep(
  remainingDy: Int,
  canScrollDown: Boolean,
  canScrollUp: Boolean,
  webScrollY: Int,
): FluidWebNestedScrollStep = when {
  remainingDy > 0 -> FluidWebNestedScrollStep(
    webConsumedBeforePostY = 0,
    dispatchPostUnconsumedY = remainingDy,
  )
  remainingDy < 0 -> {
    val upRoom = if (canScrollUp) webScrollY.coerceAtLeast(0) else 0
    val webConsumed = if (upRoom <= 0) 0 else maxOf(remainingDy, -upRoom)
    FluidWebNestedScrollStep(
      webConsumedBeforePostY = webConsumed,
      dispatchPostUnconsumedY = remainingDy - webConsumed,
    )
  }
  else -> FluidWebNestedScrollStep(webConsumedBeforePostY = 0, dispatchPostUnconsumedY = 0)
}

/**
 * M-34 (R36) · Vero quando la pagina web **rivendica** il resto di un post-scroll in discesa ([postDy] > 0, il dito sale)
 * perche' ha ancora documento sotto ([canScrollDown]): allora il bordo elastico del contenitore non lo prende, la lista
 * scorre quanto puo' e il resto torna alla WebView. In salita mai: li' la WebView ha gia' preso il suo `scrollY`. Pura.
 */
internal fun fluidWebClaimsForward(postDy: Int, canScrollDown: Boolean): Boolean = postDy > 0 && canScrollDown

internal fun fluidWebParentOwnsFling(
  velocityY: Float,
  parentScrolledInGesture: Boolean,
  webScrolledInGesture: Boolean,
  webScrollY: Int,
): Boolean = when {
  parentScrolledInGesture && !webScrolledInGesture -> true
  velocityY < 0f && webScrollY <= 0 -> true
  else -> false
}

internal fun response(mime: String, encoding: String?, stream: InputStream): WebResourceResponse =
  try {
    WebResourceResponse(mime, encoding, 200, "OK", mapOf(
      "Cache-Control" to "no-store", "Referrer-Policy" to "no-referrer",
      "Content-Security-Policy" to FluidWebContentDefaults.Csp,
      "X-Content-Type-Options" to "nosniff",
      // Spegne la risoluzione anticipata dei nomi delle ancore; un <meta> successivo non la riaccende.
      "X-DNS-Prefetch-Control" to "off",
    ), stream)
  } catch (failure: Exception) {
    stream.close()
    throw failure
  }

internal fun blocked(): WebResourceResponse = WebResourceResponse("text/plain", "UTF-8", 403, "Blocked",
  mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(byteArrayOf()))

/** R38 · E-139 · I tasti che copiano o tagliano dal contenuto: scartati nella WebView sigillata. Pura. */
internal fun fluidSealedWebKey(keyCode: Int, modifier: Boolean): Boolean = when (keyCode) {
  KeyEvent.KEYCODE_COPY, KeyEvent.KEYCODE_CUT -> true
  KeyEvent.KEYCODE_C, KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_INSERT -> modifier
  else -> false
}
