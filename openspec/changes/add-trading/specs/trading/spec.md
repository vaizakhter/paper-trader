# Spec Delta

## Purpose

Placing a practice order: the ticket, the confirmation, the result, and an order that runs exactly once.

## ADDED Requirements

### Requirement: Order ticket layout

The app MUST match everything below.

This is a **trading order ticket, not a swap screen**. The live chart stays visible above it. Use trading words: order, market price, quantity, total, filled. Never "swap", "convert", "you pay" or "you get".

**Order ticket.** A sheet over the lower part of the Bitcoin screen:

```
 BTC/USD  $51,075.05 ▲          * Live     chart shrinks to fit above the sheet
 (live candles)
 ------------------------------------
 [    Buy    |    Sell    ]        [X]
 Market order                              plain label, not a button: v1 has market orders only
 [ Amount          $500  [USD|BTC]  ]      tap to open the number pad
 Available               $10,000.00        USD for Buy, BTC for Sell
 [ 25% ]  [ 50% ]  [ 75% ]  [ Max ]
 Quantity          ≈ 0.00978951 BTC        "Total ≈ $..." when typing BTC
 [            Buy BTC             ]
 (iOS decimal number pad, only while typing)
```

**Confirm order.** The same sheet, next step:

```
 Confirm order          [Buy] [Market]
 Market price             $51,075.05 ▲     follows the live price
 Quantity             ≈ 0.00978951 BTC
 Total                         $500.00
 Fees                          No fees
 USD after                   $9,500.00
 BTC after            ≈ 0.00978951 BTC
 Final price is set when you confirm.            (or a note, see the states)
 [          Confirm buy           ]
             Cancel
```

**Order filled.** The receipt (F-19):

```
                (✓)
          Buy order filled
         +0.00978951 BTC
          at $51,075.05
 Total                        -$500.00
 Fees                          No fees
 Time            31 Dec 2026, 14:32:08
 New balances
 $9,500.00              0.00978951 BTC
 [              Done              ]
```

A sell shows "Sell order filled", `-` before the BTC and `+` before the total. All values come from the saved trade, not from the live price.

#### Scenario: Example

- **WHEN** the user taps Buy
- **THEN** the ticket opens in the layout drawn, with Buy chosen and the amount empty

### Requirement: F-10 Amounts in USD or BTC

MUST: Buy and Sell both start in USD. The user can switch the amount to BTC. Offer 25%, 50%, 75% and 100% buttons, which use the balance being spent: USD for Buy, BTC for Sell. 25%, 50% and 75% round down; 100% uses the whole balance. Typing in the field cancels the percentage.

#### Scenario: Amounts in USD or BTC

- **WHEN** the user has 0.00978951 BTC and taps 50% to sell
- **THEN** 0.00489475 BTC is chosen, rounded down

### Requirement: F-12 No fees

MUST: No fees of any kind. The app moves balances between two local wallets and touches no blockchain or exchange account. The UI says "No fees". Build nothing for fees. If fees are ever added, take them from what the user receives (BTC on a buy, USD on a sell), never on top, so Max and the percentages do not change.

#### Scenario: No fees

- **WHEN** the user confirms a buy of $500.00
- **THEN** exactly $500.00 is taken and the screen says "No fees"

### Requirement: F-46 Keep the drawn layout

MUST: Use the layouts in "Order ticket layout". Do not add, remove or reorder parts. The ticket has no Price field, because a market order has no price to enter.

#### Scenario: Keep the drawn layout

- **WHEN** the ticket is compared with its drawing
- **THEN** the same parts are there in the same order, and there is no price field

### Requirement: F-47 Opening and switching sides

MUST: The Buy or Sell button on the Bitcoin screen opens that side, with the amount empty, in USD, number pad closed. Switching side clears the amount and percentage and keeps the unit.

#### Scenario: Opening and switching sides

- **WHEN** "$500" is typed and the user switches to Sell
- **THEN** the amount is empty and the unit is still USD

