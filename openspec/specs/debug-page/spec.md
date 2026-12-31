# debug-page Specification

## Purpose

A page for developers and testers that shows every screen state and fakes every failure, and never reaches users.

## Requirements

### Requirement: F-87 Debug tools never reach users

MUST: The debug page and everything behind it exist only in Debug and Profile builds (N-23). A Release build contains none of its code, text or fake data, not even hidden.

#### Scenario: Debug tools never reach users

- **WHEN** the Release app's files are searched for the debug page's names and text
- **THEN** nothing is found

### Requirement: F-88 Debug row on Home

MUST: In Debug and Profile builds, a "Debug" row sits under "Order history" on Home. It opens a plain system list with two sections, Screens and Scenarios. It opens as a sheet that can be swiped down. Use standard SwiftUI list parts and no custom design. The list keeps the system's own blue and grey, so the contrast rule of F-77 does not count for them.

#### Scenario: Debug row on Home

- **WHEN** a Debug build opens Home
- **THEN** a "Debug" row is under "Order history", or last if that row does not exist yet, and opens a system list

### Requirement: F-89 Screens shows any state with example data

MUST: **Screens** lists every state in "States listed in Screens" by name. Tapping one opens the real app screen with fixed example data. It runs no logic, network or database, and its own buttons do nothing. A small "Close debug" button at the bottom left returns to the list. A light/dark switch at the top of the list, called "Dark", applies to every screen opened. Text size, contrast and Reduce Motion are changed in the iPhone's own settings, not here.

#### Scenario: Screens shows any state with example data

- **WHEN** the tester taps "Home, at a loss"
- **THEN** the real Home screen opens with fixed data, its buttons do nothing, and "Close debug" returns to the list

### Requirement: F-90 One list for people and tests

MUST: T-10 and CT-7 take their screenshots from this same list, by name, so a state is defined once. A new visible state must be added to the list in the same change. The "Debug" row and "Close debug" are hidden in these screenshots.

#### Scenario: One list for people and tests

- **WHEN** a new visible state is added to the app but not to the list
- **THEN** the pull request is refused

### Requirement: F-91 Scenarios change only the edges

MUST: **Scenarios** runs the real app and swaps only its edges: network, clock, prices and database saves. It never sets a state directly or changes a trading rule. It uses the same fakes as the automatic tests.

#### Scenario: Scenarios change only the edges

- **WHEN** "offline" is chosen
- **THEN** the app itself reaches the offline state, and no state was set directly

### Requirement: F-92 Scenarios never touch real data

MUST: Scenarios use their own database file, `debug.sqlite`, and never open the real one. The switch is called "Use scenarios". Turning it on or off, changing "Database" while it is on, or choosing start data, restarts the app's logic and returns to Home.

#### Scenario: Scenarios never touch real data

- **WHEN** a trade is made with Scenarios on, then Scenarios is turned off
- **THEN** the real balances and the real database file are unchanged

### Requirement: F-93 Always clear when Scenarios is on

MUST: While scenarios are on, a small "Debug" label stays at the top of every screen. After an app restart, scenarios are always off.

#### Scenario: Always clear when Scenarios is on

- **WHEN** Scenarios is on and the app is restarted
- **THEN** the "Debug" label showed on every screen before, and Scenarios is off after

### Requirement: States listed in Screens

The app MUST match everything below.

**Screens**

| Group | States |
|---|---|
| Home | New user, in profit, at a loss, price not live, opening, no price yet, chart loading, chart failed, every row in the table for F-94 |
| Price status | Every row in 2.3 |
| Bitcoin screen | Every state in 3.2, crosshair, scrolled back with Latest, older candles loading, older candles failed |
| Full screen | Normal, ruler up, ruler down, and, if C-50 applies, a drawing selected, RSI and MACD on, Clear drawings question |
| Order ticket | Buy and Sell: empty, ready, whole balance, under $5, not enough, too small, nothing to spend, price not live |
| Confirm | Buy, sell, price moved and not enough, price not live, placing, placing with Hide |
| Result | Every result in the states table for F-56 |
| Banner | Every row in the banner table |
| Order history | Every row in the "User sees" table of SM-7, In progress, each filter, details of a filled and a not filled order |
| Extremes | Largest possible balance, 0.00000001 BTC, longest reason text |

#### Scenario: Example

- **WHEN** the Screens list is opened after the last feature
- **THEN** every state in the table is there and opens

### Requirement: Choices listed in Scenarios

The app MUST match everything below.

**Scenarios.** One choice per row. The first is the default, and all can be combined.

| Row | Choices |
|---|---|
| Start data | New user, in profit, at a loss, only BTC, 10,000 orders |
| Connection | Real, offline, connected but silent, drops every 15 s, blocked by Binance for 1 minute (429) |
| Price | Real, up 5% now, down 5% now, 1,000 prices a second, bad values |
| Candles | Real, slow (8 s), fails, wrong data, older pages fail |
| Saving an order | Real, takes 4 s, fails, result unknown |
| Database | Opens, does not open, does not match the history |

- "Up 5% now" and "down 5% now" shift every later price by that amount, once, without touching anything already saved.
- "Takes 4 s" is the only way to see the placing screen for longer than a moment. The real app has no fake delay (F-60).

#### Scenario: Example

- **WHEN** "Takes 4 s" is chosen and a buy is confirmed
- **THEN** "Placing order" shows for 4 s, then the order fills
