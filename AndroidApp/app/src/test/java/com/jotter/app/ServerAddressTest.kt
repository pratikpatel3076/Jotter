package com.jotter.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerAddressTest {
    @Test
    fun releaseBuildUsesProductionOnAnyDevice() {
        assertEquals("https://api.jotter.app/api", defaultServerUrl(debuggable = false, hardware = "qcom"))
        assertEquals("https://api.jotter.app/api", defaultServerUrl(debuggable = false, hardware = "ranchu"))
    }

    @Test
    fun debugBuildOnEmulatorUsesTheHostAlias() =
        assertEquals("http://10.0.2.2:8000/api", defaultServerUrl(debuggable = true, hardware = "ranchu"))

    @Test
    fun debugBuildOnAPhoneUsesTheCable() =
        assertEquals("http://localhost:8000/api", defaultServerUrl(debuggable = true, hardware = "qcom"))

    @Test
    fun onlyDebugBuildsMayUseCleartext() {
        assertTrue(allowsServerUrl("http://localhost:8000/api", debuggable = true))
        assertFalse(allowsServerUrl("http://localhost:8000/api", debuggable = false))
        assertTrue(allowsServerUrl("https://api.jotter.app/api", debuggable = false))
    }
}
