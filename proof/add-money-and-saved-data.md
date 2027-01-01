Commit: 66d00de2a7b733e22a887cbb913b36126e537522

Date: 2027-01-01. Device: iPhone 17e simulator, iOS 27.2. Xcode 27.3, JDK 17. No real iPhone.

# Proof of add-money-and-saved-data

**Result: no Fail. 40 Pass, 9 Not proven, of 49 requirements.**

This feature has no screen of its own, so there are no screenshots, and V-7 (use the app) could not be done for it. Not proven rows say what is proven already and what is missing. They block the release (V-13).

Both runs on a fresh clone of this commit. Every test named below ran and passed in them. `:27` means line 27 of the file named before it.

`tools/full.sh --all-builds "iPhone 17e"`, its last lines:

```
Rules: all passed
Planted breaks: 143 of 143 found
Pull request cases: 64 tried
Fast gate: passed
...
Release app: none of 10 debug names and texts found
Debug: built
Screen tests, dark:	 Executed 2 tests, with 0 failures (0 unexpected) in 91.413 (91.421) seconds
Screen tests, light:	 Executed 16 tests, with 0 failures (0 unexpected) in 196.293 (196.310) seconds
Full gate with all builds: passed in 8 min 50 s
```

`LONG_TESTS=true ./gradlew :shared:jvmTest --rerun`, with the counts from its result files:

```
BUILD SUCCESSFUL in 3m 30s
252 tests, 0 failures, 0 skipped
OrderFuzzTest 1 test, 0 failures, 166.467 s (1,000,000 orders, seed -1895272762366200185)
KilledWhileTradingTest 1 test, 0 failures, 30.152 s (200 kills, seed -7261882524758712560)
SecondCalculatorTest 7 tests, 0 failures, 0.294 s (seed 3441121316006390284)
```

