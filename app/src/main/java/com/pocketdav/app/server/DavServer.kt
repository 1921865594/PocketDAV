package com.pocketdav.app.server

import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import java.io.IOException
import java.net.BindException

class DavServer(private val config: ServerConfig, listener: DavListener) {

    private val handler = DavHandler(config, listener)
    private var server: EmbeddedServer<*, *>? = null

    /** The actual TCP port selected for this server after resolving any conflict. */
    var boundPort: Int = 0
        private set

    /** Starts listening on all interfaces, automatically falling back if the preferred port is busy. */
    fun start() {
        if (server != null) return

        var lastBindError: Throwable? = null
        val attemptedPorts = LinkedHashSet<Int>()
        repeat(PortSelectorCandidateLimit) {
            val candidate = try {
                PortSelector.findAvailablePort(
                    preferredPort = config.port,
                    reservedPorts = config.reservedPorts + attemptedPorts,
                )
            } catch (e: IOException) {
                throw IOException(
                    "Unable to start WebDAV on configured port ${config.port}; no available fallback port was found.",
                    lastBindError ?: e,
                )
            }

            attemptedPorts += candidate
            try {
                val instance = embeddedServer(CIO, port = candidate, host = "0.0.0.0") {
                    intercept(ApplicationCallPipeline.Call) {
                        handler.handle(call)
                        finish()
                    }
                }.start(wait = false)
                server = instance
                boundPort = candidate
                return
            } catch (e: Throwable) {
                if (!e.isAddressInUse()) throw e
                lastBindError = e
            }
        }

        throw IOException(
            "WebDAV port ${config.port} and fallback ports are already in use. Choose another port in Settings.",
            lastBindError,
        )
    }

    fun stop() {
        server?.stop(gracePeriodMillis = 300, timeoutMillis = 1500)
        server = null
        boundPort = 0
    }

    private fun Throwable.isAddressInUse(): Boolean {
        var current: Throwable? = this
        while (current != null) {
            if (current is BindException || current.message.orEmpty().contains("address already in use", ignoreCase = true) ||
                current.message.orEmpty().contains("port is already in use", ignoreCase = true)
            ) return true
            current = current.cause
        }
        return false
    }

    private companion object {
        const val PortSelectorCandidateLimit = 128
    }
}
