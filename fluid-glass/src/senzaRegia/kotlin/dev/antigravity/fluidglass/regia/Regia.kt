package dev.antigravity.fluidglass.regia

import android.content.Intent
import androidx.compose.runtime.Composable
import dev.antigravity.fluidglass.contract.Regia
import dev.antigravity.fluidglass.contract.RegiaStart

/** Nella release non c'e' nessuna Regia: gli extra di lancio non fanno niente. */
val regia: Regia = object : Regia {
  override fun start(intent: Intent?): RegiaStart? = null
  @Composable override fun Overlay(start: RegiaStart) {}
}
