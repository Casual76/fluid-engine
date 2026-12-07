package dev.antigravity.fluidengine.people

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.antigravity.fluidengine.people.groups.PeopleGroups
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Lo Store che tiene le persone: di solito la sua `Application`. Il lavoro di WorkManager parte anche a Store chiuso, in
 * un processo nuovo, e chiede qui il client (`null` se la persona non c'è ancora o nessuno è entrato).
 *
 * F8.126b · Uno Store con la Chat dà un client **già collegato al gestore della Chat** (`PeopleChatMethods.attach`):
 * il guardiano rimette d'accordo i due archivi prima del primo svuotamento anche qui, senza che Mail chiami niente.
 */
interface PeopleWorkHost {
  fun peopleClient(): PeopleClient?

  /**
   * F8.132b · Il motore dei gruppi della persona di [peopleClient] (`null` se lo Store non ha i gruppi accesi). Con il
   * motore, la coda in sottofondo passa da `PeopleGroups.flush`: le PMX1 di un gruppo partono solo dopo aver riletto la
   * sua fila (§ 3.8 punto 7). Senza, i messaggi dei gruppi aspettano il giro del motore nello Store.
   */
  fun peopleGroups(): PeopleGroups? = null
}

/**
 * La coda in uscita in sottofondo (critica M3): manda le buste già chiuse e firmate. Senza rete chiede di riprovare
 * (WorkManager riparte quando la rete torna, con pause crescenti); quello che resta per un tetto o una casella piena lo
 * riprende il lavoro successivo, che la coda stessa chiede all'ora giusta. Non apre mai la radice: col telefono in tasca
 * va come a telefono sbloccato (Q7 A).
 */
class PeopleOutboxWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result {
    val host = applicationContext as? PeopleWorkHost ?: return Result.success()
    val client = host.peopleClient() ?: return Result.success()
    val groups = host.peopleGroups()?.takeIf { it.isFor(client) }
    val report = try {
      // R2 · Una richiesta nuova sostituisce questo lavoro (REPLACE, così vale l'ora più vicina): la coda finisce comunque
      // il giro e lo salva, senza fermarsi fra una busta partita e la sua riga tolta (i doppioni di prima).
      // F8.132b · Con i gruppi, dal motore: rilegge la fila dei gruppi con messaggi in coda prima di mandarli. F8.132c ·
      // Sol B1: senza motore (non ancora costruito, o di un altro cliente) le PMX1 dei gruppi restano in coda.
      withContext(NonCancellable) { groups?.flushForWork() ?: client.flush() }
    } catch (_: PersonLockedException) {
      // Prima del primo sblocco la posta non si apre: si riprova dopo.
      return Result.retry()
    } catch (_: IOException) {
      return Result.retry()
    }
    return if (report.offline) Result.retry() else Result.success()
  }
}

/** L'[OutboxScheduler] con WorkManager: un lavoro unico ([UNIQUE]) con la rete come vincolo. */
object PeopleWork {
  const val UNIQUE = "pampa-persone-coda"

  val constraints: Constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

  /** Chiede di riprovare la coda fra [delayMillis]; l'ultima richiesta sostituisce quella in attesa. */
  fun request(context: Context, delayMillis: Long) {
    val work = OneTimeWorkRequestBuilder<PeopleOutboxWorker>()
      .setConstraints(constraints)
      .setInitialDelay(delayMillis.coerceAtLeast(0), TimeUnit.MILLISECONDS)
      .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
      .build()
    WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(UNIQUE, ExistingWorkPolicy.REPLACE, work)
  }

  /** Lo scheduler da passare a [PeopleClient]. */
  fun scheduler(context: Context): OutboxScheduler {
    val app = context.applicationContext
    return OutboxScheduler { delay -> request(app, delay) }
  }
}
