package dev.antigravity.fluidengine.account.chat

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * F8.115c · **La macchina degli stati del rito della parola** (`stati.md` § 2–5 nella cartella di consegna di F8.115),
 * la stessa per lo Store vero (`PeopleChatSeals`) e per il finto della Chat: la parità è per costruzione.
 *
 * Ogni dispositivo tiene, per ogni sigillo visto in una conversazione, i **fatti** ([Facts]: la proposta, chi dice
 * «accettato», il via) e ricalcola lo stato da lì ([state]) a ogni chiamata, a ogni busta e a ogni giro. Gli stessi
 * fatti danno lo stesso stato in qualunque ordine siano arrivati; un fatto in più non cancella quelli di prima. Le
 * regole che decidono che cosa rimandare stanno qui anche loro ([Step.acts]): chi usa la macchina costruisce e manda le
 * buste, controlla le prove e passa l'ora. Niente crittografia, niente file, niente orologio.
 *
 * Le garanzie (G1–G5) e i limiti (L1, L2) sono quelli di `stati.md` § 5; il modello a forza bruta
 * (`stati_modello.py`) e i banchi esaustivi le controllano su questa macchina.
 *
 * F8.115d · Dopo le verifiche di Sol e Neon:
 * - **Sulla mia proposta vale solo una prova controllata** (N1): un «sì» o un messaggio sigillato dell'altra persona fa
 *   accettata una mia proposta solo se un dispositivo con la chiave ne ha controllato la prova ([Facts.checked]). Su un
 *   mio dispositivo senza la chiave il fatto resta in attesa: la proposta è «detta accettata» (non scade, non si
 *   attiva) finché arriva un fatto della mia persona, o finché la chiave arriva qui e chi usa la macchina controlla la
 *   prova tenuta ([vouch]). Il dispositivo che controlla la prova manda **la conferma**: il «sì» della mia persona
 *   sulla mia proposta ([Act.SendOk]), che i miei dispositivi tengono e rimandano.
 * - **Un sigillo accettato e superato da uno più nuovo accettato riceve il via** (N2), da chi li vede tutti e due.
 * - **La mia proposta vince su una con lo stesso nome dell'altra persona** (N3): la copia vera della mia persona.
 * - **La voce `waiting`** (domanda 34 di Mail) quando la chat aspetta e non c'è una proposta viva da mostrare.
 */
object SealRite {
  const val HOUR_MS = 3_600_000L
  const val DAY_MS = 24 * HOUR_MS
  const val WEEK_MS = 7 * DAY_MS

  /** Le voci `seal` per Mail. */
  const val PROPOSED = "proposed"
  const val ACTIVE = "active"
  const val CANCELLED = "cancelled"
  const val REMOVED = "removed"

  /**
   * F8.115d · La chat aspetta (`not_ready`) e non c'è una proposta viva da mostrare: un sigillo accettato di cui manca
   * la proposta, o una proposta sostituita che aspetta il suo via. Mail mostra «In attesa di conferma del sigillo ·
   * Togli» (domanda 34, confermata da Mail).
   */
  const val WAITING = "waiting"

  /** Di chi è un fatto, visto da questo dispositivo: della mia persona o dell'altra. */
  enum class Who {
    ME,
    PEER;

    val other: Who get() = if (this == ME) PEER else ME
  }

  /**
   * I tempi del rito: i 7 giorni, i limiti «una volta al giorno» e «una volta l'ora», i rinvii dopo l'attivazione e
   * del via. «Una volta al giorno» lascia un'ora di margine: il giro dello Store non passa sempre alla stessa ora.
   * I banchi usano tempi più corti, con le stesse proporzioni.
   */
  class Timing(val week: Long, val day: Long, val hour: Long, val echoes: Int) {
    fun daily(last: Long?, now: Long) = last == null || now - last >= day - hour

    fun hourly(last: Long?, now: Long) = last == null || now - last >= hour

    companion object {
      val REAL = Timing(WEEK_MS, DAY_MS, HOUR_MS, echoes = 3)
    }
  }

