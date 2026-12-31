# Spec Delta

## Purpose

What must be measured, tested and written down before the app is released.

## ADDED Requirements

### Requirement: F-36 Honest README about data

MUST: The README says that data stays on one phone, deleting the app deletes it, and restoring an old backup restores old balances and trades.

#### Scenario: Honest README about data

- **WHEN** the README is read
- **THEN** it says data stays on one phone, is lost with the app, and that an old backup restores old balances

### Requirement: N-10 Memory

MUST: Memory: Under 150 MB, under 10 MB growth in 30 minutes. If this is missed: release blocker.

#### Scenario: Memory

- **WHEN** the app runs for 30 minutes on an iPhone
- **THEN** it uses under 150 MB and grows by under 10 MB

### Requirement: N-18 CPU limit

MUST: CPU use while watching the live chart: under 10% of one core, on average over 30 seconds. **This number is for the simulator, for now.** The iPhone test sets the final one. If this is missed: fix before release.

#### Scenario: CPU limit

- **WHEN** the live chart is watched for 30 seconds in a Release build
- **THEN** the app uses under 10% of one core on average

### Requirement: How budgets are measured

The app MUST match everything below.

"Budget" means the most time or memory an action may use. These are targets until measured.
Simulator speed does not prove phone speed, so final numbers need a real iPhone.

| Build | Speed | Debug page and fakes | Used for |
|---|---|---|---|
| Debug | Slow | Yes | Daily work, screen tests |
| Profile | As Release | Yes | N-8 and N-11, which need the fake server or 100,000 prepared orders |
| Release | Full | No | Every other budget, and the app users get |

#### Scenario: Example

- **WHEN** a budget is reported
- **THEN** it names the build, the phone model and the iOS version

### Requirement: Screens and iOS versions tested

The app MUST match everything below.

| Screen | Portrait | Landscape | Light and dark | Largest text |
|---|---|---|---|---|
| Small, 375 x 667 points | Yes | Yes | Yes | Yes |
| iPhone 17e | Yes | No | Yes | Yes |
| iPhone 18 Pro Max | Yes | Yes | Yes | Yes |
| iPad mini | Yes | Yes | Yes | No |
| iPad Pro 13-inch | Yes | Yes | Yes | Yes |

On the iPad Pro, also resize the window from full width to its narrowest while an amount is typed.

Also run Home, the ticket and Order history with the Germany and India settings on the small phone.

Also test a very large balance, 8-decimal BTC, a long error message and a long history.

**iOS versions**

| iOS | Device | When |
|---|---|---|
| 27.2 | Every screen in the matrix above | Every finished feature |
| 17, newest available | iPhone SE (3rd generation), 375 x 667 | Every finished feature |
| 18, newest available | One iPhone and one iPad | Before release |
| 26.5 | One iPhone and one iPad | Before release |

On each version, run T-10 for the devices listed, all of T-11, and one restart with saved data. iOS 17 is the oldest version that Xcode 27.3 can run and test (Apple's Xcode support page, checked 31 December 2026). The iOS 17 and 18 simulators are not installed on a local Mac yet: ask the owner before downloading them. If one cannot be installed, stop and ask. Never claim support for a version that was not tested.

#### Scenario: Example

- **WHEN** the release is checked
- **THEN** every row of both tables has a result, and no untested version is claimed
