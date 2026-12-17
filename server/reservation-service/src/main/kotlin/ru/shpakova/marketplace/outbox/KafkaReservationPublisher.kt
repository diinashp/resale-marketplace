package ru.shpakova.marketplace.outbox

import jakarta.annotation.PreDestroy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.ProducerConfig
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.common.serialization.ByteArraySerializer
import org.apache.kafka.common.serialization.StringSerializer
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.Properties
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Component
class KafkaReservationPublisher(
    @Value("\${events.kafka.bootstrap-servers}") bootstrapServers: String,
    @param:Value("\${events.kafka.topic:reservation-events}") private val topic: String,
    @Value("\${events.kafka.delivery-timeout-ms:10000}") deliveryTimeout: Int,
    @Value("\${events.kafka.request-timeout-ms:3000}") requestTimeout: Int,
    @Value("\${events.kafka.max-block-ms:1000}") maxBlock: Long,
) : ReservationEventPublisher {
    private val producer =
        KafkaProducer<String, ByteArray>(
            Properties().apply {
                put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers)
                put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer::class.java.name)
                put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer::class.java.name)
                put(ProducerConfig.ACKS_CONFIG, "all")
                put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true)
                put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, deliveryTimeout)
                put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, requestTimeout)
                put(ProducerConfig.MAX_BLOCK_MS_CONFIG, maxBlock)
                put(ProducerConfig.LINGER_MS_CONFIG, 0)
            },
        )

    override suspend fun publish(message: OutboxMessage): Unit =
        withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { continuation ->
                try {
                    producer.send(ProducerRecord(topic, message.reservationId.toString(), message.payload)) { _, error ->
                        if (error == null) continuation.resume(Unit) else continuation.resumeWithException(error)
                    }
                } catch (error: Exception) {
                    continuation.resumeWithException(error)
                }
            }
        }

    @PreDestroy
    fun close() {
        producer.close(Duration.ofSeconds(5))
    }
}
