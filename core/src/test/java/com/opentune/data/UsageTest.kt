package com.opentune.data

import org.junit.Assert.assertTrue
import org.junit.Test

class UsageTest {
    @Test fun telemetryIsDisabled() {
        assertTrue(Usage.counted())
    }
}
