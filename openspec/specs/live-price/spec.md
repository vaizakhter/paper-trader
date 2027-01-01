# live-price Specification

## Purpose

The live BTC price from Binance: when it is safe to trade on, how it recovers and what the user is told.

## Requirements

### Requirement: 2.8 Exact Binance values

The app MUST match everything below.

Use the backup only as described in L-21.

| | Main | Backup |
|---|---|---|
| REST | `https://data-api.binance.vision` | `https://api.binance.com` |
| WebSocket | `wss://data-stream.binance.vision` | `wss://stream.binance.com:9443` |

Open one combined stream: `/stream?streams=btcusdt@aggTrade/btcusdt@kline_<interval>`. Each message is `{"stream": ..., "data": ...}`. Symbols are lowercase in streams and uppercase in REST. Numbers arrive as text; read them exactly, without floating point.

| Need | Live price (`aggTrade`) | Live candle (`kline`) | REST candle (array position) |
|---|---|---|---|
| Price | `p` | | |
| Trade ID | `a` | | |
| Candle start | | `k.t` | 0 |
| Open, high, low, close | | `k.o` `k.h` `k.l` `k.c` | 1, 2, 3, 4 |
| Volume | | `k.v` | 5 |
| Number of trades | | `k.n` | 8 |
| Finished | | `k.x` | Finished if a later candle follows it |

Candle buffer size (L-14): 64 updates.

**Exact format.** A value is read only if it is written the way Binance writes it. Anything else cannot be read, and the app never guesses.

| Value | Can be read |
|---|---|
| Price and volume | Text of plain digits, with or without a point and digits after it: `"51075.05000000"`, `"100"`. Not `"5.1e4"`, `"+51075.05"`, `"051075.05"`, `"51,075.05"`, spaces, or a JSON number |
| Trade ID, candle start, number of trades | A whole JSON number, 0 or more. Not text |
| Finished | `true` or `false`. Not text |
| Interval | `k.i`, and it must be the interval in the stream name |

- A readable message from another symbol, or from a kind of stream other than `aggTrade` and `kline`, is a bad price (L-6). A late candle of an interval the user has just left is not: it is ignored (C-5), and the price stays `Live`.
- A live candle is broken if a field is missing or cannot be read, if a price in it is bad by the limits of L-6, or if its high is below its low (as in C-14). It reloads the chart and does not block trading.
- Extra fields are ignored, so Binance can add some.
- If a field appears twice, the last one counts, as the JSON library reads it. Binance does not send this, so the app has no check of its own for it.

Other messages on this connection:

| Message | Do |
|---|---|
| To change interval, send `{"method":"UNSUBSCRIBE","params":["btcusdt@kline_15m"],"id":1}`, then `SUBSCRIBE` with the new name and the next `id` | After any reconnect, put the chosen interval in the address instead |
| `{"result":null,"id":1}` | A successful reply. It is not a price, so ignore it |
| A reply with an error | Reconnect (`Lost`) |
| `{"stream":"!serverShutdown","data":{"e":"serverShutdown",...}}` | `Lost` |
| Ping, every 20 s | Answer with a pong carrying the same content. Check that the network library does this. Without it, Binance disconnects after a minute |

#### Scenario: Example

- **WHEN** a recorded message of each kind is read
- **THEN** each field ends up where the table says

### Requirement: L-2 Only live trade prices

MUST: The price comes from trades (`btcusdt@aggTrade`). Never trade on a REST or saved price.

Why: An order must fill at the live price.

#### Scenario: Only live trade prices

- **WHEN** a REST price or saved price exists but no live one
- **THEN** trading is blocked

### Requirement: L-6 What counts as a bad price

MUST: A price is bad if it is unreadable, zero, negative, above $1,000,000, or has a digit other than 0 after the cents. A message that cannot be read at all counts as a bad price. A price message that is only a broken candle does not: it reloads the chart. A bad price blocks trading until the next good one.

