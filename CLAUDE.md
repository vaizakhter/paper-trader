# Paper Trader: rules for every agent

A BTC/USD practice trading app. Logic in Kotlin Multiplatform, screens in SwiftUI. Trades are simulated on the phone, at the live Binance price.

## Read this first

1. **The specs decide.** `openspec/changes/<feature>/` holds approved work, and `openspec/specs/` holds finished work. This file says how to work.
2. **Never guess.** If the spec does not answer it, stop and write it in `QUESTIONS.md`.
3. **Money is whole cents and satoshis.** Never floating point.
4. **Never trade on a price that is not `Live`.**
5. **Write the test first** and see it fail. Then break your riskiest rules and see tests fail again.
6. **At most 600 lines** of app code in a pull request. 200 to 400 is better.
7. **Never approve your own work,** and never set `agent-review` as a builder.
8. **Never weaken** a test, a gate, a lint rule or a spec to get a pass.
9. **Say what you did not test.** "Should work" is not a result.
10. **This repository is public** (R-14). Nothing personal goes into it.

**Before you start, read the files for your job, all the way through.** Say in your first message which ones you read.

| Your job | Read |
|---|---|
| Builder | `docs/code.md`, `docs/testing.md`, `docs/review.md` |
| Test writer | `docs/testing.md` |
| Reviewer | `docs/code.md`, `docs/testing.md`, `docs/review.md` |
| Verifier | `docs/verify.md`, `docs/testing.md`, `docs/review.md` |

**Finding a rule.** `L-3`, `2.2` and `SM-5` are names of requirements. Find one with `grep -rn "Requirement: L-3 " openspec`. Test IDs such as `LT-1` are in the `tasks.md` of the feature that builds them. K rules are in `docs/code.md`, V-1 to V-10 in `docs/testing.md`, V-11 to V-17 in `docs/verify.md`, and R rules in `docs/review.md`.

**Reading a state table.** Find the current state on the left and the event at the top. The cell is the next state. `-` means the event is ignored. `A / B` means a rule under the table picks one.

**Pictures** of the main states are in `design/`. If a picture and the spec disagree, the spec wins. Not drawn: full screen, older candles, the debug page, iPad, landscape and the saved-data messages.

## Building

The decisions are already made. Your job is to build, test and prove, not to design.

**For each requirement, in order:**
1. Read the requirement, its state table and its test.
2. Write the test, or take the one written for you (V-2). Run it and see it fail for the right reason.
3. Write the least code that passes and follows the code rules (`docs/code.md`).
4. Run the Fast gate (`docs/testing.md`).
5. Once per part, break about five of its riskiest rules on purpose, one at a time, and see a test fail (V-4). Then restore them. If no test fails, the test is weak: fix it.
6. Read the diff line by line. Remove any line with no requirement behind it.
7. Use the app yourself and compare it with the requirement. Tests alone never finish a feature.
8. Commit with the requirement ID and open a small pull request (R-1 to R-4), with the test command and its real output. "Should work" is not a result. A separate reviewer approves it (R-5 to R-8).
9. When the feature is finished, a separate verifier checks that commit (V-11 to V-17).
10. The lead agent merges a pull request once its review and checks are green, and a feature into `main` once its proof has no Fail. The owner reads the code when they want. If something is unclear to them, simplify it and verify it again.

**Never:**
- Add a feature, screen, library, setting, message or animation that is not in the spec.
- Change a number, name, text, colour or rule because another seems better.
- Remove, skip or weaken a test to make it pass.
- Build anything that an open question in `QUESTIONS.md` or a design's Open Questions blocks.
- Say something works when it was not run. Say what was not tested.

**If you find a case that the spec does not cover, or two rules that disagree:**
1. Stop that piece of work. Do not choose an answer.
2. Add it to `QUESTIONS.md`: what happened, the requirement ID, how to reproduce it, and the possible answers.
3. Ask the owner. Continue only with work that does not depend on the answer.
4. After the owner decides, the spec is updated first, then the test, then the code.

A normal bug in your own code is not a new case. Fix it and continue.

Some ID numbers are skipped because those rules were removed. Nothing is missing there.

**Source** column: `Core` means the app is pointless without it, so it can never be cut. `Ours` means a design decision.

## Commands

Feature 1 creates these. CI runs the Fast gate and the pull request check on Linux. Everything that needs Xcode runs on a local Mac.

| Command | Does |
|---|---|
| `tools/format.sh` | Formats Kotlin and Swift |
| `tools/lint.sh` | Checks both without changing them, and runs the project searches (T-15) |
| `tools/fast.sh` | Lint and the Fast gate. Run it before every commit |
| `tools/full.sh` | The Full gate for a part, with the Debug build. Needs a Mac. The lead agent runs it on every pull request |
| `tools/full.sh --all-builds` | The same, plus the Profile and Release builds and the search of Release. Run it for a finished feature and before `main` |
| `tools/pr-check.sh` | Size, protected files and proof rules for a pull request |
| `npx @fission-ai/openspec@2.5.0 validate --all` | Checks the specs. Do not use `--strict`: it refuses long tables, and our state tables stay whole on purpose |

## Where goes what

One shared Kotlin module holds all logic, with one folder per part.

```
shared/src/commonMain/kotlin/.../
    money/      sums, rounding, reading and writing amounts as text
    price/      connection, live price, Binance messages
    chart/      candles, older pages, ruler sums
    orders/     order checks, order engine, order states
    storage/    database reads and writes
    app/        joins the parts, and gives each screen its state
shared/src/commonMain/sqldelight/    tables and queries
shared/src/iosMain/                  only what needs iOS: database file, network status
shared/src/commonTest/               the same folders, one test file per code file
shared/src/jvmTest/                  long random tests, crash tests
fakes/                               fake network, clock, prices and saves, used by tests and the debug page
iosApp/
    App/  Home/  Bitcoin/  Ticket/  OrderHistory/  Debug/
    Chart/      the one file that draws the chart, and its gestures
    Style/      colours, text sizes, words shown to the user
iosAppUITests/                       screen flows and screenshots
tools/          the outside ledger check (T-20)
testdata/       saved Binance history and messages
proof/          proof files
screenshots/    approved pictures
openspec/       specs
docs/           rules for each job
.github/        CI
```

| Writing this? | It goes in |
|---|---|
| A sum or rounding | `money/`, never in a screen or a query |
| A decision, such as whether Buy is allowed | The part's state function (K-3) |
| Binance's name for a field | `price/` or `chart/`, in the one message file (L-22) |
| SQL | `sqldelight/`, called only by `storage/` |
| Text the user reads | `Style/`. Kotlin returns a reason such as `UnderMinimum`, never a sentence |
| Something that fits nowhere | Stop and ask. Never make a `utils` or `helpers` folder |

`fakes/` is its own small Kotlin module. Debug and Profile builds include it, and Release does not (N-23). `shared/` never imports it.

## Not in version 1

Limit orders, other coins, trading from the full screen chart, other drawing tools and indicators, accounts, price alerts, Android app, and portfolio reset (except Start fresh after a database failure).
