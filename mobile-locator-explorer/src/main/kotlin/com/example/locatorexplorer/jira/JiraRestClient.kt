package com.example.locatorexplorer.jira

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Base64

internal object JiraRestClient {

    private val http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(25))
        .build()

    fun get(
        siteBase: String,
        path: String,
        auth: JiraAuth,
        timeoutSeconds: Long = 45,
    ): String {
        val uri = URI("${siteBase.trimEnd('/')}$path")
        val basic = Base64.getEncoder().encodeToString(
            "${auth.email.trim()}:${auth.apiToken.trim()}".toByteArray(Charsets.UTF_8),
        )
        val request = HttpRequest.newBuilder(uri)
            .timeout(Duration.ofSeconds(timeoutSeconds))
            .header("Authorization", "Basic $basic")
            .header("Accept", "application/json")
            .GET()
            .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        when (response.statusCode()) {
            200 -> return response.body()
            401, 403 -> error("JIRA auth failed (HTTP ${response.statusCode()}). Check email and API token.")
            404 -> error("JIRA not found (HTTP 404): $path")
            else -> error("JIRA request failed (HTTP ${response.statusCode()}): ${response.body().take(200)}")
        }
    }
}