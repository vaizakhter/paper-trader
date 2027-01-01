# Tasks

Each numbered group is one small pull request on `part/add-money-and-saved-data/<number>-<name>`. The way of working is in `CLAUDE.md`. Rows such as `LT-1` are the tests listed at the end. If a group needs more than 600 lines of app code, split it by behaviour into 2a and 2b before starting. A separate test writer does the first task of each group (V-2). 

## 1. money-sums

Types for cents, satoshis and price, and every rounding rule.

- [x] 1.1 Write the tests for F-13, F-14, F-15, F-16, F-11, M-3, M-4, M-5, "Worked money examples". Verify: each one fails for the right reason before the code exists.
- [x] 1.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [x] 1.3 Confirm that the worked examples catch every rounding bug listed in the design. Verify: a table of bug against example, with at least one failure for each bug.
- [x] 1.4 Make MT-2 pass. Verify: paste the real output into the pull request.

## 2. amounts-as-text

Reading typed amounts and writing every number, date and time for the phone's region.

- [x] 2.1 Write the tests for F-20, F-96, F-97, F-98, "Region examples". Verify: each one fails for the right reason before the code exists.
- [x] 2.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [x] 2.3 Make MT-1 pass. Verify: paste the real output into the pull request.

## 3. database-and-start

Tables, settings, opening, first balances and start fresh.

- [x] 3.1 Write the tests for B-3, B-8, F-22, F-34, F-39, F-37, F-38, F-27, F-35, F-25, SM-1, "Accepted limits of saved data", X-12. Verify: each one fails for the right reason before the code exists.
- [x] 3.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [x] 3.3 Make T-6 pass. Verify: paste the real output into the pull request.

## 4. orders-in-the-ledger

Saving an order and both balances together, exactly once.

- [x] 4.1 Write the tests for F-17, F-21, F-29, "Fields of a saved order", F-30, F-65, F-66, F-68, F-69, "When the same order arrives twice", M-1, M-2, M-6, M-7, M-8, M-10, X-9, X-15. Verify: each one fails for the right reason before the code exists.
- [x] 4.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [x] 4.3 Make MT-3, MT-5, MT-6, MT-7, MT-8 pass. Verify: paste the real output into the pull request.

## 5. check-on-open

Replaying the ledger at each start.

- [x] 5.1 Write the tests for F-24, F-31, F-45, X-16. Verify: each one fails for the right reason before the code exists.
- [x] 5.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [x] 5.3 Make MT-10, T-3 pass. Verify: paste the real output into the pull request.

## 6. Whole feature

- [x] 6.1 Run the Full gate. Verify: `tools/full.sh` passes on the feature branch.
- [x] 6.2 A verifier in a new session checks every ID. Verify: `proof/add-money-and-saved-data.md` has no Fail, and every Not proven has a reason.

## Workflow follow-up

- Archive this change in the last small pull request, together with the proof.
- Open the pull request to `main` for the owner.

## Tests

"Covers" lists every requirement a test will cover in the end. In this feature, cover those that exist by now.

| ID | Test | How | Covers |
|---|---|---|---|
| MT-2 | Second calculator | Compare every result with a separate, slower calculator using exact fractions. Try every amount from 1 to 2,999 at 64 prices, for buy and sell in both units. | F-13 F-14 F-15 M-3 M-4 |
| MT-1 | Known answers | "Worked money examples", plus: $4.99, $5.00, $5.01; one unit over the balance; 25%, 50%, 75%, 100%; lowest and highest price; overflow; bad input by region; every row in the region table, shown and then read back to the same cents or satoshis | B-3 B-4 B-5 F-10 F-11 F-13 F-14 F-15 F-16 F-20 X-14 M-4 M-5 F-48 F-74 F-75 F-96 F-97 F-98 |
| MT-3 | Order fuzz | At least 1,000,000 random orders per full run and 50,000 on every change, against a real SQLite database. Prices jump up to double or half. Mix in repeated keys, repeated keys with changed details, exact-limit amounts, invalid orders, and failures before, during and after each save, including the save of a not filled order. Check M-1 to M-7 after every order. | F-11 F-16 F-17 F-22 M-1 M-2 M-3 M-4 M-5 M-6 M-7 F-45 F-29 F-31 F-65 F-66 F-68 |
| MT-5 | Stop at every step | End the process before, between and after each database write, then reopen | F-21 X-9 M-2 M-8 |
| MT-6 | Kill at random times | Kill the process during non-stop trading, at least 200 times. Every trade reported as saved must still be there. | F-21 X-9 M-2 M-8 |
| MT-7 | Failed saves | Disk full, locked database, wrong settings, an error on each write, and a failed read after a failed save | F-23 X-10 X-11 M-6 M-8 F-39 F-65 |
| MT-8 | Two orders at once | Send different orders, and the same order, at the same moment from different threads. The same key must give every sender the same result. The result must equal running them one after another. | F-17 M-1 M-2 M-10 F-38 F-66 F-68 F-69 |
| MT-10 | Planted bugs | Add each bug in this feature's design. A test must fail for every one. | M-1 M-2 M-3 M-6 M-7 M-8 M-9 M-10 |

| ID | Test | Proves | Covers |
|---|---|---|---|
| T-6 | Database on a real file: save, reopen, disk error, double order ID | All or nothing | B-8 F-17 F-21 F-22 F-23 F-24 F-25 F-27 X-10 X-11 X-12 X-13 X-15 X-16 F-29 F-30 F-31 F-34 F-35 F-39 F-69 |
| T-3 | State tables: one test per cell in SM-1, SM-5, SM-6, SM-7 and SM-8, each in its own feature, including ignored events | Code matches every table | F-18 X-12 |