### Requirement: F-48 Switching units converts the amount

MUST: USD and BTC switch the unit and convert the typed amount, rounded down. An empty amount stays empty. After a percentage, the order still means that share of the balance.

#### Scenario: Switching units converts the amount

- **WHEN** "$500" is typed at $51,075.05 and the user switches to BTC
- **THEN** 0.00978951 shows, rounded down

### Requirement: F-49 The ≈ sign

MUST: `≈` marks every number that moves with the live price. The exact side has none (M-4). After a percentage, the exact side is the balance being spent, whichever unit is shown.

#### Scenario: The ≈ sign

- **WHEN** the user types $500
- **THEN** the quantity shows "≈" and the $500 does not

### Requirement: F-50 The iOS number pad

MUST: Use the iOS decimal number pad, not one we build. Accept a hardware keyboard and paste, with the checks in F-20 and F-98. An iPad may show its full keyboard instead, so ignore any typed character that cannot be part of an amount. SwiftUI does not report a one-character paste separately from typing, so a one-character edit is read as typing: a digit or the region's decimal separator is accepted, and any other single character is ignored. A paste of two or more characters follows F-98. Percentages close the pad.

#### Scenario: The iOS number pad

- **WHEN** the user pastes "abc" or types a letter on an iPad
- **THEN** the letter is ignored, and the pasted text shows "Check the amount"

### Requirement: F-51 Not live in the ticket

MUST: When the price is not `Live`, fade the chart and price as in C-39, show live-price numbers as `≈ --`, and turn off the order button, Confirm, unit switch and percentages. Typing still works. Percentages are also off when the available balance is 0.

#### Scenario: Not live in the ticket

- **WHEN** the connection drops with "$500" typed
- **THEN** numbers that need the price show "≈ --", the button is off and typing still works

### Requirement: F-52 When the order button works

MUST: The order button is off unless the order can be placed. An empty amount shows no error, except when there is nothing to spend.

#### Scenario: When the order button works

- **WHEN** nothing is typed
- **THEN** the button is off and no error shows

### Requirement: F-54 Small screens and large text

MUST: If the content does not fit (small phone, landscape, largest text), hide the candles first and keep the price line, then scroll. The main button stays visible. In large text, percentages wrap to two rows and the amount shrinks to stay on one line.

#### Scenario: Small screens and large text

- **WHEN** the ticket opens at 375 x 667 points with the largest text
- **THEN** the candles hide first, and the main button stays visible

### Requirement: X-14 Not enough balance or under the minimum

MUST: Not enough balance, or below minimum. The app does this: Reject, change nothing. The user sees: Exact reason beside the field.

#### Scenario: Not enough balance or under the minimum

- **WHEN** the user has $100.00 and types $200
- **THEN** "Not enough USD" shows and the button is off

### Requirement: SM-5 Order states

The app MUST match everything below.

An order is asynchronous, like in a real trading app, but the engine is on the phone and makes no network request.

```
Confirm -> Placed -> Filled        both balances and the order saved together
                  -> Not filled    balances unchanged, reason shown
```

Start: `Empty`

| State | InputCleared | InputInvalid | InputValid | PriceFresh | PriceStale | Review | Confirm | Cancel | SaveOK | SaveFailed | SaveUnknown | RuleFailed | Dismiss |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Empty | - | Invalid | Ready / Blocked | - | - | - | - | - | - | - | - | - | - |
| Invalid | Empty | Invalid | Ready / Blocked | Ready / Invalid | - | - | - | - | - | - | - | - | - |
| Blocked | Empty | Invalid | Blocked | Ready / Invalid | - | - | - | - | - | - | - | - | - |
| Ready | Empty | Invalid | Ready / Blocked | Ready / Invalid | Blocked | Confirming | - | - | - | - | - | - | - |
| Confirming | - | - | - | Confirming / ConfirmOff | ConfirmOff | - | Submitting | Ready / Blocked / Invalid | - | - | - | - | - |
| ConfirmOff | - | - | - | Confirming / ConfirmOff | ConfirmOff | - | - | Ready / Blocked / Invalid | - | - | - | - | - |
| Submitting | - | - | - | - | - | - | - | - | Filled | Rejected | Unknown | Rejected | - |
| Filled | - | - | - | - | - | - | - | - | - | - | - | - | Empty |
| Rejected | - | - | - | - | - | - | - | - | - | - | - | - | Empty / Ready / Blocked / Invalid |
| Unknown | - | - | - | - | - | - | - | - | Filled | Rejected | Unknown | Rejected | Empty |

