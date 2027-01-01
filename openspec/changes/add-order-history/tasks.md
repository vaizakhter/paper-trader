# Tasks

Each numbered group is one small pull request on `part/add-order-history/<number>-<name>`. The way of working is in `CLAUDE.md`. Rows such as `LT-1` are the tests listed at the end. If a group needs more than 600 lines of app code, split it by behaviour into 2a and 2b before starting. 

## 1. order-history

Reading the ledger page by page, and the screen with cards, days, filters and details.

Two pull requests: 1a is the logic in Kotlin, without a screen: F-33, F-40, F-41, F-43, F-44, F-70, F-71, SM-7, N-11, B-9, the order of F-42, the headings of F-72, M-11 for what is read, and T-17. 1b is the screen, and connects it to the app. It comes after `add-trading`.

- [ ] 1.1 Write the tests for F-33, F-40, F-41, F-42, F-43, F-44, F-70, F-71, SM-7, N-11, B-9, F-32, F-64, F-72, "Order history layout and details", M-11. Verify: each one fails for the right reason before the code exists.
- [ ] 1.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 1.3 Add the new states and Scenarios to the debug page. Verify: each state opens, and its screenshots are in the pull request.
- [ ] 1.4 Make T-17, T-18 pass. Verify: paste the real output into the pull request.

## 2. Whole feature

- [ ] 2.1 Run the Full gate. Verify: `tools/full.sh` passes on the feature branch.
- [ ] 2.2 A verifier in a new session checks every ID. Verify: `proof/add-order-history.md` has no Fail, and every Not proven has a reason.

## Workflow follow-up

- Archive this change in the last small pull request, together with the proof.
- Open the pull request to `main` for the owner.

## Tests

"Covers" lists every requirement a test will cover in the end. In this feature, cover those that exist by now.

| ID | Test | Proves | Covers |
|---|---|---|---|
| T-17 | Paging fuzz: random new orders, filter changes, page loads, failures, late replies and resets, starting with 0, 1, 49, 50, 51, 100, 101 and random numbers of trades. Plant six bugs: `OFFSET`, two loads at once, a late reply accepted, a wrong end, old rows kept after a filter change, and a new order added without checking the filter. | After every event, the rows shown equal the ledger from the newest trade down to the last row, with none missing or repeated | F-33 F-40 F-41 F-42 F-43 F-44 F-70 F-71 |
| T-18 | Scroll the history in the simulator while trades are added, with 101 trades | The rows on screen do not move, and every trade can be reached | F-41 F-42 |
