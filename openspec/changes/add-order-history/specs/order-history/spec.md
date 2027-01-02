# Spec Delta

## Purpose

The list of every order, filled or not, with paging, filters, days and details.

## ADDED Requirements

### Requirement: F-33 Pages of 50 by order number

MUST: Load the history in pages of 50, newest first. Each next page is the orders with a number below the last one loaded: `WHERE seq < last ORDER BY seq DESC`. Never use `OFFSET`, because a new order shifts it and repeats a row.

#### Scenario: Pages of 50 by order number

- **WHEN** a new order is saved between page 1 and page 2
- **THEN** no order is repeated or missing

### Requirement: F-40 Knowing if more exist

MUST: Ask for 51 and show 50. The extra one only tells us whether more exist, so there is never an empty last page.

#### Scenario: Knowing if more exist

- **WHEN** exactly 50 orders are saved
- **THEN** 50 show and no second page is requested

### Requirement: F-41 Loading before the end

MUST: Load the next page when 10 or fewer loaded rows are left below the screen. Run only one page load at a time.

#### Scenario: Loading before the end

- **WHEN** 10 loaded rows remain below the screen
- **THEN** the next page loads, one at a time

### Requirement: F-42 New orders appear at the top

MUST: Add a new order at the top at once, without reloading. If the user has scrolled down, do not move what they are looking at.

#### Scenario: New orders appear at the top

- **WHEN** an order fills while the user is scrolled down
- **THEN** it is added at the top and the rows on screen do not move

### Requirement: F-43 A page fails

MUST: If a page fails, keep every row shown and put "Couldn’t load more" with Retry in the last row. Retry asks for the same page. Do not retry by itself.

#### Scenario: A page fails

- **WHEN** page 2 fails
- **THEN** page 1 stays, and "Couldn’t load more" with Retry shows in the last row

### Requirement: F-44 Starting over

MUST: After Start fresh, or after reading the database again following a save error, start again from the first page. Give each load a number and ignore replies from an older one.

#### Scenario: Starting over

- **WHEN** an old page arrives after Start fresh
- **THEN** it is ignored

### Requirement: F-70 Four filters

MUST: Four filters, one at a time: All, Buys, Sells, Not filled. The database does the filtering, with the same paging: `WHERE side = 'sell' AND seq < last ORDER BY seq DESC`. Never filter only the loaded rows, because older matches would be missed.

#### Scenario: Four filters

- **WHEN** the Sells filter is chosen and the only sell is order 3 of 500
- **THEN** it shows, because the database filtered

### Requirement: F-71 Changing the filter

MUST: Changing the filter clears the rows and starts again from the first page (`Reset`, F-44). A late reply for the old filter is ignored. A new order is added at the top only if it matches the filter. The running order shows under every filter.

#### Scenario: Changing the filter

- **WHEN** the filter changes while a page loads
- **THEN** the rows clear, and the late page is ignored

### Requirement: SM-7 Order history states

The app MUST match everything below.

Start: `Loading`

| State | FirstNone | FirstSome | FirstFailed | NearEnd | PageOK | PageFailed | OrderSaved | Retry | Reset |
|---|---|---|---|---|---|---|---|---|---|
| Loading | Empty | Ready / End | Failed | - | - | - | Loading | - | Loading |
| Empty | - | - | - | - | - | - | End | - | Loading |
| Ready | - | - | - | LoadingMore | - | - | Ready | - | Loading |
| LoadingMore | - | - | - | - | Ready / End | MoreFailed | LoadingMore | - | Loading |
| MoreFailed | - | - | - | - | - | - | MoreFailed | LoadingMore | Loading |
| End | - | - | - | - | - | - | End | - | Loading |
| Failed | - | - | - | - | - | - | Loading | Loading | Loading |

- `Ready / End`: `Ready` if the 51st order exists (F-40), otherwise `End`.
- `Reset` is F-44, or a changed filter (F-71). Every count and page uses the current filter.
- `OrderSaved` during `Loading` starts the first load again, so the new order is included. In other states it is added at the top. It means any order was saved, filled or not filled. An order that does not match the current filter is not an event.
- A running order shows in "In progress" in every state, instead of "No orders yet". An order refused at once because the price was lost shows no running card. When its result is saved, its card becomes the saved order. If the result could not be saved or is unknown, the card goes away.

| State | User sees |
|---|---|
| Loading | Filters and 5 gray placeholder cards that pulse |
| Empty, no orders at all | Icon, "No orders yet", "Your buys and sells will show here." No filters |
| Empty, orders exist but none match | Filters, with "No buys yet", "No sells yet" or "Every order filled" |
| Ready, End | Filters and orders |
| LoadingMore | Orders, with a small spinner in the last row |
| MoreFailed | Orders, with "Couldn’t load more" and Retry in the last row |
| Failed | Icon, "Couldn’t load your orders", "They’re still saved on this phone." and Retry. No filters |