  /**
   * I fatti di un sigillo su questo dispositivo (§ 2).
   * - [author], [born]: dalla proposta (o dal descrittore). [born] è l'`at` della busta, uguale ovunque: ordina i
   *   sigilli. [firstSeen] è l'ora di questo dispositivo quando l'ha vista: la scadenza conta da `min(born, firstSeen)`.
   * - [said]: chi dice «accettato»: [Who.PEER] col suo «sì» o un suo messaggio sigillato, [Who.ME] col mio `enter`, la
   *   copia del mio «sì», la copia di un mio messaggio sigillato o il mio descrittore `active`. [saidAt]: l'ora più
   *   vecchia di quei fatti.
   * - [removed]: c'è un via (o il descrittore dice `removed`).
   * - [hasProposal], [hasOk]: questo dispositivo ha la proposta della mia persona, o il «sì» della mia persona, da
   *   rimandare uguali. Su una mia proposta il «sì» della mia persona è la conferma (F8.115d).
   * - Il resto sono i conti dei rinvii: le ore dell'ultimo rinvio di ogni tipo, i rinvii dopo l'attivazione ([echoes])
   *   e quelli del via che restano ([viaLeft]).
   * - [checked] (F8.115d): un fatto dell'altra persona è stato controllato qui con la chiave (la prova del suo «sì», o il
   *   suo contenuto sigillato che si apre). Su una mia proposta, senza questo il fatto dell'altra persona non basta.
   */
  data class Facts(
    val author: Who? = null,
    val born: Long? = null,
    val firstSeen: Long? = null,
    val said: Set<Who> = emptySet(),
    val saidAt: Long? = null,
    val removed: Boolean = false,
    val hasProposal: Boolean = false,
    val hasOk: Boolean = false,
    val lastResend: Long? = null,
    val echoes: Int = 0,
    val lastOkResend: Long? = null,
    val lastHeal: Long? = null,
    val lastRecall: Long? = null,
    val lastPlainRecall: Long? = null,
    val viaLeft: Int = 0,
    val lastVia: Long? = null,
    val checked: Boolean = false,
  ) {
    fun saying(who: Who, at: Long) = copy(said = said + who, saidAt = saidAt?.let { minOf(it, at) } ?: at)
  }

  /** Lo stato di una conversazione su questo dispositivo (§ 3). */
  sealed interface State {
    /** Sigillata con [s]: i messaggi partono chiusi (o `needs_word` senza la chiave). */
    data class Active(val s: String) : State

    /** Si sa che è accettato un sigillo di cui manca la proposta, che potrebbe essere il più nuovo: `not_ready`. */
    data object Incomplete : State

    /** La proposta [s] aspetta la parola: `not_ready` per tutti e due (C1, deciso: D-99 di Mail). */
    data class Proposed(val s: String) : State

    /** Ci sono proposte in attesa, ma tutte sostituite: niente da mostrare, `not_ready` fino al via o alla scadenza. */
    data object Held : State

    /** Nessun sigillo: i messaggi partono in chiaro. */
    data object None : State
  }

  /** Che cosa rimandare (o mandare): la busta la costruisce chi usa la macchina. */
  sealed interface Act {
    /** La proposta della mia persona, uguale: all'altra persona con la copia ai miei. */
    data class SendProposal(val s: String) : Act

    /** Il «sì» della mia persona, uguale: all'altra persona con la copia ai miei. */
    data class SendOk(val s: String) : Act

    /** Un `sigillo-via` di [s]: all'altra persona con la copia ai miei. */
    data class SendVia(val s: String) : Act
  }

  /** I fatti dopo un evento, e che cosa mandare. */
  class Step(val seals: Map<String, Facts>, val acts: List<Act>)

  /**
   * Il sigillo che vede Mail e la sua voce: `proposed`, `active` o `waiting`, poi `cancelled` o `removed` quando
   * finisce.
   */
  data class Shown(val s: String, val event: String) {
    val live: Boolean get() = event == PROPOSED || event == ACTIVE || event == WAITING
  }

  // ── La specifica (§ 3) ───────────────────────────────────────────────────────────────────────────────────────────

