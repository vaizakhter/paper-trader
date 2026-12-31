# Spec Delta

## Purpose

The chart over the whole screen, with a ruler and, if the library allows it, drawing tools.

## ADDED Requirements

### Requirement: 3.12 Full screen layout

The app MUST match everything below.

```
 X   BTC/USD  $73,146.00 ▲  * Live
 +------------------------+--------+
 | candles                | 74,000 |
 |        A - - - - B     |        |       ruler from A to B
 |  ▲ $1,204.50 (1.65%)   | 72,000 |       its result, beside the line
 |  18 candles · 4h 30m   |        |
 | volume bars            |        |
 +------------------------+--------+
   1m   15m    1h    4h    1d    Tools
        ===
```

#### Scenario: Example

- **WHEN** full screen opens
- **THEN** its parts are those in the drawing

### Requirement: C-45 Opening and closing full screen

MUST: The full screen button is the last item in the time tab row on the Bitcoin screen: the standard iOS expand icon, 44 by 44 pt, VoiceOver "Full screen". It opens the same chart over the whole screen with the same interval, zoom and position, and fetches nothing. X closes it and carries interval, zoom and position back. The Back swipe is off here, so it cannot clash with the chart.

#### Scenario: Opening and closing full screen

- **WHEN** the user opens full screen while zoomed in and closes it
- **THEN** interval, zoom and position are the same, and nothing was fetched

### Requirement: C-46 Portrait and landscape

MUST: Full screen works in portrait and landscape and follows how the phone is held. It never forces a rotation. It has only the parts in "3.12 Full screen layout". There is no Buy or Sell. Order banners (F-62) still show. All rules for data, states, gestures and drawing in `candle-data` and `chart-drawing` apply.

#### Scenario: Portrait and landscape

- **WHEN** the phone is turned in full screen
- **THEN** the chart follows, with no Buy or Sell

### Requirement: C-47 Drawing a measurement

MUST: Ruler: choose it in Tools, then drag one finger from the first point to the second. Each point snaps sideways to the nearest candle and takes the exact price under the finger, rounded to the cent. While Ruler is on, one finger only measures: swiping through candles and the crosshair are off. Two fingers still zoom.

#### Scenario: Drawing a measurement

- **WHEN** Ruler is on and the user drags one finger
- **THEN** the points snap to candles, the chart does not move, and two fingers still zoom

### Requirement: C-48 The ruler's result

MUST: The result compares the second point with the first: price change in dollars, change in percent (rounded half away from zero to 2 decimals), number of candles between them, and time between their starts. "▲" and the buy colour for up, "▼" and the sell colour for down, "$0.00 (0.00%)" in quiet text for equal. Time shows the two largest units, such as "4h 30m" or "3d 4h", and leaves out zeros. Measuring right to left is allowed and shows the time without a minus.

#### Scenario: The ruler's result

- **WHEN** the user measures from $73,000.00 to $74,204.50 over 18 candles of 15m
- **THEN** it shows "▲ $1,204.50 (1.65%)" and "18 candles · 4h 30m"

### Requirement: C-49 A measurement stays in place

MUST: The measurement stays fixed to its candles and prices while zooming, moving and receiving live prices. A new drag replaces it. Choosing Ruler again, closing full screen or changing interval removes it. It is never saved. VoiceOver reads the result, but the ruler itself needs a finger drag.

#### Scenario: A measurement stays in place

- **WHEN** the user zooms after measuring
- **THEN** it stays on its candles, and changing interval removes it

### Requirement: C-50 The Tools menu

MUST: Tools opens a menu with, in this order: Ruler, Price line, Trend line, Moving average, RSI, MACD, Clear drawings. Everything is off at first. A tick marks what is on. Use the library's own versions and build none ourselves.

#### Scenario: The Tools menu

- **WHEN** TradingChart was chosen and Tools is opened
- **THEN** the seven items show in order with everything off

### Requirement: C-51 Price lines and trend lines

MUST: Price line: one tap places a horizontal line. Trend line: two taps place its ends. Tapping a drawing selects it; then it can be dragged or deleted with a bin button. At most 50 drawings; at 50, the two drawing tools are off. Clear drawings asks "Clear all drawings?" with Clear and Cancel, and is off when there are none.

#### Scenario: Price lines and trend lines

- **WHEN** the user taps Clear drawings
- **THEN** "Clear all drawings?" asks first

### Requirement: C-52 Fixed indicator settings

MUST: Fixed settings, with no settings screen: moving average of 20 candles, RSI of 14, MACD 12, 26, 9. RSI and MACD each open their own panel under the chart, and the candles never get less than half of the chart height.

#### Scenario: Fixed indicator settings

- **WHEN** RSI is turned on
- **THEN** it uses 14 candles in its own panel, and candles keep at least half the height

### Requirement: C-53 Drawings survive a restart

MUST: Drawings and chosen indicators are saved on the phone and return after a restart. Drawings show on every interval, because they are fixed to time and price. They are stored by the library, separate from the money database, and hold no balances or orders.

#### Scenario: Drawings survive a restart

- **WHEN** the app is restarted after drawing a line
- **THEN** the line is back, and the money database never held it

### Requirement: C-54 One file knows the library

MUST: Pin TradingChart to exactly 0.1.4. Import it in one Swift file only. That file receives finished candles and the live price from our Kotlin code and sends back only gestures and drawings. Balances, orders and prices never come from it, so replacing it changes that one file.

#### Scenario: One file knows the library

- **WHEN** the source is searched for the library's import
- **THEN** it is in one Swift file, at version 0.1.4 exactly