- `Ready` needs valid input, SM-1 `Ready` and live price `Live` (2.2). Valid input without the others is `Blocked`, with the reason shown.
- `PriceFresh` means a good price in `Live`. `PriceStale` means leaving `Live`.
- A new price rechecks the order against the balance and the $5 minimum.
- `Review` opens the popup and creates the idempotency key (F-67). `Confirming` has Confirm on. `ConfirmOff` has it off, with the reason (F-28).
- `Confirm` takes the newest good price and rechecks everything (F-18). A failed check is `RuleFailed`. `Submitting` keeps that price, and a price change does not alter the order.
- `Submitting` ignores every tap except Hide, which only closes the sheet (F-61).
- `Dismiss` from `Rejected` goes to `Empty` with Close, and otherwise to the state that fits the kept amount.
- After any save error, read the balances and orders from the database again and look for the order ID. Found as filled means `SaveOK`. Found as not filled means `RuleFailed` with the saved reason (F-66). Not found means `SaveFailed`.
- If that read also fails, SM-1 gets `ReadFailed` and the order gets `SaveUnknown`. Show the "Result unknown" screen (F-56). Never say that nothing was traded or that balances are unchanged, because we do not know.
- In `Unknown`, Check now sends `Retry` to SM-1. If the database opens, look for the order ID: found as filled is `SaveOK`, found as not filled is `RuleFailed` with the saved reason, not found is `SaveFailed`. If it does not open, it stays `Unknown`. The order is never sent again.
- Closing the ticket with X or a swipe is `InputCleared`.

#### Scenario: Example

- **WHEN** each event happens in each state
- **THEN** the next state is the one in the table

### Requirement: B-4 Buy at the live price

MUST: Buy: take USD, add BTC, at the live WebSocket price held when the user taps.

This is core: the app is pointless without it.

#### Scenario: Buy at the live price

- **WHEN** the user confirms a buy of $500.00 with the live price at $51,075.05
- **THEN** USD falls by $500.00 and BTC rises by 0.00978951

### Requirement: B-5 Sell at the live price

MUST: Sell: take BTC, add USD, at the live WebSocket price held when the user taps.

This is core: the app is pointless without it.

#### Scenario: Sell at the live price

- **WHEN** the user confirms a sale of 0.005 BTC at $51,075.05
- **THEN** BTC falls by 0.00500000 and USD rises by $255.37

### Requirement: B-6 Trades use no network

MUST: Executing a trade makes no network request.

This is core: the app is pointless without it.

#### Scenario: Trades use no network

- **WHEN** the network is set to fail the test on any request and the user trades
- **THEN** the trade completes and no request was made

### Requirement: F-18 Everything is checked again at Confirm

MUST: Recheck price age, balance and minimum at execution, not only while typing.

#### Scenario: Everything is checked again at Confirm

- **WHEN** the price moves between opening the popup and Confirm so that the balance is too small
- **THEN** the order is refused

### Requirement: F-59 Confirm returns at once

MUST: Confirm hands the order to the order engine and returns at once. The engine reports the result later. Screens only listen for the result and never work it out themselves. One `suspend` function takes the order and returns filled, not filled with a reason, or unknown.

#### Scenario: Confirm returns at once

- **WHEN** the save takes 4 s
- **THEN** the screen stays usable, and the result arrives when the save ends

### Requirement: F-60 No fake delay

MUST: Never add a fake delay. An order fills as soon as it is saved. Tests put a slow or failing engine in its place, with waits of 0 to 5 s.