  /**
   * «Accettato» vale **qui** (G5): l'ha detto chi accetta, oppure un dispositivo della mia persona se la proposta è mia.
   * Un messaggio sigillato di chi ha proposto non fa accettato `s` sui dispositivi di chi deve accettare. Un fatto senza
   * la proposta («nudo») non dice chi ha proposto: vale come «a metà». F8.115d (N1) · Su una mia proposta il fatto
   * dell'altra persona vale solo con la prova controllata qui ([Facts.checked]); altrimenti serve un fatto della mia
   * persona (la conferma, la copia di un mio messaggio sigillato, il mio descrittore `active`).
   */
  fun consent(f: Facts): Boolean = when {
    f.said.isEmpty() -> false
    f.author == null -> true
    f.author == Who.ME -> Who.ME in f.said || (Who.PEER in f.said && f.checked)
    else -> Who.ME in f.said
  }

  /** Chi ha proposto dice che è accettato, ma qui manca il «sì» di chi accetta: resta proposta e **non scade**. */
  fun claimed(f: Facts): Boolean = f.said.isNotEmpty() && f.author != null && !consent(f)

  fun expired(f: Facts, now: Long, t: Timing = Timing.REAL): Boolean {
    val born = f.born ?: return false
    return now >= minOf(born, f.firstSeen ?: born) + t.week
  }

  private fun newer(a: Facts, sa: String, b: Facts, sb: String): Boolean {
    val c = a.born!!.compareTo(b.born!!)
    return c > 0 || (c == 0 && sa > sb)
  }

  /** Finito: un via, o il consenso a un sigillo più nuovo (l'ultimo rito completato vale). */
  fun finished(seals: Map<String, Facts>, s: String): Boolean {
    val f = seals.getValue(s)
    if (f.removed) return true
    if (f.author == null) return false
    return seals.any { (k, g) -> k != s && g.author != null && consent(g) && newer(g, k, f, s) }
  }

  /** Una proposta in attesa: senza consenso qui, senza via, non scaduta (o detta accettata da chi l'ha fatta). */
  fun openProposal(f: Facts, now: Long, t: Timing = Timing.REAL): Boolean =
    f.author != null && !consent(f) && !f.removed && (!expired(f, now, t) || claimed(f))

  fun state(seals: Map<String, Facts>, now: Long, t: Timing = Timing.REAL): State {
    val alive = seals.filter { (s, f) -> consent(f) && !finished(seals, s) }
    if (alive.isNotEmpty()) {
      val known = alive.filter { it.value.author != null }
      if (known.isNotEmpty()) {
        val best = known.entries.reduce { a, b -> if (newer(b.value, b.key, a.value, a.key)) b else a }
        val bare = alive.values.filter { it.author == null }
        if (bare.all { it.saidAt!! < best.value.born!! }) return State.Active(best.key)
      }
      return State.Incomplete
    }
    val pending = seals.filter { openProposal(it.value, now, t) }
    val live = pending.filter { (s, f) ->
      seals.none { (k, g) -> k != s && g.author != null && newer(g, k, f, s) && (g.author == f.author || consent(g)) }
    }
    if (live.isNotEmpty()) return State.Proposed(live.keys.min())
    if (pending.isNotEmpty()) return State.Held
    return State.None
  }

  /** I sigilli per cui un dispositivo chiuso aspetta: i vivi e accettati, e le proposte in attesa. */
  fun waited(seals: Map<String, Facts>, now: Long, t: Timing = Timing.REAL): Set<String> =
    seals.filter { (s, f) -> (consent(f) && !finished(seals, s)) || openProposal(f, now, t) }.keys

