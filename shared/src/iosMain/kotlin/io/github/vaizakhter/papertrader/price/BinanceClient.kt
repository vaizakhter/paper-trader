package io.github.vaizakhter.papertrader.price

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.KtorNSURLSessionDelegate
import io.ktor.client.plugins.HttpResponseValidator
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isWebsocket
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSURLRequest
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDataDelegateProtocol
import platform.Foundation.NSURLSessionDataTask
import platform.Foundation.NSURLSessionTask
import platform.Foundation.NSURLSessionWebSocketCloseCode
import platform.Foundation.NSURLSessionWebSocketDelegateProtocol
import platform.Foundation.NSURLSessionWebSocketTask
import platform.darwin.NSObject
import kotlin.concurrent.Volatile

internal fun createBinanceClient(): HttpClient {
    val delegate = RefusalReader()
    val settings =
        NSURLSessionConfiguration.defaultSessionConfiguration().apply { HTTPCookieStorage = null }
    val session = NSURLSession.sessionWithConfiguration(settings, delegate, delegateQueue = null)
    return HttpClient(Darwin) {
        install(WebSockets)
        engine { usePreconfiguredSession(session, delegate.ktor) }
        HttpResponseValidator {
            handleResponseExceptionWithRequest { _, request ->
                if (request.url.protocol.isWebsocket()) delegate.refusal()?.let { throw it }
            }
        }
    }
}

// Ktor 3.6.3 on iOS turns a refused WebSocket into an error without its status and Retry-After.
// Only the task knows them, and Ktor does not show it. One WebSocket is open at a time (L-1).
private class RefusalReader :
    NSObject(),
    NSURLSessionDataDelegateProtocol,
    NSURLSessionWebSocketDelegateProtocol {
    val ktor = KtorNSURLSessionDelegate()

    @Volatile
    private var newest: NSURLSessionWebSocketTask? = null

    fun refusal(): RefusedException? {
        val response = newest?.response as? NSHTTPURLResponse ?: return null
        val status = response.statusCode.toInt()
        if (status == HttpStatusCode.SwitchingProtocols.value) return null
        return RefusedException(status, response.valueForHTTPHeaderField(HttpHeaders.RetryAfter))
    }

    override fun URLSession(
        session: NSURLSession,
        didCreateTask: NSURLSessionTask,
    ) {
        if (didCreateTask is NSURLSessionWebSocketTask) newest = didCreateTask
    }

    override fun URLSession(
        session: NSURLSession,
        webSocketTask: NSURLSessionWebSocketTask,
        didOpenWithProtocol: String?,
    ) = ktor.URLSession(session, webSocketTask, didOpenWithProtocol = didOpenWithProtocol)

    override fun URLSession(
        session: NSURLSession,
        webSocketTask: NSURLSessionWebSocketTask,
        didCloseWithCode: NSURLSessionWebSocketCloseCode,
        reason: NSData?,
    ) = ktor.URLSession(session, webSocketTask, didCloseWithCode, reason)

    override fun URLSession(
        session: NSURLSession,
        dataTask: NSURLSessionDataTask,
        didReceiveData: NSData,
    ) = ktor.URLSession(session, dataTask, didReceiveData = didReceiveData)

    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        didCompleteWithError: NSError?,
    ) = ktor.URLSession(session, task, didCompleteWithError = didCompleteWithError)

    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        willPerformHTTPRedirection: NSHTTPURLResponse,
        newRequest: NSURLRequest,
        completionHandler: (NSURLRequest?) -> Unit,
    ) = ktor.URLSession(
        session,
        task,
        willPerformHTTPRedirection,
        newRequest,
        completionHandler,
    )
}
