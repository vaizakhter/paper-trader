# Tasks

Each numbered group is one small pull request on `part/add-chart-drawing/<number>-<name>`. The way of working is in `CLAUDE.md`. Rows such as `LT-1` are the tests listed at the end. If a group needs more than 600 lines of app code, split it by behaviour into 2a and 2b before starting. 

The simulator part of group 1 is done, and its result is in the design. Its iPhone part is CT-9, before release.

## 1. choose-the-tool

The test that picks the chart tool.

- [ ] 1.1 Write the tests for C-35. Verify: each one fails for the right reason before the code exists.
- [ ] 1.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 1.3 Build one throwaway screen per option and run the checks in the design: first on the simulator, and before release on the owner's iPhone. Verify: a table of measured results, with the model and iOS version.
- [ ] 1.4 Ask the owner to confirm the tool and the CPU limit. Verify: C-35 and N-18 in the specs name them.

## 2. draw-candles

Candles, scale, volume, labels and Home's small candles.

- [ ] 2.1 Write the tests for C-16, C-17, C-18, C-19, C-20, C-21, C-22, C-23, C-31, C-32, C-38, F-84. Verify: each one fails for the right reason before the code exists.
- [ ] 2.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 2.3 Add the new states and Scenarios to the debug page. Verify: each state opens, and its screenshots are in the pull request.
- [ ] 2.4 Make CT-5, CT-7, CT-10 pass. Verify: paste the real output into the pull request.

## 3. gestures

Zoom, swipe, glide, crosshair and position.

- [ ] 3.1 Write the tests for C-25, C-26, C-27, C-28, C-29, C-30, C-33, C-34, C-37, C-40, C-44, C-55, N-9. Verify: each one fails for the right reason before the code exists.
- [ ] 3.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 3.3 Add the new states and Scenarios to the debug page. Verify: each state opens, and its screenshots are in the pull request.
- [ ] 3.4 Make CT-4, CT-8, CT-9, CT-11 pass. Verify: paste the real output into the pull request.

## 4. Whole feature

- [ ] 4.1 Run the Full gate. Verify: `tools/full.sh` passes on the feature branch.
- [ ] 4.2 A verifier in a new session checks every ID. Verify: `proof/add-chart-drawing.md` has no Fail, and every Not proven has a reason.

## Workflow follow-up

- Archive this change in the last small pull request, together with the proof.
- Open the pull request to `main` for the owner.

## Tests

"Covers" lists every requirement a test will cover in the end. In this feature, cover those that exist by now.

| ID | Test | When | Covers |
|---|---|---|---|
| CT-5 | Compare calculated positions with known answers: equal prices, one candle, huge range, gaps | Every change | C-16 C-17 C-18 C-19 C-20 C-21 C-22 C-23 C-31 C-36 |
| CT-7 | Screenshots of the chart states, as listed in R-19 | Every finished feature | C-2 C-16 C-17 C-20 C-22 C-23 C-24 C-37 |
| CT-10 | Our chart beside Binance's for the same interval, checked by eye | Before release | C-2 C-17 C-21 |
| CT-4 | Random pinch, swipe, glide and new candles against the zoom and scroll calculations | Every change | C-25 C-26 C-28 C-29 C-30 C-40 C-55 |
| CT-8 | Real gestures in the simulator, including Reduce Motion and VoiceOver | Every finished feature | C-25 C-26 C-27 C-28 C-30 C-33 C-34 C-37 C-40 C-55 |
| CT-9 | Real iPhone: pinch and swipe during live updates, within the budget in N-9 | Before release | C-31 C-32 C-35 C-47 |
| CT-11 | Older candles fuzz: random swipes and glides, page replies, failures, late replies, live updates, refreshes, interval changes and background, on recorded history. Plant four bugs: two pages at once, a late page accepted, a repeated candle at the join, and a view that moves when a page is added. Every one must be caught. | Every change | C-41 C-42 C-43 C-44 C-55 |
