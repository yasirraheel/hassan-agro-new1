package com.example.util

import android.util.Log
import retrofit2.HttpException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Turns low-level network failures into one short, human line for the UI.
 *
 * Raw exception text (SSL traces, host names, socket dumps) is written to
 * Logcat only and must never reach a toast or a status label. Deliberate
 * server messages travel in response bodies and are handled by callers;
 * this mapper covers thrown transport failures and bare HTTP error codes.
 */
object SyncErrorMessages {

    private const val TAG = "SyncError"

    /** Short line for a thrown failure. The raw error is logged, never returned. */
    fun forThrowable(error: Throwable): String {
        Log.e(TAG, "Request failed", error)
        if (error is HttpException) return forHttpCode(error.code(), null)
        val chain = generateSequence(error) { it.cause }.take(6).toList()
        val text = chain.joinToString(" ") { "${it.javaClass.name} ${it.message.orEmpty()}" }.lowercase()
        return when {
            chain.any { it is SSLException } ||
                text.contains("ssl") || text.contains("tls") || text.contains("handshake") ->
                "Connection blocked. Try VPN or restart router."
            chain.any { it is SocketTimeoutException } ||
                text.contains("timeout") || text.contains("timed out") ->
                "Connection timed out. Try again."
            chain.any { it is UnknownHostException || it is ConnectException } ||
                text.contains("unable to resolve host") || text.contains("no route to host") ||
                text.contains("failed to connect") || text.contains("connection refused") ||
                text.contains("network is unreachable") ->
                "No internet connection."
            else -> "Please try again."
        }
    }

    /** Short line for an HTTP error response. [serverMessage] is logged, never returned. */
    fun forHttp(error: HttpException, serverMessage: String?): String {
        Log.e(TAG, "HTTP ${error.code()}: ${serverMessage ?: error.message.orEmpty()}")
        return forHttpCode(error.code(), serverMessage)
    }

    private fun forHttpCode(code: Int, serverMessage: String?): String = when {
        code == 403 -> "App verification failed."
        code >= 500 || serverMessage?.contains("Server Error", ignoreCase = true) == true ->
            "Server error. Try again later."
        else -> "Please try again."
    }
}
