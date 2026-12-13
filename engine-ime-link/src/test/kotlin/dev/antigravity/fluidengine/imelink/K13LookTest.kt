package dev.antigravity.fluidengine.imelink

import dev.antigravity.fluidengine.imelink.FluidKeyboardLook.Bar
import dev.antigravity.fluidengine.imelink.FluidKeyboardLook.Bed
import dev.antigravity.fluidengine.imelink.FluidKeyboardLook.Glow
import dev.antigravity.fluidengine.imelink.FluidKeyboardLook.GlowBy
import dev.antigravity.fluidengine.imelink.FluidKeyboardLook.Mode
import dev.antigravity.fluidengine.imelink.FluidKeyboardLook.Palette
import dev.antigravity.fluidengine.imelink.FluidKeyboardLook.Seam
import dev.antigravity.fluidengine.imelink.FluidKeyboardLook.Status
import dev.antigravity.fluidengine.imelink.FluidKeyboardLook.Style
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** R38 · K-13 · La stringa dell'aspetto (§ 2 e § 3 del contratto v1): costruttore dell'app e lettore della tastiera. */
class K13LookTest {

  private fun c(hex: String): Int = hex.toLong(16).toInt()

  /** Tutte le chiavi della v1, chiare e scure, coi valori al limite. */
  private val full = FluidKeyboardLook(
    id = "aria-campo-1",
    mode = Mode.Light,
    bed = Bed.Glass,
    bedAngle = 359,
    radius = 16,
    style = Style.Opale,
    bar = Bar.Clear,
    pearl = false,
    tools = true,
    top = 32,
    seam = Seam.Shadow,
    glowBy = GlowBy.App,
    colors = Palette(
      bedColors = listOf(c("40F4F1FA"), c("00000000"), c("FFFFFFFF"), c("80123456")),
      bedFallback = c("73F4F1FA"),
      under = listOf(c("FFE9D8F5"), c("FFC9D6F2"), c("FF7A5CFF")),
      key = c("C7FFFFFF"),
      fn = c("A6FFFFFF"),
      ink = c("FF1B1E25"),
      fnInk = c("FF2B2E35"),
      edge = c("1F000000"),
      press = c("FFDDDDDD"),
      accent = c("FF7A5CFF"),
      glow = Glow.Aurora,
    ),
    darkColors = Palette(
      bedColors = listOf(c("402A2E38")),
      bedFallback = c("732A2E38"),
      under = listOf(c("FF101114")),
      key = c("CC2A2E38"),
      fn = c("CC1F2229"),
      ink = c("FFF4F1FA"),
      fnInk = c("FFE0E0E0"),
      edge = c("33FFFFFF"),
      press = c("FF3A3E48"),
      accent = c("FF9C86FF"),
      glow = Glow.Tint(listOf(c("FF7A5CFF"), c("FF3DD6F5"), c("FFFF6FB5"), c("FFFFC94D"))),
    ),
  )

  @Test
  fun `giro completo con tutte le chiavi, chiare e d-scure`() {
    val token = full.token()
    val reading = FluidKeyboardLook.read(token)
    assertEquals(Status.Valid, reading.status)
    assertEquals(emptyList<String>(), reading.ignoredKeys)
    assertEquals(full, reading.look)
    assertFalse(reading.voice)
    // La scrittura del modulo: il nome, la versione, l'ordine della tabella, poi le d.
    assertTrue(token.startsWith("dev.pampa.keyboard.look=1;id:aria-campo-1;mode:light;bed:glass;bedColors:40F4F1FA/00000000/FFFFFFFF/80123456;bedAngle:359;"))
    assertTrue(token.contains(";glow:aurora;glowBy:app;d.bedColors:402A2E38;"))
    assertTrue(token.endsWith(";d.accent:FF9C86FF;d.glow:FF7A5CFF/FF3DD6F5/FFFF6FB5/FFFFC94D"))
    assertFalse(token.contains(',') || token.contains(' '))
    assertTrue(token.length <= FluidImeLinkContract.MaxLookTokenLength)
  }