Why: We know the price changed, but not to what.

#### Scenario: What counts as a bad price

- **WHEN** a price of 0, -1, 1,000,000.01, 51,075.051 or "abc" arrives
- **THEN** it is bad and trading is blocked until the next good price

### Requirement: L-7 Older prices are ignored

MUST: Ignore a price whose trade ID is not newer than the last one on this connection.

Why: Late messages must not move the price back.

#### Scenario: Older prices are ignored

- **WHEN** trade 100 arrives after trade 101
- **THEN** the price stays that of trade 101

### Requirement: L-8 Big jumps are real

MUST: Accept large price jumps.

Why: Real markets do this.

#### Scenario: Big jumps are real

- **WHEN** the price doubles in one message
- **THEN** it is accepted

### Requirement: L-22 One place for Binance's format

MUST: The symbol is an input, and all Binance message formats live in one place.

Why: Reusable without building for many exchanges.

#### Scenario: One place for Binance's format

- **WHEN** the source is searched for Binance field names and addresses
- **THEN** they appear in the message files only, and the symbol is an input

### Requirement: B-2 The price keeps updating

MUST: Keep the current price updating from the Binance WebSocket.

This is core: the app is pointless without it.

#### Scenario: The price keeps updating

- **WHEN** new trades arrive from Binance
- **THEN** the price on screen follows them

### Requirement: 2.2 Live price states

The app MUST match everything below.

Start: `Stopped`. Trading is allowed only in `Live`.

| State | Foreground | Background | SocketOpen | GoodPrice | BadPrice | Lost | Timeout | RetryDue | Candle | OlderPrice |
|---|---|---|---|---|---|---|---|---|---|---|
| Stopped | Connecting / Disconnected | - | - | - | - | - | - | - | - | - |
| Connecting | - | Stopped | Waiting | - | - | Disconnected | Disconnected | - | - | - |
| Waiting | - | Stopped | - | Live | - | Disconnected | Disconnected | - | - | - |
| Live | - | Stopped | - | Live | Waiting | Disconnected | Disconnected | - | - | - |
| Disconnected | - | Stopped | - | - | - | - | - | Connecting | - | - |

- `Waiting` means connected, but with no good price yet.
- `Timeout` is 10 s: in `Connecting` or `Waiting` since entering the state, in `Live` since the last good price.
- `Lost` covers a closed socket, an error, network loss, the 24-hour disconnect and Binance's `serverShutdown` message.
- `RetryDue` fires when the wait ends or the network returns, but never before a 429 or 418 wait ends.
- A network that returns in `Connecting` is not `RetryDue`: it enters `Connecting` again with a new connection (L-19).
- `Stopped` goes to `Disconnected` on Foreground only while a 429 or 418 wait is still running.

#### Scenario: Example

- **WHEN** each event happens in each state
- **THEN** the next state is the one in the table

### Requirement: 2.6 Rules that always hold for the live price

The app MUST match everything below.

1. Trading is allowed only when everything in L-3 is true.
2. When everything in L-3 is true, trading is never blocked by mistake.
3. The price shown is the newest good one.
4. The app can always get back to `Live`.

#### Scenario: Example

- **WHEN** 20,000 random event sequences run
- **THEN** all four rules hold after every event

### Requirement: 2.5 Exact live price cases

The app MUST match everything below.

