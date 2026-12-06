package io.codemc.api.reposilite

import io.codemc.api.req
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import java.io.File
import java.net.http.HttpRequest
import java.util.*
import kotlin.test.Test

/**
 * Needs Reposilite with the CodeMC plugin (see .github/test.sh): URL in REPOSILITE_URL (default
 * http://localhost:8082), manager token `admin` with the secret in /tmp/reposilite.secret.
 */
class TestReposilite {

    companion object {

        init {
            reposiliteConfig = ReposiliteConfig(
                url = System.getenv("REPOSILITE_URL") ?: "http://localhost:8082",
                token = "admin",
                secret = File("/tmp/reposilite.secret").readText().trim()
            )
        }

        @JvmStatic
        @BeforeAll
        fun testPing() {
            assertTrue(ping())
        }

        private fun basic(user: String, password: String) =
            "Basic " + Base64.getEncoder().encodeToString("$user:$password".toByteArray())

        /** Uploads a file to the user's repository with the user's own credentials. */
        fun upload(user: String, password: String, path: String): Int = runBlocking(Dispatchers.IO) {
            req("${reposiliteConfig.url}/${user.lowercase()}/$path") {
                PUT(HttpRequest.BodyPublishers.ofString("test"))
                header("Authorization", basic(user.lowercase(), password))
            }.statusCode()
        }
    }

    @Test
    fun testReposilite() {
        val name = "TestUser"
        val id = name.lowercase()
        val password = UUID.randomUUID().toString()

        assertTrue(createReposilite(name, password))
        assertTrue(createReposilite(name, password)) // idempotent
        assertTrue(exists(name))
        assertNotNull(getReposiliteRepository(name))
        assertTrue(getRepositories().any { it["id"].toString() == "\"$id\"" })
        assertTrue(validateToken(name))
        assertEquals(mapOf("/$id/" to setOf("r", "w")), routes(getReposiliteToken(name)!!))
        assertTrue(upload(name, password, "io/codemc/test/1.0/test-1.0.jar") in 200..299)
        assertFalse(exists("OtherName"))

        assertTrue(deleteReposilite(name))
        assertFalse(exists(name))
        assertNull(getReposiliteRepository(name))
        assertTrue(deleteReposilite(name)) // nothing left to delete
    }

    @Test
    fun testChangePassword() {
        val name = "OldUser123"
        val old = UUID.randomUUID().toString()
        val new = UUID.randomUUID().toString()

        assertTrue(changeReposilitePassword(name, old)) // creates the user
        assertTrue(upload(name, old, "io/codemc/old/1.0/old-1.0.jar") in 200..299)

        assertTrue(changeReposilitePassword(name, new))
        // The old password keeps working for about a minute (Reposilite's authentication cache).
        assertTrue(upload(name, new, "io/codemc/old/1.1/old-1.1.jar") in 200..299)
        assertEquals(401, upload(name, UUID.randomUUID().toString(), "io/codemc/old/1.2/old-1.2.jar"))
        assertTrue(validateToken(name))

        assertTrue(deleteReposilite(name))
    }

    @Test
    fun testProtectedRepositories() {
        // Shared and protected repositories are never deleted.
        assertFalse(deleteReposilite("maven-releases"))
        assertFalse(deleteReposilite("nms-local"))
    }
}
