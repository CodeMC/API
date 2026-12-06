@file:JvmName("ReposiliteAPI")

package io.codemc.api.reposilite

import io.codemc.api.isSuccess
import io.codemc.api.json
import io.codemc.api.req
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import java.net.URLEncoder
import java.net.http.HttpRequest
import java.util.*

// Schema

/**
 * The Reposilite configuration.
 *
 * The token must have the manager permission. Repositories are created and deleted through the
 * CodeMC Reposilite plugin (`/api/codemc/repositories/{name}`), tokens through Reposilite's API.
 * @property url The URL to the Reposilite instance, e.g. `https://repo.codemc.io`.
 * @property token The name of the manager token.
 * @property secret The secret of the manager token.
 */
data class ReposiliteConfig(
    val url: String,
    val token: String,
    val secret: String
) {
    /**
     * The authorization header based on the [token] and [secret].
     */
    val authorization
        get() = "Basic " + Base64.getEncoder().encodeToString("$token:$secret".toByteArray())
}

// Fields

/**
 * The [ReposiliteConfig] instance.
 */
lateinit var reposiliteConfig: ReposiliteConfig

private val API_URL
    get() = "${reposiliteConfig.url}/api"

// Implementation

/**
 * Sends an HTTP request using the [ReposiliteConfig.authorization] header.
 * @param url The URL to send the request to.
 * @param request The builder modifier on the HTTP Request.
 * @return An HTTP Response.
 */
suspend fun reposilite(url: String, request: HttpRequest.Builder.() -> Unit = { GET() }) = req(url) {
    header("Authorization", reposiliteConfig.authorization)
    request(this)
}

private fun String.encoded() = URLEncoder.encode(this, Charsets.UTF_8).replace("+", "%20")

/** The route of a user's own repository: read and write on `/<name>/`. */
private fun ownRoute(id: String) = "/$id/"

private fun tokenBody(id: String, password: String, routes: Map<String, Set<String>>, description: String) = buildJsonObject {
    put("type", "PERSISTENT")
    put("secretType", "RAW")
    put("secret", password)
    putJsonArray("permissions") {}
    putJsonArray("routes") {
        routes.forEach { (path, permissions) ->
            addJsonObject {
                put("path", path)
                putJsonArray("permissions") { permissions.sorted().forEach { add(it) } }
            }
        }
    }
    put("description", description)
}.toString()

/**
 * Pings the Reposilite instance.
 * @return `true` if currently available, `false` otherwise
 */
fun ping(): Boolean = runBlocking(Dispatchers.IO) {
    reposilite("$API_URL/status/instance").statusCode().isSuccess
}

/**
 * Creates the Reposilite repository and access token of a user.
 *
 * The repository is named after the user in lowercase; the token has the same name, the password
 * as its secret, and read/write access to that repository only.
 * @param name The name of the user
 * @param password The password for the user
 * @return `true` if successfully created, `false` otherwise.
 */
fun createReposilite(name: String, password: String): Boolean = runBlocking(Dispatchers.IO) {
    val id = name.lowercase()
    val repository = reposilite("$API_URL/codemc/repositories/${id.encoded()}") {
        PUT(HttpRequest.BodyPublishers.noBody())
    }
    if (!repository.statusCode().isSuccess) return@runBlocking false

    val token = reposilite("$API_URL/tokens/${id.encoded()}") {
        PUT(HttpRequest.BodyPublishers.ofString(tokenBody(id, password, mapOf(ownRoute(id) to setOf("r", "w")), "CodeMC user $name")))
        header("Content-Type", "application/json")
    }
    return@runBlocking token.statusCode().isSuccess
}

/**
 * Changes the password (token secret) of a user, keeping the token's routes and restoring
 * read/write on its own repository if it was missing.
 *
 * Creates the repository and token if the user has no token. The old password keeps working
 * for about a minute, until Reposilite's authentication cache expires.
 * @param name The name of the user to change
 * @param newPassword The new password for the user
 * @return `true` if the change was successful, `false` otherwise
 */
