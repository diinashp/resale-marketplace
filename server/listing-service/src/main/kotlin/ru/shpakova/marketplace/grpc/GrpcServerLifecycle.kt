package ru.shpakova.marketplace.grpc

import io.grpc.Server
import io.grpc.ServerBuilder
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.SmartLifecycle
import org.springframework.stereotype.Component
import java.util.concurrent.TimeUnit

@Component
class GrpcServerLifecycle(
    private val handler: ListingGrpcHandler,
    @param:Value("\${grpc.port}") private val configuredPort: Int,
) : SmartLifecycle {
    private val logger = LoggerFactory.getLogger(GrpcServerLifecycle::class.java)

    @Volatile
    private var server: Server? = null

    val port: Int
        get() = checkNotNull(server) { "gRPC server has not started" }.port

    override fun start() {
        server =
            ServerBuilder
                .forPort(configuredPort)
                .addService(handler)
                .build()
                .start()
        logger.info("Listing gRPC server listening on port {}", port)
    }

    override fun isRunning(): Boolean = server?.let { !it.isShutdown } ?: false

    override fun stop() {
        val activeServer = server ?: return
        activeServer.shutdown()

        try {
            if (!activeServer.awaitTermination(20, TimeUnit.SECONDS)) {
                activeServer.shutdownNow()
                activeServer.awaitTermination(5, TimeUnit.SECONDS)
            }
        } catch (_: InterruptedException) {
            activeServer.shutdownNow()
            Thread.currentThread().interrupt()
        }
    }
}
