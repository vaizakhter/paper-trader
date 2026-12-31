Commit: 8317274c869ef95f894a2886fc64932f9782b3f3

Date: 2026-12-31. Device: iPhone 17e simulator, iOS 27.2. For the iPad rules: iPad Pro 13-inch (M5) simulator, iOS 27.2. Xcode 27.3, JDK 17. No real iPhone.

# Proof of setup-project

**Result: no Fail. 11 Pass, 13 Not proven.**

A row is Not proven when its scenario needs something that a later feature builds, or a device that was not there. Each row says what is proven already and what is needed. These rows block the release, not this feature (V-13). Pictures are in `proof/setup-project/`.

`tools/full.sh --all-builds` on a clean clone of this commit:

```
Release and Profile, iphoneos: 561 settings compared
Release and Profile, iphonesimulator: 554 settings compared
Rules: all passed
Planted breaks: 143 of 143 found
Pull request cases: 64 tried
Fast gate: passed
Profile: built
Release: built
Release app: none of 10 debug names and texts found
Debug: built
Screen tests, dark:  Executed 2 tests, with 0 failures
Screen tests, light: Executed 16 tests, with 0 failures
Full gate with all builds: passed in 7 min 3 s
```

"Own test" means a screen test or script of the verifier, in a throwaway copy. The row says what it does.

## Verdicts