  /**
   * Il sigillo che Mail deve vedere dopo un cambio, e le voci da mandare (dal confronto con [before], l'ultima voce).
   * INCOMPLETE e HELD tengono la voce di prima se il suo sigillo è ancora vivo; F8.115d · altrimenti la voce è
   * [WAITING], col sigillo per cui si aspetta ([waitedSeal]). Una voce viva che finisce dà `removed` (un sigillo
   * accettato qui) o `cancelled`.
   */
  fun notices(before: Shown?, seals: Map<String, Facts>, now: Long, t: Timing = Timing.REAL): Pair<Shown?, List<Shown>> {
    val target = when (val st = state(seals, now, t)) {
      is State.Active -> Shown(st.s, ACTIVE)
      is State.Proposed -> Shown(st.s, PROPOSED)
      State.Incomplete, State.Held ->
        before?.takeIf { it.live && it.s in waited(seals, now, t) } ?: Shown(waitedSeal(seals, now, t), WAITING)
      State.None -> null
    }
    val out = ArrayList<Shown>()
    if (before != null && before.live && target?.s != before.s) {
      val accepted = before.event == ACTIVE || (before.event == WAITING && seals[before.s]?.let(::consent) == true)
      out += Shown(before.s, if (accepted) REMOVED else CANCELLED)
    }
    if (target != null && target != before) out += target
    return (target ?: out.lastOrNull() ?: before) to out
  }

  /**
   * F8.115d · Il sigillo della voce [WAITING]: in INCOMPLETE un sigillo accettato di cui manca la proposta (il nome più
   * piccolo), in HELD la proposta sostituita (il nome più piccolo fra quelle che aspettano).
   */
  fun waitedSeal(seals: Map<String, Facts>, now: Long, t: Timing = Timing.REAL): String {
    val ws = waited(seals, now, t)
    return ws.filter { seals.getValue(it).author == null }.minOrNull() ?: ws.min()
  }

  /** Il valore di stato nel descrittore: un fatto vero e senza tempo, o solo i dati (`stati.md` § 6). */
  fun descriptorState(seals: Map<String, Facts>, s: String, now: Long, t: Timing = Timing.REAL): String {
    val f = seals.getValue(s)
    return when {
      f.removed -> REMOVED
      consent(f) -> ACTIVE
      state(seals, now, t) == State.Proposed(s) -> PROPOSED
      else -> ENDED
    }
  }

  /** Nel descrittore: solo i dati della proposta (finita per un giudizio di quel dispositivo, o di formato vecchio). */
  const val ENDED = "ended"

  // ── Gli eventi (§ 4) ─────────────────────────────────────────────────────────────────────────────────────────────

  /**
   * Una proposta: dell'altra persona, o la copia della mia ([author]). F8.115d (N3) · La copia vera della mia proposta
   * vince su una proposta dell'altra persona con lo stesso nome ([taken]); il contrario no.
   *
   * F8.115e · [stray]: la copia della mia proposta trova qui un mio «sì» arrivato prima, con una prova che non è la mia di
   * questa proposta (lo controlla chi chiama). Era il mio «sì» a una proposta dell'altra persona con lo stesso nome: il
   * fatto della mia persona se ne va, e non fa accettata la mia proposta.
   */
  fun proposal(
    seals: Map<String, Facts>, s: String, author: Who, born: Long, now: Long, t: Timing = Timing.REAL, stray: Boolean = false,
  ): Step {
    val b = Builder(seals, now, t)
    val f0 = b[s]
    var f = when {
      f0.author == null && stray && author == Who.ME -> {
        val said = f0.said - Who.ME
        f0.copy(
          author = author, born = born, firstSeen = minOf(f0.firstSeen ?: now, now), said = said,
          saidAt = f0.saidAt.takeIf { said.isNotEmpty() }, hasOk = false,
        )
      }
      f0.author == null -> f0.copy(author = author, born = born, firstSeen = minOf(f0.firstSeen ?: now, now))
      author == Who.ME && f0.author == Who.PEER -> taken(f0, born, now)
      else -> f0
    }
    if (author == Who.ME && f.author == Who.ME) f = f.copy(hasProposal = true)
    b[s] = f
    b.confirm(s)
    b.tidy()
    // La stessa proposta, rimandata: lo stesso «sì» (al più una volta l'ora), anche ai miei dispositivi. F8.115d · Anche
    // la conferma, a una mia proposta rimandata da un mio dispositivo: così chi aspetta ancora la riceve.
    b.resendOk(s)
    b.heal(s)
    return b.step()
  }

