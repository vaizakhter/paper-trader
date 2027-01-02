# Spec Delta

## Purpose

Loading, saving, joining and extending the past and live candles that the chart shows.

## ADDED Requirements

### Requirement: B-1 Past candles load when the app opens

MUST: On app load, fetch past BTCUSDT candles by REST and draw a candlestick chart.

This is core: the app is pointless without it.

#### Scenario: Past candles load when the app opens

- **WHEN** the app opens with a working network
- **THEN** 300 BTCUSDT candles are fetched by REST for the chart

### Requirement: C-1 When candles are fetched

MUST: Fetch as soon as the app opens on Home (F-82), and whenever 3.2 says so. Home and the Bitcoin screen share one chart, one interval and one stream, so moving between them never fetches again: `GET /api/v3/klines`, symbol `BTCUSDT`, the chosen interval, `limit=300`. Time out after 10 s.

Why: The chart must be there on load.

#### Scenario: When candles are fetched

- **WHEN** the user moves from Home to the Bitcoin screen and back
- **THEN** nothing is fetched again

### Requirement: C-3 Candles are saved with their time

MUST: Save the 300 candles and their fetch time together, per interval, replacing the old set.

Why: A set and its time must always match.

#### Scenario: Candles are saved with their time

- **WHEN** a second fetch succeeds
- **THEN** the new 300 candles and their time replace the old set together

### Requirement: C-4 Saved candles first, then fresh ones

MUST: Show saved candles as soon as they are read from the phone, then always fetch fresh ones. Never treat saved candles as current.

Why: Instant chart, works offline, no expiry rules.

#### Scenario: Saved candles first, then fresh ones

- **WHEN** the app opens with saved candles
- **THEN** they show as soon as they are read, marked with their time, and a fetch starts

### Requirement: C-12 Late replies are dropped

MUST: Give every fetch a number. Drop a reply that is not for the newest fetch.

Why: A late 1h reply must not appear on the 15m chart.

#### Scenario: Late replies are dropped

- **WHEN** the user switches from 1h to 15m and the 1h reply arrives last
- **THEN** the chart shows 15m candles only

### Requirement: C-13 Leaving is not a failure

MUST: When the user changes interval or the app goes to background, cancel the fetch quietly. It is not a failure and shows no message.

Why: The user chose it.

#### Scenario: Leaving is not a failure

- **WHEN** the user changes interval during a fetch
- **THEN** the fetch is cancelled and no message shows

### Requirement: C-14 Bad replies are refused whole

MUST: Reject the whole reply if it is empty, unreadable, out of order, has repeated candles, or has a high below its low.

Why: A half-correct chart is worse than an old one.

#### Scenario: Bad replies are refused whole

- **WHEN** one of 300 candles has its high below its low
- **THEN** the reply is rejected and the old candles stay

### Requirement: C-15 Recovering from a failed fetch

MUST: After a failed fetch, show Retry and also retry with the waits in L-17. Always obey L-20.

Why: The chart recovers by itself.

#### Scenario: Recovering from a failed fetch

- **WHEN** a fetch fails
- **THEN** Retry shows, and the app also tries again by itself with the waits in L-17

### Requirement: 3.2 Chart states

The app MUST match everything below.

Start: `Hidden`.

| State | Shown | Hide | LoadOK | LoadFailed | IntervalChanged | GapFound | Retry | LiveCandle |
|---|---|---|---|---|---|---|---|---|
| Hidden | Loading / Refreshing | - | - | - | - | - | - | - |
| Loading | - | Hidden | Ready | Failed | Loading / Refreshing | - | - | Loading |
| Refreshing | - | Hidden | Ready | Outdated | Loading / Refreshing | - | - | Refreshing |
| Ready | - | Hidden | - | - | Loading / Refreshing | Refreshing | - | Ready |
| Outdated | - | Hidden | - | - | Loading / Refreshing | - | Refreshing | - |
| Failed | - | Hidden | - | - | Loading / Refreshing | - | Loading | - |

- `Loading / Refreshing`: `Refreshing` if this interval has saved candles, otherwise `Loading`.
- After `Shown` or `IntervalChanged`, `Loading` may show briefly while the phone reads its saved candles. `Refreshing` follows if there are any.
- `Retry` is the button or the automatic retry in C-15.
- `Shown` is the app coming to the foreground. `Hide` is the app going to background. Moving between Home, the Bitcoin screen and Order history is neither.
- `LiveCandle` is held in `Loading` and `Refreshing`, applied in `Ready`, and ignored in `Outdated` and `Failed`. The next good fetch already contains it, and holding it there would grow memory.
- There is no "cancelled" state.

