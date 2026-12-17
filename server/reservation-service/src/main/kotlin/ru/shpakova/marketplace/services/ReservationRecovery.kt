package ru.shpakova.marketplace.services

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.SmartLifecycle
import org.springframework.stereotype.Component

@Component
class ReservationRecovery(
    private val store: ReservationStore,
    private val processor: ReservationProcessor,
    @param:Value("\${reservation.workflow.poll-ms:1000}") private val pollMillis: Long,
    @Value("\${reservation.workflow.parallelism:4}") parallelism: Int,
) : SmartLifecycle {
    private val logger = LoggerFactory.getLogger(ReservationRecovery::class.java)
    private val semaphore = Semaphore(parallelism)
    private var scope: CoroutineScope? = null

    @Volatile
    private var job: Job? = null

    init {
        require(pollMillis > 0 && parallelism > 0)
    }

    override fun start() {
        if (isRunning) return
        val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope = workerScope
        job =
            workerScope.launch {
                while (isActive) {
                    try {
                        val ids = withContext(Dispatchers.IO) { store.dueIds(40) }
                        coroutineScope {
                            for (id in ids) {
                                launch {
                                    semaphore.withPermit {
                                        try {
                                            processor.process(id)
                                        } catch (error: CancellationException) {
                                            throw error
                                        } catch (error: Exception) {
                                            logger.warn("Reservation recovery failed: {}", id, error)
                                        }
                                    }
                                }
                            }
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        logger.warn("Unable to read pending reservations", error)
                    }
                    delay(pollMillis)
                }
            }
    }

    override fun getPhase(): Int = 0

    override fun isRunning(): Boolean = job?.isActive == true

    override fun stop() {
        scope?.cancel()
        runBlocking { withTimeoutOrNull(10_000) { job?.join() } }
        scope = null
        job = null
    }
}
