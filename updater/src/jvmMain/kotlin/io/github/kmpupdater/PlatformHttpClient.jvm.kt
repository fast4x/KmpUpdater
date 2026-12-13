package io.github.kmpupdater

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO

/** Desktop HTTP engine: Ktor CIO (JDK-only, no extra native libraries). */
actual fun defaultPlatformHttpClient(config: UpdateConfig): HttpClient =
    HttpClient(CIO) {
        configureForUpdater(config)
    }

internal actual fun currentTimeMillis(): Long = System.currentTimeMillis()