| State | User sees |
|---|---|
| Loading | Chart-shaped placeholder |
| Refreshing | Existing candles, "Updated 14:32" and a small updating sign |
| Ready | Live chart |
| Outdated | Existing candles, "Updated 14:32. Could not refresh." and Retry |
| Failed | "Could not load the chart" and Retry. Price, Buy and Sell still work |

When the live price is not `Live` (section 2), candles, volume and the price line fade, and the large price turns quiet (C-39).

#### Scenario: Example

- **WHEN** each event happens in each state
- **THEN** the next state and what the user sees are the ones in the tables

### Requirement: 3.6 When the chart fails

The app MUST match everything below.

| Failure | App does |
|---|---|
| No network, saved candles exist | `Outdated`: old candles with their time |
| No network, nothing saved | `Failed`: message and Retry |
| Slow reply over 10 s | Counts as a failed fetch |
| Bad reply | Reject all of it, keep the old candles |
| 429 or 418 | Wait as in L-20, then fetch |
| Connection drops, then returns | Faded while down (C-39). Missing candles are found by C-9 |
| Saved candles cannot be read | Treat as nothing saved, and fetch |
| Saving candles fails | Still show them. Trading is not affected |
| Older page fails or times out | C-44. Loaded candles stay |
| Saved drawings cannot be read | Start with none, no message. Money data is stored elsewhere and is not affected |
| Fast interval changes | Only the last chosen interval is shown |

#### Scenario: Example

- **WHEN** each failure in the table happens
- **THEN** the app does what the table says, and Buy and Sell still work

### Requirement: 3.9 Exact chart values

The app MUST match everything below.

| Item | Value |
|---|---|
| Rising candle | Buy colour from "App colours and text sizes": `#2BD9A0` dark, `#0B7A58` light |
| Falling candle | Sell colour from the same table: `#FF7A6B` dark, `#C4362C` light |
| Not live | Candles, volume and price line at 45% opacity. Large price in the quiet text colour |
| Buy and Sell buttons | Same colours, with the text colours in "App colours and text sizes" |
| Volume bars | Candle colour at 50% opacity |
| Which update is older (C-11) | An earlier candle start, or the same candle with fewer trades |
| Last candle in a REST reply | Not finished |

#### Scenario: Example

- **WHEN** two updates for the same candle have 90 and 100 trades
- **THEN** the one with 90 is the older one

### Requirement: N-4 Fast candle load

MUST: Candle load on a good network: 3 s p95, 10 s timeout. If this is missed: timeout enters the failure path.

#### Scenario: Fast candle load

- **WHEN** candles are loaded 20 times on a good network
- **THEN** 95% finish within 3 s, and a reply after 10 s counts as failed

### Requirement: C-5 One live candle stream

MUST: Listen to the live candle stream of the chosen interval only. Change it with `UNSUBSCRIBE` and `SUBSCRIBE` on the open connection (2.8), never by reconnecting, so the live price and trading are not interrupted. Send at most one change a second; if the user taps faster, only the last choice is sent. Ignore candles from any other interval.

Why: No wasted data, and Binance drops a connection that sends more than 5 messages a second.

#### Scenario: One live candle stream

- **WHEN** the user changes from 15m to 1h
- **THEN** the open connection switches stream and the price stays `Live`

### Requirement: C-6 Updates wait during a load

MUST: While a fetch runs, hold live updates in the fixed-size buffer (L-14). Apply them in order when it finishes.

Why: Nothing is lost during a load.

#### Scenario: Updates wait during a load

- **WHEN** five updates arrive during a fetch
- **THEN** they are applied in order when it finishes

### Requirement: C-7 An update replaces the last candle

MUST: A live update for the last candle replaces it.

Why: Each update carries the whole candle.

#### Scenario: An update replaces the last candle

- **WHEN** an update for the last candle arrives
- **THEN** it replaces that candle

### Requirement: C-8 A new candle needs a finished one

MUST: A live update for the next candle is added only if the last candle was marked finished. If it was not, treat it as missing candles (C-9).

Why: Otherwise its closing price may be wrong.

#### Scenario: A new candle needs a finished one

- **WHEN** the next candle arrives and the last was not marked finished
- **THEN** the candles are fetched again

