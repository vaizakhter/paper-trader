# home Specification

## Purpose

The first screen: total value, both balances, profit since start, and what shows when data cannot be used.

## Requirements

### Requirement: Home layout

The app MUST match everything below.

From top to bottom. Do not add, remove or reorder parts.

```
 Practice portfolio
 $10,009.73                                the largest text on Home
 ▲ $9.73 since start

 US dollars                  $9,500.00     balances, plain rows, not buttons
 Bitcoin               0.00998003 BTC

 +-----------------------------------+
 | BTC/USD  * Live       (tiny     > |     the whole card is one button,
 | $51,075.05 ▲          candles)    |     opens the Bitcoin screen
 +-----------------------------------+
 +-----------------------------------+
 | Order history                   > |     same card style, one button,
 +-----------------------------------+     opens the Order history page (F-64)
```

Before the first price of all, the card shows "Connecting" and its price line is empty but keeps its height. There is no Buy or Sell on Home and no tab bar. The page scrolls only when it does not fit.

#### Scenario: Example

- **WHEN** Home opens
- **THEN** its parts are in the order of the drawing, with no Buy, Sell or tab bar

### Requirement: B-7 Total portfolio value

MUST: Show total portfolio value: USD + BTC x live price.

This is core: the app is pointless without it.

#### Scenario: Total portfolio value

- **WHEN** the user has $9,500.00 and 0.00998003 BTC at $51,075.05
- **THEN** the total is $10,009.73

### Requirement: F-73 Three amounts on Home

MUST: Show three amounts: total portfolio value at the top, and the USD and BTC balances as two rows under it. BTC has 8 decimals. A new user sees $10,000.00, $10,000.00 and 0.00000000 BTC.

This is core: the app is pointless without it.

#### Scenario: Three amounts on Home

- **WHEN** a new user opens Home
- **THEN** they see $10,000.00, $10,000.00 and 0.00000000 BTC

### Requirement: F-74 The total follows the price

MUST: Total = USD balance + BTC balance x live price, rounded down to the cent. It follows the live price, at the same speed as the price on screen.

This is core: the app is pointless without it.

#### Scenario: The total follows the price

- **WHEN** the live price changes
- **THEN** the total changes with it, rounded down to the cent

### Requirement: F-75 Profit or loss since start

MUST: Profit or loss = total - $10,000.00, shown as "▲ $9.73 since start" in the buy colour or "▼ $7.95 since start" in the sell colour. At zero, "$0.00 since start" in quiet text with no arrow. No percent.

#### Scenario: Profit or loss since start

- **WHEN** the total is $9,992.05
- **THEN** "▼ $7.95 since start" shows in the sell colour

### Requirement: F-86 Named "Practice portfolio"

MUST: Home's title is "Practice portfolio", so nobody takes the balance for real money. Say it only there: no banner, watermark or welcome screen.

#### Scenario: Named "Practice portfolio"

- **WHEN** Home opens
- **THEN** the title is "Practice portfolio", and no other label or welcome screen says so

### Requirement: What Home shows in each state

The app MUST match everything below.

| State (SM-6) | User sees |
|---|---|
| `Loading` | Gray bars that pulse, in the same layout. Never show $0.00 while loading. |
| `Live` | All values |
| `AsOf` | Total in quiet text, and "as of 14:32" in place of the profit or loss. Balances stay normal, because they do not depend on the price. |
| `Unpriced` | BTC is 0, so the total is the USD balance and is exact. No "as of", nothing gray. |

If the balance is 0 BTC, the total never needs a price, so it always looks as in `Live`. Numbers shrink to fit one line and are never cut. This holds for amounts up to $10 million. Above that, a number may break at the largest text size, and with more than about $922 million of bitcoin Home keeps its gray bars. Nobody reaches this from $10,000 at real prices.

#### Scenario: Example

- **WHEN** saved data is still loading
- **THEN** pulsing gray bars show, and never $0.00

### Requirement: SM-6 Portfolio value states

The app MUST match everything below.

Start: `Loading`

| State | WalletLoaded | PriceFresh | PriceStale | WalletChanged | Reopening |
|---|---|---|---|---|---|
| Loading | Live / AsOf / Unpriced | - | - | - | Loading |
| Live | - | Live | AsOf | Live | Loading |
| AsOf | - | Live | - | AsOf | Loading |
| Unpriced | - | Live | - | Unpriced | Loading |

- `Reopening` means that SM-1 went from `Failed` to `Opening`, by Try again or Start fresh (F-95).
- `AsOf` uses the last price and shows its time.
- `Unpriced` means no price has ever been saved. BTC is always 0 then, because every trade saves its price (F-21).

#### Scenario: Example

- **WHEN** each event happens in each state
- **THEN** the next state is the one in the table

### Requirement: F-26 Offline shows the time of the value

MUST: Offline, show the saved value with its time, for example "as of 14:32".

