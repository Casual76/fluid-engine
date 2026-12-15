package dev.antigravity.fluidengine.wear.tiles

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.MonochromaticImageComplicationData
import androidx.wear.watchface.complications.data.NoDataComplicationData
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.SmallImageComplicationData
import androidx.wear.watchface.complications.data.SmallImageType
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R39FW20IconTest {
  private val app = RuntimeEnvironment.getApplication()
  private val icon = Icon.createWithResource(app, android.R.drawable.ic_menu_today)
  private val status = FluidWearStatus("meteo", "Oggi", "9°", updatedAtMillis = 1)
  private val tap = PendingIntent.getActivity(app, 2, Intent("meteo"), PendingIntent.FLAG_IMMUTABLE)

  private fun data(type: ComplicationType) = FluidComplications.dataFor(type, status, 1, tapAction = tap, icon = icon)

  @Test fun ilServizioPuoScegliereUnaIconaPerChiave() {
    val method = FluidStatusComplicationService::class.java.getDeclaredMethod("iconFor", String::class.java)
    assertEquals(Icon::class.java, method.returnType)
    val service = object : FluidStatusComplicationService("meteo") {
      override fun iconFor(key: String) = if (key == "meteo") icon else null
    }
    for (type in FluidComplications.SupportedTypesWithIcon) assertEquals(type, service.getPreviewData(type)?.type)
    val plain = object : FluidStatusComplicationService("altra") {}
    assertNull(plain.getPreviewData(ComplicationType.MONOCHROMATIC_IMAGE))
  }

  @Test fun testoBreveEIntervalloAncheInPausa() {
    val short = data(ComplicationType.SHORT_TEXT) as ShortTextComplicationData
    val ranged = data(ComplicationType.RANGED_VALUE) as RangedValueComplicationData
    assertEquals(icon, short.monochromaticImage?.image)
    assertEquals(icon, ranged.monochromaticImage?.image)
    assertEquals(0f, ranged.value, 0f)
    assertEquals(tap, ranged.tapAction)
  }

  @Test fun immagineSolaConToccoESenzaIcona() {
    val mono = data(ComplicationType.MONOCHROMATIC_IMAGE) as MonochromaticImageComplicationData
    val small = data(ComplicationType.SMALL_IMAGE) as SmallImageComplicationData
    assertEquals(icon, mono.monochromaticImage.image)
    assertEquals(icon, small.smallImage.image)
    assertEquals(SmallImageType.ICON, small.smallImage.type)
    for (image in listOf(mono, small)) {
      assertEquals(tap, image.tapAction)
      assertTrue(FluidComplications.dataFor(image.type, status, 1) is NoDataComplicationData)
    }
  }

  @Test fun firmaPrecedenteDellaComplicazione() {
    FluidComplications::class.java.getMethod(
      "dataFor", ComplicationType::class.java, FluidWearStatus::class.java, Long::class.javaPrimitiveType,
      FluidTileColors::class.java, PendingIntent::class.java,
    )
  }
}
