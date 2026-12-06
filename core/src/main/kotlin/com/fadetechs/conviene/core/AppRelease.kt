package com.fadetechs.conviene.core

import kotlinx.serialization.Serializable
import java.net.URI

/** Public metadata only. Android still verifies the installed package and signing certificate. */
@Serializable data class AppRelease(val versionCode: Int, val versionName: String, val downloadUrl: String, val notes: String = "") {
    fun validate() {
        require(versionCode > 0 && versionName.isNotBlank() && versionName.length <= 80 && notes.length <= 2000)
        val url = URI(downloadUrl)
        require(url.scheme == "https" && url.host == "conviene.fadetechs.com" && url.port in setOf(-1, 443) &&
            url.rawUserInfo == null && url.rawQuery == null && url.rawFragment == null &&
            url.path.startsWith("/descargas/") && url.path.endsWith(".apk")) { "APK must use the official HTTPS download host" }
    }
    fun newerThan(installedVersion: Int): Boolean { validate(); return versionCode > installedVersion }
}
