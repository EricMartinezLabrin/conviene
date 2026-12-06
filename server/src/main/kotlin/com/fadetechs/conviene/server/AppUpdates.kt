package com.fadetechs.conviene.server

import com.fadetechs.conviene.core.AppRelease
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

internal fun configuredAppRelease(settings: ServerEnvironment): AppRelease? {
    val fields = listOf("ANDROID_VERSION_CODE", "ANDROID_VERSION_NAME", "ANDROID_APK_URL", "ANDROID_RELEASE_NOTES")
    if (fields.all { settings.value(it) == null }) return null
    return AppRelease(settings.required("ANDROID_VERSION_CODE").toInt(), settings.required("ANDROID_VERSION_NAME"),
        settings.required("ANDROID_APK_URL"), settings.value("ANDROID_RELEASE_NOTES").orEmpty()).also { it.validate() }
}

fun Application.appUpdateApi(release: AppRelease?) {
    release?.validate()
    routing {
        get("/v1/app/version") {
            call.response.headers.append(HttpHeaders.CacheControl, "no-store")
            if (release == null) call.respond(HttpStatusCode.NoContent) else call.respond(release)
        }
    }
}