| ID | Verdict | Proof |
|---|---|---|
| F-13 | Pass | 64-bit `value class`es; search in `tools/rules.sh` (Fast gate). `SecondCalculatorTest.kt:26`, `QuoteTest.kt:145`; code `Quote.kt:16`; MT-2: 4 x 2,999 amounts x 64 prices and 100,000 random |
| F-14 | Pass | `QuoteTest.kt:22`, `:27`, MT-2; code `Quote.kt:27`; bug 16 |
| F-15 | Pass | `QuoteTest.kt:32`, `:37`, `:47`, MT-2; code `Quote.kt:33`; bugs 1, 16 |
| F-16 | Pass | `QuoteTest.kt:173`, `:224`, `:230`, `DecideOrderTest.kt:18`; code `Quote.kt:43`; bug 2, probe P5 |
| F-11 | Pass | `MinimumTest.kt:10` and 9 more, `SaveOrderTest.kt:130`; code `Minimum.kt:10`; bug 4. The button itself is `add-trading` (see note 1) |
| M-3 | Pass | `QuoteTest.kt:274`, `:287`, loss check in MT-2, MT-3; probe P3 |
| M-4 | Pass | `QuoteTest.kt:300`, `:308`, MT-3; bug 1 |
| M-5 | Pass | `QuoteTest.kt:316`, `:322`, `SaveOrderTest.kt:147`: rows read back with 0; MT-3 |
| Worked money examples | Pass | All six rows: `QuoteTest.kt:22` to `:47`, and `SecondCalculatorTest.kt:64`; bug 16 |
| F-20 | Pass | `ReadAmountTest.kt:9` to `:153`, `ReadAmountStrictTest.kt:16`; code `ReadAmount.kt:3`; MT-1 |
| F-96 | Not proven | Proven: texts, dates and times, `AmountTextTest.kt:9` to `:130`, `TimeTextTest.kt:15` to `:162`, `AmountTextRandomTest.kt:37`; bug 6. Missing: the phone's own region and 12 or 24-hour setting, and banners, chart labels and VoiceOver; Needs the first real screens (`add-home`, then the chart) |
| F-97 | Not proven | Proven: value unchanged, `ReadAmountTest.kt:322`, `AmountTextRandomTest.kt:12`, `:24`. Missing: a region change while the app is away, with an amount in the ticket; Needs `add-home` and `add-trading` |
| F-98 | Not proven | Proven: "1.000,50" is refused in the US, `ReadAmountTest.kt:165`, and `:171` to `:301`; bug 5. Missing: the message "Check the amount"; Needs the ticket in `add-trading` |
| Region examples | Pass | Three rows: `AmountTextTest.kt:9`, `:16`, `:23`, `TimeTextTest.kt:15`; read back `ReadAmountTest.kt:331`, `:341`; reading table `:110` to `:301`; bugs 5, 6 |
| B-3 | Pass | `OpenDatabaseTest.kt:17`, `:46` (killed at each step), `:235` reads `1000000, 0` from the file; MT-3, iOS `IosDatabaseFilesTest.kt:106` |
| B-8 | Pass | `SaveOrderTest.kt:225`, `LastPriceTest.kt:21`; real iOS driver `IosDatabaseFilesTest.kt:106`, `:223`. Portfolio value comes from balances and last price; rows read from the file |
| F-22 | Pass | `OpenDatabaseTest.kt:213`; code `Wallet.sq:2`, `:3`; direct SQL |
| F-34 | Pass | `IosDatabaseFilesTest.kt:81`; search in `tools/rules.sh`; code `IosDatabaseFiles.kt:21`; Full gate. The app itself opens it from `add-home` on |
| F-39 | Pass | `OpenDatabaseTest.kt:173`, `:188`; iOS, both connections `IosDatabaseFilesTest.kt:91`; code `SqlLedger.kt:20`; bug 11 |
| F-37 | Pass | `SaveOrderTest.kt:260`, `LastPriceTest.kt:175`; search for `Dispatchers.Main`; threads recorded by the test driver |
| F-38 | Pass | `LastPriceTest.kt:155`, `OrdersAtOnceTest.kt:38`; code `SqlLedger.kt:27`; bug 12, probe P2 |
| F-27 | Pass | `OpenDatabaseTest.kt:118`, `LostMainFileTest.kt:18`, iOS `IosDatabaseFilesTest.kt:205`; code `SqlLedger.kt:85`; bug 9. The question on screen is F-95 (`add-home`) |
| F-35 | Pass | `StartFreshTest.kt:53`, `:196`, `:232`, `:259`, `:291`, `:313`, iOS `IosDatabaseFilesTest.kt:153`; code `OldData.kt:19`; bug 10, probe P2 |
| F-25 | Not proven | Proven: the decision `LastPriceIsDueTest.kt:12`, the save `LastPriceTest.kt:77`, with each trade `SaveOrderTest.kt:45`; bug 14. Missing: nothing calls `LastPriceIsDue.kt:8` yet, so "1,000 prices in 5 s" and "on entering background" cannot run; Needs the part in `app/` that joins live price and ledger. No later `tasks.md` names F-25 (note 2) |
| SM-1 | Pass | `DatabaseStateTest.kt:40`: every cell, both kinds of `Failed`; code `DatabaseState.kt:29`. A closed ledger refuses to trade: `UnreadableOrdersTest.kt:12`; bug 15 |
| Accepted limits of saved data | Pass | Search of `README.md` for backup, encrypt, power and fullfsync: no result. Code comments claim nothing either; repeat with `grep -niE` |
| X-12 | Not proven | Proven: kept and closed, `OpenDatabaseTest.kt:118`, `:126`, `:138`, `:248`, `:271`, `CheckCutOffTest.kt:10`. Missing: the message and its two buttons; Needs F-94 in `add-home` |
| F-17 | Not proven | Proven: `SameOrderTest.kt:13` gives one row; `OrdersAtOnceTest.kt:18`. Missing: nothing makes the random UUID yet; Needs Confirm in `add-trading` |
| F-21 | Pass | `FailedSaveTest.kt:19`, `SaveOrderTest.kt:45`; code `SaveOrder.kt:23`; bug 17 |
| F-29 | Pass | `OrderRulesInDatabaseTest.kt:32`, `:45`, `OrderRowChecksTest.kt:14`, `SaveOrderTest.kt:18`; code `Orders.sq:16`; bug 13 |
| Fields of a saved order | Pass | `SaveOrderTest.kt:18` reads the row, `ReturnedOrderTest.kt:15`; MT-3 compares every row |
| F-30 | Pass | Search in `tools/rules.sh`, tested by `tools/test-rules.sh` (143 of 143 planted breaks found). The only SQL on `orders` is two INSERT and two SELECT; Fast gate |
| F-65 | Pass | `SaveOrderTest.kt:85`, `FailedSaveTest.kt:142`, `:87`, `:122`; code `SaveOrder.kt:77`; bug 18 |
| F-66 | Pass | `SameOrderTest.kt:31`, `:71`, `:139`, `SaveOrderTest.kt:160`; code `SaveOrder.kt:40`; bugs 19, 20 |
| F-68 | Not proven | Proven: `SameOrderTest.kt:101` gives `save_failed` and no new row; bug 7. Missing: the "Save failed" result on screen; Needs the popup in `add-trading` |
| F-69 | Pass | `OrderRulesInDatabaseTest.kt:56`, direct SQL; code `Orders.sq:4`; probe P1 |
| When the same order arrives twice | Pass | Same key: `SameOrderTest.kt:13`, `:31`, `:71`, `OrdersAtOnceTest.kt:18`. Killed: `KilledAtEveryStepTest.kt:12`. Unknown: `FailedSaveTest.kt:56`. Two keys: `SameOrderTest.kt:129`; probe P4. Buttons and the history page come with `add-trading` and `add-order-history` |
| M-1 | Pass | `OrderFuzzTest.kt:32` with 1,000,000 orders; code `Balances.kt:20`; bug 3, probe P5 |
| M-2 | Pass | `OrderFuzzTest.kt:32`, `SaveOrderTest.kt:59`; probes P1, P2, P4 |
| M-6 | Pass | `FailedSaveTest.kt:19`, `:166`, `:185`, `SaveOrderTest.kt:85`; bug 17, probes P5, P7 |
| M-7 | Pass | `OrdersAtOnceTest.kt:18`, 300 rounds; probes P1, P4 |
| M-8 | Pass | `KilledAtEveryStepTest.kt:12` (MT-5), `KilledWhileTradingTest.kt:39` with 200 kills (MT-6); bug 17. Real power loss is not tested and not claimed |
| M-10 | Pass | `SaveOrderTest.kt:176`; code `SaveOrder.kt:48`; probe P1 |
| X-9 | Pass | `KilledAtEveryStepTest.kt:16`, `:20`, MT-6; long run |
| X-15 | Pass | `SaveOrderTest.kt:208`, `RightDataTest.kt:60`; code `Orders.sq:3`; numbers read from the file. The list is F-24 |
| F-24 | Not proven | Proven: the check goes by number, `RightDataTest.kt:60`. Missing: there is no list of the history, so "newest first" cannot be seen; Needs the query and page of `add-order-history` |
| F-31 | Pass | `RightDataTest.kt:19`, `:36`; code `Orders.sq:45`; MT-3 |
| F-45 | Pass | `CheckEveryOrderTest.kt:21`, `:33` (memory), iOS `IosCheckOnOpenTest.kt:97`; code `SavedOrders.kt:25`; bug 8 |
| X-16 | Not proven | Proven: `ChangedDataTest.kt:74`, `:97`, `:111`, `:145`, iOS `IosCheckOnOpenTest.kt:73`; bug 8. Missing: the message "Let's check your data" and its buttons; Needs F-94 in `add-home` |

