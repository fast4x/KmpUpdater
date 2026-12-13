package io.github.kmpupdater

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp

/** Android HTTP engine: OkHttp (battle-tested, respects the system proxy). */
actual fun defaultPlatformHttpClient(config: UpdateConfig): HttpClient =
    HttpClient(OkHttp) {
        configureForUpdater(config)
    }

internal actual fun currentTimeMillis(): Long = System.currentTimeMillis()
