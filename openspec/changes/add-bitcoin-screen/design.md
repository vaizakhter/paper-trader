# Design

## Context

The chart is separate from trading: trades never use a chart price, and a broken chart never blocks a trade. Candle updates already arrive through the live connection, and nothing uses them. The chart tool is not chosen, so this feature shows a placeholder where the candles will be.

## Goals / Non-Goals

**Goals:**
- Candles that equal Binance's official ones after any loss of connection.
- A chart failure that never touches trading.

**Non-Goals:**
- Drawing candles or reacting to touch (`add-chart-drawing`).

## Decisions

1. **Candle joining is one pure function.** It takes the loaded candles and one update, and returns new candles or "fetch again". That makes replaying history simple.
2. **Reload instead of repair.** When a candle is missing, all 300 are loaded again. Filling single holes was rejected, because it needs more code and more states for a small saving in data.
3. **Older pages stay in memory only.** Saving them would need rules for when they are out of date.

Saved history for CT-2, stored in the repository so tests need no internet:

| Period (UTC) | Why |
|---|---|
| 12 March 2020 08:00 to 13 March 06:00 | Crash, with hourly ranges up to 40% |
| 24 March 2023 09:00 to 18:00 | Binance stopped trading; 80 minutes have no candle |
| 30 December 2026, full day | Normal market |

Get them from `https://data.binance.vision/data/spot/daily/klines/BTCUSDT/<1s or 1m>/BTCUSDT-<1s or 1m>-<YYYY-MM-DD>.zip`, 2 to 4 MB a day for 1s. Newer files may give times in microseconds, so check the number of digits. Keep only the hours in the table.

Candles rebuilt from 1-second data can differ slightly from the official ones (65 of 1,440 on the normal day). So the replay uses the official candle as the final update of each minute. Also record real WebSocket messages and replay them.

## Risks / Trade-offs

- [Rebuilt candles differ slightly from official ones] → The replay uses the official candle as the last update of each minute.
- [The screen looks unfinished until the chart is drawn] → Accepted for a short time. The price, Buy and Sell work.
