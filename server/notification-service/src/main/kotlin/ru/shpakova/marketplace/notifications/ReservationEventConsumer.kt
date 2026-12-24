package ru.shpakova.marketplace.notifications

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.consumer.ConsumerRecords
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.common.errors.WakeupException
import org.apache.kafka.common.serialization.ByteArrayDeserializer
import org.apache.kafka.common.serialization.StringDeserializer
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.SmartLifecycle
import org.springframework.stereotype.Component
import ru.shpakova.marketplace.contracts.events.v1.ReservationEvent
import java.time.Duration
import java.util.Properties

@Component
class ReservationEventConsumer(
    private val store: NotificationStore,
    @Value("\${events.kafka.bootstrap-servers}") bootstrapServers: String,
    @param:Value("\${events.kafka.topic:reservation-events}") private val topic: String,
    @Value("\${events.kafka.group-id:marketplace-notifications}") group: String,
) : SmartLifecycle {
    private val logger = LoggerFactory.getLogger(ReservationEventConsumer::class.java)
    private val consumer =
        KafkaConsumer<String, ByteArray>(
            Properties().apply {
                put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers)
                put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer::class.java.name)
                put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer::class.java.name)
                put(ConsumerConfig.GROUP_ID_CONFIG, group)
                put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false)
                put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest")
                put(ConsumerConfig.ALLOW_AUTO_CREATE_TOPICS_CONFIG, false)
                put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 25)
                put(ConsumerConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, 3000)
                put(ConsumerConfig.REQUEST_TIMEOUT_MS_CONFIG, 3000)
                put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed")
                put("group.protocol", "classic")
            },
        )
    private var scope: CoroutineScope? = null
    private var job: Job? = null

    @Volatile
    private var running = false

    override fun start() {
        if (isRunning) return
        running = true
        val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = workerScope
        job =
            workerScope.launch {
                try {
                    consumer.subscribe(listOf(topic))
                    while (running && isActive) {
                        var records: ConsumerRecords<String, ByteArray>? = null
                        try {
                            records = consumer.poll(Duration.ofMillis(500))
                            if (records.isEmpty) continue
                            for (record in records) {
                                if (!running) throw CancellationException("Notification consumer is stopping")
                                store.accept(ReservationEvent.parseFrom(record.value()))
                            }
                            consumer.commitSync(Duration.ofSeconds(3))
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: WakeupException) {
                            if (running) throw error
                        } catch (error: Exception) {
                            logger.warn("Notification delivery will be retried", error)
                            if (records != null) rewind(records)
                            if (running) delay(1000)
                        }
                    }
                } finally {
                    withContext(NonCancellable + Dispatchers.IO) { consumer.close(Duration.ofSeconds(5)) }
                }
            }
    }

    private fun rewind(records: ConsumerRecords<String, ByteArray>) {
        val assigned = consumer.assignment()
        for (partition in records.partitions()) {
            if (partition in assigned) consumer.seek(partition, records.records(partition).first().offset())
        }
    }

    override fun getPhase(): Int = 0

    override fun isRunning(): Boolean = running && job?.isActive == true

    override fun stop() {
        running = false
        consumer.wakeup()
        runBlocking {
            val finished =
                withTimeoutOrNull(15_000) {
                    job?.join()
                    true
                } ?: false
            if (!finished) {
                scope?.cancel()
                withTimeoutOrNull(6_000) { job?.join() }
            }
        }
        scope?.cancel()
        scope = null
        job = null
    }
}
