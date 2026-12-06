package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.AppRelease
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.testing.*
import kotlinx.serialization.json.Json
import kotlin.test.*

class AppUpdatesTest {
    @Test fun missingOrIncompleteConfigurationCannotAdvertiseAnUpdate() {
        val directory = java.nio.file.Files.createTempDirectory("conviene-update-test")
        try {
            assertNull(configuredAppRelease(ServerEnvironment.load(directory, emptyMap())))
            assertFailsWith<IllegalStateException> {
                configuredAppRelease(ServerEnvironment.load(directory, mapOf("ANDROID_VERSION_CODE" to "2")))
            }
        } finally { java.nio.file.Files.delete(directory) }
    }
    @Test fun noPublishedVersionReturnsNoContent() = testApplication {
        application { appUpdateApi(null) }
        assertEquals(HttpStatusCode.NoContent, client.get("/v1/app/version").status)
    }
    @Test fun publishesOnlyPublicMetadataWithoutCaching() = testApplication {
        val release = AppRelease(2, "1.0.1", "https://conviene.fadetechs.com/descargas/app.apk", "Mejoras")
        application { install(ContentNegotiation) { json() }; appUpdateApi(release) }
        val response = client.get("/v1/app/version")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("no-store", response.headers[HttpHeaders.CacheControl])
        assertEquals(release, Json.decodeFromString<AppRelease>(response.bodyAsText()))
    }
}