| # | Case | Expected |
|---|---|---|
| 1 | App opens, no live price | Blocked |
| 2 | First good price | Live |
| 3 | Price is 9.999 s old | Allowed |
| 4 | Price is exactly 10 s old | Blocked |
| 5 | Only candles arrive for 10 s | Blocked, reconnect |
| 6 | Zero, negative or unreadable price | Blocked until a good one |
| 7 | Older price arrives late | Ignored, 10 s does not restart |
| 8 | Message from an earlier connection | Ignored |
| 9 | Connection drops | Blocked at once |
| 10 | Reconnected, no price yet | Blocked |
| 11 | Background, then return | Blocked until a new price |
| 12 | Price doubles suddenly | Accepted |
| 13 | Phone clock changes | No effect |
| 14 | Network returns during a 429 wait | Keeps waiting |
| 15 | Connection keeps dropping after 2 s | Wait keeps growing |
| 16 | Interval changes while `Live` | Stays `Live`, same connection |
| 17 | Reply to a subscribe message arrives | No effect on the price |
| 18 | Price with a digit other than 0 after the cents | Bad price, blocked until a good one |
| 19 | Main host fails 3 times | Price and candles use the backup |
| 20 | Backup works for an hour | Stays on the backup |
| 21 | Backup then fails 3 times | Back to the main host |
| 22 | Candle requests fail 3 times while the price is `Live` | Only candles switch, still `Live` |
| 23 | Phone has no network for 5 minutes | Host does not change |
| 24 | App goes to background and returns during a 429 wait | Keeps waiting |
| 25 | App is fully closed and opened during a 429 wait | Asks Binance once. If the answer is 429 again, waits as told |

#### Scenario: Example

- **WHEN** each case in the table happens
- **THEN** the result is the one in the table

### Requirement: L-3 When trading is allowed

MUST: Allow trading only in the `Live` state: connection up, latest price message valid, price from this connection, price under 10 s old.

Why: Age alone is not enough.

#### Scenario: When trading is allowed

- **WHEN** the connection is up and a good price is 9.999 s old
- **THEN** trading is allowed, and at exactly 10 s it is blocked

### Requirement: L-4 Only a new good price restarts the clock

MUST: Only a new good price restarts the 10 s. Candle updates and older prices do not.

Why: A frozen price must not look live.

#### Scenario: Only a new good price restarts the clock

- **WHEN** only candles arrive for 10 s
- **THEN** trading is blocked and the app reconnects

### Requirement: L-5 A dropped connection blocks at once

MUST: Block trading at once when the connection drops. Do not wait 10 s.

Why: The price is no longer live.

#### Scenario: A dropped connection blocks at once

- **WHEN** the connection drops 1 s after a good price
- **THEN** trading is blocked immediately, not after 10 s

### Requirement: L-9 Messages from an old connection

MUST: Ignore every message from an earlier connection.

Why: It can arrive after reconnecting.

#### Scenario: Messages from an old connection

- **WHEN** a late message arrives from the connection before this one
- **THEN** it is ignored

### Requirement: L-10 Age ignores the phone's clock

MUST: Measure age as elapsed time, not with the phone's clock.

Why: The user can change the clock.

#### Scenario: Age ignores the phone's clock

- **WHEN** the user sets the clock forward one hour
- **THEN** the price's age does not change

### Requirement: L-11 One queue for prices, disconnects and Confirm

MUST: Handle prices, disconnects and Confirm taps in one queue, one at a time. Check and take the price inside it.

Why: The price cannot go stale between check and trade.

#### Scenario: One queue for prices, disconnects and Confirm

- **WHEN** a price, a disconnect and Confirm arrive at the same instant
- **THEN** they are handled one at a time, and the order uses the price at its turn

### Requirement: L-12 Only the newest price is kept

MUST: Keep only the newest price. Never store a list of prices.

Why: Stops memory growing.

#### Scenario: Only the newest price is kept

- **WHEN** 2 million prices arrive while the screen is slow
- **THEN** memory stays flat

### Requirement: L-13 Screen speed and trade speed differ

MUST: Update the screen at most 4 times a second. Trades always read the newest price from the service.

Why: The screen may lag; trades may not.

#### Scenario: Screen speed and trade speed differ

- **WHEN** 100 prices arrive in one second
- **THEN** the screen updates at most 4 times, and a trade uses the newest price

### Requirement: L-1 One connection

