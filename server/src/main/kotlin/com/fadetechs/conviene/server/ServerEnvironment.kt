package com.fadetechs.conviene.server

import io.github.cdimascio.dotenv.Dotenv
import java.nio.file.Path

/** Local .env is optional; real process variables always take precedence in deployments. */
class ServerEnvironment private constructor(private val values: Map<String, String>) {
    fun value(name: String): String? = values[name]?.takeIf { it.isNotBlank() }

    fun required(name: String): String = value(name) ?: error("Missing environment variable: $name")

    fun flag(name: String, default: Boolean): Boolean = when (value(name)?.trim()?.lowercase()) {
        null -> default
        "true" -> true
        "false" -> false
        else -> error("$name must be true or false")
    }

    fun list(name: String): Set<String> = value(name).orEmpty().split(',').map { it.trim() }
        .filter { it.isNotEmpty() }.toSet()

    companion object {
        fun load(directory: Path = Path.of("."), process: Map<String, String> = System.getenv()): ServerEnvironment {
            val fileValues = try {
                Dotenv.configure().directory(directory.toString()).ignoreIfMissing().load()
                    .entries(Dotenv.Filter.DECLARED_IN_ENV_FILE).associate {
                        // dotenv-java removes double quotes; also accept literal single-quoted values.
                        it.key to it.value.removeSurrounding("'")
                    }
            } catch (_: Exception) {
                // Parser errors can contain complete lines, including passwords. Do not propagate them.
                error("Cannot read .env: check KEY=value syntax and matching quotes")
            }
            return ServerEnvironment(fileValues + process)
        }
    }
}
