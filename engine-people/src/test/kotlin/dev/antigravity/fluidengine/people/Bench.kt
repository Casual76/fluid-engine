package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.groups.GroupArchive
import dev.antigravity.fluidengine.people.groups.PeopleGroups
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import java.nio.file.Files

/** Un dispositivo finto del banco: la sua cassaforte, la sua cartella, il suo client verso il server finto. */
class BenchDevice(val person: BenchPerson, val device: FakePeopleServer.Device, val vault: MemoryPersonVault = MemoryPersonVault(), config: PeopleConfig = PeopleConfig()) {
  val dir: File = Files.createTempDirectory("persone").toFile()
  val persona = PersonaStore(dir, vault, clock = { person.server.now })
  val stateStore = PeopleStateStore(File(dir, "persone.bin"), vault)
  val client = PeopleClient(persona, stateStore, PeopleApi(device.http, device.auth), config, clock = { person.server.now })
  /** I gruppi di questo dispositivo, nel loro archivio a parte (ruolo `WORK`, come in F8.132). */
  val groupArchive = GroupArchive(File(dir, "gruppi.bin"), vault)
  /**
   * F8.132b · Neon B6: l'aggiornamento della persona dal server (il `refreshPersona` dello Store). Di serie dice «fatto»
   * senza toccare niente; le prove lo cambiano per far arrivare le epoche nuove della persona.
   */
  var personaFresh: suspend () -> Boolean = { true }
  val groups = PeopleGroups(client, groupArchive, clock = { person.server.now }, refreshPersona = { personaFresh() })
}

/**
 * Una persona del banco con [devices] dispositivi (`d\server-e-chiavi.md` § 13). La persona nasce sul primo; gli altri
 * la ritrovano dalla copia sotto `K_com(persona)`, come un telefono nuovo, senza chiavi copiate a mano.
 */
class BenchPerson(val server: FakePeopleServer, val name: String, deviceCount: Int = 2, publish: Boolean = true, config: PeopleConfig = PeopleConfig()) {
  val account = server.newAccount(deviceCount)
  /** `K_com(persona)` dell'epoca 1: la ricava ogni dispositivo dalla chiave dei dati (qui è uguale per costruzione). */
  val kPersona: ByteArray = PampaCrypto.random(32)
  val devices: List<BenchDevice> = account.devices.map { BenchDevice(this, it, config = config) }
  val first: BenchDevice get() = devices[0]
  val client: PeopleClient get() = first.client
  val groups: PeopleGroups get() = first.groups

  init {
    first.persona.create(name)
    val copy = first.persona.exportSealed(account.id, 1, kPersona, 1)
    for (d in devices.drop(1)) d.persona.importSealed(account.id, copy, 1) { kPersona }
    if (publish) kotlinx.coroutines.runBlocking { first.client.publish() }
  }

  val code: String get() = first.persona.identity()!!.code
  val mailbox: String get() = first.persona.identity()!!.mailbox
  fun device(i: Int) = devices[i]
}

/**
 * Un gruppo vero (F8.132) di [admin] con [members]: entrano col QR, l'amministratore li approva a mano, e alla fine tutti
 * hanno letto lo stesso stato. Rende l'id del gruppo.
 */
fun benchGroup(admin: BenchPerson, vararg members: BenchPerson, name: String = "Gita"): String = kotlinx.coroutines.runBlocking {
  val g = admin.groups.create(name)
  if (members.isNotEmpty()) {
    val qr = admin.groups.qr(g)
    for (m in members) m.groups.join(qr)
    admin.client.pickup()
    admin.groups.sync()
    val ms = admin.groups.requests(g).map { it.m }
    check(ms.size == members.size) { "richieste arrivate: ${ms.size} su ${members.size}" }
    admin.groups.approve(g, ms)
    for (m in members) {
      m.client.pickup()
      m.groups.sync()
      check(g in m.groups.groups()) { "${m.name} non è entrato" }
    }
    admin.client.pickup()
    admin.groups.sync()
  }
  g
}
