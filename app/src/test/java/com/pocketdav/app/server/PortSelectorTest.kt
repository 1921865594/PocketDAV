package com.pocketdav.app.server

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.ServerSocket

class PortSelectorTest {

    @Test
    fun occupiedPreferredPortFallsBackToAnotherAvailablePort() {
        ServerSocket().use { occupiedSocket ->
            occupiedSocket.reuseAddress = false
            occupiedSocket.bind(InetSocketAddress("0.0.0.0", 0))
            val occupiedPort = occupiedSocket.localPort

            val selectedPort = PortSelector.findAvailablePort(occupiedPort)

            assertNotEquals(occupiedPort, selectedPort)
            assertTrue(selectedPort in 1024..65535)
        }
    }

    @Test
    fun reservedPortIsSkipped() {
        val preferredPort = PortSelector.findAvailablePort(8080)
        val selectedPort = PortSelector.findAvailablePort(
            preferredPort = preferredPort,
            reservedPorts = setOf(preferredPort),
        )

        assertNotEquals(preferredPort, selectedPort)
    }
}