  @Test
  fun `l'esempio del contratto si legge com'e'`() {
    val example = "dev.pampa.keyboard.look=1;id:aria;mode:light;bed:glass;bedColors:40F4F1FA;bedFallback:73F4F1FA;" +
      "under:FFE9D8F5/FFC9D6F2/FF7A5CFF;key:C7FFFFFF;fn:A6FFFFFF;ink:FF1B1E25;radius:10;accent:FF7A5CFF;bar:clear;pearl:off;" +
      "tools:off;glow:aurora;glowBy:app"
    val reading = FluidKeyboardLook.read(example)
    assertEquals(Status.Valid, reading.status)
    assertEquals(emptyList<String>(), reading.ignoredKeys)
    val look = reading.look!!
    assertEquals("aria", look.id)
    assertEquals(10, look.radius)
    assertEquals(GlowBy.App, look.glowBy)
    assertEquals(listOf(c("FFE9D8F5"), c("FFC9D6F2"), c("FF7A5CFF")), look.colors.under)
    // E il modulo lo riscrive identico: l'esempio e' gia' nell'ordine della tabella.
    assertEquals(example, look.token())
  }

  @Test
  fun `il gettone vuoto e la mancanza del gettone`() {
    assertEquals("dev.pampa.keyboard.look=1", FluidKeyboardLook().token())
    assertEquals(FluidKeyboardLook(), FluidKeyboardLook.read("dev.pampa.keyboard.look=1").look)
    val none = FluidKeyboardLook.read(null)
    assertEquals(Status.Absent, none.status)
    assertNull(none.look)
    assertEquals(Status.Absent, FluidKeyboardLook.read("com.altra.tastiera.tema=scuro").status)
  }

  @Test
  fun `tetto - il costruttore lancia, il lettore ignora tutto`() {
    // 1.024 esatti si leggono; 1.025 no.
    val base = "dev.pampa.keyboard.look=1;id:a"
    val atCap = base + ";" + "x".repeat(FluidImeLinkContract.MaxLookTokenLength - base.length - 1)
    assertEquals(FluidImeLinkContract.MaxLookTokenLength, atCap.length)
    val read = FluidKeyboardLook.read(atCap)
    assertEquals(Status.Valid, read.status)
    assertEquals("a", read.look!!.id)
    val tooLong = FluidKeyboardLook.read("$atCap;")
    assertEquals(Status.TooLong, tooLong.status)
    assertNull(tooLong.look)
    // Il costruttore non puo' superarlo con le chiavi della v1 (il piu' lungo possibile sta sotto): lo controlla comunque.
    assertTrue(full.token().length < FluidImeLinkContract.MaxLookTokenLength)
  }

  @Test
  fun `versione sconosciuta - si ignora tutto il gettone`() {
    for (v in listOf("2", "0", "", "1.1", "01", "uno")) {
      val r = FluidKeyboardLook.read("dev.pampa.keyboard.look=$v;id:aria;radius:10")
      assertEquals("versione «$v»", Status.UnknownVersion, r.status)
      assertNull(r.look)
    }
  }

  @Test
  fun `chiave sconosciuta o valore sbagliato - si ignora solo quella chiave`() {
    val r = FluidKeyboardLook.read(
      "dev.pampa.keyboard.look=1;id:Aria;mode:sepia;bed:solid;bedColors:12345;bedAngle:360;radius:3;top:33;" +
        "style:netta;key:GGFFFFFF;fn:A6FFFFFF;accent:FF7A5CFF/FF000000;pearl:yes;tools:on;seam:dotted;glow:FF000000;" +
        "glowBy:app;bar:normal;font:serif;d.bed:clear;d.radius:9;senzaduepunti;:vuoto;under:FF000000/FF111111/FF222222/FF333333/FF444444;" +
        "fn:FF000000",
    )
    assertEquals(Status.Valid, r.status)
    val look = r.look!!
    // Restano le chiavi buone.
    assertEquals(Bed.Solid, look.bed)
    assertEquals(Style.Netta, look.style)
    assertEquals(c("A6FFFFFF"), look.colors.fn) // la prima vince, la ripetizione si ignora
    assertEquals(true, look.tools)
    assertEquals(Bar.Normal, look.bar)
    // Le altre via, una per una, coi soli nomi.
    assertNull(look.id)
    assertNull(look.mode)
    assertEquals(emptyList<Int>(), look.colors.bedColors)
    assertNull(look.bedAngle)
    assertNull(look.radius)
    assertNull(look.top)
    assertNull(look.colors.key)
    assertNull(look.colors.accent)
    assertNull(look.pearl)
    assertNull(look.seam)
    assertNull(look.colors.glow)
    assertNull(look.glowBy) // glowBy:app con bed:solid non vale
    assertEquals(emptyList<Int>(), look.colors.under) // cinque colori: troppi
    // Solo nomi di chiavi della v1 (con o senza d.): mai testo scelto dall'app (rilievo 11). Le altre si contano.
    assertEquals(
      listOf("id", "mode", "bedColors", "bedAngle", "radius", "top", "key", "accent", "pearl", "seam", "glow", "d.bed", "d.radius", "under", "fn", "glowBy").sorted(),
      r.ignoredKeys.sorted(),
    )
    for (name in r.ignoredKeys) {
      assertTrue(name, name.removePrefix(FluidKeyboardLook.DarkPrefix) in FluidKeyboardLook.KeyOrder)
    }
    assertEquals(3, r.unknownKeys) // font, senzaduepunti, la coppia senza nome
    assertEquals("campo -: aspetto valido (chiavi ignorate: 19)", r.logLine())
    // Nei registri di prova solo l'id e «valido o no».
    assertFalse(r.logLine().contains("FF"))
  }

