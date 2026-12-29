package dev.tailora

import java.net.URI

/** Accepts https only; the result is an origin like "https://host:port", dropping path and query (they may contain tokens). */
object PcAddress {
    sealed interface Result
    data class Ok(val origin: String) : Result
    data class Bad(val reason: String) : Result

    private const val DEFAULT_PORT = 7443
    private val link = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

    /** Input can be QR content, a copied link (with other text around it), or a typed host name. */
    fun read(input: String): Result {
        val text = (link.find(input)?.value ?: input).trim()
        if (text.isEmpty()) return Bad("Paste a link first")
        val uri = runCatching { URI(if ("://" in text) text else "https://$text") }.getOrNull()
        val host = uri?.host?.lowercase()?.trimEnd('.')
        if (uri == null || host == null || uri.userInfo != null) return Bad("This is not a TailRemote link")
        if (!uri.scheme.equals("https", ignoreCase = true))
            return Bad("This link is not encrypted. Switch TailRemote to Tailscale on the computer, then scan or copy the link")
        // The computer side checks the full domain; short names and IPs are rejected there
        if (!host.endsWith(".ts.net")) return Bad("Need a full address ending in .ts.net; IPs and short names won't work")
        val port = if (uri.port == -1) DEFAULT_PORT else uri.port
        if (port !in 1..65535) return Bad("Invalid port")
        return Ok("https://$host:$port")
    }

    fun sameOrigin(url: String?, origin: String): Boolean {
        val uri = runCatching { URI(url ?: return false) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.userInfo != null) return false
        val port = if (uri.port == -1) 443 else uri.port
        return "https://${uri.host?.lowercase()}:$port" == origin
    }
}
