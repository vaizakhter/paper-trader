# Tasks

Each numbered group is one small pull request on `part/release-check/<number>-<name>`. The way of working is in `CLAUDE.md`. Rows such as `LT-1` are the tests listed at the end. If a group needs more than 600 lines of app code, split it by behaviour into 2a and 2b before starting. 

## 1. real-iphone-and-readme

Everything that needs the finished app or a real iPhone.

- [ ] 1.1 Write the tests for F-36, N-10, N-18, N-3, N-5 and N-7 on a real iPhone, "How budgets are measured", "Screens and iOS versions tested". Verify: each one fails for the right reason before the code exists.
- [ ] 1.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 1.3 List the files each change in the "Extendable" table of `docs/code.md` would touch. Verify: the list matches the table.
- [ ] 1.4 Make LT-11, LT-12, T-13, T-16, T-19 pass. Verify: paste the real output into the pull request.
- [ ] 1.5 The owner decides how large an amount on Home can get, a question from `proof/add-home.md`. At the largest text size, a profit above about $100 million breaks inside the number. Above about $922 million of bitcoin, the sum does not fit, and Home shows gray bars for ever. Answers: accept it and write the limit into "What Home shows in each state", or fix it. Verify: the spec says which.

## 2. Whole feature

- [ ] 2.1 Run the Full gate. Verify: `tools/full.sh` passes on the feature branch.
- [ ] 2.2 A verifier in a new session checks every ID. Verify: `proof/release-check.md` has no Fail, and every Not proven has a reason.

## Workflow follow-up

- Archive this change in the last small pull request, together with the proof.
- Open the pull request to `main` for the owner.

## Tests

"Covers" lists every requirement a test will cover in the end. In this feature, cover those that exist by now.

| ID | Test | When | Covers |
|---|---|---|---|
| LT-11 | Real iPhone: airplane mode, Wi-Fi to mobile data, one-minute lock, weak signal | Before release | L-5 L-10 L-16 L-18 L-19 |
| LT-12 | 30-minute live run with under 10 MB growth | Before release | L-12 L-15 |

| ID | Test | Proves | Covers |
|---|---|---|---|
| T-13 | Speed and memory: measure every budget on the build named in "How budgets are measured" (`release`), plus a 30-minute run | Budgets are met | N-1 N-2 N-3 N-4 N-5 N-7 N-8 N-9 N-10 N-11 N-12 F-33 F-37 N-18 F-45 F-84 N-24 |
| T-16 | Fresh clone, follow README only | Anyone can build it | B-12 F-36 |
| T-19 | Debug page: open every item in Screens. Turn on each Scenarios choice alone, then back to the default, and see the app recover. Compare the real database file before and after: it must be identical. | Every state can be seen, and testing never touches real data | F-88 F-89 F-90 F-91 F-92 F-93 |