## Tests of tasks.md

| ID | Verdict | Proof |
|---|---|---|
| MT-1 | Pass | `QuoteTest`, `MinimumTest`, `ReadAmountTest`, `AmountTextTest`, `TimeTextTest`. 25%, 50% and 75% belong to F-48 in `add-trading` |
| MT-2 | Pass | `SecondCalculatorTest.kt:21` to `:64` |
| MT-3 | Pass | `OrderFuzzTest.kt:32`, 1,000,000 orders in the long run |
| MT-5 | Pass | `KilledAtEveryStepTest.kt:12`, `:16`, `:20`. The files are copied at each step, a real kill is MT-6 |
| MT-6 | Pass | `KilledWhileTradingTest.kt:39`, 200 kills in the long run |
| MT-7 | Pass | `FailedSaveTest`, `OpenDatabaseTest.kt:188`, iOS full disk `IosDatabaseFilesTest.kt:245` |
| MT-8 | Pass | `OrdersAtOnceTest.kt:18`, `:38`, `:85` |
| MT-10 | Not proven | Proven: a sample of five of the 17 bugs in the design, 16 to 20 below, were all caught. Missing: the other 12 were not repeated here. One of them, the opening price of the popup, needs `add-trading` |
| T-6 | Pass | `OpenDatabaseTest`, `StartFreshTest`, `LostMainFileTest`, `SaveOrderTest` on real files |
| T-3 | Pass | SM-1 only: `DatabaseStateTest.kt:40`. SM-5 to SM-8 belong to later features |

## Planted bugs

Each one in a throwaway copy, then restored. "Failed" is the number of failing tests in the classes that were run. All 21 were caught: 16 of the verifier's own, and five of the design's list for MT-10 (16 to 20).