MUST: Use one WebSocket connection, however many screens need the price.

Why: Less data, one source of truth.

#### Scenario: One connection

- **WHEN** Home and the Bitcoin screen both need the price
- **THEN** the server sees one connection

### Requirement: L-14 Candle updates have a fixed buffer

MUST: Buffer candle updates in a fixed-size buffer. If it overflows, the chart reloads.

Why: A skipped final update leaves a wrong candle.

#### Scenario: Candle updates have a fixed buffer

- **WHEN** 65 updates wait unread
- **THEN** the buffer overflows and the chart loads again

### Requirement: L-15 One timer, clean closing

MUST: Use one timer for all timeouts. Close the old connection fully before opening a new one.

Why: Avoids leaks.

#### Scenario: One timer, clean closing

- **WHEN** the app connects and disconnects 1,000 times
- **THEN** one timer exists, and no old connection is still open

### Requirement: L-16 Background disconnects

MUST: Disconnect in background. On return, connect at once and block trading until a new price arrives.

Why: Saves battery; the old price is not live.

#### Scenario: Background disconnects

- **WHEN** the app returns after one minute
- **THEN** it connects at once and trading waits for a new price

### Requirement: L-17 Waits between tries grow

MUST: Keep retrying while the app is open. Wait a random time up to 1, 2, 4, 8, 16, then 30 s. This covers every failure except L-20, including 403, 451 and 5xx replies. A 429 or 418 does not change the next wait.

Why: Saves battery; users do not all retry together.

#### Scenario: Waits between tries grow

- **WHEN** the server fails six times in a row
- **THEN** the longest possible waits are 1, 2, 4, 8, 16 and 30 s, each chosen at random up to that

### Requirement: L-18 When the wait resets

MUST: Reset the wait to 1 s only after 30 s of `Live` without a break. Any other state in between starts the 30 s again.

Why: A weak signal must not cause rapid retries.

#### Scenario: When the wait resets

- **WHEN** the connection keeps dropping after 2 s
- **THEN** the wait keeps growing, and resets only after 30 s of `Live`

### Requirement: L-19 Network returns

MUST: Retry at once when the network returns. If a try is still running then (`Connecting`), it began without a network: drop it and start a new one at once. The dropped try is not a failure. L-20 still comes first.

Why: Faster recovery.

#### Scenario: Network returns

- **WHEN** the network returns 20 s before the next try
- **THEN** the app tries at once

#### Scenario: Network returns during a try

- **WHEN** the network returns while a try gets no answer
- **THEN** that try is dropped, a new one starts at once, and the failure count and the next wait stay the same

### Requirement: L-20 Binance asks us to wait

MUST: On 429 or 418, wait as long as Binance says (60 s if it does not say, or says less than 1 s). A returning network, or coming back from the background, does not shorten this. The wait is kept in memory only and never saved: after the app is fully closed, a new start asks Binance again, and a new 429 or 418 starts a new wait. The wait also covers REST.

Why: Avoids a ban.

#### Scenario: Binance asks us to wait

- **WHEN** a 429 says 120 s and the network drops and returns
- **THEN** nothing is sent, by socket or REST, until 120 s have passed

### Requirement: L-21 Switching to the backup host

MUST: After 3 failures in a row, switch to the other host (2.8). Stay there until it also fails 3 times in a row, or the app is fully closed; a new start always uses the main host. Never switch to escape a 429 or 418. How to count is in "How failures are counted".

Why: One blocked host should not stop the app, and going back early would drop a working connection.

#### Scenario: Switching to the backup host

- **WHEN** the main host fails three times in a row
- **THEN** the app uses the backup host

### Requirement: How failures are counted

The app MUST match everything below.

**Counting failures for L-21**

