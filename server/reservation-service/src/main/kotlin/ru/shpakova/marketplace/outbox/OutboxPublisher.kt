package ru.shpakova.marketplace.outbox

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.SmartLifecycle
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class OutboxPublisher(
    private val store: OutboxStore,
    private val publisher: ReservationEventPublisher,
    @param:Value("\${outbox.poll-ms:1000}") private val pollMillis: Long,
    @Value("\${outbox.parallelism:4}") parallelism: Int,
    @param:Value("\${outbox.publish-timeout-ms:12000}") private val publishTimeout: Long,
    @param:Value("\${outbox.shutdown-timeout-ms:15000}") private val shutdownTimeout: Long,
) : SmartLifecycle {
    private val logger = LoggerFactory.getLogger(OutboxPublisher::class.java)
    private val semaphore = Semaphore(parallelism)
    private var scope: CoroutineScope? = null
    private var job: Job? = null

    @Volatile
    private var running = false

    init {
        require(pollMillis > 0 && parallelism > 0 && publishTimeout > 0 && shutdownTimeout > 0)
    }

    override fun start() {
        if (isRunning) return
        running = true
        val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope = workerScope
        job =
            workerScope.launch {
                while (isActive && running) {
                    try {
                        val ids = withContext(Dispatchers.IO) { store.dueIds(40) }
                        coroutineScope {
                            for (id in ids) {
                                launch {
                                    semaphore.withPermit {
                                        if (!running) return@withPermit
                                        try {
                                            publishOne(id)
                                        } catch (error: CancellationException) {
                                            throw error
                                        } catch (error: Exception) {
                                            logger.warn("Outbox event remains pending: {}", id, error)
                                        }
                                    }
                                }
                            }
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        logger.warn("Unable to read reservation outbox", error)
                    }
                    if (running) delay(pollMillis)
                }
            }
    }

    private suspend fun publishOne(id: UUID) {
        val message = withContext(Dispatchers.IO) { store.claim(id) } ?: return
        try {
            withTimeout(publishTimeout) { publisher.publish(message) }
        } catch (error: TimeoutCancellationException) {
            withContext(Dispatchers.IO) { store.retry(message) }
            return
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            logger.warn("Kafka send failed for event {}", message.eventId, error)
            withContext(Dispatchers.IO) { store.retry(message) }
            return
        }
        withContext(Dispatchers.IO) { store.published(message) }
    }

    override fun getPhase(): Int = 0

    override fun isRunning(): Boolean = running && job?.isActive == true

    override fun stop() {
        running = false
        val worker = job
        runBlocking {
            val finished =
                withTimeoutOrNull(shutdownTimeout) {
                    worker?.join()
                    true
                } ?: false
            if (!finished) {
                scope?.cancel()
                withTimeoutOrNull(6_000) { worker?.join() }
            }
        }
        scope?.cancel()
        scope = null
        job = null
    }
}
