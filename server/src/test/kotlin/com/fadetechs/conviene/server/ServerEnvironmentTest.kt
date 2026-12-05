package com.fadetechs.conviene.server

import java.nio.file.Files
import kotlin.test.*

class ServerEnvironmentTest {
    @Test fun localDotenvPreservesQuotedValuesAndProcessOverridesFile() {
        val directory=Files.createTempDirectory("conviene-env-test")
        try {
            Files.writeString(directory.resolve(".env"),"""
                DB_PASSWORD='value with spaces # and = signs'
                BILLING_ENABLED=false
                CLERK_ADMIN_SUBJECTS=user_first, user_second
                PORT=8081
            """.trimIndent())
            val settings=ServerEnvironment.load(directory,mapOf("PORT" to "9090"))
            assertEquals("value with spaces # and = signs",settings.required("DB_PASSWORD"))
            assertEquals("9090",settings.required("PORT"))
            assertFalse(settings.flag("BILLING_ENABLED",true))
            assertEquals(setOf("user_first","user_second"),settings.list("CLERK_ADMIN_SUBJECTS"))
        } finally {Files.deleteIfExists(directory.resolve(".env"));Files.delete(directory)}
    }

    @Test fun absentFileSupportsDeploymentVariablesAndBillingDefaultsToEnabled() {
        val directory=Files.createTempDirectory("conviene-env-missing")
        try {
            val settings=ServerEnvironment.load(directory,mapOf("JDBC_URL" to "jdbc:postgresql://localhost/test"))
            assertEquals("jdbc:postgresql://localhost/test",settings.required("JDBC_URL"))
            assertTrue(settings.flag("BILLING_ENABLED",true))
            assertFailsWith<IllegalStateException>{settings.required("MISSING_TEST_SETTING")}
            assertFailsWith<IllegalStateException>{ServerEnvironment.load(directory,mapOf("BILLING_ENABLED" to "flase")).flag("BILLING_ENABLED",true)}
        } finally {Files.delete(directory)}
    }

    @Test fun malformedFileDoesNotExposeTheLineInAnError() {
        val directory=Files.createTempDirectory("conviene-env-malformed")
        try {
            Files.writeString(directory.resolve(".env"),"not a valid line with private-value")
            val error=assertFailsWith<IllegalStateException>{ServerEnvironment.load(directory,emptyMap())}
            assertFalse(error.message.orEmpty().contains("private-value"))
            assertNull(error.cause)
        } finally {Files.deleteIfExists(directory.resolve(".env"));Files.delete(directory)}
    }
}
