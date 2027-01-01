Commit: 4ccc2b0f45a94df3d9214e0ae84bdc570e385a94

Date: 2027-01-01. Device: iPhone 17e simulator, iOS 27.2. Xcode 27.3, JDK 17. No real iPhone.

# Proof of add-live-price

**Result: no Fail. 20 Pass, 16 Not proven, of 36 requirements.**

The app does not connect `LivePrice` yet and no screen shows it, so there are no screenshots, and V-7 (use the app) could not be done. Not proven rows say what is proven already and what is missing. They block the release (V-13).

All runs on a fresh clone of this commit. Every test named below ran and passed in them. `:27` means line 27 of the file named before it.

`tools/full.sh --all-builds "iPhone 17e"`, its last lines:

```
Rules: all passed
Planted breaks: 143 of 143 found
Pull request cases: 64 tried
Fast gate: passed
Profile: built
Release: built
Release app: none of 14 debug names and texts found
Debug: built
Screen tests, dark:	 Executed 2 tests, with 0 failures (0 unexpected) in 92.745 (92.755) seconds
Screen tests, light:	 Executed 17 tests, with 0 failures (0 unexpected) in 199.169 (199.188) seconds
Full gate with all builds: passed in 8 min 55 s
```

In it, 271 tests of `shared` and 80 of `fakes` ran on the iOS simulator, with 0 failures.

`REAL_BINANCE=true ./gradlew :shared:jvmTest --rerun --tests '*RealBinanceTest*'` (LT-10):

```
BUILD SUCCESSFUL in 10s
3 tests, 0 failures, 0 skipped
```

`LONG_TESTS=true ./gradlew :shared:jvmTest --rerun :fakes:jvmTest --rerun`, with the counts from its result files:

```
BUILD SUCCESSFUL in 3m 45s
489 tests, 0 failures, 2 skipped (the two calls of the real Binance, run above)
ManySymbolsTest 1 test, 0 failures, 26.052 s (20,000,000 updates, 10,000 symbols)
LivePriceThreadsTest 2 tests, 0 failures, 7.056 s
ConnectionMemoryTest 1 test, 0 failures, 1.09 s
PriceRulesTest 4 tests, 0 failures, 0.749 s (20,000 sequences)
```

