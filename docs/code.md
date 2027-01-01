# Code, versions and lint

For builders and reviewers. Read `CLAUDE.md` first.

## Code rules

The aim is code that is easy to read, easy to change in the places likely to change, and no bigger than it needs to be. Where each part lives is under "Where goes what" in `CLAUDE.md`.

**Parts and what each may know**

| Part | Does | Must not know about |
|---|---|---|
| Money | All sums and rounding. Only numbers in, numbers out | Everything else |
| Live price | Connection, newest price, candle messages | Wallets, orders, database, screens |
| Chart data | Loads and joins candles, ruler sums | Wallets, orders, screens |
| Orders | Checks and runs an order, using Money, the live price and Storage | Binance, chart, screens |
| Storage | Reads and writes SQLite | Binance, screens |
| Screens (Swift) | Show state and send taps | Binance, SQL, money rules |

| ID | Rule | How it is checked |
|---|---|---|
| K-1 | Parts talk only in the directions of the table. | T-15 scans imports |
| K-2 | Make an interface only where two real versions exist: network, clock, random IDs and database saves, because tests and the debug page replace them. Nowhere else. | Review |
| K-3 | Decide first, act second. Every state machine is one function: old state and event in, new state out. It does no network, database or clock work. | T-3 |
| K-4 | Cents, satoshis and prices are three different Kotlin types, so mixing them does not compile. Each sum exists in one place only. | Compiler, review |
| K-5 | States and results are sealed types. A `when` over them has no `else`, so a new state does not compile until every place handles it. | Compiler, T-15 |
| K-6 | An expected failure (offline, too little money, save failed) is a returned result, not an exception. Never catch an error and ignore it. Always pass on coroutine cancellation. | T-15, review |
| K-7 | Every background task belongs to an owner that can stop it. No `GlobalScope`. The clock and dispatcher are passed in, so no test waits for real time. | T-15, LT-9 |
| K-8 | Each limit, colour and text is written once, with a name. No loose `10_000` or `"#2BD9A0"` in the code. | Review |
| K-9 | Share code when the same rule is needed in two places and must change together. If two pieces only look alike, leave them apart. | Review |
| K-10 | Names use the words in the spec: order, trade, fill, quantity. A function does one thing. No comment says what the code does or how it behaves: the names and the tests say that. A comment is only for a problem or a special case that made the code the way it is, such as a bug in iOS, and it names that case. No commented-out code and no TODO. | Review |
| K-11 | No new library, setting or "for later" code without a requirement. | Review |
| K-12 | Check input once, where it enters: Binance messages, typed text and database rows. After that, the types guarantee it is valid, so it is not checked again everywhere. | Review, LT-5 |
| K-13 | Data that is passed around cannot be changed. Only one owner can change a piece of state, and others get a copy. | Review |
| K-14 | No `!!` in Kotlin and no `!` or `try!` in Swift. The compiler's warnings count as errors. | T-15 |

No rule makes code free of bugs. These make bugs harder to write and easier to see, and the checks in `docs/testing.md` catch most of the rest.

**App and versions**

| Item | Value |
|---|---|
| App name | Paper Trader. Debug and Profile builds are called "Paper Trader D" and "Paper Trader P" |
| Repository name | `paper-trader` |
| Bundle ID | `io.github.<owner's GitHub name>.papertrader`, plus `.debug` or `.profile` |
| Icon | `design/icon.png`, 1024 x 1024, for light and dark |
| Kotlin | 2.5.0 |
| Ktor | 3.6.3 |
| SQLDelight | 2.4.1 |
| Coroutines | 1.11.0 |
| Serialization | 1.13.0 |
| SKIE | 0.10.17 |
| ktlint | 1.8.0 |
| Gradle, JDK | 9.8.1 (the newest that Kotlin 2.5.0 supports; 9.9 is not), 17 |
| Xcode | 27.3 |

| ID | Rule | How it is checked |
|---|---|---|
| K-15 | Use exactly these versions. The first pull request must prove that they build together, in a small app that saves one row and shows it in SwiftUI. If any pair does not fit, stop and ask. Do not try other versions. | CI, `tools/full.sh` |
| K-16 | Kotlin turns every amount, price and time into text, using the separators and clock setting that iOS gives it. Swift only shows that text. | MT-1, T-15 |
| K-17 | The Apple team ID stays in a local file that is never committed. The README says how to add your own. | T-15, T-16 |

**Order of features.** Each is one OpenSpec change and one feature branch. A feature starts when those it needs are on `main`.

| # | Feature | Needs |
|---|---|---|
| 1 | `setup-project`: project, CI, three builds, fakes, empty debug page | |
| 2 | `add-money-and-saved-data` | 1 |
| 3 | `add-live-price` | 1 |
| 4 | `add-home` | 2, 3 |
| 5 | `add-bitcoin-screen`: the screen, with a placeholder for the chart | 3, 4 |
| 6 | `add-trading`: ticket, confirm, results, banner | 2, 3, 5 |
| 7 | `add-order-history` | 2, 6 |
| 8 | `add-candle-data`: loading, joining and saving candles | 3 |
| 9 | `add-chart-drawing`: drawing, gestures, and Home's small candles | 4, 5, 8 |
| 10 | `add-full-screen-chart`: full screen, ruler and tools | 9 |
| 11 | `release-check`: every gate, real iPhone, README | All |

Each feature adds its own states and Scenarios to the debug page. Features 2 and 3 can run at the same time. Until feature 9, the Bitcoin screen shows the chart placeholder and Home's card shows no candles.

**Extendable** means that a likely change touches few files. Before each release, check this table against the code by listing the files each change would touch. Do not build any of these changes.

| Likely change | Should touch |
|---|---|
| Add a time tab, such as 5m | The interval list |
| Replace the chart tool | The one chart drawing file |
| Change the $5 minimum or the 10 s limit | One named value |
| Use another exchange for prices | The file with Binance's addresses and messages |
| Add fees | Money, the order record and the two screens that show fees |

Not prepared for on purpose: several coins in the wallet, limit orders, accounts. They need new decisions, and guessing now would only add code.

## Lint and format

| Language | Tool | Settings |
|---|---|---|
| Kotlin | ktlint 1.8.0 | `.editorconfig`, official Kotlin style |
| Swift | `swift format`, included in Xcode 27.3 | `.swift-format` |
| Both compilers | Warnings are errors | Build settings |
| Our own rules | `tools/rules.sh` | The list in T-15 |

- Lines are at most 100 characters. Kotlin uses 4 spaces and Swift uses 2. The tools decide everything else about layout, so never argue about it in a review.
- Run `tools/format.sh` first, then `tools/lint.sh`. A warning fails the build.
- Never turn a rule off, neither in a file nor for one line. If a rule is wrong for a case, stop and ask.
- A pull request that only formats code contains nothing else.
- Kotlin: `val` unless it must change, no wildcard imports, `internal` for everything other parts do not need, and no `Any` or unchecked cast.
- Swift: `struct` for views, `private` unless it is used outside the file, no force unwrap, and no work in `body` beyond layout.
- If ktlint cannot read Kotlin 2.5.0 code, stop and ask. Do not leave it out.
