# Tasks

Each numbered group is one small pull request on `part/add-bitcoin-screen/<number>-<name>`. The way of working is in `CLAUDE.md`. Rows such as `LT-1` are the tests listed at the end. If a group needs more than 600 lines of app code, split it by behaviour into 2a and 2b before starting. 

## 1. bitcoin-screen

The screen around the chart, with a placeholder for the chart itself.

- [ ] 1.1 Write the tests for 3.3, C-2, C-24, C-39, F-83, F-85. Verify: each one fails for the right reason before the code exists.
- [ ] 1.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 1.3 Add the new states and Scenarios to the debug page. Verify: each state opens, and its screenshots are in the pull request.

## 2. home-tests

Tests that the final check of Home missed. Only tests, no change to the app.

- [ ] 2.1 A test fails when the app stops asking iOS for time to save (X-8), when it does not read the region again on return (F-97), and when VoiceOver does not get the title and line of a data problem at once. Verify: plant each bug and see its test fail.
- [ ] 2.2 A test of the time source that also runs while the phone sleeps (L-2, L-10). Verify: a time source that stops during sleep makes it fail.
- [ ] 2.3 `ScreenTests` also passes on a 13-inch iPad, where the data message fits. `DebugPageTests` compares the saved rows or an account without bitcoin, and not a total that follows the price. Verify: both pass, the second also with bitcoin in the real data.
- [ ] 2.4 `ScreenTests` starts the real Home with its own new data. Until now it used what the last test left on the simulator: data in a newer format made Home show "Couldn't open your data", and its cut-off Debug button failed the contrast check. Verify: the test passes with data of a newer format on the simulator.
- [ ] 2.5 A test fails when `PaperTrader` gives the chart area another status than the live price has (C-39). Verify: always pass `Live` and see it fail.

## 3. Whole feature

- [ ] 3.1 Run the Full gate. Verify: `tools/full.sh` passes on the feature branch.
- [ ] 3.2 A verifier in a new session checks every ID. Verify: `proof/add-bitcoin-screen.md` has no Fail, and every Not proven has a reason.

## Workflow follow-up

- Archive this change in the last small pull request, together with the proof.
- Open the pull request to `main` for the owner.
