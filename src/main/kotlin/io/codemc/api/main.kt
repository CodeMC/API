@file:JvmName("CodeMCAPI")

package io.codemc.api

import io.codemc.api.database.DBConfig
import io.codemc.api.database.connect
import io.codemc.api.database.dbConfig
import io.codemc.api.jenkins.JenkinsConfig
import io.codemc.api.jenkins.jenkinsConfig
import io.codemc.api.nexus.NexusConfig
import io.codemc.api.nexus.nexusConfig
import io.codemc.api.reposilite.ReposiliteConfig
import io.codemc.api.reposilite.reposiliteConfig
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * Initializes the CodeMC API with Reposilite as the Maven repository.
 * @param jenkins The Jenkins configuration.
 * @param reposilite The Reposilite configuration.
 * @param db The database configuration.
 */
fun initialize(
    jenkins: JenkinsConfig,
    reposilite: ReposiliteConfig,
    db: DBConfig
) = runBlocking {
    launch {
        loadResources()
    }

    jenkinsConfig = jenkins
    reposiliteConfig = reposilite

    launch {
        dbConfig = db
        connect()
    }
}

/**
 * Initializes the CodeMC API with Nexus as the Maven repository.
 * @param jenkins The Jenkins configuration.
 * @param nexus The Nexus configuration.
 * @param db The database configuration.
 */
@Deprecated("Nexus is replaced by Reposilite", ReplaceWith("initialize(jenkins, reposilite, db)"))
fun initialize(
    jenkins: JenkinsConfig,
    nexus: NexusConfig,
    db: DBConfig
) = runBlocking {
    launch {
        loadResources()
    }

    jenkinsConfig = jenkins
    nexusConfig = nexus

    launch {
        dbConfig = db
        connect()
    }
}