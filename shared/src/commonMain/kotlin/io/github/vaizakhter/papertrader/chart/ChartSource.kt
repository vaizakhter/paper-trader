package io.github.vaizakhter.papertrader.chart

import io.github.vaizakhter.papertrader.price.CandleUpdate
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

sealed interface CandleReply {
    data class Ok(
        val text: String,
    ) : CandleReply

    data class Refused(
        val status: Int,
        val retryAfter: Duration?,
    ) : CandleReply

    data object Failed : CandleReply
}

interface CandleSource {
    suspend fun get(address: String): CandleReply
}

internal class BinanceCandleSource(
    client: HttpClient,
) : CandleSource {
    private val client = client.config { followRedirects = false }

    override suspend fun get(address: String): CandleReply =
        try {
            // `get` reads the whole body first, so a 429 whose body breaks off would be lost (L-20).
            client.prepareGet(address).execute { response ->
                if (response.status == HttpStatusCode.OK) {
                    CandleReply.Ok(response.bodyAsText())
                } else {
                    val retryAfter =
                        response.headers[HttpHeaders.RetryAfter]?.toLongOrNull()?.seconds
                    CandleReply.Refused(response.status.value, retryAfter)
                }
            }
        } catch (_: Exception) {
            // Ktor also throws a CancellationException when our fetch is cancelled.
            currentCoroutineContext().ensureActive()
            CandleReply.Failed
        }
}

data class SavedCandles(
    val fetchedAt: Instant,
    val candles: List<CandleUpdate>,
)

interface CandleStore {
    suspend fun read(interval: String): SavedCandles?

    suspend fun save(
        interval: String,
        candles: List<CandleUpdate>,
        fetchedAt: Instant,
    ): Boolean
}