| ID | Verdict | Proof |
|---|---|---|
| 2.8 | Not proven | Proven: addresses, fields, exact format, replies, pings: `PriceMessageTest.kt:25` to `:77`, `:146`, `:202` to `:217`, `:268`, `CandleMessageTest.kt:39` to `:211`, `RecordedMessagesTest.kt:46`, `:56` (79,803 real messages), `BinanceSocketTest.kt:11`, `:104`, iOS pong `BinanceSocketOnIosTest.kt:158`, LT-10 on both hosts; code `PriceMessage.kt:57`, `:88`; bug 11. Missing: REST hosts and REST candles, which have no code yet; Needs `add-candle-data` |
| L-2 | Pass | `PriceMessageTest.kt:83`, `:97`, `LivePriceTest.kt:65`; code `PriceMessage.kt:99`: only `aggTrade` gives a price, and `LivePrice` has no other way in. LT-10 |
| L-6 | Pass | `PriceMessageTest.kt:127` to `:293`, `LivePriceTest.kt:142`, `BinanceSocketEndTest.kt:111`; code `PriceMessage.kt:174`, `PriceStates.kt:208`; bug 11, probe P5 |
| L-7 | Pass | `PriceMessageTest.kt:315` to `:338`, `PriceStatesTest.kt:172`, `:182`, `LivePriceTest.kt:155`, LT-2; code `PriceStates.kt:198`; bug 1, probe P1 |
| L-8 | Pass | `PriceMessageTest.kt:301`, `:307`, `PriceStatesTest.kt:298`; LT-2 and P1 use random prices from 0.01 to 1,000,000 |
| L-22 | Pass | `BinanceFormatPlaceTest.kt:22`, `:27`, `PriceMessageTest.kt:110`, `:119`, `CandleMessageTest.kt:263`; LT-7 with 10,000 symbols |
| B-2 | Not proven | Proven: `LivePriceTest.kt:77`, `BinanceSocketTest.kt:32`. Missing: the price on a screen; Needs `add-home` |
| 2.2 | Pass | `PriceStatesTest.kt:80` (every cell), `:101`, `:131`, `PriceEventTest.kt:14`, `:28`, `LivePriceEndTest.kt:12` to `:43`; code `PriceStates.kt:79`; bug 2, probes P1, P2 |
| 2.6 | Pass | `PriceRulesTest.kt:23`: 20,000 x 100 events against a second model; the same four rules through the real queue in probe P1 |
| 2.5 | Not proven | Proven: cases 1, 2, 6, 9 to 12, 16 to 18 `PriceStatesTest.kt:250` to `:306`; 3, 4 `:198`, `LivePriceTest.kt:89`; 5 `:101`; 7 `PriceStatesTest.kt:234`; 8 `:153`; 13 `PriceRulesTest.kt:142`; 14, 24, 25 `BinanceWaitTest.kt:35`, `:54`; 15 `RetryTest.kt:56`; 20, 21, 23 `BackupHostTest.kt:38`, `:117`; 19 for the price `:20`. Missing: case 22 and the candles of case 19; Needs the candle requests of `add-candle-data` |
| L-3 | Pass | `PriceStatesTest.kt:190`, `:198`, `:205`, `LivePriceTest.kt:89`; code `PriceStates.kt:128`; LT-2, LT-3, probe P1 |
| L-4 | Pass | `PriceStatesTest.kt:219` to `:234`, `LivePriceTest.kt:101`, `:116`, `RetryTest.kt:149`; code `PriceStates.kt:203`; bug 1 |
| L-5 | Pass | `LivePriceTest.kt:130`, `RetryTest.kt:131`, `:164`, real socket `LivePriceSocketTest.kt:112`, `:130`; bug 10, probes P2, P3 |
| L-9 | Pass | `PriceStatesTest.kt:142`, `:153`; code `PriceStates.kt:177`, `:234`; bug 3, probes P1, P2 |
| L-10 | Pass | `PriceRulesTest.kt:142` (no phone clock in `price/`), `RetryTimeTest.kt:15`; `LivePrice` takes only a `TimeSource`. See note 1 |
| L-11 | Not proven | Proven: `LivePriceThreadsTest.kt:47` (LT-4, 500 rounds on many threads), `LivePriceTest.kt:184`, `LivePriceOrderTest.kt:19`; code `LivePrice.kt:63`; bug 8. Missing: there is no Confirm yet that takes its price this way; Needs `add-trading` |
| L-12 | Pass | `LivePriceThreadsTest.kt:100` (2 million prices, under 8 MB), LT-7; code `LivePrice.kt:44` |
| L-13 | Not proven | Proven: `state` and `shown` change at most 4 times a second and `takePrice` is the newest, `LivePriceTest.kt:199`, `:223`, `ShownPriceTest.kt:232`; code `LivePrice.kt:176`. Missing: a screen that reads them; Needs `add-home` |
| L-1 | Not proven | Proven: two readers and two calls of `enterForeground` share one connection, `OneConnectionTest.kt:15`; P1 never saw two. Missing: the app makes no `LivePrice` yet, so nothing shows that it makes only one; Needs `add-home` and `add-bitcoin-screen` |
| L-14 | Not proven | Proven: 64 wait, the 65th gives `Reload`, `CandleFlowTest.kt:88`, `:93`, `ConnectionEdgeTest.kt:138`; code `CandleBuffer.kt:38`; bug 14. Missing: the chart that loads again; Needs `add-candle-data` |
| L-15 | Pass | `OneConnectionTest.kt:31`, `:64` (1,000 times), `ConnectionEdgeTest.kt:22`, `BinanceSocketCloseTest.kt:26` to `:133`, iOS `BinanceSocketOnIosTest.kt:170` to `:205`; code `LivePrice.kt:100`; bug 9 |
| L-16 | Not proven | Proven: `RetryTest.kt:183`, `:207`, `LivePriceEndTest.kt:29`, `LivePriceTest.kt:167`. Missing: the app does not call `enterBackground` and `enterForeground` yet; Needs `add-home` |
| L-17 | Pass | `RetryTest.kt:41`, `:112`, `ConnectionEdgeTest.kt:40`, redirects `BinanceSocketRedirectTest.kt:14`; code `PriceStates.kt:68`, `:251`; bugs 6, 15 |
| L-18 | Pass | `RetryTest.kt:56`, `:70`, `:91`, `ConnectionEdgeTest.kt:161`; code `PriceStates.kt:218`; bug 7. See note 2 |
| L-19 | Pass | `RetryTest.kt:164`, `ConnectionEdgeTest.kt:193`, `NetworkReturnTest.kt:25`, iOS `PhoneNetworkTest.kt:29`, `:36`, `:45`; code `PriceStates.kt:95`; bug 10 |
| L-20 | Not proven | Proven for the socket: `BinanceWaitTest.kt:35`, `:54`, `ConnectionEdgeTest.kt:62`, `:222`, `NetworkReturnTest.kt:43`, real socket `LivePriceSocketTest.kt:154`, iOS `BinanceSocketOnIosTest.kt:22`; bugs 4, 12, probes P1, P2, P4. Missing: the wait also covers REST, and there is no REST request yet; Needs `add-candle-data` |
| L-21 | Pass | `BackupHostTest.kt:20` to `:117`, `LivePriceSocketTest.kt:173`, `BinanceWaitTest.kt:54`; code `PriceStates.kt:262`; bug 5 |
| How failures are counted | Not proven | Proven for the live price: `BackupHostTest.kt:54`, `:74`, `:89`, `ConnectionEdgeTest.kt:40`, `:193`; bugs 5, 7. Missing: the count of the candle requests, and switching only those; Needs `add-candle-data` |
| X-8 | Not proven | Proven: blocked and "Reconnecting" after background, `ShownPriceTest.kt:113`, `LivePriceTest.kt:167`. Missing: finishing a save before the disconnect; Needs the part in `app/` that `add-home` builds |
| 2.3 | Not proven | Proven: the status of every situation `ShownPriceTest.kt:46` to `:217`, `ShortNetworkLossTest.kt:39`, the time `RetryTimeTest.kt:15` to `:27`, `BusyTimeTest.kt:10`, `:23`, every word, message and colour `PriceStatusTextTests.swift:6`; bug 13. Missing: the words on a screen and in the ticket (`add-home`, `add-bitcoin-screen`), and the two Confirm rows; Needs `add-trading` |
| N-3 | Not proven | Proven: 95% of 1,000 prices are in `state` within 250 ms, `SpeedTest.kt:46`. Missing: the time until they are on the screen; Needs `add-home` and a real iPhone |
| N-5 | Not proven | Proven: the app itself adds no time, and 10 s is the limit, `SpeedTest.kt:74`, `:91`, `:104`; real Binance from a Mac in probe P6. Missing: 20 times with the finished app on iOS; Needs `add-home` |
| N-6 | Pass | `SpeedTest.kt:117`: `Live` at 9.999 s, blocked at 10 s; real socket `LivePriceSocketTest.kt:130` |
| N-7 | Not proven | Proven: the app itself adds no time, 20 times, `SpeedTest.kt:134`; real Binance from a Mac in probe P6. Missing: 20 times on iOS with a real loss of the network; Needs `add-home` and a real iPhone |
| N-8 | Not proven | Proven: 10,000 prices in 10 s, the last one is right and none waits, `SpeedTest.kt:165`; through a real socket in probe P3. Missing: taps that still respond; Needs `add-home` |
| N-12 | Pass | `DataUseTest.kt:31`, `:42`. Measured again from the recording of 30.2 minutes: at most 668,292 bytes a minute over any 10 minutes. The worst single minute had 1,207,303 bytes |

