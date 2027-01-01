# app-platform Specification

## Purpose

What the app runs on, its look, the sizes it fits and the promises that hold on every screen.

## Requirements

### Requirement: B-11 Native SwiftUI screens

MUST: UI is native SwiftUI.

This is core: the app is pointless without it.

#### Scenario: Native SwiftUI screens

- **WHEN** the iOS app's source is scanned
- **THEN** every screen is SwiftUI and no web view or Compose screen exists

### Requirement: B-12 README explains how to build

MUST: Repository has a README with local build and run steps.

This is core: the app is pointless without it.

#### Scenario: README explains how to build

- **WHEN** someone with a fresh clone follows only the README
- **THEN** the app builds and opens in the simulator

### Requirement: N-17 Logic in Kotlin, screens in Swift

MUST: Shared Kotlin has no UI code. Swift has no trading rules.

#### Scenario: Logic in Kotlin, screens in Swift

- **WHEN** the source is scanned
- **THEN** `shared/` imports no UI library and Swift contains no rounding, minimum or balance rule

### Requirement: N-19 iPhone and iPad, iOS 17 or newer

MUST: The app runs on iPhone and iPad with iOS 17.0 or newer.

#### Scenario: iPhone and iPad, iOS 17 or newer

- **WHEN** the app is installed on an iOS 17.0 simulator
- **THEN** it opens on Home

### Requirement: N-20 One code path for all iOS versions

MUST: Use only features that exist in iOS 17. No version checks (`#available`) and no second version of a screen. Standard system parts, such as the Back button, may look different on newer iOS.

#### Scenario: One code path for all iOS versions

- **WHEN** the Swift source is scanned
- **THEN** no `#available` check is found

### Requirement: N-23 Three builds that never share data

MUST: There are three builds, as in "How budgets are measured" (`release`). Profile uses exactly the same compiler settings as Release. The only difference is that it includes the debug page and `fakes/`. Each build has its own bundle ID, so they install side by side and never share data. Profile is never given to users.

#### Scenario: Three builds that never share data

- **WHEN** Debug, Profile and Release are installed on one phone
- **THEN** three separate apps exist, and data saved in one is not visible in the others

### Requirement: N-24 Profile must behave like Release

MUST: Before trusting a Profile number, measure N-2 and N-9 on both Profile and Release. If they differ by more than 10%, Profile does not behave like the real app, and its results do not count until that is fixed.

#### Scenario: Profile must behave like Release

- **WHEN** N-2 is 50 ms on Release and 60 ms on Profile
- **THEN** the difference is over 10%, so Profile results do not count

### Requirement: N-16 Secure addresses, no keys, no tracking

MUST: HTTPS and WSS only. No keys, tracking or personal data in the app or its logs.

#### Scenario: Secure addresses, no keys, no tracking

- **WHEN** the source and a day of logs are scanned
- **THEN** only HTTPS and WSS addresses are found, and no key, tracker or personal data

### Requirement: App colours and text sizes

The app MUST match everything below.

| Item | Dark | Light |
|---|---|---|
| Chart background | `#0B0C0E` | `#F2F3F5` |
| Sheet | `#141619` | `#FFFFFF` |
| Fields and boxes | `#1E2126` | `#F3F4F6` |
| Lines | `#2B2F36` | `#E1E4E8` |
| Main text | `#F7F8F8` | `#14161A` |
| Quiet text | `#A4AAB3` | `#5B626C` |
| Buy, up, live, success | `#2BD9A0`, text on it `#04231A` | `#0B7A58`, text on it `#FFFFFF` |
| Sell, down | `#FF7A6B`, text on it `#2B0603` | `#C4362C`, text on it `#FFFFFF` |
| Waiting | `#FFC457` | `#8A5A00` |
| Error | `#FF8F82` | `#B72E25` |

The candles and the Buy and Sell buttons on the Bitcoin screen use these colours too (3.9).

Use the iOS system font with equal-width digits, so prices do not shake. Total on Home 38 pt, amount 22 pt, filled quantity 32 pt, rows 15 to 16 pt. No text is smaller than 15 pt, except chart labels at 13 pt (F-77). These are the sizes at the iPhone's normal text size. All text follows the user's text size, also when it is smaller. Side margin 20 pt. Main buttons 54 to 56 pt high, every other control at least 44 pt.

#### Scenario: Example

- **WHEN** the phone switches from light to dark
- **THEN** every colour changes to the value in the Dark column and text keeps equal-width digits

### Requirement: B-10 Always USD, never USDT

MUST: Show the currency as USD everywhere, never USDT.

This is core: the app is pointless without it.

#### Scenario: Always USD, never USDT

- **WHEN** every screen state is read
- **THEN** "USD" or "$" appears and "USDT" appears nowhere

### Requirement: N-13 No crash from outside input

MUST: No crash from any server response, user input or database error.

#### Scenario: No crash from outside input

- **WHEN** every fake server fault, bad input and database error is played
- **THEN** the app stays open and shows the message for that case

### Requirement: N-14 Works on every screen size

MUST: UI works on small phones to 13-inch iPad, portrait and landscape, light and dark, up to the largest text size.

#### Scenario: Works on every screen size

- **WHEN** a screen opens at 375 x 667 points and on a 13-inch iPad, in both directions, light and dark, with the largest text
- **THEN** nothing is cut or overlaps

### Requirement: N-15 Usable without sight or colour

MUST: VoiceOver can read prices and complete a trade. Colour is never the only sign of buy, sell, up or down.

#### Scenario: Usable without sight or colour

- **WHEN** a VoiceOver user buys $500 of BTC
- **THEN** every price and button is read and the trade completes

### Requirement: N-21 Content at most 600 points wide

MUST: One layout for every size, with no separate iPad design. Text, rows, cards, buttons, time tabs, the order sheet, banners and Order history are at most 600 pt wide and centred. The chart uses the full width, on the Bitcoin screen, above the ticket and in full screen. The rule goes by the width of the window, not the device, so it also applies to an iPhone in landscape.

#### Scenario: Content at most 600 points wide

- **WHEN** the window is 1,024 points wide
- **THEN** rows and buttons are 600 points wide and centred, and the chart is 1,024 wide

### Requirement: N-22 One resizable iPad window

MUST: On iPad the app has one window only. That window can be resized, and the layout follows at once. A typed amount, an open sheet and the chart position stay as they were.

#### Scenario: One resizable iPad window

- **WHEN** the window is made narrower while "$500" is typed
- **THEN** the layout follows and "$500" is still there
