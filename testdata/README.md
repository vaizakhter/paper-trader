# Test data

Public market data from Binance, recorded or downloaded without an account. No value in these files was changed.

| File | What | Recorded (UTC) |
|---|---|---|
| `binance-messages-2026-12-31.txt.gz` | 79,803 messages: 78,893 trades and 910 candle updates, 30 of them finished | 31 December 2026, 14:32:33 to 15:02:54 |
| `binance-replies-2026-12-31.txt` | The replies to one `UNSUBSCRIBE`, one `SUBSCRIBE`, and one `SUBSCRIBE` with an `id` that is not allowed | 31 December 2026, 14:32 |

**Addresses:** `wss://data-stream.binance.vision/stream?streams=btcusdt@aggTrade/btcusdt@kline_1m`, and the same with `kline_15m` for the replies.

**How:** a small script opened one connection and wrote the text of each message on its own line, in the order of arrival. The trades and candles that arrived between the replies were left out.

**The market in those 30 minutes:** $50,456.25 to $51,234.56. The largest step between two trades was $50.69, and the largest range within a minute was about $247. No trade ID is missing or out of order, and the longest time between two trades was 2.8 s.

## Candle history

`binance-candles-<1m or 1s>-<period>.csv.gz` holds Binance's official candles for the history replay (CT-2).

| Period | Hours (UTC) | 1m rows | 1s rows | Why |
|---|---|---|---|---|
| `crash-2020-03-12` | 12 March 2020 08:00 to 13 March 06:00 | 1,320 | 79,200 | Crash |
| `stop-2023-03-24` | 24 March 2023 09:00 to 18:00 | 460 | 27,618 | The market stopped, and 80 minutes have no candle |
| `normal-2026-12-30` | 30 December 2026, full day | 1,440 | 86,400 | Normal market |

**Address:** `https://data.binance.vision/data/spot/daily/klines/BTCUSDT/<1s or 1m>/BTCUSDT-<1s or 1m>-<YYYY-MM-DD>.zip`. Each download matched its published checksum.

**Columns:** start, open, high, low, close, volume, number of trades. Only the hours above and these columns were kept. The start is in milliseconds: the file of 2026 gives microseconds, which were divided by 1,000.
