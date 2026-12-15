package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class R39P98FingerprintTest {
  @Test fun vettoriFissiAncheConFinestreSovrapposteECanaleGiaAperto() {
    val file = File.createTempFile("p98-", ".audio")
    try {
      for ((size, hash) in listOf(
        0 to "af5570f5a1810b7af78caf4bc70a660f0df51e42baf91d4de5b2328de0e83dfc",
        3 to "9800497a031ff2bc9a3b92b8cdb14457c20476b5c3018fdea52ffc966c48bc9a",
        1_048_577 to "0574dc228ba78132a903afff8b019f59fbf23fd5cf85d11aee28df0b2c28be13",
        2_097_191 to "6285c176f87eb855574e9e50c050b27ac7289a65b9546e19c626f5371e240446",
      )) {
        file.writeBytes(ByteArray(size) { (it % 251).toByte() })
        file.inputStream().channel.use { channel ->
          channel.position(2)
          assertEquals(hash, audioFingerprint(channel))
          assertEquals(2L, channel.position())
        }
      }
    } finally { file.delete() }
  }
}