- **Live price:** each `Lost` or `Timeout` counts. 30 s of `Live` sets the count to 0 (L-18).
- **Candles:** each failed or rejected request counts. One good reply sets the count to 0.
- **Not counted:** the phone has no network, the app went to background, a request the app cancelled itself, a 429 or a 418.
- **When the live price reaches 3,** the price and candles switch together.
- **When only candles reach 3 while the price is `Live`,** only the candle requests switch. The price connection is left alone, because a broken chart must never pause trading. The two join again at the next switch of the live price.
- Switching does not reset or skip the waits in L-17.

#### Scenario: Example

- **WHEN** candle requests fail three times while the price is `Live`
- **THEN** only candles switch host and trading is not interrupted

### Requirement: X-8 App goes to background

MUST: App goes to background. The app does this: Finish any save, then disconnect. The user sees: Reconnecting on return, trading blocked until a fresh price.

#### Scenario: App goes to background

- **WHEN** the app goes to background during a save
- **THEN** the save finishes, then the app disconnects

### Requirement: 2.3 Status words and messages

The app MUST match everything below.

| Situation | Beside the price | Full message | Trading |
|---|---|---|---|
| Not connected, before the first good price | "Connecting" | "Getting the live price…" | Blocked |
| `Live` | "Live" | None | Allowed |
| Connected, no good price | "Waiting" | "Getting the live price…" | Blocked |
| Connection lost | "Reconnecting", with the last price marked not live | "Getting the live price…" | Blocked |
| Phone has no network | "Offline" | "Offline. Trading paused." | Blocked |
| 429 or 418 | "Retry 14:35" | "Price service busy. Retrying at 14:35" | Blocked |
| Connection lost just before Confirm is handled | "Reconnecting" | "Connection dropped. Nothing was traded. Try again soon." | Rejected |
| Connection lost just after Confirm is handled | "Reconnecting" | Receipt. The trade needs no network. | Completed |

No network goes before 429 and 418 if both are true. The short word shows on Home, the Bitcoin screen, full screen and above the ticket. The full message shows in the ticket, under the amount. "Live" is in the buy colour and every other word is in the Waiting colour. Times follow F-96.

#### Scenario: Example

- **WHEN** the phone loses its network
- **THEN** "Offline" shows beside the price and "Offline. Trading paused." in the ticket

### Requirement: N-3 Fast from Binance to screen

MUST: Price received to price on screen: 250 ms p95, at most 4 screen updates/s. If this is missed: fix before release.

#### Scenario: Fast from Binance to screen

- **WHEN** 1,000 prices are timed
- **THEN** 95% are on screen within 250 ms, with at most 4 updates a second

### Requirement: N-5 Fast first price

MUST: Connect to first live price: 3 s p95, 10 s timeout. If this is missed: timeout enters the failure path.

#### Scenario: Fast first price

- **WHEN** the app connects 20 times on a good network
- **THEN** 95% have a live price within 3 s

### Requirement: N-6 Frozen prices are noticed

MUST: Detect a frozen price or silent connection: 10 s. If this is missed: release blocker.

#### Scenario: Frozen prices are noticed

- **WHEN** the server stays connected but sends nothing
- **THEN** trading is blocked after 10 s

### Requirement: N-7 Fast recovery

MUST: Live again after the network returns: 5 s p95. If this is missed: fix before release.

#### Scenario: Fast recovery

- **WHEN** the network returns 20 times
- **THEN** 95% are live again within 5 s

### Requirement: N-8 A burst of prices

MUST: Burst of 1,000 prices/s for 10 s: Latest price correct, no growing queue, UI responsive. If this is missed: release blocker.

#### Scenario: A burst of prices

- **WHEN** 1,000 prices a second arrive for 10 s
- **THEN** the last price is correct, no queue grows, and taps still respond

### Requirement: N-12 Little data used

MUST: Network use while open: Under 1 MB/min of messages in a normal market. If this is missed: reduce streams.

#### Scenario: Little data used

- **WHEN** the app is open for 10 minutes in a normal market
- **THEN** it uses under 1 MB a minute
