package dev.antigravity.fluidengine.sample

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * R10-A3 · Il permesso delle notifiche nelle build della galleria. Sul Tab S9 la bench non dichiarava `POST_NOTIFICATIONS`:
 * la riga «Attiva le notifiche» delle scene di F8.19 chiedeva un permesso che l'APK non aveva, Android lo negava senza
 * mostrare niente, e le notifiche (le circolari, «Togli tutte», il canale «Riepilogo») non si potevano provare. La debug e
 * la bench lo dichiarano; Fluid Glass pubblicata (il manifesto principale) no: non manda notifiche.
 */
class R10a3ManifestTest {
  private fun permissions(sourceSet: String): Set<String> {
    val file = File("src/$sourceSet/AndroidManifest.xml")
    assertTrue("manca $file (la prova gira dalla cartella del modulo sample)", file.isFile)
    val document = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(file)
    val nodes = document.getElementsByTagName("uses-permission")
    return (0 until nodes.length).mapNotNull { i ->
      (nodes.item(i) as Element).getAttributeNS("http://schemas.android.com/apk/res/android", "name").takeIf { it.isNotEmpty() }
    }.toSet()
  }

  @Test fun laBenchDichiaraIlPermessoDelleNotifiche() {
    assertTrue(permissions("bench").toString(), "android.permission.POST_NOTIFICATIONS" in permissions("bench"))
  }

  @Test fun laDebugLoDichiaraComePrima() {
    assertTrue(permissions("debug").toString(), "android.permission.POST_NOTIFICATIONS" in permissions("debug"))
  }

  @Test fun laGalleriaPubblicataNonLoChiede() {
    assertFalse(permissions("main").toString(), "android.permission.POST_NOTIFICATIONS" in permissions("main"))
  }
}
