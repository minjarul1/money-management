package com.moneymanager.app.online

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A refusal from the server, e.g. code "wrong_code" (see server/server.mjs). */
class ApiError(val status: Int, val code: String, val body: JSONObject) : Exception(code)

/** Minimal JSON-over-HTTPS client (no libraries). Call from a background thread. */
object Api {

    fun call(server: String, method: String, path: String, body: JSONObject? = null, token: String? = null): JSONObject {
        val conn = URL(server + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            conn.useCaches = false
            conn.setRequestProperty("Accept", "application/json")
            token?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                val bytes = body.toString().toByteArray(Charsets.UTF_8)
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use { it.write(bytes) }
            }
            val status = conn.responseCode
            val text = (if (status < 400) conn.inputStream else conn.errorStream)
                ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            val json = try { JSONObject(text) } catch (e: Exception) { throw ApiError(status, "not_server", JSONObject()) }
            if (status >= 400) throw ApiError(status, json.optString("error", "error"), json)
            return json
        } finally {
            conn.disconnect()
        }
    }

    /** Checks that [server] is a Money Manager server; returns its /api/health answer. */
    fun health(server: String): JSONObject {
        val h = call(server, "GET", "/api/health")
        if (h.optString("app") != "money-manager") throw ApiError(0, "not_server", h)
        return h
    }

    fun isNetwork(e: Exception) = e is IOException
}