## Tests of tasks.md

| ID | Verdict | Proof |
|---|---|---|
| LT-1 | Not proven | Every cell of 2.2 and every case of 2.5 that has code, see those rows. Missing: case 22 and the candles of 19; Needs `add-candle-data` |
| LT-2 | Pass | `PriceRulesTest.kt:23` |
| LT-3 | Pass | `PriceRulesTest.kt:126` (17 bugs), `:133` (4 bugs) |
| LT-4 | Pass | `LivePriceThreadsTest.kt:47`, with `takePrice` in the place of Confirm |
| LT-5 | Pass | `RandomMessageTest.kt:47` to `:121` |
| LT-6 | Pass | `ReplayTest.kt:33`, 30 minutes of real messages. Late trades are made from earlier lines, because the recording has none |
| LT-7 | Pass | `ManySymbolsTest.kt:36` with 20 million updates in the long run, slow screen `LivePriceThreadsTest.kt:100` |
| LT-8 | Pass | `LivePriceSocketTest.kt:112` to `:191`, `BinanceSocketEndTest.kt:43` to `:184`, `BinanceSocketTest.kt:19`, `:104`, iOS `BinanceSocketOnIosTest.kt:22` to `:205` |
| LT-9 | Pass | `ConnectionMemoryTest.kt:24` (10,000 times), `OneConnectionTest.kt:64` |
| LT-10 | Pass | `RealBinanceTest.kt:24`, `:27`, run against the real Binance, from a Mac |

## Planted bugs

Each one in a throwaway copy, then restored. "Failed" is the number of failing tests among the 155 that were run. Without a bug, all 155 passed.