#### Scenario: Offline shows the time of the value

- **WHEN** the phone is offline since 14:32
- **THEN** the total shows with "as of 14:32"

### Requirement: F-82 The app always opens on Home

MUST: The app always opens on Home, also after it was closed on another screen. Home does not wait for the price or candles before showing.

#### Scenario: The app always opens on Home

- **WHEN** the app is closed on Order history and opened offline
- **THEN** Home shows at once with saved balances

### Requirement: N-1 Fast start

MUST: Cold start to saved balances visible: 1.5 s. If this is missed: release blocker.

#### Scenario: Fast start

- **WHEN** the app is opened cold 20 times
- **THEN** saved balances are visible within 1.5 s

### Requirement: F-94 Message in place of balances

MUST: When SM-1 is `Failed`, a message takes the place of the total, the profit line and both balance rows on Home, in the words of "Exact words for data problems". Never show a balance, a total or $0.00 then. The BTC/USD card, chart and live price keep working. Buy and Sell on the Bitcoin screen are visible but off. The Order history row still opens its page, which shows its own `Failed` state (SM-7).

#### Scenario: Message in place of balances

- **WHEN** the database cannot open
- **THEN** "Couldn’t open your data" replaces the balances, no amount shows, and the live price still works

### Requirement: F-95 Try again and Start fresh

MUST: Try again reopens the database (`Retry`). Start fresh first asks the question in "Exact words for data problems", and only its Start fresh button moves the old files (F-35). While either runs, Home shows the gray bars of `Loading`. If it fails, the message returns. After Start fresh succeeds, Home shows a new user with $10,000.00 and 0 BTC.

#### Scenario: Try again and Start fresh

- **WHEN** the user taps Start fresh and then Cancel
- **THEN** nothing changes and the message is still there

### Requirement: Exact words for data problems

The app MUST match everything below.

**When saved data cannot be used**

| When | Title | Line below | Buttons |
|---|---|---|---|
| X-12: the database cannot open or be read | Couldn’t open your data | Nothing was deleted. | Try again, Start fresh |
| X-16: balances do not match the history | Let’s check your data | Nothing was deleted. | Try again, Start fresh |
| Start fresh was tapped | Start again with $10,000? | Your old data is kept on this phone. | Start fresh, Cancel |

The number in the question follows the region (F-96), such as "Start again with $10.000?".

The first two use the amber Waiting icon and the style in F-58. Try again is the main button. The question is a standard iOS alert, with Start fresh in the system's warning style. VoiceOver reads the title and line as soon as they appear.

#### Scenario: Example

- **WHEN** balances do not match the history
- **THEN** "Let’s check your data" and "Nothing was deleted." show with Try again and Start fresh

### Requirement: F-77 Readable text and contrast

MUST: At the iPhone's normal text size, text is at least 15 pt, except chart labels at 13 pt. All of it follows the user's text size, so it is smaller if the user chose smaller text. Text contrast is at least 4.5 to 1 in light and dark.

#### Scenario: Readable text and contrast

- **WHEN** Home and the Bitcoin screen are measured in light and dark
- **THEN** at the normal text size, text is at least 15 pt, chart labels 13 pt, and contrast at least 4.5 to 1

### Requirement: F-78 Largest text

MUST: At accessibility text sizes, each row becomes two lines, with the value under its name, and the page scrolls. Nothing is cut or shortened. Chart labels stop growing at 1.5 times, because VoiceOver gives the same values.

#### Scenario: Largest text

- **WHEN** the largest accessibility text size is on
- **THEN** each value is under its name, the page scrolls and nothing is cut

### Requirement: F-79 Colour is never the only sign

MUST: Colour is never the only sign. Changes have ▲ or ▼, status has words, and with Differentiate Without Color on, rising candles are hollow and falling candles are filled.

#### Scenario: Colour is never the only sign

- **WHEN** Differentiate Without Color is on
- **THEN** changes have arrows, status has words, and rising candles are hollow

### Requirement: F-80 VoiceOver order and words

MUST: VoiceOver on Home reads, in order: "Practice portfolio, 10,009 dollars 73, up 9 dollars 73 since start", "US dollars, 9,500 dollars", "Bitcoin, 0.00998003", "BTC USD, 51,075 dollars, live, button", "Order history, button". The price on the card is read without its cents, and every other amount with them, unless they are 0. On the Bitcoin screen: Back, the title, the price and status, the chart (C-37), the time tabs, Buy, Sell. It does not read each price change.

#### Scenario: VoiceOver order and words

- **WHEN** VoiceOver moves through Home
- **THEN** it reads the five items in the order and words given

### Requirement: F-81 Large enough to tap

MUST: Every control is at least 44 by 44 pt, including both cards on Home and each time tab.

#### Scenario: Large enough to tap

- **WHEN** every control is measured
- **THEN** each is at least 44 by 44 pt