  /**
   * F8.115d (N3) · I fatti di una proposta dell'altra persona con lo stesso nome di una mia, quando arriva la copia vera
   * della mia: restano solo il via e i suoi conti (un via per `s` vale per chiunque l'abbia mandato). Il resto parlava
   * dell'altra proposta: chi l'ha accettata e come.
   */
  private fun taken(f0: Facts, born: Long, now: Long) = Facts(
    author = Who.ME, born = born, firstSeen = minOf(f0.firstSeen ?: now, now), removed = f0.removed,
    lastHeal = f0.lastHeal, viaLeft = f0.viaLeft, lastVia = f0.lastVia,
  )

  /**
   * Un «sì»: dell'altra persona ([by] = PEER), o la copia del mio. [checked] (F8.115d): la prova dell'altra persona è
   * stata controllata qui con la chiave. Chi ha la chiave e trova una prova che non torna non chiama la macchina.
   */
  fun ok(
    seals: Map<String, Facts>, s: String, by: Who, at: Long, now: Long, t: Timing = Timing.REAL, checked: Boolean = false,
  ): Step {
    val b = Builder(seals, now, t)
    var f = b[s].saying(by, at)
    if (by == Who.ME) f = f.copy(hasOk = true)
    if (by == Who.PEER && checked) f = f.copy(checked = true)
    b[s] = f
    b.confirm(s)
    b.tidy()
    b.heal(s)
    return b.step()
  }

  /**
   * Un messaggio sigillato con [s]: dell'altra persona, o la copia di un mio. Fa partire il richiamo (una volta al
   * giorno). [checked] (F8.115d): il contenuto dell'altra persona si è aperto qui con la chiave.
   */
  fun sealed(
    seals: Map<String, Facts>, s: String, by: Who, at: Long, now: Long, t: Timing = Timing.REAL, checked: Boolean = false,
  ): Step {
    val b = Builder(seals, now, t)
    var f = b[s].saying(by, at)
    if (by == Who.PEER && checked) f = f.copy(checked = true)
    b[s] = f
    b.confirm(s)
    b.tidy()
    b.heal(s)
    b.recall(plain = false)
    return b.step()
  }

  /**
   * F8.115d (N1) · La chiave di [s] è appena arrivata qui (la parola della mia proposta su un altro mio dispositivo, o un
   * ripristino): chi usa la macchina ha controllato le prove tenute dei «sì» dell'altra persona, e [ok] dice se almeno
   * una tornava. Quelle che non tornano si buttano; se una torna, parte la conferma.
   */
  fun vouch(seals: Map<String, Facts>, s: String, ok: Boolean, now: Long, t: Timing = Timing.REAL): Step {
    val b = Builder(seals, now, t)
    if (ok && s in seals) b[s] = b[s].copy(checked = true)
    b.confirm(s)
    b.tidy()
    return b.step()
  }

  /** Un `sigillo-via`. */
  fun via(seals: Map<String, Facts>, s: String, now: Long, t: Timing = Timing.REAL): Step {
    val b = Builder(seals, now, t)
    b[s] = b[s].copy(removed = true)
    b.tidy()
    return b.step()
  }

  /** Un messaggio in chiaro arrivato (dell'altro, o la copia di un mio) dove la chat è ACTIVE: il richiamo (una volta l'ora). */
  fun plain(seals: Map<String, Facts>, now: Long, t: Timing = Timing.REAL): Step =
    Builder(seals, now, t).also { it.recall(plain = true) }.step()

  /** Ho appena mandato un messaggio sigillato: il richiamo, al più una volta al giorno. */
  fun sent(seals: Map<String, Facts>, now: Long, t: Timing = Timing.REAL): Step =
    Builder(seals, now, t).also { it.recall(plain = false) }.step()

