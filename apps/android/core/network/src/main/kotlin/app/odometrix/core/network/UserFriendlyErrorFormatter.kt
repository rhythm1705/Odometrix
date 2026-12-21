package app.odometrix.core.network

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

/**
 * Translates HTTP status codes, raw backend/GraphQL failures, and network
 * exceptions into concise, user-friendly messages without exposing error codes.
 */
object UserFriendlyErrorFormatter {
    fun formatHttpError(statusCode: Int, serverMessage: String?): String {
        val cleaned = serverMessage?.trim()?.takeIf { it.isNotEmpty() }
        if (cleaned != null && isAlreadyUserFriendly(cleaned)) {
            return cleaned
        }
        val lower = cleaned?.lowercase().orEmpty()
        return when {
            lower.contains("enrollphone") || lower.contains("phone key") ->
                "Couldn't enroll phone key right now. Make sure your vehicle has an open key slot and try again."
            statusCode == 400 || statusCode == 422 ->
                "Please check your input and try again."
            statusCode == 401 ->
                "Your session expired. Please sign in again."
            statusCode == 403 ->
                "You don't have permission to do that."
            statusCode == 404 ->
                "We couldn't find what you were looking for."
            statusCode == 405 ->
                "This feature isn't available on your server yet. Try updating your server."
            statusCode == 408 || statusCode == 504 ->
                "The request timed out. Please try again."
            statusCode == 409 ->
                "That conflicts with an existing change. Refresh and try again."
            statusCode == 429 ->
                "Too many requests. Please wait a moment and try again."
            statusCode in 500..599 ->
                "Couldn't reach your vehicle service right now. Please try again shortly."
            else ->
                "Something went wrong. Please try again."
        }
    }

    fun formatThrowable(error: Throwable?): String {
        if (error == null) return "Something went wrong. Please try again."
        return when (error) {
            is OdometrixApiException -> formatHttpError(error.statusCode, error.message)
            is UnknownHostException -> "Can't reach the server. Check your connection or VPN."
            is ConnectException -> "Couldn't connect to the server. Make sure it's online."
            is SocketTimeoutException -> "The connection timed out. Please try again."
            is SSLHandshakeException -> "Secure connection failed. Check your server certificate."
            else -> {
                val msg = error.message?.trim()
                if (!msg.isNullOrEmpty() && isAlreadyUserFriendly(msg)) {
                    msg
                } else {
                    "Something went wrong. Please try again."
                }
            }
        }
    }

    private fun isAlreadyUserFriendly(msg: String): Boolean {
        if (msg.length > 160) return false
        val lower = msg.lowercase()
        val technicalMarkers = listOf(
            "http ",
            "rivian api error",
            "graphql",
            "exception",
            "stack",
            "enrollphone",
            "sqlx",
            "{\"error",
            "status=",
            "timeoutexception",
        )
        return technicalMarkers.none { lower.contains(it) }
    }
}