#### Scenario: Example

- **WHEN** each event happens in each state
- **THEN** the next state and what the user sees are the ones in the tables

### Requirement: N-11 Fast with 100,000 orders

MUST: Load the first page, and any later page, with 100,000 trades saved: 100 ms. If this is missed: fix before release.

#### Scenario: Fast with 100,000 orders

- **WHEN** the first and the last page are opened
- **THEN** each takes under 100 ms

### Requirement: B-9 Past trades in time order

MUST: Show past trades in time order.

This is core: the app is pointless without it.

#### Scenario: Past trades in time order

- **WHEN** three trades were made
- **THEN** all three show, newest first

### Requirement: F-32 Orders as cards

MUST: Show each order as a card in "Order history layout and details". Tapping one opens its details over the Order history page.

#### Scenario: Orders as cards

- **WHEN** the user taps a card
- **THEN** its details open over the page

### Requirement: F-64 The Order history page

MUST: The Order history page lists filled and not filled orders, newest first, as in "Order history layout and details". A running order is in its own "In progress" section at the top. The page opens from the "Order history" row on Home, always with the All filter. The row shows only its name: no count, no last order.

#### Scenario: The Order history page

- **WHEN** the user taps "Order history" on Home
- **THEN** the page opens on All, newest first, with a running order under "In progress"

### Requirement: F-72 Grouped by day

MUST: Group orders by day in the phone's time zone: "Today", "Yesterday", then "29 Dec 2026". Start a new heading when the day differs from the previous card. Never sort by date, so a changed phone clock may repeat a heading but never moves an order (F-24). Update the headings at midnight.

#### Scenario: Grouped by day

- **WHEN** midnight passes while the page is open
- **THEN** "Today" becomes "Yesterday"

### Requirement: Order history layout and details

The app MUST match everything below.

**Order history page layout**

```
 <            Order history
 All    Buys    Sells    Not filled
 ===---------------------------------------

 In progress
 | (↓) Buy BTC                   (o) Placing |    border in the buy or sell colour
 |     Market · 14:46                        |
 | Price                              Amount |
 | $51,075.05                        $500.00 |

 Today
 | (↓) Buy BTC                    Not filled |    amber
 |     Market · 14:45                        |
 | Amount                             Reason |
 | 0.17150000 BTC           Price just moved |

 | (↑) Sell BTC                       Filled |
 |     Market · 10:21                        |
 | Price           Quantity            Total |
 | $51,210.00      0.00500000        $256.05 |

 Yesterday
 ...
```

- **Filters:** flat text tabs on one thin line, never pills or bubbles. 15 pt, 24 pt apart, 44 pt high. The chosen one is main text colour with a 2 pt underline in the same colour; the others are quiet text with no underline. The change fades in 0.2 s.
- **Card:** sheet colour, 1 pt line, corner 16 pt, 8 pt between cards. The whole card is one button.
- **Icon:** a 36 pt circle in the buy or sell colour at 15%. Arrow down for a buy (BTC comes in), up for a sell (BTC goes out). The words "Buy BTC" and "Sell BTC" carry the meaning, not the colour alone.
- **Quantity** has no "BTC" after it, so three values fit. VoiceOver reads the unit.
- **Large text:** the values stack in rows, with the name on the left and the value on the right. The filters scroll sideways.
- **Motion:** the page slides in from the right in 0.32 s. A new card fades in at the top. When a running order finishes, its card moves to Today in 0.3 s.

**Order details**, a sheet that closes with Done or by swiping down:
- **Filled:** the Order filled screen, with "Balances after" instead of "New balances" and one more row, "Order number". All values come from the saved order.
- **Not filled:** the amber icon, the title for its reason, "Nothing was traded." and three rows: Amount, Time, Order number. No Try again button.
- **Placing:** opens the running order.

| Reason | Title |
|---|---|
| `price_moved`, `under_minimum`, `too_small` | Price just moved |
| `price_lost` | Connection dropped |
| `save_failed` | Order didn’t go through |

#### Scenario: Example

- **WHEN** the page shows a running, a filled and a not filled order
- **THEN** they look as drawn, with the title for each reason from the table

### Requirement: M-11 Screen equals database

MUST: The receipt, history and balances on screen match the database exactly.

#### Scenario: Screen equals database

- **WHEN** the receipt, history and balances are compared with the saved rows
- **THEN** every value is the same