  /**
   * `begin`: una mia proposta [s] nata adesso. `null` se lo stato non la permette (ACTIVE o INCOMPLETE: prima si toglie).
   * Se è mostrata una proposta dell'altra persona col nome più piccolo, la mia nasce già persa e non parte (nessuna
   * [Act.SendProposal]); altrimenti partono il via delle mie proposte in attesa e la proposta nuova.
   */
  fun begin(seals: Map<String, Facts>, s: String, now: Long, t: Timing = Timing.REAL): Step? {
    val st = state(seals, now, t)
    if (st is State.Active || st == State.Incomplete) return null
    val b = Builder(seals, now, t)
    if (st is State.Proposed && seals.getValue(st.s).author == Who.PEER && st.s < s) {
      b[s] = Facts(author = Who.ME, born = now, firstSeen = now, removed = true)
      return b.step()
    }
    for ((k, f) in seals) if (f.author == Who.ME && openProposal(f, now, t)) b.withdraw(k)
    b[s] = Facts(author = Who.ME, born = now, firstSeen = now, hasProposal = true, lastResend = now)
    b.acts += Act.SendProposal(s)
    return b.step()
  }

  /**
   * `enter` con la parola giusta per [s]. Se [s] è la proposta dell'altra persona mostrata qui (entro i 7 giorni, o
   * detta accettata), è il mio «sì»: il via delle mie proposte in attesa e [Act.SendOk]. Altrimenti i fatti non cambiano
   * (la chiave serve per leggere).
   */
  fun enter(seals: Map<String, Facts>, s: String, now: Long, t: Timing = Timing.REAL): Step {
    val b = Builder(seals, now, t)
    val st = state(seals, now, t)
    if (st != State.Proposed(s) || seals.getValue(s).author != Who.PEER) return b.step()
    for ((k, f) in seals) if (k != s && f.author == Who.ME && openProposal(f, now, t)) b.withdraw(k)
    b[s] = b[s].saying(Who.ME, now).copy(hasOk = true)
    b.acts += Act.SendOk(s)
    b.tidy()
    return b.step()
  }

  /**
   * Un sigillo dal descrittore: entrano i fatti veri e senza tempo che il descrittore porta (G4). F8.115d · Anche su un
   * sigillo già noto con gli stessi dati (il punto 5: un `removed` o un `active` arrivato dopo); e un descrittore della
   * mia persona con una mia proposta vince su una proposta dell'altra persona con lo stesso nome (N3).
   */
  fun restore(
    seals: Map<String, Facts>, s: String, author: Who, born: Long, state: String?, now: Long, t: Timing = Timing.REAL,
  ): Step {
    val b = Builder(seals, now, t)
    var f = b[s]
    if (f.author == null) f = f.copy(author = author, born = born, firstSeen = minOf(f.firstSeen ?: now, now))
    else if (author == Who.ME && f.author == Who.PEER) f = taken(f, born, now)
    if (f.author == Who.ME) f = f.copy(hasProposal = true)
    if (state == ACTIVE) f = f.saying(Who.ME, born)
    if (state == REMOVED) f = f.copy(removed = true)
    b[s] = f
    b.tidy()
    return b.step()
  }

  /** Dopo un ripristino: una mia proposta ripresa dal descrittore riparte subito, così chi ha il via me lo rimanda. */
  fun restarted(seals: Map<String, Facts>, s: String, now: Long, t: Timing = Timing.REAL): Step {
    val b = Builder(seals, now, t)
    val f = b[s]
    if (f.author == Who.ME && f.hasProposal && state(seals, now, t) == State.Proposed(s)) {
      b[s] = f.copy(lastResend = now)
      b.acts += Act.SendProposal(s)
    }
    return b.step()
  }

  /** «Togli il sigillo», «Annulla», «Rifiuta»: il via per il sigillo vivo e per le proposte in attesa. */
  fun remove(seals: Map<String, Facts>, now: Long, t: Timing = Timing.REAL): Step {
    val b = Builder(seals, now, t)
    for ((k, f) in seals) if ((consent(f) && !finished(seals, k)) || openProposal(f, now, t)) b.withdraw(k)
    return b.step()
  }

