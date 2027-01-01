# Tests and gates

For builders, test writers, reviewers and verifiers. Read `CLAUDE.md` first.

## Writing tests

**Where and how**

| Kind | Where | Uses |
|---|---|---|
| Logic, sums, states | `shared/src/commonTest` | `kotlin.test`, fake clock and network |
| Long random tests, crash tests | `shared/src/jvmTest` | A real SQLite file |
| Screens and flows | `iosAppUITests` | Apple's XCTest, with the debug page's states |

- Logic tests run without the UI. They use a fake clock, fake socket and fake HTTP, so no test waits for real time. Never use `sleep` or `delay` in a test.
- A test's name says the ID, the case and the result: `` `L-3 price exactly 10 s old blocks trading` ``.
- Each test has three parts: set up, one action, check. It checks one behaviour.
- Test each limit from both sides: 9.999 s and 10 s, $4.99 and $5.00, 49, 50 and 51 rows.
- Every cell of a state table gets a test, including ignored events. Read the table as data, and do not write 100 tests by hand.
- Tests do not share data and run in any order.
- Check results, not calls (V-3). Write where each expected value comes from (V-1).
- No other comments, except for a problem or special case that made the test the way it is (K-10).
- Do not use a mocking library. The fakes in `fakes/` are enough.
- Random tests print their seed. When one fails, rerun with that seed, fix the cause, and keep that case as a permanent test.
- Do not test Apple's or a library's own behaviour, or simple code without a decision in it.

**Before you say a test is good:** see it fail without the code, pass with it, and fail again when you change one sign, one limit or one line.

## Gates

| Gate | Runs | Time budget | Pass rule |
|---|---|---|---|
| Fast | LT-1 to LT-6, CT-1 to CT-6, CT-11, CT-12, MT-1 to MT-5, MT-7, MT-8, T-3, T-6, T-9, T-15, T-17 on JVM | 1 minute | Every change |
| Full, on a local Mac: run by the lead agent, and by the verifier at the end | Fast tests on iOS simulator, plus LT-7 to LT-9, CT-7, CT-8, CT-13, the long MT-3 run, MT-6, MT-9, MT-10, T-8, T-10, T-11, T-18, T-19, T-20, T-21 | Target 10 minutes. Measure it on the first feature. If it takes longer, use more machines and never fewer tests | Every small pull request and every finished feature. The long runs with `LONG_TESTS=true` (LT-7, MT-3, MT-6) only for a finished feature |
| Release | Everything, including LT-10 to LT-12, CT-9, CT-10, T-12, T-13, T-14, T-16 | No limit; the memory run alone takes 30 minutes | Before release |

Coverage: 100% of branches in money, trade and state code; 90% in the rest of the shared code. Coverage shows a line ran, not that it is right, which is why the riskiest code is broken on purpose.
A failing or randomly failing test blocks the gate. It is fixed, never skipped or rerun until green.

## When tests pass but the app is wrong

A passing test proves only what it checks. It can still be wrong in five ways, and each has its own defence.

| Why a wrong app passes | Example | Defence |
|---|---|---|
| The test copies the code's mistake | Expected value was taken from the app's own output | V-1, V-2 |
| The test checks too little | It checks that Buy was called, not that the balance changed | V-3, V-4 |
| Nobody thought of the case | Two orders in the same instant | V-5 |
| The fake is not like the real thing | Real Binance sends a reply the fake never sends | V-6 |
| The rule itself is wrong or unclear | "Live price" means two things to two people | V-7, V-8 |

| ID | Rule |
|---|---|
| V-1 | An expected value comes from the spec, a hand calculation, the second calculator (MT-2) or Binance's official data. Never run the code and copy its answer. Write the source beside it. |
| V-2 | For money, orders, saved data and the live price, a separate agent writes the tests from the spec, without seeing the code. The building agent may add tests but may not change those. If it thinks one is wrong, it writes to `QUESTIONS.md`. |
| V-3 | Check the result the user would care about: the saved rows, the balances and the text on screen. Checking that a function was called is not enough. |
| V-4 | Break the code on purpose, as in step 5 of "Building" in `CLAUDE.md` and the planted bugs in MT-10, LT-3, CT-6, CT-11 and T-17. The builder plants about five bugs per part, where a mistake would hurt the user most, and the reviewer about five others. A bug that no test catches means a test is missing. |
| V-5 | Random tests check rules that must always hold (M-1 to M-11, 2.6, 3.7), so they can find cases nobody listed. |
| V-6 | Run the same checks against the fake server and the real Binance (T-14). If they behave differently, fix the fake first and rerun everything. |
| V-7 | After each finished feature, use the real app and compare it with the spec line by line, including one failure from the debug page's Scenarios. The verifier does this and saves a screenshot for each screen requirement. |
| V-8 | Then the owner tries the feature with no instructions and says what surprised them. A surprise becomes a question, then a rule, then a test. |
| V-9 | In Debug builds, stop the app at once if M-1 or M-2 is broken after an order. In every build, X-16 checks at each opening. |
| V-10 | For each bug found later, first write a test that fails because of it. Then ask which rule above should have caught it, and fix that too. |

V-2 covers only the risky parts. Doing it for every screen would double the work for little gain.
