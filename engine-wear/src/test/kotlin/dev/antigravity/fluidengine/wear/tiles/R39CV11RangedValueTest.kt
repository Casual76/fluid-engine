package dev.antigravity.fluidengine.wear.tiles

import android.app.PendingIntent
import android.content.Intent
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R39CV11RangedValueTest {
  private val app = RuntimeEnvironment.getApplication()
  private val status = FluidWearStatus("oggi", "Lezione", "Pausa", updatedAtMillis = 10, staleAfterMillis = 20)

  @Test fun traDueLezioniTieneTipoTestoETocco() {
    val tap = PendingIntent.getActivity(app, 1, Intent("orario"), PendingIntent.FLAG_IMMUTABLE)
    val data = FluidComplications.dataFor(ComplicationType.RANGED_VALUE, status, 19, tapAction = tap)
    assertTrue(data is RangedValueComplicationData)
    assertEquals(0f, (data as RangedValueComplicationData).value, 0f)
    assertEquals("Pausa", data.text!!.getTextAt(app.resources, Instant.EPOCH).toString())
    assertEquals(tap, data.tapAction)
  }

  @Test fun allaScadenzaNonLeggeIlVecchioValoreAncheSenzaAzione() {
    val data = FluidComplications.dataFor(ComplicationType.RANGED_VALUE, status, 20)
    assertTrue(data is RangedValueComplicationData)
    assertEquals(0f, (data as RangedValueComplicationData).value, 0f)
    assertEquals("—", data.text!!.getTextAt(app.resources, Instant.EPOCH).toString())
  }
}