  /**
   * Il giro: la mia proposta mostrata, una volta al giorno fino alla scadenza; dopo l'attivazione di una mia proposta,
   * la stessa proposta fino a [Timing.echoes] volte, una al giorno (i dispositivi dell'altra persona che hanno il «sì»
   * lo rimandano); il via dei miei gesti, fino a [Timing.echoes] volte, uno al giorno.
   */
  fun pump(seals: Map<String, Facts>, now: Long, t: Timing = Timing.REAL): Step {
    val b = Builder(seals, now, t)
    when (val st = state(seals, now, t)) {
      is State.Proposed -> {
        val f = b[st.s]
        if (f.author == Who.ME && f.hasProposal && t.daily(f.lastResend, now)) {
          b[st.s] = f.copy(lastResend = now)
          b.acts += Act.SendProposal(st.s)
        }
      }
      is State.Active -> {
        val f = b[st.s]
        if (f.author == Who.ME && f.hasProposal && f.echoes < t.echoes && t.daily(f.lastResend, now)) {
          b[st.s] = f.copy(lastResend = now, echoes = f.echoes + 1)
          b.acts += Act.SendProposal(st.s)
        }
      }
      else -> Unit
    }
    // F8.115d · Una mia proposta detta accettata da un «sì» che qui non si controlla (il dispositivo senza la chiave) si
    // rimanda anche se non è quella mostrata: chi ha il «sì» lo rimanda a tutti i miei dispositivi, e quello con la
    // chiave lo controlla e manda la conferma. Senza, un «sì» arrivato solo dove la chiave non c'è non arriverebbe mai.
    for ((k, f) in b.seals.toList()) {
      if (f.author == Who.ME && f.hasProposal && !f.removed && Who.PEER in f.said && !consent(f) &&
        !finished(b.seals, k) && t.daily(f.lastResend, now)
      ) {
        b[k] = f.copy(lastResend = now)
        b.acts += Act.SendProposal(k)
      }
    }
    for ((k, f) in b.seals.toList()) {
      if (f.viaLeft > 0 && t.daily(f.lastVia, now)) {
        b[k] = f.copy(viaLeft = f.viaLeft - 1, lastVia = now)
        b.acts += Act.SendVia(k)
      }
    }
    return b.step()
  }

  // ── Nel file (lo Store vero e il finto) ──────────────────────────────────────────────────────────────────────────

  /** I fatti come JSON, per il file dello Store: senza chiavi né prove, solo fatti e conti. */
  fun encode(f: Facts): JsonObject = buildJsonObject {
    f.author?.let { put("by", it.wire) }
    f.born?.let { put("born", it) }
    f.firstSeen?.let { put("seen", it) }
    if (f.said.isNotEmpty()) putJsonArray("said") { Who.entries.filter { it in f.said }.forEach { add(JsonPrimitive(it.wire)) } }
    f.saidAt?.let { put("saidAt", it) }
    if (f.removed) put("removed", true)
    if (f.hasProposal) put("hasP", true)
    if (f.hasOk) put("hasOk", true)
    f.lastResend?.let { put("resend", it) }
    if (f.echoes != 0) put("echoes", f.echoes)
    f.lastOkResend?.let { put("okResend", it) }
    f.lastHeal?.let { put("heal", it) }
    f.lastRecall?.let { put("recall", it) }
    f.lastPlainRecall?.let { put("plainRecall", it) }
    if (f.viaLeft != 0) put("viaLeft", f.viaLeft)
    f.lastVia?.let { put("via", it) }
    if (f.checked) put("chk", true)
  }