| ID | Verdict | Proof |
|---|---|---|
| B-11 | Pass | `tools/rules.sh`: `Rules: all passed`. Planted `import WebKit`: `B-11: screens are SwiftUI only`. All files in `iosApp/` were read: every screen is SwiftUI |
| B-12 | Pass | README steps on a clean clone: `java -version` says 17, the scheme PaperTrader builds and the app opens on the simulator (`home-debug.png`). Built with `xcodebuild`, not with the Run button, and the Gradle downloads were already there |
| N-17 | Pass | `tools/rules.sh` passes. Planted `import platform.UIKit.UIView`, a Compose import, `NSDecimalNumber`, `String(format:)` and `.formatted(` are found. `shared/` has no UI import, and Swift has no rounding, minimum or balance rule |
| N-19 | Not proven | All three built apps say `MinimumOSVersion 17.0` and `UIDeviceFamily 1, 2` (`iosApp/Config/Base.xcconfig:3-4`). They open on Home on iPhone and iPad with iOS 27.2. Planted: target 17.4, Release alone 18.0, and iPhone only on real devices; `tools/compare-builds.sh` finds all three. Needed: open it on an iOS 17.0 simulator, which this Mac does not have |
| N-20 | Pass | `tools/rules.sh` passes. Planted `#available`, `#unavailable`, `@available` and `systemVersion` are found. The compiler builds all three apps for iOS 17.0 with warnings as errors, so nothing newer is used |
| N-23 | Pass | Three apps side by side: Paper Trader D, Paper Trader P, Paper Trader. Rows in each database, read with sqlite3 after opening Release, Release, Debug, Profile, Release: debug 395, 395, 396, 396, 396; profile 5, 5, 5, 6, 6; release 1, 2, 2, 2, 3. Settings compared: see the output above. Planted: Debug with the ID of Profile, and Profile with unoptimised Kotlin; both found |
| N-24 | Not proven | N-2 and N-9 need Home and the chart. Needed: both numbers on Profile and Release |
| N-16 | Not proven | The source part holds: `tools/rules.sh` passes, a planted `http://` address and key are found, and the code writes no log line. Needed: the scan of a day of logs, when the app has a network and orders |
| App colours and text sizes | Pass | All 24 colour values were compared with the table in the spec by a script: 24 equal (`iosApp/Style/Colours.swift:4-15`). `StyleTests` passes: 13, 15, 16, 22 and 32 pt, margin 20, main button 56, control 44, equal-width digits. Own test: at the normal text size each size is exact; at the smallest it is smaller, at a large one larger. Dark and light: `release-home-dark.png`, `release-home-light.png`. Planted: two colours wrong by 1, sizes 21 and 33, control 43, text that does not follow the user; `StyleTests` finds all |
| B-10 | Not proven | No amount is on any screen yet. `checkNoUSDT` finds no USDT in the 4 screens, and the rule finds it in Swift and Kotlin. Needed: screens with amounts |
| N-13 | Not proven | The database part holds, on Release: a damaged file, a folder in its place, a newer version and a missing table each show "Could not open", and the app stays open (`db-damaged.png`, `db-folder.png`, `db-newer.png`, `db-no-table.png`). Server answers and typed input come later |
| N-14 | Not proven | `ScreenTests` passes on the iPhone and on the 13-inch iPad, each in light and dark, both directions, normal and largest text: 4 screens, 64 cases. In an iPad window of 375 x 486 points, nothing on Home is cut or overlaps with the largest text (`ipad-small-window-largest.png`). Needed: a device of 375 x 667 in both directions, and the later screens |
| N-15 | Not proven | No price and no trade yet. The accessibility audit passes on all 4 screens on iPhone and iPad. Needed: buying $500 with VoiceOver |
| N-21 | Not proven | Content holds: `testN21ContentIsAtMost600WideAndCentred` passes, and on iPad the Debug row is 600 wide and centred in windows of 1,032 and 1,376 points (`ipad-portrait.png`, `ipad-landscape.png`). Planted 601: found. Needed: the chart at full width |
| N-22 | Not proven | One window: the app has no scene list. Pulled by its corner from 1,032 x 1,376 to 375 x 486, the row followed to 335 wide and "Opened: 65" stayed (`ipad-small-window.png`). Needed: a typed amount, an open sheet and the chart |
| F-87 | Pass | `Release app: none of 10 debug names and texts found`. Own search in all files of Release and Profile: `debug.sqlite` 0 and 1, `DebugPage` 0 and 91, `DebugRow` 0 and 68, `ScenarioChoices` 0 and 38, `FakeClock` 0 and 15, `DatabaseChoice` 0 and 159, `debugLabel` 0 and 4. Release shows no Debug row (`release-home-light.png`). Short Swift texts such as "Close debug" cannot be found in Profile either; for those, the missing code is the proof |
| F-88 | Pass | `testF88DebugRowIsLastOnHomeAndOpensTheList` passes. Own test: the sheet closes by swiping down. The row is last on Home, because Order history does not exist yet. System list, sections Screens and Scenarios (`home-debug.png`, `debug-page.png`) |
| F-89 | Pass | All 3 states open in dark and light and "Close debug", bottom left, returns to the list (`example-sample*.png`). An example adds no row: `testF89AnExampleDoesNotOpenTheDatabase`. Planted: the button at the right, found; "Dark" off that does nothing on a dark phone, found by the dark run |
| F-90 | Pass | `iosApp/Debug/DebugScreen.swift` is the one list for the page and the tests. Planted state without an example: `F-90: NewState.Off has no example in the debug page`, and the Fast gate runs that search on every pull request. The Debug row and "Close debug" are not in the test pictures |
| F-91 | Not proven | Database holds: with "Does not open" the app itself reaches "Could not open" (`testF91DatabaseThatDoesNotOpen`, `scenarios-does-not-open.png`). Needed: network, clock and prices, with "offline" |
| F-92 | Not proven | `testF92ScenariosHaveTheirOwnDatabase` passes: the real and the debug file each count their own openings. Own test: both choices of "Database" return to Home while scenarios are on and restart nothing while they are off, and 8 switches in a row work. Planted: scenarios in `sample.db`, and no restart when turning off; both found. Needed: start data and a trade |
| F-93 | Pass | Own test, with scenarios on: the label is on Home with "Opens" and with "Does not open", in landscape, on the debug page and on all 3 examples; after a restart it is gone and the switch is off (`scenarios-opens.png`, `scenarios-does-not-open.png`, `page-scenarios-on.png`, `scenarios-example-*.png`). `testF93...` passes too, but tries only "Opens": see below |
| States listed in Screens | Not proven | The 3 sample states of this feature are there and open. Needed: the states of the later features |
| Choices listed in Scenarios | Not proven | Database has "Opens", which is the default, and "Does not open". Needed: "does not match the history" and the other 5 rows |

