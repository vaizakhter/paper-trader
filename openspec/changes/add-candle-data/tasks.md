# Tasks

Each numbered group is one small pull request on `part/add-candle-data/<number>-<name>`. The way of working is in `CLAUDE.md`. Rows such as `LT-1` are the tests listed at the end. If a group needs more than 600 lines of app code, split it by behaviour into 2a and 2b before starting. 

## 1. candle-loading

Fetching, saving and checking candles, and the chart states.

- [ ] 1.1 Write the tests for B-1, C-1, C-3, C-4, C-12, C-13, C-14, C-15, 3.2, 3.6, 3.9, N-4, and from `add-live-price` the candle parts of 2.5, 2.8, L-14, L-20, LT-1 and "How failures are counted". Verify: each one fails for the right reason before the code exists.
- [ ] 1.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 1.3 Make CT-1, T-8, T-14 pass. Verify: paste the real output into the pull request.

## 2. live-candles

Joining live candles to loaded ones.

- [ ] 2.1 Write the tests for C-5, C-6, C-7, C-8, C-9, C-10, C-11, C-36, 3.7. Verify: each one fails for the right reason before the code exists.
- [ ] 2.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 2.3 Make CT-2, CT-3, CT-6 pass. Verify: paste the real output into the pull request.

## 3. older-candles

Loading older pages.

- [ ] 3.1 Write the tests for SM-8, C-41, C-42, C-43. Verify: each one fails for the right reason before the code exists.
- [ ] 3.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.

## 4. Whole feature

- [ ] 4.1 Run the Full gate. Verify: `tools/full.sh` passes on the feature branch.
- [ ] 4.2 A verifier in a new session checks every ID. Verify: `proof/add-candle-data.md` has no Fail, and every Not proven has a reason.

## Workflow follow-up

- Archive this change in the last small pull request, together with the proof.
- Open the pull request to `main` for the owner.

## Tests

"Covers" lists every requirement a test will cover in the end. In this feature, cover those that exist by now.

| ID | Test | When | Covers |
|---|---|---|---|
| CT-1 | One test for every cell in 3.2 and every row in 3.6 | Every change | C-1 C-3 C-4 C-13 C-14 C-15 F-84 |
| CT-2 | History replay: real past data pushed as live updates, with random drops, delays, late messages and failed fetches. Compare with Binance's official candles. | Every change | C-6 C-7 C-8 C-9 C-10 C-11 |
| CT-3 | Fuzz replies, live messages and fast interval changes | Every change | C-5 C-12 C-13 C-14 |
| CT-6 | Plant bugs on purpose: no gap check, unfinished candle accepted, older update wins, held updates lost, late reply shown. Every one must be caught. | Every change | C-6 C-8 C-9 C-11 C-12 |

| ID | Test | Proves | Covers |
|---|---|---|---|
| T-8 | Local fake Binance for candles and the live price together, with the faults in LT-8 | Recovery works from end to end | B-1 B-2 C-9 N-4 N-5 N-6 N-7 N-8 N-13 |
| T-14 | Real Binance check: the same checks as against the fake server, on both hosts, for REST and socket formats, changing interval and price step | Our recorded data still matches reality | B-1 B-2 |