### Requirement: C-9 Missing candles are fetched

MUST: A live update for any later candle means candles are missing: fetch again, at most once every 5 s. Inside those 5 s, keep the chart as it is, ignore live candles, and fetch when the time is up.

Why: Fills the gap without spamming Binance.

#### Scenario: Missing candles are fetched

- **WHEN** an update arrives two candles ahead
- **THEN** the chart fetches again, at most once in 5 s

### Requirement: C-10 Gaps from Binance are accepted

MUST: If a complete Binance reply itself has missing candles, accept it. Do not fetch again for them.

Why: Binance has no candles when its market stops.

#### Scenario: Gaps from Binance are accepted

- **WHEN** a complete reply has 80 minutes missing
- **THEN** it is accepted and not fetched again

### Requirement: C-11 The chart never goes back

MUST: Ignore a live update that is older than what the chart already shows.

Why: The chart must never go back in time.

#### Scenario: The chart never goes back

- **WHEN** an older update arrives
- **THEN** it is ignored

### Requirement: C-36 Prices stay exact

MUST: Keep prices exact, as in F-13. Convert to floating point only to place something on screen.

#### Scenario: Prices stay exact

- **WHEN** a candle's close is $51,075.05
- **THEN** it is kept as 5,107,505 cents until it is placed on screen

### Requirement: 3.7 Rules that always hold for the chart

The app MUST match everything below.

1. Every finished candle on the chart equals Binance's official one.
2. No candle is missing or repeated, except where Binance itself has none.
3. The chart never goes back in time.
4. Between 20 and 150 candles are on screen, or all of them if fewer exist, and the view never passes either end.
5. Every visible candle is drawn in the right place, and hidden ones are not drawn.
6. A user who scrolled back is never moved by new data, except for the hole in C-42.
7. Older pages join the loaded candles with nothing missing or repeated, and loading stops at 3,000 (C-43).

#### Scenario: Example

- **WHEN** 900 random replays of recorded history run
- **THEN** every rule holds at the end of each

### Requirement: SM-8 Older candle states

The app MUST match everything below.

Start: `Idle`

| State | NearStart | PageOK | PageLast | PageFailed | Retry | Reset |
|---|---|---|---|---|---|---|
| Idle | Loading | - | - | - | - | Idle |
| Loading | - | Idle | End | Failed | - | Idle |
| Failed | - | - | - | - | Loading | Idle |
| End | - | - | - | - | - | Idle |

- `NearStart` is the condition in C-41. It is checked after every move and after every page.
- `PageLast` is a page with fewer than 300 candles, an empty page, or reaching 3,000 candles.
- `Reset` is a changed interval, or older pages dropped by C-42. A page still loading is cancelled.
- Going to background while loading cancels the page and gives `Reset`. The candles already loaded stay.

#### Scenario: Example

- **WHEN** each event happens in each state
- **THEN** the next state is the one in the table

### Requirement: C-41 Older candles load near the edge

MUST: When fewer than 50 loaded candles remain to the left of the screen and the chart is `Ready`, fetch one older page: the request in C-1 with `endTime` = start of the oldest loaded candle minus 1 ms. One page at a time, following SM-8. C-12, C-13, C-14 and L-20 apply, except that an empty reply is valid here and means there are no older candles. Reject a page that has any candle at or after the oldest loaded one.

#### Scenario: Older candles load near the edge

- **WHEN** fewer than 50 loaded candles remain to the left
- **THEN** one older page is fetched, ending 1 ms before the oldest candle

### Requirement: C-42 Adding a page moves nothing

MUST: Adding a page must not move the candles on screen. After a normal fetch (C-4, C-9), replace the newest candles and keep the older pages if the new set overlaps them or starts exactly one interval after them. If there is a hole between them, drop the older pages and go to the newest candle. That is the one exception to C-29.

#### Scenario: Adding a page moves nothing

- **WHEN** an older page joins while the user looks at a candle
- **THEN** that candle stays at the same place on screen

### Requirement: C-43 At most 3,000 loaded candles

MUST: Stop loading older pages once 3,000 candles are in memory. New live candles are still added after that, at most one per interval. Older pages are never saved to the database; C-3 still saves only the newest 300. Changing interval drops them. Going to background keeps them.

#### Scenario: At most 3,000 loaded candles

- **WHEN** 3,000 candles are in memory and the user reaches the oldest
- **THEN** no more pages are fetched, and new live candles are still added