## What the pictures show (R-15)

Home has one text in the middle, "Opened: " and a number or "Could not open", and in Debug the row "Debug" at the bottom left. With scenarios on, a small "Debug" is at the top in the middle. The debug page shows Dark, Screens with 3 blue names, Scenarios with "Use scenarios" and "Database". Backgrounds are `#0B0C0E` and `#F2F3F5` at the edges. Nothing is cut, overlapping or missing.

The 6 approved sample pictures differ from new ones by 0.22% to 0.23% below the status bar. All of that is the grey bar at the bottom that iOS draws and sometimes hides, plus one pixel of text. The app's own part is the same. No script compares pictures yet (T-10 comes with `add-home`). It must leave out that bar, or the 0.1% limit of R-18 will fail at random.

The black pixels once seen at the edge of the iPad right after turning are not in this commit's runs: `ScreenTests` passes on iPad in light and dark. Three seconds after turning, all six points at the edge have the right colour. The test now waits for the right edge colour, and still fails if it does not come within 20 s.

## Planted bugs of the verifier

| Planted | Noticed by |
|---|---|
| Row not saved; error not caught; network left open | `PaperTraderTest` |
| Old logic not closed at a restart; scenarios in the real file | `RestartAppTest` |
| No restart when scenarios are turned off; "Close debug" at the right | `DebugPageTests` |
| "Dark" off does nothing on a dark phone | `DebugPageTests` in the dark run |
| Two colours, two text sizes, control height, width 601, text that does not follow the user | `StyleTests` |
| Target 17.4; Release alone 18.0; iPhone only on real devices; Debug with the ID of Profile; unoptimised Kotlin in Profile; Release called "Paper Trader D"; `try!` in Swift | `tools/lint.sh` |
| **No "Debug" label on Home when the database does not open (F-93)** | **Nothing.** `testF93...` passes with this bug |
| **Debug called "Paper Trader", like Release** | **Nothing** |

Both are right in this commit. Only the tests would not see them break.

## What still slips through the searches (T-15)

Each was planted alone, and `tools/rules.sh` still passed. None of them is in the code.

| Rule | Not found |
|---|---|
| Search N-17 | `Text(v, format: .currency(code: "USD"))` and `specifier: "%.2f"`, which round; `Int(v * 100)`; `amount >= 500`; `cents <= balance`. No search looks for minimum and balance rules |
| Search F-13 | `Double` for money in Swift and in `chart/` |
| Search K-5 | `when { State.X == state -> ... else -> ... }`, and `if` instead of `when` |
| Search K-1 | `NSURLSession` in `orders/`; `storage/` using `orders/` or `chart/` |
| Search K-6 | `catch (e: Exception) { Unit }` |
| Search F-34, F-37 | The paths `/Library/Caches/` and `/tmp/` as text; `dispatch_get_main_queue()` |
| Search N-16 | `HTTP://` in capitals, `URLProtocol.HTTP`, `http://` in a `.json` file, a key under another name |
| Search B-10 | `usdt` in small letters in Swift |
| Search B-11 | A storyboard, an Objective-C file, `UILabel()` without an import |
| Search F-90 | A state in an `enum class`, or outside `app/` |
| Search F-87 | Debug code outside `iosApp/Debug` and `fakes/`: the scan of Release does not know its names |

Nothing was found in the app that no requirement asks for.

## Not checked

The rules on GitHub and the written reviews (task 2.4, R-7, R-13); the run on Linux; whether the action commits match their version names; iOS 17; a real iPhone; VoiceOver by hand.