| No | Bug | Failed | One of them |
|---|---|---|---|
| 1 | An older price restarts the 10 s while Live (L-4) | 3 | `L-4 candles and replies and older prices do not restart the 10 s` |
| 2 | Each bad price restarts the 10 s of Waiting (2.2) | 2 | `2_2 every event in every state gives the next state of the table` |
| 3 | Open of an earlier connection is accepted (L-9) | 2 | `L-9 everything from an earlier connection is ignored` |
| 4 | A returning network ends the wait of Binance (L-20) | 4 | `L-20 a returning network changes nothing in any state while Binance asks to wait` |
| 5 | A 429 counts as a failure of the host (L-21) | 1 | `L-21 no network and background and 429 and 418 are not counted` |
| 6 | The longest wait is 32 s (L-17) | 4 | `L-15 after 1000 connections one timer and one connection are left` |
| 7 | A break does not start the 30 s of Live again (L-18) | 2 | `L-21 a bad price starts the 30 s of Live for the count again` |
| 8 | takePrice reads outside the queue (L-11) | 2 | `L-11 an order right after going to background is blocked on many threads` |
| 9 | A new connection does not wait for the old one to close (L-15) | 2 | `L-15 the old connection is fully closed before the next one opens` |
| 10 | A lost network does not block (L-5) | 3 | `L-15 after 1000 connections one timer and one connection are left` |
| 11 | A digit in the third decimal is cut off (L-6) | 1 | `L-6 any digit but 0 after the cents is bad` |
| 12 | Retry-After of exactly 1 s counts as not said (L-20) | 1 | `L-20 less than 1 s counts as not said` |
| 13 | Busy goes before Offline (2.3) | 3 | `2_3 Offline goes before Busy and both change while the state stays Disconnected` |
| 14 | An overflow of candles is not reported (L-14) | 2 | `L-14 an overflow before the first read reloads the chart and 64 updates do not` |
| 15 | Redirects are followed (L-17) | 1 | `L-17 a redirect is Refused and not followed` |

## Attacks that the tests do not cover

Temporary tests in a throwaway copy, chosen to trade on, or show as `Live`, an old or wrong price, or to call Binance too often. None did.

| No | Attack | Result |
|---|---|---|
| P1 | 1,000 random runs of 150 steps through the real queue, compared with a second model after every step: prices, late and bad messages, closes, 429 and 418, network and background, steps of 0 to 10 s | `takePrice` always equal to the model. `Live` never shown more than 250 ms after the price died. 1,457 waits of Binance and 18,991 connections: none during a wait, none in background, never two at once. None of 6,242 late messages was taken |
| P2 | More prices, and another Open, already in the buffer behind a close, a 429 or a shutdown | None of them is read. One connection was made |
| P3 | Real socket: 10,000 prices at once, then a price, a shutdown and a newer price in one write | The last price was there after 63 ms. Nothing behind the shutdown was traded on |
| P4 | `Retry-After` of `99999999999999`, the largest 64-bit number, `+5`, ` 7 ` and `1.5` | No crash and no early try: as told, as told, 5 s, 7 s, and 60 s for `1.5` |
| P5 | 14 odd messages, such as single quotes, a trailing comma, two objects, Arabic digits, `51020.` and a trade ID of `1.0` | 12 are a bad price. Two are read as good, see note 3 |
| P6 | Real Binance from a Mac, 20 times each, two runs | First price, p95: 3.32 s and 2.59 s, longest 4.34 s. Live again after the network returns, p95: 3.53 s and 2.78 s. See note 4 |

## Notes

1. `LivePrice` measures age with the `TimeSource` it is given. `add-home` must give it one that also runs while the phone sleeps, and prove it.
2. L-18: if the timer itself runs late, the time until it runs counts as `Live`. One price, then a `Timeout` handled at 40 s instead of 10 s, sets the failures to 0, so the next wait is up to 1 s. Trading is blocked all the same (`PriceStatesTest.kt:205`). It needs an app that is frozen for 20 s without going to background.
3. The app knows the symbol and the kind of a message by its stream name only. A message of `btcusdt@aggTrade` with `"s":"ETHUSDT"` or `"e":"trade"` inside is a good price. The table of 2.8 does not name these fields, and Binance does not send this.
4. N-5 allows 3 s at p95, and one of the two runs from a Mac was above it. In the second run half of the connections were open after 0.94 s, and the rest was waiting for the first trade. This may be the network of that day, but N-5 must be measured on the phone.
5. N-12: the limit holds over 10 minutes, as its scenario says. Single busy minutes can be above 1 MB.
6. Nothing was found that the spec does not ask for. Every small pull request of this feature has a written approval and a green `agent-review` on its last commit (R-7).
7. Not tested: a real iPhone, a real loss of the network, a real 429 or 418 from Binance, and planted bugs in the iOS client (`BinanceClient.kt`, `PhoneNetwork.kt`). Their tests ran and passed on the simulator.
