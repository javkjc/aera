package com.zeren.aera.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import java.util.concurrent.TimeUnit

data class QrLoginTicket(
    val exchangeUrl: String,
    val credential: String,
    val link: DshLink,
)

/** Pure parser for DSH's built-in QR URL: `<app root>?login=qr#<43-char credential>`. */
fun parseQrLoginTicket(qrText: String): QrLoginTicket? {
    val url = qrText.trim().toHttpUrlOrNull() ?: return null
    if (url.queryParameter("login") != "qr") return null
    val credential = url.fragment ?: return null
    if (!Regex("[A-Za-z0-9_-]{43}").matches(credential)) return null
    val pathPrefix = url.encodedPath.trimEnd('/')
    val origin = url.newBuilder().encodedPath("/").query(null).fragment(null).build().toString().trimEnd('/')
    val placeholder = DshLink(url.host, url.port, "", origin, pathPrefix, url.scheme)
    val exchangeUrl = url.newBuilder().fragment(null).build().toString()
    return QrLoginTicket(exchangeUrl, credential, placeholder)
}

/**
 * Onboard from DSH Web's built-in QR login:
 *   <advertised app url>/?login=qr#<43-char credential>
 *
 * POST the credential as text/plain to the same URL (204 + Set-Cookie, one-use, ~120 s), then
 * use that owner cookie to read remoteConnection/loginUrl() — the normal access address that
 * carries the launch token. We return that link so the app can save it and use the ordinary
 * token /connect flow afterwards.
 *
 * A QR containing a plain tokenized launch link is also accepted (DshLink.parse handles it).
 */
fun exchangeQrLogin(qrText: String): DshLink {
    DshLink.parse(qrText)?.let { return it }
    val ticket = parseQrLoginTicket(qrText)
    if (ticket == null) {
        if (qrText.trim().toHttpUrlOrNull() == null) {
            throw DshException("The image did not contain a DSH QR link.")
        }
        throw DshException("Not a DSH login QR code (expected ?login=qr with a 43-character credential).")
    }
    val credential = ticket.credential
    val placeholder = ticket.link
    val exchangeUrl = ticket.exchangeUrl
    val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    val exchangeRequest = Request.Builder()
        .url(exchangeUrl)
        .header("Content-Type", "text/plain")
        .post(credential.toRequestBody("text/plain".toMediaType()))
        .build()
    val cookie = http.newCall(exchangeRequest).execute().use { response ->
        if (response.code == 410) {
            throw DshException("QR expired or already used — create a new QR code in DSH and upload a fresh screenshot.")
        }
        if (response.code !in 200..204) {
            throw DshException("QR login refused (HTTP ${response.code}). Check the host address and that the QR is current.")
        }
        val cookies = response.headers.values("Set-Cookie")
        if (cookies.isEmpty()) throw DshException("QR login was accepted but returned no session cookie.")
        cookies.joinToString("; ") { it.substringBefore(';') }
    }

    val envelope = buildJsonObject {
        put("type", "client-request")
        put("rpcId", UUID.randomUUID().toString())
        put("method", "remoteConnection/loginUrl")
        putJsonObject("payload") { putJsonObject("args") {} }
    }
    val rpcRequest = Request.Builder()
        .url("${placeholder.baseUrl}/api/remoteConnection/loginUrl")
        .header("Cookie", cookie)
        .post(envelope.toString().toRequestBody("application/json".toMediaType()))
        .build()
    http.newCall(rpcRequest).execute().use { response ->
        if (!response.isSuccessful) throw DshException("remoteConnection/loginUrl: HTTP ${response.code}")
        val text = response.body?.string() ?: ""
        val result = runCatching {
            Json.parseToJsonElement(text).jsonObject["result"]?.jsonObject
        }.getOrNull() ?: throw DshException("remoteConnection/loginUrl: malformed response")
        if (result["ok"]?.jsonPrimitive?.booleanOrNull != true) {
            val message = result["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
            throw DshException("remoteConnection/loginUrl: ${message ?: "gateway error"}")
        }
        val value = result["value"]
        val urlText = (value as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
            ?: throw DshException("The host did not return a usable launch link.")
        return DshLink.parse(urlText)
            ?: throw DshException("The host returned a launch link without a token.")
    }
}
