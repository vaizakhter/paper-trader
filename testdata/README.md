# Test data

Public market data from Binance, recorded without an account. Nothing in these files was changed.

| File | What | Recorded (UTC) |
|---|---|---|
| `binance-messages-2026-12-31.txt.gz` | 79,803 messages: 78,893 trades and 910 candle updates, 30 of them finished | 31 December 2026, 14:32:33 to 15:02:54 |
| `binance-replies-2026-12-31.txt` | The replies to one `UNSUBSCRIBE`, one `SUBSCRIBE`, and one `SUBSCRIBE` with an `id` that is not allowed | 31 December 2026, 14:32 |

**Addresses:** `wss://data-stream.binance.vision/stream?streams=btcusdt@aggTrade/btcusdt@kline_1m`, and the same with `kline_15m` for the replies.

**How:** a small script opened one connection and wrote the text of each message on its own line, in the order of arrival. The trades and candles that arrived between the replies were left out.

**The market in those 30 minutes:** $50,456.25 to $51,234.56. The largest step between two trades was $50.69, and the largest range within a minute was about $247. No trade ID is missing or out of order, and the longest time between two trades was 2.8 s.