#### Scenario: No fake delay

- **WHEN** a save takes 4 ms
- **THEN** the result shows without any added wait

### Requirement: F-61 An order outlives its screen

MUST: The order belongs to the app, not to the screen, so closing the sheet never stops it. Only one order runs at a time. While one is running, or its result has not been seen, Buy and Sell on the Bitcoin screen reopen it instead of a new ticket.

#### Scenario: An order outlives its screen

- **WHEN** the user closes the sheet while an order is saving and taps Buy
- **THEN** the running order opens again, not a new ticket

### Requirement: F-67 The key is made with the popup

MUST: Create the key when the order button opens Confirm order, together with the side, amount and unit. None of the four changes afterwards. Cancel throws the key away.

#### Scenario: The key is made with the popup

- **WHEN** the user opens the popup, cancels and opens it again
- **THEN** the second order has a new key

### Requirement: F-23 Balances change after the save

MUST: Update balances on screen only after the save succeeds.

#### Scenario: Balances change after the save

- **WHEN** the save fails
- **THEN** the balances on screen never changed

### Requirement: F-76 Balances and total change together

MUST: After an order fills, the balances and total change together, only after the save succeeds (F-23).

#### Scenario: Balances and total change together

- **WHEN** an order fills
- **THEN** both balances and the total change in the same moment

### Requirement: M-9 The price at Confirm counts

MUST: The executed price is the newest good price at the moment Confirm is processed, never the price from when the popup opened.

#### Scenario: The price at Confirm counts

- **WHEN** the popup opened at $51,000.00 and the price is $51,075.05 when Confirm is handled
- **THEN** the order fills at $51,075.05

### Requirement: X-10 Disk full or save error

MUST: Disk full or save error. The app does this: Roll back. The user sees: "Order didn’t go through" with "Balances unchanged" (F-56).

#### Scenario: Disk full or save error

- **WHEN** the disk is full
- **THEN** "Order didn’t go through" shows with "Balances unchanged"

### Requirement: X-11 Unclear save result

MUST: Save result unclear. The app does this: Read the database again and look for the order ID. The user sees: Receipt, failure, or "Let’s check this order" if the database cannot be read.

#### Scenario: Unclear save result

- **WHEN** the save reports an error but the order is in the database
- **THEN** the order shows as filled

### Requirement: X-13 Double tap on Confirm

MUST: Double tap. The app does this: One order. The user sees: One receipt.

#### Scenario: Double tap on Confirm

- **WHEN** the user taps Confirm twice quickly
- **THEN** there is one order and one receipt

### Requirement: N-2 Fast trade

MUST: Tap to receipt, including save: 100 ms p95. If this is missed: release blocker.

#### Scenario: Fast trade

- **WHEN** 200 trades are timed on an iPhone
- **THEN** 95% show the receipt within 100 ms of the tap

### Requirement: F-28 Confirm follows the price

MUST: "Popup" in the specs means the Confirm order step of the sheet. While it is open, it follows the live price. If the order no longer fits the balance or minimum, or the price is not `Live`, turn Confirm off and show the reason. Turn it on again if the order fits again. Never change the user's amount.

#### Scenario: Confirm follows the price

- **WHEN** the price rises until the order no longer fits, then falls back
- **THEN** Confirm turns off with the reason, then on again, and the amount never changed

### Requirement: F-19 Order filled screen

MUST: After a trade is saved, show the Order filled screen, or the banner if the sheet is closed (F-62). The screen stays open until the user taps Done or swipes it down, which counts as Done. If the app closes first, do not show it again; the order is on the Order history page.

#### Scenario: Order filled screen

- **WHEN** an order fills with the sheet open
- **THEN** the receipt stays until Done or a swipe down

### Requirement: F-53 Cancel, close and hide

MUST: Cancel returns to the ticket and keeps the amount. X, or swiping the ticket down, closes it and discards the amount. Swiping down does nothing on Confirm order or on a failure. Once "Placing order" shows, Hide or swiping down closes the sheet and the order continues (F-61). Done returns to the chart.