fun changeReposilitePassword(name: String, newPassword: String): Boolean = runBlocking(Dispatchers.IO) {
    val id = name.lowercase()
    val token = getReposiliteToken(id) ?: return@runBlocking createReposilite(name, newPassword)

    val description = token["description"]?.jsonPrimitive?.contentOrNull ?: "CodeMC user $name"
    val res = reposilite("$API_URL/tokens/${id.encoded()}") {
        val routes = routes(token) + (ownRoute(id) to ((routes(token)[ownRoute(id)] ?: emptySet()) + setOf("r", "w")))
        PUT(HttpRequest.BodyPublishers.ofString(tokenBody(id, newPassword, routes, description)))
        header("Content-Type", "application/json")
    }
    return@runBlocking res.statusCode().isSuccess
}

/**
 * Deletes a user's token and repository.
 *
 * The CodeMC plugin keeps the repository's files in a `.tar.gz` archive on the server before
 * deleting them. Shared and protected repositories, and repositories that still own namespaces,
 * are refused.
 * @param name The name of the user to delete.
 * @return `true` if the deletion was successful (or there was nothing to delete), `false` otherwise
 */
fun deleteReposilite(name: String): Boolean = runBlocking(Dispatchers.IO) {
    val id = name.lowercase()

    if (getReposiliteToken(id) != null) {
        val token = reposilite("$API_URL/tokens/${id.encoded()}") { DELETE() }
        if (!token.statusCode().isSuccess) return@runBlocking false
    }

    val repository = reposilite("$API_URL/codemc/repositories/${id.encoded()}") { DELETE() }
    return@runBlocking repository.statusCode().isSuccess || repository.statusCode() == 404
}

/**
 * Gets all Reposilite repositories.
 * @return The repository settings in JSON format
 */
fun getRepositories(): List<JsonObject> = runBlocking(Dispatchers.IO) {
    val res = reposilite("$API_URL/settings/domain/maven")
    if (!res.statusCode().isSuccess) return@runBlocking emptyList()

    val settings = json.decodeFromString<JsonObject>(res.body())
    return@runBlocking settings["repositories"]?.jsonArray?.map { it.jsonObject } ?: emptyList()
}

/**
 * Gets a Reposilite repository by its name (case-insensitive: repositories are lowercase).
 * @param name The name of the repository
 * @return The repository settings in JSON format, or `null` if not found
 */
fun getReposiliteRepository(name: String): JsonObject? =
    getRepositories().firstOrNull { it["id"]?.jsonPrimitive?.content == name.lowercase() }

/**
 * Gets a Reposilite access token by its name (case-insensitive: tokens are lowercase).
 * @param name The name of the token, i.e. the user
 * @return The token in JSON format, or `null` if not found
 */
fun getReposiliteToken(name: String): JsonObject? = runBlocking(Dispatchers.IO) {
    val res = reposilite("$API_URL/tokens/${name.lowercase().encoded()}")
    // Reposilite answers 403 for a token that doesn't exist, even to a manager.
    if (!res.statusCode().isSuccess) return@runBlocking null

    return@runBlocking json.decodeFromString<JsonObject>(res.body())
}

/**
 * Checks if a user has a Reposilite token.
 * @param name The name of the user.
 * @return `true` if the token exists, `false` otherwise
 */
fun exists(name: String) = getReposiliteToken(name) != null

/**
 * The routes of a token, with their permissions (`r`, `w`).
 * @param token A token as returned by [getReposiliteToken]
 */
fun routes(token: JsonObject): Map<String, Set<String>> =
    (token["routes"]?.jsonArray ?: JsonArray(emptyList()))
        .map { it.jsonObject }
        .groupBy({ it["path"]!!.jsonPrimitive.content }, { it["permission"]!!.jsonObject["shortcut"]!!.jsonPrimitive.content })
        .mapValues { it.value.toSet() }

/**
 * Validates that the user's token can read and write its own repository.
 *
 * A token's routes can't be changed without its secret: if this fails, reset the password with
 * [changeReposilitePassword] (and the Jenkins credential with it).
 * @param name The name of the user
 * @return `true` if the token exists and has read/write on `/<name>/`, `false` otherwise
 */
fun validateToken(name: String): Boolean {
    val id = name.lowercase()
    val token = getReposiliteToken(id) ?: return false
    return routes(token)[ownRoute(id)]?.containsAll(setOf("r", "w")) == true
}
