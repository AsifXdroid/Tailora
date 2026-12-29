package dev.tailora

import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException

enum class Reachability(val label: String) {
    CHECKING("Checking…"),
    ONLINE("Online"),
    OFFLINE("Offline"),
    BAD_CERTIFICATE("Bad certificate");

    val isOffline get() = this == OFFLINE || this == BAD_CERTIFICATE

    companion object {
        /** Hits the same status endpoint the web page uses; only checks for a healthy response, never reads the body. Blocking: call on a background thread. */
        fun check(origin: String): Reachability {
            val connection = try {
                URL("$origin/api/status").openConnection() as HttpsURLConnection
            } catch (_: Exception) {
                return OFFLINE
            }
            return try {
                connection.connectTimeout = 4000
                connection.readTimeout = 4000
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                if (connection.responseCode == 200) ONLINE else OFFLINE
            } catch (e: Exception) {
                // A mid-handshake disconnect also raises SSLException; only flag real certificate problems separately
                val certificate = generateSequence<Throwable>(e) { it.cause }.any { it is java.security.cert.CertificateException || it is javax.net.ssl.SSLPeerUnverifiedException }
                if (e is SSLException && certificate) BAD_CERTIFICATE else OFFLINE
            } finally {
                connection.disconnect()
            }
        }
    }
}
