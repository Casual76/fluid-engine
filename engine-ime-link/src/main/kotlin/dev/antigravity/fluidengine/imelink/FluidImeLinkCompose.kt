package dev.antigravity.fluidengine.imelink

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession

/**
 * R38 · K-13 · Il collegamento di un campo Compose con la Fluid Keyboard, ricordato. Quando [look] o
 * [noPersonalizedLearning] cambiano a campo aperto, il campo riparte da sé (§ 3.4). Va con [FluidImeLinkHost] intorno
 * al campo e con `keyboardOptions = link.keyboardOptions(…)`.
 */
@Composable
fun rememberFluidImeLink(
  look: FluidKeyboardLook? = null,
  voice: FluidVoiceLink? = null,
  noPersonalizedLearning: Boolean = false,
): FluidImeLink {
  val context = LocalContext.current
  val link = remember(voice) { FluidImeLink(context, look, voice, noPersonalizedLearning) }
  SideEffect {
    link.look = look
    link.noPersonalizedLearning = noPersonalizedLearning
  }
  return link
}

/**
 * R38 · K-13 · La dettatura in sincronia lato app, ricordata. [listener] può cambiare a ogni composizione: vale
 * l'ultimo.
 */
@Composable
fun rememberFluidVoiceLink(listener: FluidVoiceLink.Listener): FluidVoiceLink {
  val context = LocalContext.current
  val current by rememberUpdatedState(listener)
  return remember {
    FluidVoiceLink(
      context,
      object : FluidVoiceLink.Listener {
        override fun onListen() = current.onListen()
        override fun onStop() = current.onStop()
        override fun onCancel() = current.onCancel()
        override fun onSettingsChanged(revision: Long) = current.onSettingsChanged(revision)
        override fun onCanvasChanged(canvas: FluidVoiceCanvas) = current.onCanvasChanged(canvas)
      },
    )
  }
}

/**
 * R38 · K-13 · Il contenitore dei campi collegati a [link]. Con Compose fa tutto il modulo (§ 2): completa
 * l'`EditorInfo` (i gettoni del contratto secondo il tipo di campo, `IME_FLAG_NO_PERSONALIZED_LEARNING`), riceve i
 * comandi della tastiera (`performPrivateCommand`) e li passa a [FluidImeLink.voice].
 *
 * Usa `InterceptPlatformTextInput`, che oggi è sperimentale: le app non lo usano direttamente, così se una versione di
 * Compose lo cambia lo assorbe il modulo. Vale per ogni campo di testo dentro [content]: di solito ce n'è uno.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun FluidImeLinkHost(link: FluidImeLink, content: @Composable () -> Unit) {
  val interceptor = remember(link) {
    object : PlatformTextInputInterceptor {
      override suspend fun interceptStartInputMethod(
        request: PlatformTextInputMethodRequest,
        nextHandler: PlatformTextInputSession,
      ): Nothing = interceptLinked(link, request, nextHandler)
    }
  }
  InterceptPlatformTextInput(interceptor = interceptor, content = content)
}

private suspend fun interceptLinked(
  link: FluidImeLink,
  request: PlatformTextInputMethodRequest,
  nextHandler: PlatformTextInputSession,
): Nothing {
  val view = nextHandler.view
  link.attachCompose(view)
  try {
    nextHandler.startInputMethod(
      object : PlatformTextInputMethodRequest {
        override fun createInputConnection(outAttributes: EditorInfo): InputConnection =
          link.onCreateInputConnection(outAttributes, request.createInputConnection(outAttributes), view)!!
      },
    )
  } finally {
    link.detachCompose(view)
  }
}
