package com.stellarelite.core.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpdateCheckerTest {
    private val manifest = """
        {
          "passenger": { "file": "stellar-elite-passenger.apk", "version": "0.1.12", "build": 12, "beta": true, "size": "18.0 MB", "updated": "2026-12-03" },
          "driver": { "file": "stellar-elite-driver.apk", "version": "0.1.12", "build": 12 },
          "future_field": { "file": "x", "version": "1", "build": 1, "unknown": 1 }
        }
    """.trimIndent()
    private val checker = UpdateChecker()

    @Test
    fun newerBuildIsOffered() {
        val r = checker.newerRelease(manifest, AppBuildInfo("passenger", 10))
        assertEquals("0.1.12", r?.version)
        assertEquals("https://www.app.stellarelite-xingyuzhenlv.com/files/stellar-elite-passenger.apk?v=0.1.12", r?.downloadUrl)
    }

    @Test
    fun sameOrOlderBuildIsIgnored() {
        assertNull(checker.newerRelease(manifest, AppBuildInfo("driver", 12)))
        assertNull(checker.newerRelease(manifest, AppBuildInfo("driver", 20)))
    }

    @Test
    fun unknownAppIsIgnored() {
        assertNull(checker.newerRelease(manifest, AppBuildInfo("admin_mac", 1)))
    }
}
