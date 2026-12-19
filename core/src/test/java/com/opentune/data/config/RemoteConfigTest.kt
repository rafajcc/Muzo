package com.opentune.data.config

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class RemoteConfigTest {
    @Test fun defaultsUseLocalConfiguration() {
        assertNull(AppConfig().sources)
        assertEquals(RemoteConfigProtocol.sectionIds, AppConfig().sections.map { it.id })
    }
}