  @Test
  fun `convive coi gettoni di altre tastiere`() {
    val look = FluidKeyboardLook(id = "aria", bed = Bed.Clear)
    val others = "com.google.android.inputmethod.latin.noMicrophoneKey, nm,dev.pampa.keyboard.look=1;id:vecchio,dev.pampa.voice=1"
    val written = FluidKeyboardLook.privateImeOptions(look, voice = true, others = others)
    assertEquals("com.google.android.inputmethod.latin.noMicrophoneKey,nm,dev.pampa.keyboard.look=1;id:aria;bed:clear,dev.pampa.voice=1", written)
    val r = FluidKeyboardLook.read(written)
    assertEquals(look, r.look)
    assertTrue(r.voice)
    assertEquals(listOf("com.google.android.inputmethod.latin.noMicrophoneKey", "nm"), FluidKeyboardLook.otherTokens(written))
    // Togliere: i gettoni degli altri restano.
    assertEquals("com.google.android.inputmethod.latin.noMicrophoneKey,nm", FluidKeyboardLook.privateImeOptions(null, false, written))
    // Prima gli altri, poi i nostri: il lettore li trova anche in mezzo, con gli spazi dopo le virgole.
    val mixed = FluidKeyboardLook.read("a.b=1, dev.pampa.voice=1 ,dev.pampa.keyboard.look=1;radius:12, x.y")
    assertEquals(12, mixed.look!!.radius)
    assertTrue(mixed.voice)
    // Una voce di un'altra versione non e' la v1.
    assertFalse(FluidKeyboardLook.read("dev.pampa.voice=2").voice)
  }

  @Test
  fun `varianti scure - solo i colori accettano d`() {
    val look = FluidKeyboardLook(mode = Mode.Dark, darkColors = Palette(key = c("CC2A2E38"), glow = Glow.Aurora))
    val token = look.token()
    assertEquals("dev.pampa.keyboard.look=1;mode:dark;d.key:CC2A2E38;d.glow:aurora", token)
    val back = FluidKeyboardLook.read(token).look!!
    assertTrue(back.colors.isEmpty)
    assertEquals(c("CC2A2E38"), back.darkColors.key)
    // Il lettore accetta anche le minuscole; il costruttore scrive maiuscole.
    assertEquals(c("CC2A2E38"), FluidKeyboardLook.read("dev.pampa.keyboard.look=1;d.key:cc2a2e38").look!!.darkColors.key)
    for (k in FluidKeyboardLook.PaletteKeys) assertTrue(k in FluidKeyboardLook.KeyOrder)
  }

  @Test
  fun `il costruttore e' severo`() {
    assertThrows(IllegalArgumentException::class.java) { FluidKeyboardLook(id = "Aria") }
    assertThrows(IllegalArgumentException::class.java) { FluidKeyboardLook(id = "a".repeat(33)) }
    assertThrows(IllegalArgumentException::class.java) { FluidKeyboardLook(radius = 17) }
    assertThrows(IllegalArgumentException::class.java) { FluidKeyboardLook(radius = 3) }
    assertThrows(IllegalArgumentException::class.java) { FluidKeyboardLook(top = 33) }
    assertThrows(IllegalArgumentException::class.java) { FluidKeyboardLook(bedAngle = 360) }
    assertThrows(IllegalArgumentException::class.java) { FluidKeyboardLook(bed = Bed.Solid, glowBy = GlowBy.App) }
    assertThrows(IllegalArgumentException::class.java) { FluidKeyboardLook(glowBy = GlowBy.App) }
    assertThrows(IllegalArgumentException::class.java) { Palette(bedColors = List(5) { 0 }) }
    assertThrows(IllegalArgumentException::class.java) { Glow.Tint(listOf(0)) }
    assertThrows(IllegalArgumentException::class.java) { Glow.Tint(List(5) { 0 }) }
    // I limiti stessi valgono.
    FluidKeyboardLook(id = "a".repeat(32), radius = 4, top = 0, bedAngle = 0, bed = Bed.Clear, glowBy = GlowBy.App).token()
  }
}