#### Scenario: Cancel, close and hide

- **WHEN** the user taps Cancel on Confirm order
- **THEN** the ticket returns with the amount kept

### Requirement: F-55 VoiceOver in the ticket

MUST: VoiceOver reads `≈` as "about" and names every button without text. Errors, connection changes and results are read out; price updates are not.

#### Scenario: VoiceOver in the ticket

- **WHEN** VoiceOver reads "≈ 0.00978951 BTC"
- **THEN** it says "about", and price changes are not read out

### Requirement: F-56 Every state with its exact words

MUST: Show every state in "Words for every order state" with its exact words.

#### Scenario: Every state with its exact words

- **WHEN** each state in the tables is shown
- **THEN** title, line and buttons are exactly those in the tables

### Requirement: F-57 Animation never delays a trade

MUST: Animate as in "Motion". Animation never delays a trade: the save starts at the tap, and buttons work before the animation ends. With Reduce Motion on, change instantly.

#### Scenario: Animation never delays a trade

- **WHEN** the user taps Done during the receipt's animation
- **THEN** it closes at once

### Requirement: F-58 Short, calm messages

MUST: Keep every message short, calm and clear: a title of at most 5 words and one line below. Say what happened, then what to do. No blame, no error codes, no technical words, no exclamation marks. Failure screens and Confirm notes use the amber Waiting colour. Red text is only for the small message under the amount.

#### Scenario: Short, calm messages

- **WHEN** every message is read
- **THEN** titles have at most 5 words, with one line below and no error code or exclamation mark

### Requirement: Words for every order state

The app MUST match everything below.

**Every state**

| State (SM-5) | When | User sees |
|---|---|---|
| `Empty` | Nothing typed | Button off: "Enter an amount" |
| `Empty` | No balance to spend | "No BTC to sell yet" or "No USD left to spend" |
| `Invalid` | Under $5 | "Minimum is $5" |
| `Invalid` | Over the balance | "Not enough USD" or "Not enough BTC" |
| `Invalid` | Would return less than 1 cent or 1 satoshi | "Amount is too small" |
| `Invalid` | Pasted text is not a valid amount | "Check the amount" |
| `Blocked` | Price not live | The full message from 2.3. The header shows the short word |
| `Ready` | Order can be placed | Button on: "Buy BTC" or "Sell BTC" |
| `Confirming` | Order still fits | "Final price is set when you confirm." Button on: "Confirm buy" or "Confirm sell" |
| `Submitting` | Saving | Button off, Cancel hidden. After 0.3 s, a spinner and "Placing order", with "Hide" where Cancel was. Market price stops at the order's price, and the line above the button says "Price set when you confirmed." |
| `Filled` | Saved | Order filled screen |

| State (SM-5) | When | Title | One line below | Buttons |
|---|---|---|---|---|
| `ConfirmOff` | Balance no longer enough | Price moved | You’re $0.10 short. Lower the amount or wait. | Confirm off, Cancel |
| `ConfirmOff` | Now under $5 | Price moved | This order is now under $5. Raise the amount. | Confirm off, Cancel |
| `ConfirmOff` | Would now return less than 1 cent or 1 satoshi | Price moved | The amount is now too small. Nothing was traded. | Confirm off, Cancel |
| `ConfirmOff` | Price not live | Getting the live price… | You can confirm when it’s back. | Confirm off, Cancel |
| `Rejected` | Balance not enough at Confirm | Price just moved | You’re $0.10 short. Nothing was traded. | Change amount, Close |
| `Rejected` | Under $5 at Confirm | Price just moved | The order fell under $5. Nothing was traded. | Change amount, Close |
| `Rejected` | Would now return less than 1 cent or 1 satoshi | Price just moved | The amount is now too small. Nothing was traded. | Change amount, Close |
| `Rejected` | Price not live at Confirm | Connection dropped | Nothing was traded. Try again soon. | Try again, Close |
| `Rejected` | Save failed | Order didn’t go through | Nothing was traded. Please try again. | Try again, Close |
| `Unknown` | Result unknown (X-11) | Let’s check this order | We’re not sure it was saved. | Check now, Close |

