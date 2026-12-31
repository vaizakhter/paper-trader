# Tasks

Each numbered group is one small pull request on `part/setup-project/<number>-<name>`. The way of working is in `CLAUDE.md`. Rows such as `LT-1` are the tests listed at the end. If a group needs more than 600 lines of app code, split it by behaviour into 2a and 2b before starting. 

## 1. project-and-builds

Empty app in three builds, with one saved row shown in SwiftUI to prove the versions fit.

- [x] 1.1 Write the tests for B-11, B-12, N-17, N-19, N-20, N-23, N-24. Verify: each one fails for the right reason before the code exists.
- [x] 1.2 Build them. Verify: `tools/fast.sh` passes, and breaking each new rule on purpose makes a test fail.

## 2. ci-and-code-checks

Lint, project checks, gates and pull request checks in GitHub Actions.

- [x] 2.1 Write the tests for N-16. Verify: each one fails for the right reason before the code exists.
- [x] 2.2 Build them. Verify: `tools/fast.sh` passes, and breaking each new rule on purpose makes a test fail.
- [x] 2.3 Plant one break for each search in `tools/rules.sh`. Verify: the script names the file and line of every one.
- [x] 2.4 Set the GitHub rules for `main`, `feature/*` and `agent-review`. Verify: a test pull request without a green `agent-review` cannot be merged.
- [x] 2.5 Make T-15 pass. Verify: paste the real output into the pull request.

## 3. style-and-numbers-on-screen

Colours, text sizes and the layout rule every screen uses.

- [x] 3.1 Write the tests for "App colours and text sizes", B-10, N-13, N-14, N-15, N-21, N-22. Verify: each one fails for the right reason before the code exists.
- [x] 3.2 Build them. Verify: `tools/fast.sh` passes, and breaking each new rule on purpose makes a test fail.

## 4. debug-page

The Debug row, the Screens list and the Scenarios switches, empty except for the first states.

- [x] 4.1 Write the tests for F-87, F-88, F-89, F-90, F-91, F-92, F-93, "States listed in Screens", "Choices listed in Scenarios". Verify: each one fails for the right reason before the code exists.
- [x] 4.2 Build them. Verify: `tools/fast.sh` passes, and breaking each new rule on purpose makes a test fail.
- [x] 4.3 Add the new states and Scenarios to the debug page. Verify: each state opens, and its screenshots are in the pull request.

## 5. Whole feature

- [x] 5.1 Run the Full gate. Verify: `tools/full.sh --all-builds` passes on the feature branch.
- [x] 5.2 A verifier in a new session checks every ID. Verify: `proof/setup-project.md` has no Fail, and every Not proven has a reason.

## Workflow follow-up

- Archive this change in the last small pull request, together with the proof.
- Open the pull request to `main` for the owner.

## Tests

"Covers" lists every requirement a test will cover in the end. In this feature, cover those that exist by now.

| ID | Test | Proves | Covers |
|---|---|---|---|
| T-15 | Build rules: compare the Profile and Release settings, scan the Release app for debug names, text and files, and scan the code for floating-point money, code that edits or deletes trades, cache-folder paths, database calls on the main thread, `GlobalScope`, `else` in a `when` over our states, empty `catch`, `!!` and `try!`, imports that break K-1, insecure URLs, secrets, UI imports in Kotlin, trading rules in Swift, `#available` checks | Structure stays clean | B-11 F-13 N-16 N-17 F-30 F-34 F-37 N-20 F-87 N-23 |
