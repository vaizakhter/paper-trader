Commit: d873b330f3ce3c399d91c99b4ebc0c91949f41d3

Date: 2027-01-01. Device: iPhone 17e simulator, iOS 27.2. iPad Pro 13-inch (M5) simulator, iOS 27.2. Xcode 27.3, JDK 17. No real iPhone.

# Proof of add-home

**Result: no Fail. 17 Pass, 21 Not proven, of 38 requirements. T-10 and T-21 Pass. One question for the owner. Three of 15 planted bugs were not found by any test that was run.**

Not proven rows say what is proven already and what is missing. They block the release (V-13).

All runs on a fresh clone of this commit. Every test named below ran and passed in them. `:27` means line 27 of the file named before it. W1 to W9 are walks through the real app, P1 to P7 are attacks, both listed below.

`tools/full.sh "iPhone 17e" --all-builds`, its last lines:

```
Rules: all passed
Planted breaks: 143 of 143 found
Pull request cases: 64 tried
Fast gate: passed
Profile: built
Release: built
Release app: none of 27 debug names and texts found
Debug: built
Screen tests, dark:	 Executed 2 tests, with 0 failures (0 unexpected) in 140.930 (140.940) seconds
Screen tests, light:	 Executed 30 tests, with 0 failures (0 unexpected) in 412.394 (412.430) seconds
Full gate with all builds: passed in 13 min 26 s
```

In it, 443 tests of `shared` and 84 of `fakes` ran on the JVM, with 0 failures and 2 skipped (the two calls of the real Binance), and 284 and 84 on the iOS simulator, with 0 failures. "App animations complete notification not received" was in neither log of the screen tests.

## Requirements of home

| ID | Verdict | Proof |
|---|---|---|
| Home layout | Not proven | Proven: the order, one line per balance, the largest text, no Buy, Sell or tab bar `HomeTests.swift:5`, "Connecting" with an empty price line of the same height `home-no-price-yet-dark.png`, it scrolls only when needed `ScreenTests.swift:14`. Missing: the card as a button with its candles and ">", and the Order history row. Design decision 3 leaves them to the features they open |
| B-7 | Pass | `HomeTest.kt:129`: 950,000 + floor(998,003 x 5,107,505 / 100,000,000) = $10,009.73; W2, P2; code `HomeText.kt:27`; bug 2 |
| F-73 | Pass | `HomeTest.kt:97`, `:228`; first start on an empty simulator in W1; code `HomeText.kt:27`; picture `home-new-user-dark.png` |
| F-74 | Pass | `HomeTest.kt:164`; W2 with real prices; P2; bug 2 |
| F-75 | Pass | `HomeTest.kt:129`, `:151`, colours `HomeTests.swift:28`; pictures `home-in-profit-dark.png`, `home-at-a-loss-light.png`; W3 |
| F-86 | Pass | `HomeWordsTests.swift:5`, `HomeTests.swift:5`, all texts of every state `ScreenTests.swift:14`: the title is the only label that says so |
| What Home shows in each state | Not proven | Proven: `HomeTest.kt:97`, `:117`, `:186`, `:228`, no amount while loading `HomeTests.swift:54`, bars pulse `:114`, the card does not jump and nothing is cut `ScreenTests.swift:14`; pictures of `home-opening`, `home-price-not-live`, `home-no-price-yet`; totals up to $10 million in W7. Missing: an answer to question 1, about "Numbers shrink to fit one line" and very large totals |
| SM-6 | Pass | `PortfolioStateTest.kt:27`, `:37`: every cell; code `PortfolioState.kt:21`; bug 1, P2 |
| F-26 | Pass | `HomeTest.kt:186`, `:208`, `HomeDataProblemsTest.kt:88`, `:110`; W2 before the first price; bugs 1, 6. The network of the simulator was not cut, the tests use a fake one |
| F-82 | Not proven | Proven: Home with the saved balances shows before any price, W2, and offline `HomeTest.kt:186`. Missing: closing the app on another screen, because there is none yet |
| N-1 | Not proven | Needed: the Release build on a real iPhone, 20 times (T-13). Measured on the simulator with the Release app, from a video of 20 cold starts: balances visible 0.33 to 0.40 s after the screen begins to change |
| F-94 | Not proven | Proven: the message, no amount, and the price still live `HomeTest.kt:242`, `HomeTests.swift:54`, W4. Missing: Buy and Sell that are off, and the Order history row |
| F-95 | Pass | `HomeTest.kt:286`, `:304`, `:320`, `HomeDataProblemsTest.kt:54`, `:82`, `:85`, `HomeTests.swift:66`, `:89`; real files and rows in W4 and W5; P3 to P5; bugs 4, 7, 12 |
| Exact words for data problems | Not proven | Proven: every word, button and the number per region `HomeWordsTests.swift:14`, `HomeTextTest.kt:10`, `HomeTest.kt:402`, colours and style `home-data-cannot-be-opened-dark.png`, `home-data-does-not-match-light.png`, `home-start-fresh-question-dark.png`; W4, W5; bugs 3, 11. Missing: that VoiceOver reads the title and line as soon as they appear. No test notices when the announcement is gone (bug 15). It needs VoiceOver on a real iPhone |
| F-77 | Not proven | Proven for Home: sizes, growing and shrinking, and contrast of every colour pair (`StyleTests`), the accessibility audit on every state `ScreenTests.swift:14`. Missing: the Bitcoin screen and the chart labels on a chart |
| F-78 | Not proven | Proven for Home: two lines, scrolling, nothing cut `ScreenTests.swift:14`, `home-in-profit-largest-text-light.png`, W7, W8; a label stops at 1.5 times (`StyleTests`). Missing: the chart labels on a chart |
| F-79 | Not proven | Proven: arrows and status words, `ScreenTests.swift:14`, `price-status-live-and-falling-dark.png`. Missing: the candles |
| F-80 | Not proven | Proven: the words and the order of all that exists, in every state `ScreenTests.swift:14`, `HomeStateTest.kt:12`, `:25`; W1, W3. Missing: "button" on the card, Order history, the Bitcoin screen, and hearing it on a real iPhone |
| F-81 | Not proven | Proven: both buttons of the message and the Debug row, also where they have no letters `ScreenTests.swift:14`, `HomeTests.swift:66`. Missing: both cards as controls, and the time tabs |

