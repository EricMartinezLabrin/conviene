package com.fadetechs.conviene.core

import kotlin.test.*

class AppReleaseTest {
    private val release = AppRelease(2, "1.0.1", "https://conviene.fadetechs.com/descargas/conviene-1.0.1.apk")
    @Test fun comparesCodesRatherThanVersionLabels() {
        assertTrue(release.newerThan(1)); assertFalse(release.newerThan(2)); assertFalse(release.newerThan(3))
    }
    @Test fun rejectsUntrustedAndMalformedDownloadDestinations() {
        listOf("http://conviene.fadetechs.com/descargas/app.apk", "https://other.example/descargas/app.apk",
            "https://conviene.fadetechs.com.evil.example/descargas/app.apk", "https://user@conviene.fadetechs.com/descargas/app.apk",
            "https://conviene.fadetechs.com/descargas/app.apk?redirect=evil", "https://conviene.fadetechs.com/descargas/app.exe",
            "https://conviene.fadetechs.com:444/descargas/app.apk").forEach { url ->
            assertFailsWith<IllegalArgumentException> { release.copy(downloadUrl = url).validate() }
        }
        assertFailsWith<IllegalArgumentException> { release.copy(versionCode = 0).validate() }
        assertFailsWith<IllegalArgumentException> { release.copy(notes = "x".repeat(2001)).validate() }
    }
}
