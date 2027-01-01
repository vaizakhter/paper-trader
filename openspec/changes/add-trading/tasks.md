# Tasks

Each numbered group is one small pull request on `part/add-trading/<number>-<name>`. The way of working is in `CLAUDE.md`. Rows such as `LT-1` are the tests listed at the end. If a group needs more than 600 lines of app code, split it by behaviour into 2a and 2b before starting. A separate test writer does the first task of each group (V-2). 

## 1. ticket

The order ticket: amounts, units, percentages and when the button works.

Three pull requests: 1a is `orders/Ticket.kt`, without a screen: F-10, F-47, F-48, F-50, `wholeBalance`, and F-97 with an amount typed. 1b is the state of the ticket and what 3.1a says about connecting the engine, 1c is the sheet on the Bitcoin screen.

- [ ] 1.1 Write the tests for "Order ticket layout", F-10, F-12, F-46, F-47, F-48, F-49, F-50, F-51, F-52, F-54, X-14, F-97 with an amount typed, and that only the 100% Sell button sets `wholeBalance`. Verify: each one fails for the right reason before the code exists.
- [ ] 1.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 1.3 Add the new states and Scenarios to the debug page. Verify: each state opens, and its screenshots are in the pull request.

## 2. order-states

The order state machine and the engine.

- [ ] 2.1 Write the tests for SM-5, B-4, B-5, B-6, F-18, F-59, F-60, F-61, F-67, F-23, F-76, M-9, X-10, X-11, X-13, N-2, V-9 (Debug builds stop if M-1 or M-2 is broken after an order), a cancelled `save`, which may have traded, and from `add-live-price` L-11, N-8 (taps while many prices arrive) and the two Confirm rows of 2.3. Verify: each one fails for the right reason before the code exists.
- [ ] 2.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 2.3 Make MT-4, T-9 pass. Verify: paste the real output into the pull request.

## 3. confirm-result-and-banner

Confirm, receipt, failures with their exact words, and the banner when the sheet is closed.

Three pull requests: 3a is the order steps in `app/` with 3.1a, without a screen. 3b is Confirm order, the receipt and the failures in the sheet. 3c is the banner. Only 3a can trade wrongly, so only 3a has a separate test writer.

- [ ] 3.1 Write the tests for F-28, F-19, F-53, F-55, F-56, F-57, F-58, "Words for every order state", "Motion", F-62, F-63, "Banner words and times". Verify: each one fails for the right reason before the code exists.
- [ ] 3.1a From the review of group 2. Verify: a test for each.
  - `checkSaved()` says whether the look-up worked, also when the order was closed meanwhile. A cancelled look-up is never an answer. When it fails, the app sends `ReadFailed` to SM-1, so that the next Check now opens the database again.
  - The app connects the engine: its scope, real random keys, the ledger and live price, `ReadFailed` and `Retry`, and V-9 only in Debug builds.
  - After `Unknown`, no new order until the database is open again. `checkSaved()` never runs after Start fresh, and the database is not opened again while an order is saved.
  - The test for X-13 with real threads also races Cancel and `PriceStale`.
- [ ] 3.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 3.3 Add the new states and Scenarios to the debug page. Verify: each state opens, and its screenshots are in the pull request.
- [ ] 3.4 Make MT-9, T-11, T-12, T-20 pass. Verify: paste the real output into the pull request.

## 4. Whole feature

- [ ] 4.1 Run the Full gate. Verify: `tools/full.sh` passes on the feature branch.
- [ ] 4.2 A verifier in a new session checks every ID. Verify: `proof/add-trading.md` has no Fail, and every Not proven has a reason.

## Workflow follow-up

- Archive this change in the last small pull request, together with the proof.
- Open the pull request to `main` for the owner.

## Tests

"Covers" lists every requirement a test will cover in the end. In this feature, cover those that exist by now.

| ID | Test | How | Covers |
|---|---|---|---|
| MT-4 | State fuzz | Random price moves, dropped connection, background, double tap, cancel, Confirm and Hide, with the engine taking 0 to 5 s, failing or giving an unknown result, in any order, against SM-5 | F-17 F-18 F-28 X-13 M-6 M-7 M-9 F-51 F-52 F-56 F-59 F-60 F-61 F-62 F-67 |
| MT-9 | Screen against database | After each UI flow, compare the receipt, history and balances on screen with the database | F-19 F-23 M-11 F-73 F-76 |

| ID | Test | Proves | Covers |
|---|---|---|---|
| T-9 | Trade while HTTP and socket sends are set to fail the test | Trade makes no request | B-6 L-2 |
| T-11 | UI flows: a database that will not open, then Try again, Cancel and Start fresh; first open, buy, sell, 100%, reject, background, restart | Buttons are wired to the logic | B-1 B-3 B-4 B-5 B-7 B-8 B-9 F-10 F-12 F-19 F-26 X-8 X-13 X-14 F-31 F-32 F-47 F-48 F-50 F-53 F-57 F-61 F-62 F-63 F-64 F-70 F-73 F-80 F-81 F-82 F-83 F-85 N-19 F-94 F-95 N-22 |
| T-12 | VoiceOver audit and one manual VoiceOver trade | Usable without sight or colour | N-15 F-55 |
| T-20 | Outside check: a separate script, sharing no code with the app, reads the app's saved database after T-11, MT-6 and the 30-minute run. It recalculates every order and both balances from the ledger. | The app did not only agree with itself | M-1 M-2 M-3 M-4 |
