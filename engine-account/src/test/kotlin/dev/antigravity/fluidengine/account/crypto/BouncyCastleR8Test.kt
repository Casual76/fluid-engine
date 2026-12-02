package dev.antigravity.fluidengine.account.crypto

import java.io.File
import java.lang.reflect.InvocationTargetException
import java.net.URLClassLoader
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.bouncycastle.crypto.digests.SHA256Digest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.55 (M-69 di Pampa Mail) · Le regole di `consumer-rules.pro` non tengono più tutto Bouncy Castle: R8 tiene solo le
 * classi che l'engine chiama. Questa prova fa quello che fa la release di un'app, ma sulla JVM: passa da R8 il jar
 * intero di Bouncy Castle con [BouncyCastleR8Probe] (le chiamate di `PampaCrypto`, `PampaHpke` e `PeopleKeys`), con le
 * regole vere del modulo, in modalità piena e con l'offuscamento; poi esegue l'uscita in un class loader che vede solo
 * quella. Se una classe servisse per nome, o R8 togliesse qualcosa che serve, la prova cade qui e non sul telefono.
 *
 * R8 è quello dell'Android Gradle Plugin del build (lo passa `build.gradle` in `fluid.r8.jar`), lanciato in un processo
 * a parte con 1 GiB: la prova non porta R8 nel classpath dei test.
 */
class BouncyCastleR8Test {
  @Test
  fun `la crittografia passata da R8 con le regole del modulo funziona ancora`() {
    val r8 = File(System.getProperty("fluid.r8.jar").orEmpty())
    assertTrue("R8 non trovato (fluid.r8.jar = «${r8.path}»): lo passa build.gradle dal plugin Android", r8.isFile)
    val rules = File(System.getProperty("fluid.account.rules") ?: "consumer-rules.pro")
    assertTrue("regole non trovate: ${rules.absolutePath}", rules.isFile)

    val work = Files.createTempDirectory("bc-r8").toFile()
    try {
      val program = File(work, "program.jar")
      writeProgram(program)
      val probeRules = File(work, "probe.pro").apply {
        writeText(
          "-keep class ${BouncyCastleR8Probe::class.java.name} { public static java.lang.String run(); }\n" +
            // Come proguard-android-optimize.txt, che usano le app dell'engine.
            "-allowaccessmodification\n",
        )
      }
      val output = File(work, "out.jar")
      val javaHome = File(System.getProperty("java.home"))
      val java = (File(javaHome, "bin/java.exe").takeIf { it.isFile } ?: File(javaHome, "bin/java")).path
      val command = listOf(
        java, "-Xmx1g", "-cp", r8.path, "com.android.tools.r8.R8",
        "--release", "--classfile", "--output", output.path, "--lib", javaHome.path,
        "--pg-conf", rules.path, "--pg-conf", probeRules.path, program.path,
      )
      val log = File(work, "r8.log")
      val process = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log).start()
      assertTrue("R8 oltre 5 minuti", process.waitFor(5, TimeUnit.MINUTES))
      assertEquals("R8 è caduto:\n${log.readText()}", 0, process.exitValue())

      // Il jar intero ha circa 5.800 classi; le chiamate dell'engine ne vogliono una settantina. Con la regola vecchia
      // (`-keep class org.bouncycastle.** { *; }`) uscivano tutte.
      val kept = ZipFile(output).use { zip -> zip.entries().asSequence().count { it.name.endsWith(".class") } }
      assertTrue("R8 ha tenuto $kept classi: una regola tiene ancora tutto Bouncy Castle?", kept < 500)

      val expected = BouncyCastleR8Probe.run()
      val shrunk = URLClassLoader(arrayOf(output.toURI().toURL()), null).use { loader ->
        val method = loader.loadClass(BouncyCastleR8Probe::class.java.name).getMethod("run")
        try {
          method.invoke(null) as String
        } catch (e: InvocationTargetException) {
          throw AssertionError("la crittografia passata da R8 cade (classi tenute: $kept)", e.targetException)
        }
      }
      assertEquals(expected, shrunk)
    } finally {
      work.deleteRecursively()
    }
  }

  /** Il jar di Bouncy Castle del classpath (senza META-INF, come lo vede R8 in un'app) più la classe della prova. */
  private fun writeProgram(target: File) {
    val bouncyCastle = File(SHA256Digest::class.java.protectionDomain.codeSource.location.toURI())
    val probeEntry = BouncyCastleR8Probe::class.java.name.replace('.', '/') + ".class"
    val probeBytes = requireNotNull(BouncyCastleR8Probe::class.java.classLoader!!.getResourceAsStream(probeEntry)) {
      "classe della prova non trovata: $probeEntry"
    }.use { it.readBytes() }
    ZipOutputStream(target.outputStream()).use { out ->
      ZipFile(bouncyCastle).use { zip ->
        for (entry in zip.entries()) {
          if (!entry.name.endsWith(".class") || entry.name.startsWith("META-INF/")) continue
          out.putNextEntry(ZipEntry(entry.name))
          zip.getInputStream(entry).use { it.copyTo(out) }
          out.closeEntry()
        }
      }
      out.putNextEntry(ZipEntry(probeEntry))
      out.write(probeBytes)
      out.closeEntry()
    }
  }
}