  /** I fatti da [encode]; un valore che non torna vale come assente (un fatto in meno, mai uno in più). */
  fun decode(o: JsonObject): Facts {
    fun long(k: String) = (o[k] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
    fun int(k: String) = (o[k] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull ?: 0
    fun flag(k: String) = (o[k] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true
    fun who(e: Any?) = (e as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { w -> Who.entries.firstOrNull { it.wire == w } }
    val said = (o["said"] as? JsonArray)?.mapNotNull { who(it) }?.toSet().orEmpty()
    return Facts(
      author = who(o["by"]),
      born = long("born"),
      firstSeen = long("seen"),
      said = said,
      saidAt = long("saidAt").takeIf { said.isNotEmpty() },
      removed = flag("removed"),
      hasProposal = flag("hasP"),
      hasOk = flag("hasOk"),
      lastResend = long("resend"),
      echoes = int("echoes"),
      lastOkResend = long("okResend"),
      lastHeal = long("heal"),
      lastRecall = long("recall"),
      lastPlainRecall = long("plainRecall"),
      viaLeft = int("viaLeft"),
      lastVia = long("via"),
      checked = flag("chk"),
    ).let { if (it.said.isNotEmpty() && it.saidAt == null) it.copy(said = emptySet()) else it }
  }

  private val Who.wire: String get() = if (this == Who.ME) "me" else "peer"

  private class Builder(start: Map<String, Facts>, val now: Long, val t: Timing) {
    val seals = LinkedHashMap(start)
    val acts = ArrayList<Act>()

    operator fun get(s: String): Facts = seals[s] ?: Facts()

    operator fun set(s: String, f: Facts) {
      seals[s] = f
    }

    fun step() = Step(seals, acts)

    /** Un via da un gesto (o per una mia proposta superata): poi si rimanda, una volta al giorno. */
    fun withdraw(s: String) {
      this[s] = this[s].copy(removed = true, viaLeft = t.echoes, lastVia = now)
      acts += Act.SendVia(s)
    }

    /**
     * Una mia proposta in attesa, superata da un sigillo più nuovo già accettato, ha perso: le mando il via. F8.115d (N2)
     * · Anche un sigillo già accettato, superato da uno più nuovo accettato, riceve il via (da chiunque li veda tutti e
     * due): un dispositivo che sa del vecchio solo dal «sì», senza la sua proposta, altrimenti resterebbe a metà per
     * sempre.
     */
    fun tidy() {
      for ((k, f) in seals.toList()) {
        if (f.removed || f.author == null) continue
        if (seals.none { (j, g) -> j != k && g.author != null && consent(g) && newer(g, j, f, k) }) continue
        if ((f.author == Who.ME && openProposal(f, now, t)) || consent(f)) withdraw(k)
      }
    }

    /**
     * F8.115d (N1) · La conferma: qui c'è la prova controllata dell'altra persona su una mia proposta, e ancora nessun
     * «sì» della mia persona. Parte il «sì» della mia persona sulla mia proposta, all'altra persona e ai miei dispositivi,
     * che lo tengono e lo rimandano.
     */
    fun confirm(s: String) {
      val f = seals[s] ?: return
      // F8.115e (3a) · Non per una proposta già tolta: la conferma non serve più a nessuno.
      if (f.author == Who.ME && !f.removed && f.checked && Who.PEER in f.said && !f.hasOk) {
        this[s] = f.copy(hasOk = true)
        acts += Act.SendOk(s)
      }
    }

    fun resendOk(s: String) {
      val f = this[s]
      if (f.hasOk && t.hourly(f.lastOkResend, now)) {
        this[s] = f.copy(lastOkResend = now)
        acts += Act.SendOk(s)
      }
    }

    /** Il via di ritorno: solo da chi **ha** un via, e rimanda quello (al più una volta l'ora). */
    fun heal(s: String) {
      val f = this[s]
      if (f.removed && t.hourly(f.lastHeal, now)) {
        this[s] = f.copy(lastHeal = now)
        acts += Act.SendVia(s)
      }
    }

    /** Il richiamo (C3, R1): dove la chat è ACTIVE si rimanda la propria prova, la proposta o il «sì» della mia persona. */
    fun recall(plain: Boolean) {
      val st = state(seals, now, t) as? State.Active ?: return
      val f = this[st.s]
      if (plain) {
        if (!t.hourly(f.lastPlainRecall, now)) return
        this[st.s] = f.copy(lastPlainRecall = now)
      } else {
        if (!t.daily(f.lastRecall, now)) return
        this[st.s] = f.copy(lastRecall = now)
      }
      if (f.author == Who.ME && f.hasProposal) acts += Act.SendProposal(st.s)
      if (f.hasOk) acts += Act.SendOk(st.s)
    }
  }
}
