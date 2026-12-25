package com.pocketdav.app.server

import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket

/**
 * Finds a free TCP port for WebDAV, preferring the port configured by the user.
 * The check socket is closed before Ktor binds; DavServer also retries only if
 * Ktor reports an address-in-use error, covering the small check/bind race.
 */
internal object PortSelector {
    private const val MIN_PORT = 1024
    private const val MAX_PORT = 65535
    private const val MAX_CANDIDATES = 128

    fun findAvailablePort(preferredPort: Int, reservedPorts: Set<Int> = emptySet()): Int {
        require(preferredPort in MIN_PORT..MAX_PORT) { "Port must be in $MIN_PORT..$MAX_PORT" }

        val rangeSize = MAX_PORT - MIN_PORT + 1
        repeat(MAX_CANDIDATES) { offset ->
            val candidate = MIN_PORT + (preferredPort - MIN_PORT + offset) % rangeSize
            if (candidate in reservedPorts) return@repeat
            if (canBind(candidate)) return candidate
        }

        throw IOException(
            "WebDAV port $preferredPort and the next ${MAX_CANDIDATES - 1} fallback ports are unavailable. " +
                "Choose another port in Settings."
        )
    }

    private fun canBind(port: Int): Boolean = try {
        ServerSocket().use { socket ->
            socket.reuseAddress = false
            socket.bind(InetSocketAddress("0.0.0.0", port))
        }
        true
    } catch (_: IOException) {
        false
    }
}
