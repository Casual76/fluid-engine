package dev.antigravity.fluidengine.audio

import android.media.MediaCodec
import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowMediaCodec

@Implements(MediaCodec::class)
class LostEndCodec : ShadowMediaCodec() {
  @Implementation
  override fun native_dequeueOutputBuffer(info: MediaCodec.BufferInfo, timeoutUs: Long): Int {
    val index = super.native_dequeueOutputBuffer(info, 0)
    if (index >= 0) info.flags = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv()
    return index
  }
}

@Implements(MediaCodec::class)
class NoInputCodec : ShadowMediaCodec() {
  private var tries = 0

  @Implementation
  override fun native_dequeueInputBuffer(timeoutUs: Long): Int {
    check(++tries < 500) { "attesa senza limite" }
    return MediaCodec.INFO_TRY_AGAIN_LATER
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R39P99AacTest {
  @get:Rule val folder = TemporaryFolder()

  @Test @Config(shadows = [LostEndCodec::class])
  fun fineMaiRestituitaNonValeComeSuccesso() {
    val file = File(folder.root, "fine.m4a")
    val writer = FluidAacWriter(file, 16000, 48000)
    try {
      writer.write(ShortArray(2048), 2048)
      assertThrows(IOException::class.java) { writer.finish() }
    } finally { writer.abandon() }
    assertFalse(file.exists())
  }

  @Test @Config(shadows = [NoInputCodec::class])
  fun codificatoreCheNonAccettaCampioni() {
    val file = File(folder.root, "ingresso.m4a")
    val writer = FluidAacWriter(file, 16000, 48000)
    try {
      assertThrows(IOException::class.java) { writer.write(ShortArray(1), 1) }
    } finally { writer.abandon() }
    assertFalse(file.exists())
  }

  @Test fun ilVuotoNonProduceUnM4a() {
    val file = File(folder.root, "vuoto.m4a")
    val writer = FluidAacWriter(file, 16000, 48000)
    assertThrows(IOException::class.java) { writer.finish() }
    assertFalse(file.exists())
  }

  @Test fun laFineNormaleChiudeIlContenitore() {
    val file = File(folder.root, "ok.m4a")
    val writer = FluidAacWriter(file, 16000, 48000)
    writer.write(ShortArray(2048), 2048)
    writer.finish()
    assertTrue(file.length() > 0)
  }

  @Test fun preparatoreDisponibile() {
    val writer = FluidAacWriter::class.java
    assertNotNull(writer.getConstructor(File::class.java, Int::class.java, Int::class.java))
    assertNotNull(writer.getMethod("write", ShortArray::class.java, Int::class.java))
    assertNotNull(writer.getMethod("finish"))
    assertNotNull(writer.getMethod("abandon"))
    assertTrue(FluidTranscriptionAudio::class.java.methods.any { it.name == "prepareLong" })
  }
}
