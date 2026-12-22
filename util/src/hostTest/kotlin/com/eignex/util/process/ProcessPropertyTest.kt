package com.eignex.util.process

import kotlin.test.Test
import kotlin.test.assertNull

internal class ProcessPropertyTest {
    @Test
    fun embeddedNullDoesNotLookUpTheEnvironmentNamePrefix() {
        assertNull(processProperty("path\u0000suffix"))
    }
}
