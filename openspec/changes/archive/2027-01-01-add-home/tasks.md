# Tasks

Each numbered group is one small pull request on `part/add-home/<number>-<name>`. The way of working is in `CLAUDE.md`. Rows such as `LT-1` are the tests listed at the end. If a group needs more than 600 lines of app code, split it by behaviour into 2a and 2b before starting. 

## 1. home-values

Total, balances, profit and their states, and the messages when saved data cannot be used.

- [x] 1.1 Write the tests for "Home layout", B-7, F-73, F-74, F-75, F-86, "What Home shows in each state", SM-6, F-26, F-82, N-1, F-94, F-95, "Exact words for data problems", F-25, the region change of F-97, and an order row that cannot be read (CannotOpen). From `add-live-price`, as far as the app and Home show them: B-2, L-1, L-13, L-16, X-8, 2.3, and a time source that also runs while the phone sleeps (L-2, L-10). The test of that time source moved to `add-bitcoin-screen`, 2.2. Verify: each one fails for the right reason before the code exists.
- [x] 1.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail. The sample row and the sample screen from setup go, and the app opens the real ledger and the real live price. It saves the last price when `lastPriceIsDue` says so (F-25).
- [x] 1.3 Add the new states and Scenarios to the debug page. Verify: each state opens, and its screenshots are in the pull request.
- [x] 1.4 Make T-10 pass. Verify: paste the real output into the pull request.

## 2. home-accessibility

Text size, VoiceOver, contrast and button size.

- [x] 2.1 Write the tests for F-77, F-78, F-79, F-80, F-81. Verify: each one fails for the right reason before the code exists.
- [x] 2.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [x] 2.3 Make T-21 pass. Verify: paste the real output into the pull request.

## 3. Whole feature

- [x] 3.1 Run the Full gate. Verify: `tools/full.sh` passes on the feature branch.
- [x] 3.2 A verifier in a new session checks every ID. Verify: `proof/add-home.md` has no Fail, and every Not proven has a reason.

## Workflow follow-up

- Archive this change in the last small pull request, together with the proof.
- Open the pull request to `main` for the owner.

## Tests

"Covers" lists every requirement a test will cover in the end. In this feature, cover those that exist by now.

| ID | Test | Proves | Covers |
|---|---|---|---|
| T-10 | Screenshots, as listed in R-19, compared with the approved ones | Every state looks as approved (R-15 to R-18) | B-10 F-12 F-26 N-14 X-10 X-12 F-32 F-46 F-49 F-51 F-52 F-54 F-56 F-58 F-62 F-64 F-70 F-72 F-73 F-75 C-38 C-39 F-77 F-78 F-79 F-84 F-86 F-94 F-95 F-96 N-21 |
| T-21 | Apple's built-in accessibility audit, on every state in every setup of the matrix. It needs no pictures. | No cut text, too small buttons or weak contrast, also on the setups that have no picture | N-14 N-15 F-54 F-77 F-78 F-81 |
