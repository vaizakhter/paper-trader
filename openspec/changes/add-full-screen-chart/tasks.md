# Tasks

Each numbered group is one small pull request on `part/add-full-screen-chart/<number>-<name>`. The way of working is in `CLAUDE.md`. Rows such as `LT-1` are the tests listed at the end. If a group needs more than 600 lines of app code, split it by behaviour into 2a and 2b before starting. 

**BLOCKED until `add-chart-drawing` is on `main`.**

## 1. full-screen

Opening and closing full screen.

- [ ] 1.1 Write the tests for 3.12, C-45, C-46. Verify: each one fails for the right reason before the code exists.
- [ ] 1.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 1.3 Add the new states and Scenarios to the debug page. Verify: each state opens, and its screenshots are in the pull request.

## 2. ruler

Measuring between two points.

- [ ] 2.1 Write the tests for C-47, C-48, C-49. Verify: each one fails for the right reason before the code exists.
- [ ] 2.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 2.3 Add the new states and Scenarios to the debug page. Verify: each state opens, and its screenshots are in the pull request.
- [ ] 2.4 Make CT-12 and CT-13 pass. Verify: paste the real output into the pull request.

## 3. Whole feature

- [ ] 3.1 Run the Full gate. Verify: `tools/full.sh` passes on the feature branch.
- [ ] 3.2 A verifier in a new session checks every ID. Verify: `proof/add-full-screen-chart.md` has no Fail, and every Not proven has a reason.

## Workflow follow-up

- Archive this change in the last small pull request, together with the proof.
- Open the pull request to `main` for the owner.

## Tests

"Covers" lists every requirement a test will cover in the end. In this feature, cover those that exist by now.

| ID | Test | When | Covers |
|---|---|---|---|
| CT-12 | Ruler results against known answers: up, down, equal prices, the same candle, right to left, across a Binance gap, over a day | Every change | C-48 |
| CT-13 | Full screen in the simulator: open, turn the phone, measure, zoom with a measurement, close | Every finished feature | C-45 C-46 C-47 C-49 |
