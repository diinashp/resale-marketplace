package ru.shpakova.marketplace.clients

import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

class GrpcRetryPolicy(
    private val timeoutMillis: Long = 3_000,
    private val maxAttempts: Int = 3,
    private val backoffMillis: Long = 100,
) {
    init {
        require(timeoutMillis > 0 && maxAttempts in 1..5 && backoffMillis >= 0)
    }

    suspend fun <T> execute(call: suspend (Long) -> T): T {
        for (attempt in 0 until maxAttempts) {
            try {
                return call(timeoutMillis)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (!isRetryable(error) || attempt == maxAttempts - 1) throw error
                delay(backoffMillis * (1L shl attempt))
            }
        }
        error("Retry attempts exhausted")
    }

    companion object {
        fun isRetryable(error: Throwable): Boolean =
            (error is StatusException || error is StatusRuntimeException) &&
                Status.fromThrowable(error).code in
                setOf(
                    Status.Code.UNAVAILABLE,
                    Status.Code.DEADLINE_EXCEEDED,
                    Status.Code.RESOURCE_EXHAUSTED,
                    Status.Code.INTERNAL,
                    Status.Code.UNKNOWN,
                    Status.Code.CANCELLED,
                    Status.Code.ABORTED,
                )
    }
}
