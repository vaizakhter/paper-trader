# Tasks

Each numbered group is one small pull request on `part/add-bitcoin-screen/<number>-<name>`. The way of working is in `CLAUDE.md`. Rows such as `LT-1` are the tests listed at the end. If a group needs more than 600 lines of app code, split it by behaviour into 2a and 2b before starting. 

## 1. bitcoin-screen

The screen around the chart, with a placeholder for the chart itself.

- [ ] 1.1 Write the tests for 3.3, C-2, C-24, C-39, F-83, F-85. Verify: each one fails for the right reason before the code exists.
- [ ] 1.2 Build them. Verify: `tools/fast.sh` passes, and breaking about five of the riskiest new rules on purpose makes tests fail.
- [ ] 1.3 Add the new states and Scenarios to the debug page. Verify: each state opens, and its screenshots are in the pull request.

## 2. Whole feature

- [ ] 2.1 Run the Full gate. Verify: `tools/full.sh` passes on the feature branch.
- [ ] 2.2 A verifier in a new session checks every ID. Verify: `proof/add-bitcoin-screen.md` has no Fail, and every Not proven has a reason.

## Workflow follow-up

- Archive this change in the last small pull request, together with the proof.
- Open the pull request to `main` for the owner.