## Requirements of other features that this one shows

| ID | Verdict | Proof |
|---|---|---|
| F-25 | Pass | `HomeTest.kt:333`, `:359`, `LastPriceIsDueTest.kt:12`, `:19`, with each trade `SaveOrderTest.kt:45`, real file `LeavingTheAppTest.kt:48`, `HomeTests.swift:102`; rows in W1; bug 5 |
| F-96 | Not proven | Proven: the phone's separators, groups, clock and zone `PhoneRegionTest.kt:24` to `:89`; W3; bugs 8, 9. Missing: chart labels and banners |
| F-97 | Not proven | Proven: new text, same value `HomeTest.kt:380`; changed in the Settings app while the app was away, and shown on return, W9. Missing: an amount that is being typed |
| SM-1 | Pass | `DatabaseStateTest.kt:40`: every cell; `HomeDataProblemsTest.kt:69`; bug 7. Nothing sends `ReadFailed` yet, because nothing is traded |
| X-12 | Pass | `HomeTest.kt:242`, `:268` (an order row that cannot be read), `HomeInBackgroundTest.kt:118`, `:121`; W4, W6: file and rows kept |
| X-16 | Pass | `HomeTest.kt:256`, `RestartAppTest.kt:93`; W5; bug 3 |
| B-2 | Pass | The price of Binance follows on Home, W2; `LivePriceTest.kt:77` |
| L-1 | Not proven | Proven: the app makes one `LivePrice`, `CreatePaperTrader.kt`; leaving and returning never leaves two sockets `HomeInBackgroundTest.kt:93`. Missing: the Bitcoin screen beside Home |
| L-2 | Pass | After a start the saved price shows quiet and never as Live, W2, P2, P6; `LivePriceTest.kt:65` |
| L-10 | Pass | `PriceRulesTest.kt:142`; the app gives `LivePrice` a clock that the user cannot change, `JoinParts.kt:21`; P1 |
| L-2, L-10 while the phone sleeps | Not proven | Proven: the clock under `TimeSource.Monotonic` counts sleep, P1. Missing: a test in the repository (note 1), and a real iPhone that sleeps |
| L-13 | Not proven | Proven: Home gets its price from the slowed `shown`, `LivePriceTest.kt:199`, `HomeTest.kt:164`; the retry time does not move `HomeTest.kt:415`. Missing: a trade with the newest price |
| L-16 | Pass | `HomeInBackgroundTest.kt:49`, `HomeTests.swift:102`, no trading price until a new one `LivePriceTest.kt:167`; W1: "Reconnecting" on return, then "Live"; P6; bug 5 |
| X-8 | Pass | `HomeInBackgroundTest.kt:49`, `:64`, `:78`, `:93`, `LeavingTheAppTest.kt:48`, `HomeTests.swift:102`; rows in W1; bug 5. No test notices when the app stops asking iOS for time (bug 10, note 3) |
| 2.3 | Not proven | Proven: the words beside the price on Home, for all six statuses `ScreenTests.swift:14`, `PriceStatusTextTests.swift:6`, the retry time `RetryTimeTest.kt:15` to `:27`. Missing: the full messages on a screen and the two Confirm rows |
| B-10 | Not proven | Proven: `checkNoUSDT` in every state and on the real app `ScreenTests.swift:14`. Missing: the later screens |
| N-14 | Not proven | Proven: iPhone 17e, both directions, light and dark, largest text `ScreenTests.swift:14`. iPad Pro 13-inch, the same, W10. Missing: 375 x 667 points, and the later screens |
| N-15 | Not proven | Proven: the audit and the spoken words on Home. Missing: a trade with VoiceOver |
| N-21 | Not proven | Proven: `StyleTests`, W7 in landscape. On iPad the content is 600 wide and centred, W10. Missing: the chart at full width |