| No | Bug | Failed | One of them |
|---|---|---|---|
| 1 | Selling in BTC rounds the USD up (F-15) | 12 | `MT-2 random large amounts equal the second calculator` |
| 2 | Overflow limit one too high (F-16) | 4 | `F-16 buying for 1 cent above the largest USD amount is rejected` |
| 3 | BTC below zero not checked in the sum (M-1) | 2 | `F-65 a refused order is saved with its reason and changes nothing` |
| 4 | The minimum is also skipped for a 100% buy (F-11) | 1 | `F-11 buying with a whole balance of 4 dollars 99 is refused` |
| 5 | Places of pasted separators not checked (F-98) | 5 | `F-98 zeros in front of a number with thousands separators are refused` |
| 6 | India with groups of 3 only (F-96) | 9 | `F-98 thousands separators in the right places are read` |
| 7 | Repeated key with another side accepted (F-68) | 1 | `F-68 a saved key with another side, amount or unit is refused and changes nothing` |
| 8 | Replay does not compare BTC (F-45) | 1 | `X-16 any changed balance or order blocks trading and all data is kept` |
| 9 | Empty main file with a full wal file opens (F-27) | 2 | `F-27 a lost main file with trades in the wal file does not open and nothing changes` |
| 10 | The next opening does not move the remaining files (F-35) | 3 | `F-35 the app killed at any move finishes it at the next opening` |
| 11 | `fullfsync` not read back (F-39) | 1 | `F-39 a setting that reads back wrong gives CannotOpen` |
| 12 | More than one writer (F-38) | 4 | `F-17 two equal orders with two keys at once are two orders` |
| 13 | A filled order may have an empty USD balance (F-29) | 1 | `F-29 the database refuses a copy of a saved order that breaks a rule` |
| 14 | Last price due only after more than 5 s (F-25) | 1 | `F-25 the last price is due from 5 s after the last save` |
| 15 | Start fresh in `Ready` opens again (SM-1) | 1 | `SM-1 every event in every state gives the state in the table` |
| 16 | Normal rounding | 7 | `F-14 buying 1 hundredth of a BTC costs the USD of the worked example` |
| 17 | Save without a transaction | 4 | `X-11 a save that reports an error but is in the database counts as filled` |
| 18 | Unknown result saved as not filled | 3 | `F-66 a repeated key after an unknown result brings the new balances` |
| 19 | Key checked outside the transaction | 1 | `F-66 the key is checked in the transaction that saves the order` |
| 20 | Live price asked for before the key | 3 | `F-68 a saved key with another side, amount or unit is refused and changes nothing` |
| 21 | iOS: a connection without `fullfsync` (F-39) | 1 | `F-39 both connections have the safe settings`, on the simulator |

## Attacks that the tests do not cover

Temporary tests in a throwaway copy, chosen to lose, create or double money. None did.

| No | Attack | Result |
|---|---|---|
| P1 | Two ledgers on one file send the same 300 keys at the same moment | 151 rows, 113 filled, no key twice, balances equal the replay, opens again as `Ready` |
| P2 | Start fresh five times while six senders save orders | Six databases hold 326 filled orders: exactly the ones reported as filled, none twice. Each one equals its replay |
| P3 | 300,000 times: buy, then sell back in random parts at the same price | Never more USD back than was paid |
| P4 | The caller is cancelled during 150 saves, then the same key is sent again | 150 rows, balances equal the replay |
| P5 | Prices and amounts of 0, below 0 and the largest and lowest 64-bit numbers, and an empty key | 288 orders, none filled. Balances unchanged, and the database opens |
| P6 | 100% Sell flag with only a part of the balance | Filled for $0.51. See note 1 |
| P7 | Real iOS driver: SQLite refuses the COMMIT itself and keeps the transaction open | `Unknown`. Balances in memory unchanged, and after opening again the order is not there |

## Notes

1. `save` trusts `wholeBalance` and does not compare the amount with the balance (P6). The design defines it that way ("true only for 100%"), and no money is created. So `add-trading` must prove that only the 100% Sell button sets it.
2. F-25 has no place in the `tasks.md` of a later feature. The same is true for the part of F-97 that needs the app to return to the screen.
3. Nothing was found that the spec does not ask for, except the sample row and its screen. The owner accepted those until `add-home`.
4. Not tested: a real iPhone, real power loss, the iOS driver killed during a save (the kills run on JVM), and the 12 other bugs of the MT-10 list.
