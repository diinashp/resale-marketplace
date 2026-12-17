package ru.shpakova.marketplace.clients

import io.grpc.Status
import io.grpc.StatusException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class GrpcRetryPolicyTest {
    @Test
    fun retriesTemporaryFailureWithinLimit() =
        runBlocking {
            var calls = 0
            val result =
                GrpcRetryPolicy(500, 3, 0).execute {
                    calls += 1
                    if (calls < 3) throw Status.UNAVAILABLE.asException()
                    "ok"
                }
            assertEquals("ok", result)
            assertEquals(3, calls)
        }

    @Test
    fun stopsAfterConfiguredAttemptCount() =
        runBlocking {
            var calls = 0
            assertFailsWith<StatusException> {
                GrpcRetryPolicy(500, 3, 0).execute<Unit> {
                    calls += 1
                    throw Status.DEADLINE_EXCEEDED.asException()
                }
            }
            assertEquals(3, calls)
        }

    @Test
    fun doesNotRetryBusinessRejection() =
        runBlocking {
            var calls = 0
            assertFailsWith<StatusException> {
                GrpcRetryPolicy(500, 3, 0).execute<Unit> {
                    calls += 1
                    throw Status.FAILED_PRECONDITION.asException()
                }
            }
            assertEquals(1, calls)
        }

    @Test
    fun cancellationStopsRetries() =
        runBlocking {
            var calls = 0
            assertFailsWith<CancellationException> {
                GrpcRetryPolicy(500, 3, 0).execute<Unit> {
                    calls += 1
                    throw CancellationException("Request cancelled")
                }
            }
            assertEquals(1, calls)
        }
}