- "$0.10 short" is the exact missing amount, in BTC for a sell.
- Every `Rejected` screen also shows "Balances unchanged" with both balances. The `Unknown` screen must never say so, or say that nothing was traded, because we do not know.
- Try again and Change amount return to the ticket with the amount kept, and the next order gets a new ID. Check now is `Retry` in SM-1. Close returns to the chart.

#### Scenario: Example

- **WHEN** each row happens
- **THEN** the user sees exactly that row

### Requirement: Motion

The app MUST match everything below.

**Motion**

| Moment | Animation | Time |
|---|---|---|
| Ticket opens | Slides up from the bottom; chart shrinks above it | 0.48 s, fast then soft |
| Ticket closes | Slides down | 0.28 s |
| Number pad opens or closes | Sheet and chart resize together | iOS keyboard timing |
| Buy or Sell chosen | Coloured highlight slides across | 0.28 s |
| Ticket to Confirm order | Content slides in from the right and fades | 0.32 s |
| Price changes | The arrow turns to a green ▲ or a red ▼ | 0.3 s |
| Error or warning appears | Fades in while rising 12 pt | 0.22 s |
| **Order filled** | Circle grows with a small bounce and one ring spreads out. The tick draws itself. Then title, details and balances rise in one after another. | 0.85 s in all; Done works from the start |
| Order failed | Icon grows in, no bounce and no shake | 0.35 s |

Haptics: success when filled, error when rejected, light tap for Buy/Sell and percentages.

#### Scenario: Example

- **WHEN** the ticket opens with Reduce Motion on
- **THEN** it appears without animation, and otherwise takes 0.48 s

### Requirement: F-62 Banner or screen, never both

MUST: If the sheet is closed when the result arrives, show the banner in "Banner words and times". If the sheet is open, show only the result screen, never both.

#### Scenario: Banner or screen, never both

- **WHEN** an order fills while the sheet is closed
- **THEN** the banner shows, and the result screen does not

### Requirement: F-63 Only inside the app

MUST: The banner is inside the app only. Do not use iOS notifications or ask for permission. If the app was in the background, show the result when it returns.

#### Scenario: Only inside the app

- **WHEN** an order fills while the app is in the background
- **THEN** no iOS notification is sent, and the result shows when the app returns

### Requirement: Banner words and times

The app MUST match everything below.

- **There is no "settled" step.** Filled means both balances have changed. Do not use the word "settled" in the app.
- **Call the page "Order history", on Home and in its title. Never "order book",** which lists everyone's waiting orders. There is no separate trade history page: filled orders are the trades, and Not filled is a filter.
- Closing the sheet while an order is running is not an event in SM-5. The order keeps its state, and seeing the banner through to its end counts as `Dismiss`.

| Banner | Title | Line below | Leaves when | Tap |
|---|---|---|---|---|
| Filled buy | Buy order filled | +0.00978951 BTC at $51,075.05 | After 4 s, or swiped up | Opens the Order filled screen |
| Filled sell | Sell order filled | -0.00500000 BTC at $51,075.05 | After 4 s, or swiped up | Opens the Order filled screen |
| Not filled | Title from the states table (F-56) | Line from the same row | Swiped up. It does not leave by itself. | Opens that result screen |
| Unknown | Let’s check this order | We’re not sure it was saved. | Tap only | Opens that result screen |

The banner floats over the top of the screen, title included, and nothing below it moves. It slides down from the top in 0.3 s and leaves the same way. It uses the success colour with a tick, or the Waiting colour with "!". With VoiceOver on, it is read out and stays until dismissed.

#### Scenario: Example

- **WHEN** a buy fills with the sheet closed
- **THEN** "Buy order filled" shows for 4 s with the quantity and price
