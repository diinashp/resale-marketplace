package ru.shpakova.marketplace.outbox

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OutboxPublisherTest {
    @Test
    fun limitsConcurrentSends() {
        val store = FakeStore(8)
        val active = AtomicInteger()
        val maximum = AtomicInteger()
        val publisher =
            ReservationEventPublisher {
                val current = active.incrementAndGet()
                maximum.updateAndGet { previous -> maxOf(previous, current) }
                try {
                    delay(30)
                } finally {
                    active.decrementAndGet()
                }
            }
        val worker = OutboxPublisher(store, publisher, 10, 2, 2_000, 2_000)
        worker.start()
        try {
            assertTrue(store.completed.await(5, TimeUnit.SECONDS))
            assertTrue(maximum.get() in 1..2)
        } finally {
            worker.stop()
        }
        assertEquals(0, active.get())
        assertFalse(worker.isRunning)
    }

    @Test
    fun shutdownWaitsForActiveSend() {
        val store = FakeStore(1)
        val started = CountDownLatch(1)
        val release = CompletableDeferred<Unit>()
        val publisher =
            ReservationEventPublisher {
                started.countDown()
                release.await()
            }
        val worker = OutboxPublisher(store, publisher, 10, 1, 5_000, 3_000)
        val executor = Executors.newSingleThreadExecutor()
        worker.start()
        try {
            assertTrue(started.await(3, TimeUnit.SECONDS))
            val stopping = CountDownLatch(1)
            val stopped =
                executor.submit {
                    stopping.countDown()
                    worker.stop()
                }
            assertTrue(stopping.await(1, TimeUnit.SECONDS))
            assertFalse(stopped.isDone)
            release.complete(Unit)
            stopped.get(4, TimeUnit.SECONDS)
            assertTrue(store.rows.isEmpty())
        } finally {
            release.complete(Unit)
            worker.stop()
            executor.shutdownNow()
        }
    }

    @Test
    fun forcedCancellationLeavesEventForRestart() {
        val store = FakeStore(1)
        val started = CountDownLatch(1)
        val worker =
            OutboxPublisher(
                store,
                ReservationEventPublisher {
                    started.countDown()
                    awaitCancellation()
                },
                10,
                1,
                10_000,
                100,
            )
        worker.start()
        assertTrue(started.await(3, TimeUnit.SECONDS))
        worker.stop()
        assertEquals(1, store.rows.size)
        store.expireClaims()
        val restarted = OutboxPublisher(store, ReservationEventPublisher { }, 10, 1, 1_000, 1_000)
        restarted.start()
        try {
            assertTrue(store.completed.await(3, TimeUnit.SECONDS))
            assertTrue(store.rows.isEmpty())
        } finally {
            restarted.stop()
        }
    }

    private class FakeStore(
        size: Int,
    ) : OutboxStore {
        val rows = ConcurrentHashMap<UUID, OutboxMessage>()
        private val claims = ConcurrentHashMap.newKeySet<UUID>()
        val completed = CountDownLatch(size)

        init {
            repeat(size) {
                val id = UUID.randomUUID()
                rows[id] = OutboxMessage(id, UUID.randomUUID(), byteArrayOf(), UUID.randomUUID(), 1)
            }
        }

        fun expireClaims() {
            claims.clear()
        }

        override fun dueIds(limit: Int): List<UUID> = rows.keys.filter { it !in claims }.take(limit)

        override fun claim(id: UUID): OutboxMessage? = if (claims.add(id)) rows[id] else null

        override fun published(message: OutboxMessage) {
            if (rows.remove(message.eventId) != null) completed.countDown()
        }

        override fun retry(message: OutboxMessage) {
            claims.remove(message.eventId)
        }
    }
}
