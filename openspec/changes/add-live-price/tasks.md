# Tasks

Each numbered group is one small pull request on `part/add-live-price/<number>-<name>`. The way of working is in `CLAUDE.md`. Rows such as `LT-1` are the tests listed at the end. If a group needs more than 600 lines of app code, split it by behaviour into 2a and 2b before starting. A separate test writer does the first task of each group (V-2). 

## 1. price-messages

Reading Binance messages and deciding which prices are good.

- [ ] 1.1 Write the tests for 2.8, L-2, L-6, L-7, L-8, L-22. Verify: each one fails for the right reason before the code exists.
- [ ] 1.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 1.3 Record 30 minutes of real Binance messages, including a volatile period if there is one, into `testdata/`. Verify: the file is replayed by LT-6.
- [ ] 1.4 Make LT-5 pass. Verify: paste the real output into the pull request.

## 2. price-states

The state machine, the 10-second rule and the single queue.

- [ ] 2.1 Write the tests for B-2, 2.2, 2.6, 2.5, L-3, L-4, L-5, L-9, L-10, L-11, L-12, L-13. Verify: each one fails for the right reason before the code exists.
- [ ] 2.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 2.3 Make LT-1, LT-2, LT-3, LT-4, LT-6 pass. Verify: paste the real output into the pull request.

## 3. connection

Connecting, retrying, waiting for Binance and the backup host.

- [ ] 3.1 Write the tests for L-1, L-14, L-15, L-16, L-17, L-18, L-19, L-20, L-21, "How failures are counted", X-8. Verify: each one fails for the right reason before the code exists.
- [ ] 3.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 3.3 Make LT-7, LT-8, LT-9 pass. Verify: paste the real output into the pull request. LT-7 runs with 2 million updates on every change, and with 20 million when `LONG_TESTS=true` is set, which the verifier does.

## 4. status-and-speed

Status words and the speed limits.

- [ ] 4.1 Write the tests for 2.3, N-3, N-5, N-6, N-7, N-8, N-12. Verify: each one fails for the right reason before the code exists.
- [ ] 4.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 4.3 Make LT-10 pass. Verify: paste the real output into the pull request.

## 5. Whole feature

- [ ] 5.1 Run the Full gate. Verify: `tools/full.sh` passes on the feature branch.
- [ ] 5.2 A verifier in a new session checks every ID. Verify: `proof/add-live-price.md` has no Fail, and every Not proven has a reason.

## Workflow follow-up

- Archive this change in the last small pull request, together with the proof.
- Open the pull request to `main` for the owner.

## Tests

"Covers" lists every requirement a test will cover in the end. In this feature, cover those that exist by now.

| ID | Test | When | Covers |
|---|---|---|---|
| LT-5 | Broken, cut-off, huge and random messages never crash the app | Every change | L-6 L-22 |
| LT-1 | Every case in 2.5 and every cell in 2.2 | Every change | L-2 L-3 L-4 L-5 L-6 L-7 L-8 L-9 L-10 L-16 L-17 L-18 L-19 L-20 L-21 |
| LT-2 | 20,000 random sequences of 100 events, checking 2.6 | Every change | L-3 L-4 L-5 L-6 L-7 L-9 |
| LT-3 | Plant bugs on purpose. Every one must be caught. | Every change | L-3 L-4 L-5 L-6 L-7 L-9 |
| LT-4 | Price, disconnect and Confirm at the same instant on many threads | Every change | L-11 |
| LT-6 | Replay recorded Binance data at high speed, including a volatile period | Every change | L-7 L-8 L-12 |
| LT-7 | 20 million updates across 10,000 symbols, and a slow screen during 1,000 prices/s: memory stays flat | Every finished feature | L-12 L-13 L-14 L-15 L-22 |
| LT-8 | Fake Binance server: freeze, drop mid-message, slow reply, 403, 418, 429, 451, shutdown, pings, a rejected subscribe | Every finished feature | L-1 L-5 L-15 L-17 L-19 L-20 L-21 |
| LT-9 | Connect and disconnect 1,000 times; open and close the screen 1,000 times: memory returns to its start | Every finished feature | L-1 L-15 L-16 |
| LT-10 | Real Binance check: both hosts and message formats | Before release | L-2 L-21 L-22 |
