# Spec Delta

## Purpose

The screen for BTC/USD, with the large price, the chart area, the time tabs, Buy and Sell.

## ADDED Requirements

### Requirement: 3.3 Bitcoin screen layout

The app MUST match everything below.

This is the **Bitcoin screen**, opened from Home (F-83). From top to bottom. Do not add, remove or reorder parts.

```
 <              BTC/USD                    system Back button, returns to Home
 $73,146.00 ▲                  * Live      large live price, direction, status
 +------------------------+--------+
 | candles                | 74,000 |       2 to 5 prices on the right
 | - - - - - - - - - - - -|        |       dashed line at the live price
 |                        | 72,000 |
 | volume bars            |        |
 | 10:00   12:00   14:00  |        |       time labels
 +------------------------+--------+
   1m   15m    1h    4h    1d   [full]     time tabs, chosen one underlined,
        ===                                then the full screen button (C-45)
 =====================================
 [     Buy     ] [     Sell     ]
```

- **▲ and ▼** compare the price with the last different price shown. Before a second price arrives there is no arrow. Only the arrow is green or red, and it keeps that colour until the direction changes. The price itself stays in the main text colour, as on Home.
- **Few numbers:** show nothing on this screen beyond this layout. No 24-hour stats, no balances, no portfolio total, no second copy of the price.
- **Pinned:** the title and price row stay at the top, and Buy and Sell stay at the bottom with a thin line above them. Only the chart and time tabs between them can scroll, so the price is always visible beside Buy and Sell.
- **Chart height:** fills the space that is left, but never under 300 pt. When everything fits, as on most iPhones, nothing scrolls or bounces. In landscape or with large text, the middle part scrolls.
- **Touches on the chart:** the first 10 pt of movement decides. Mostly up or down scrolls the middle part. Mostly sideways moves the candles (C-26). Two fingers always zoom (C-25). Once decided, it does not change until the finger lifts. While the crosshair shows (C-27), nothing scrolls. A drag that starts within 20 pt of the left edge is always the system Back swipe.

#### Scenario: Example

- **WHEN** the Bitcoin screen opens on an iPhone
- **THEN** its parts are in the order of the drawing, and nothing scrolls

### Requirement: C-2 Five time tabs

MUST: Offer 1m, 15m, 1h, 4h and 1d. Start on 15m. VoiceOver reads them as "1 minute", "15 minutes", "1 hour", "4 hours" and "1 day".

Why: Close to Binance's own row; 15m shows a trend and still moves.

#### Scenario: Five time tabs

- **WHEN** the Bitcoin screen opens for the first time
- **THEN** 1m, 15m, 1h, 4h and 1d show, with 15m chosen

### Requirement: C-24 A simple chart here

MUST: On the Bitcoin screen show no indicators, drawings or ruler. The ruler exists only in full screen (3.12). Show no depth chart or order book anywhere.

#### Scenario: A simple chart here

- **WHEN** the Bitcoin screen is open
- **THEN** no indicator, drawing, ruler or order book shows

### Requirement: C-39 Lines, tabs and the not live look

MUST: Draw a faint line at each price label, in the Lines colour at 60%. The chosen time tab has a 2 pt underline in the text colour, the same style as the Order history filters. Never a filled or rounded shape. When the price is not live, only candles, volume and the price line fade to 45%. Labels stay readable.

#### Scenario: Lines, tabs and the not live look

- **WHEN** the price stops being live
- **THEN** candles, volume and price line fade to 45%, and labels stay readable

### Requirement: F-83 Opening from Home

MUST: Tapping the BTC/USD card opens the Bitcoin screen with the standard iOS push. The Back button and the swipe from the left edge return to Home. Two fast taps open it once.

#### Scenario: Opening from Home

- **WHEN** the user taps the BTC/USD card twice quickly
- **THEN** the Bitcoin screen opens once, and Back returns to Home

### Requirement: F-85 Both screens agree

MUST: Home and the Bitcoin screen show the same price and status at the same moment. An order that was hidden (F-61) keeps running on every screen, and its banner (F-62) shows on whichever is open.

#### Scenario: Both screens agree

- **WHEN** the price or status changes
- **THEN** Home and the Bitcoin screen show the same value at the same moment
