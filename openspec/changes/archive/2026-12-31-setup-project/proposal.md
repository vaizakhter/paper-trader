# Proposal

Feature 1 of 10. Needs: nothing.

## Why

Every other feature needs a project that builds, checks that run by themselves, and a way to see each state. Proving first that the chosen versions work together avoids finding out late.

## What Changes

- Empty app in three builds, with one saved row shown in SwiftUI to prove the versions fit.
- Lint, project checks, gates and pull request checks in GitHub Actions.
- Colours, text sizes and the layout rule every screen uses.
- The Debug row, the Screens list and the Scenarios switches, empty except for the first states.

## Capabilities

### New Capabilities
- `app-platform`: What the app runs on, its look, the sizes it fits and the promises that hold on every screen.
- `debug-page`: A page for developers and testers that shows every screen state and fakes every failure, and never reaches users.

### Modified Capabilities

None.

## Impact

New: `shared/`, `fakes/`, `iosApp/`, `tools/`, `.github/`, README. No feature code.
