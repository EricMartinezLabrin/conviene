package com.fadetechs.conviene.data

import com.fadetechs.conviene.BuildConfig
import com.fadetechs.conviene.core.AppRelease
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import javax.inject.Inject

class AppUpdateClient @Inject constructor() {
    suspend fun latest(): AppRelease? = withContext(Dispatchers.IO) {
        val base = marketEndpoint(BuildConfig.BILLING_API_URL, false)
        val connection = URI(base.toString().trimEnd('/') + "/v1/app/version").toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.instanceFollowRedirects = false
            when (connection.responseCode) {
                204, 404 -> null // Compatible with a server deployed before update metadata is available.
                200 -> {
                    val output = java.io.ByteArrayOutputStream()
                    connection.inputStream.use { input ->
                        val chunk = ByteArray(4096)
                        while (true) {
                            val count = input.read(chunk)
                            if (count < 0) break
                            require(output.size() + count <= 16_384)
                            output.write(chunk, 0, count)
                        }
                    }
                    val bytes = output.toByteArray()
                    codec.decodeFromString<AppRelease>(bytes.toString(Charsets.UTF_8)).also { it.validate() }
                }
                else -> error("Update metadata unavailable")
            }
        } finally { connection.disconnect() }
    }
}