## Tests of tasks.md

| ID | Verdict | Proof |
|---|---|---|
| T-10 | Pass | 32 pictures of the 13 states on iPhone 17e compared in the run above. I read the pictures of the states of Home in dark, and six in light and largest text, line by line against the spec. Other devices and later states follow with their features |
| T-21 | Pass | `performAccessibilityAudit` on every state, in light and dark, both directions and the largest text, in the run above. Also on the iPad, W10 |

## The app in use

Small XCUITests in a throwaway copy, on the real app with the real price of Binance. Rows are read from the database file: dollars in cents, bitcoin in satoshis, last price, its time.

| No | Steps | Result |
|---|---|---|
| W1 | First start on a phone without the app, leave, return after 20 s, restart | $10,000.00, $10,000.00 and 0.00000000 BTC. After leaving: `wallet 1000000, 0, 4957345, 1798811300996`, no orders. On return "Reconnecting" with the last price, then "Live" |
| W2 | An order of $500.00 at $50,100.00 in the file, then a start | At once "$10,009.73", "as of 6:32 PM". After "Live", 60 readings with 21 different prices: 0 wrong totals |
| W3 | Regions India, Germany, Egypt and Switzerland | `$9.994,73`, `▼ $5,27 since start` and `0,00998003 BTC` in Germany. Digits are 0 to 9 in all |
| W4 | The file is replaced by a text. Try again, Start fresh, Cancel, then the good file and Try again | "Couldn’t open your data", no amount, price "Live". After Cancel the file has the same bytes and there is no `old-data`. Then 0.00998003 BTC is back |
| W5 | One cent more in the wallet. Try again, then Start fresh for real, then a restart | "Let’s check your data" twice, then a new user, also after the restart. New file: `1000000, 0` and no orders. `old-data/2027-01-01T13-49-45Z/` has the main, `-wal` and `-shm` files with `950001, 998003` and the order |
| W6 | An order row with the side `hold` | "Couldn’t open your data". Both rows are still in the file |
| W7 | Totals of $110 thousand, $1.1 million, $11 million, $110 million and $494 million, normal and largest text, upright and turned | The total shrinks and is never cut. See question 1 for the last two |
| W8 | The message and the question with the largest text, turned | The page and the question scroll, and all buttons can be tapped |
| W9 | Number Format changed in the Settings app while the app was away | `$9.500,00` and `0,00998003 BTC` on return, and back again |
| W10 | `ScreenTests` on the iPad Pro 13-inch, light and dark | Nothing cut, audit clean. One check fails, see note 2 |

The Scenarios of the debug page ran in the tests `DebugPageTests.swift:72`, `:100` and `HomeTests.swift:66`, `:89`.

## Attacks that the tests do not cover

| No | Attack | Result |
|---|---|---|
| P1 | The clock that `TimeSource.Monotonic` reads (`steady_clock` of iOS), against the two clocks of the system, on a Mac that had slept | It equals the clock that counts sleep, and is 69 hours ahead of the one that does not |
| P2 | 60 random runs of 200 steps: prices from $0.01 to $200,000, waits, no network, background, 429, compared with a second sum after every step | Total always right. "Live" never with a price older than 10.3 s (10 s, and the screen may be 0.25 s late). Quiet with "as of" exactly when not "Live" (1,928 steps were live) |
| P3 | Start fresh without a network, after a live price | New user, no "as of", and the last price is saved in the new file |
| P4 | Leaving and returning twice in the same instant as the opening, then Start fresh and Try again on good data | Nothing lost or moved |
| P5 | Two taps on Start fresh and one on Try again at once | The old files move once |
| P6 | A minute away, then connected without a price for 5 s | Never "Live", and the total stays quiet |

## Planted bugs

Each one in a throwaway copy, then restored.

| No | Bug | Found by |
|---|---|---|
| 1 | An old price counts as fresh in the total | `F-26 the time of the value is when the last good price arrived`, and 1 more |
| 2 | The total is a cent too high | `B-7 F-74 F-75 a profit is the total rounded down and the rise since start`, and 5 more |
| 3 | X-16 gives the message of X-12 | `X-16 balances that do not match the history give the problem` |
| 4 | Try again does Start fresh | `F-95 F-35 Try again keeps the balances and moves no file` |
| 5 | No save on leaving | `X-8 F-25 the last price is saved first, and then the app disconnects`, and 3 more |
| 6 | "as of" uses the saved time before the newest | `F-26 as of is the time of the newest price, also one that was not saved` |
| 7 | Start fresh also works on good data | `F-95 Start fresh does nothing while the data is fine` |
| 8 | India has groups of 3 only | `F-96 amounts use the separators and groups of the region`, and 1 more |
| 9 | Every time uses the offset of today | `F-96 a time uses the offset of its own day` |
| 10 | The app does not ask iOS for time to save (`JoinParts.kt:28`) | **Not found**, by the iOS tests of `app` or by `HomeTests` |
| 11 | The screen shows the title of X-12 for X-16 | `testF95StartFreshAsksFirstAndCancelChangesNothing` |
| 12 | Cancel also starts fresh | The same test |
| 13 | The old price is in the normal colour while "Waiting" | `ScreenTests`, 0.15% of the picture differs |
| 14 | The region is not read again on return (`RunningApp.swift:28`) | **Not found**, by `HomeTests` or `DebugPageTests`. The two notices of iOS still run then |
| 15 | VoiceOver does not get the title and line of the message (`DataProblemView.swift:40`) | **Not found**, by `HomeTests` or `ScreenTests` |

## Question for the owner

1. "Numbers shrink to fit one line and are never cut" names no largest amount. With the largest text on iPhone 17e, a profit above about $100 million breaks inside the number: "$109,495,227.1" and "6 since start" on the next line. And when BTC x price is above about $922 million, the sum does not fit in 64 bits, and Home shows gray bars for ever although the price is live (`HomeText.kt:59`). Nobody gets there from $10,000 at real prices. To repeat: one order in the file of $9,999.00 at $4.50 (2,222 BTC), or at $0.02 (499,950 BTC). Is that allowed, or must it be fixed?

## Notes

1. `tasks.md` 1.1 asks for a test of a time source that also runs while the phone sleeps. There is none in the repository. No test looks at `JoinParts.kt:21`. P1 shows that the one in use is right.
2. `ScreenTests` fails on the 13-inch iPad at `ScreenTests.swift:191` only. It expects that the message does not fit with the largest text, and on that iPad it does. The app is right, the test is for an iPhone. The Full gate does not run it on an iPad.
3. X-8: the 5 s that the app asks of iOS were not tried with a slow save on a real iPhone.
4. Nothing was found that the spec does not ask for.
5. `DebugPageTests.swift:97` compares the real total before and after the scenarios. With bitcoin in the real data it follows the price, and the test failed once that way, on rows that I had put there. It can fail again when trading exists.
6. Not tested: a real iPhone, VoiceOver itself, a real loss of the network, a phone that sleeps, a screen of 375 x 667 points.

