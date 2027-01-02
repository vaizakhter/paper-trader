# Spec Delta

## Purpose

Drawing the candles, and moving through them with touch or VoiceOver.

## ADDED Requirements

### Requirement: C-35 The chart tool is chosen by test

MUST: Draw the chart with SwiftUI `Canvas`. It won the simulator test in this change's design. Before release, the same checks run on a real iPhone (CT-9). If `Canvas` fails there, stop and ask the owner. Data rules (C-1 to C-15, 3.2, C-41 to C-44) and the ruler calculation (C-48) are our own code and never depend on the tool.

#### Scenario: The chart tool is chosen by test

- **WHEN** the checks in this change's design have not passed on a real iPhone
- **THEN** the app is not released

### Requirement: C-16 How the chart's height is shared

MUST: Candle area takes about 75% of the chart height, volume 15%, time labels 10%.

#### Scenario: How the chart's height is shared

- **WHEN** the chart is 400 points high
- **THEN** candles take about 300, volume 60 and time labels 40

### Requirement: C-17 Candle shape and colour

MUST: A candle is a body from open to close and a thin line from low to high. Green if close is equal to or above open, otherwise red.

#### Scenario: Candle shape and colour

- **WHEN** a candle closes at its opening price
- **THEN** it is drawn in the rising colour

### Requirement: C-18 Candles are always visible

MUST: The body is 70% of its slot and never under 1 pixel wide or 1 pixel tall, so a candle with equal open and close still shows.

#### Scenario: Candles are always visible

- **WHEN** open and close are equal
- **THEN** the body is still 1 pixel high

### Requirement: C-19 Round numbers on the price scale

MUST: The price scale uses round numbers (steps of 1, 2 or 5 times a power of ten, such as 500 or 1,000), and shows 2 to 5 lines: use the smallest step that gives at most 5. It fits the highest and lowest candle on screen, plus 6% space. If all prices are equal, use 0.1% of the price as the range. The labels show cents only when the step is under $1.

#### Scenario: Round numbers on the price scale

- **WHEN** visible prices run from $71,480 to $74,210
- **THEN** 72,000, 73,000 and 74,000 show, with 6% space, because steps of 500 would give 6 lines

#### Scenario: Steps under $1

- **WHEN** visible prices run from $71,480.10 to $71,481.30
- **THEN** the labels show cents, such as 71,480.50

### Requirement: C-20 Live price line

MUST: A dashed line marks the live price, with no label, because the price is written above the chart. If it is outside the visible range, keep the line at the nearest edge.

#### Scenario: Live price line

- **WHEN** the live price is above the visible range
- **THEN** the dashed line stays at the top edge

### Requirement: C-21 Volume bars

MUST: Volume bars match their candle's colour and are scaled to the largest volume on screen.

#### Scenario: Volume bars

- **WHEN** the largest volume on screen is 80 BTC
- **THEN** its bar is full height and the others are in proportion

### Requirement: C-22 Time labels

MUST: Time labels use the phone's time zone and never overlap. They stand at round times: steps of 5, 10, 15 or 30 minutes, 1, 2, 3, 6 or 12 hours, or 1, 2, 5, 10, 20 or 50 days. Use the smallest step that fits at most 5 times on the screen and leaves room for each label, so about 4 show. If no candle starts at a round time, the next candle has the label, with its own time. With steps under a day, show the date where the day changes. With steps of days, every label is a date, and the steps are counted from 1 January 1970, so a swipe never moves a label to another day. A time that would touch a date is left out, and so is a label that would be cut off at the side. The 1d chart shows UTC dates, because Binance's day starts at 00:00 UTC.

#### Scenario: Time labels

- **WHEN** the 15m chart crosses midnight
- **THEN** the date shows there and no labels overlap

#### Scenario: Round times

- **WHEN** the 15m chart shows 50 candles on an iPhone
- **THEN** the labels are 3 hours apart, such as 06:00, 09:00 and 12:00

### Requirement: C-23 No blank space for gaps

MUST: Where Binance has no candles, draw the neighbours side by side with no blank space.

#### Scenario: No blank space for gaps

- **WHEN** Binance has no candles for 80 minutes
- **THEN** the candles before and after are side by side

### Requirement: C-31 Only visible candles are drawn

MUST: Draw only the candles on screen plus 2 on each side.

#### Scenario: Only visible candles are drawn

- **WHEN** 50 of 300 candles are on screen
- **THEN** at most 54 are drawn

### Requirement: C-32 Redraw speed

MUST: Live updates redraw at most 4 times a second. Gestures redraw at full speed.

#### Scenario: Redraw speed

- **WHEN** 20 updates arrive in a second
- **THEN** the chart redraws at most 4 times, while a pinch redraws at full speed

### Requirement: C-38 The information line

MUST: During a crosshair (C-27), one line at the top of the chart shows that candle's time, open, high, low and close in whole dollars, with the letters O, H, L and C: "14:00  O $50,075  H $60,000  L $49,234  C $51,075". On 1h and 4h the day stands before the time, without the year, such as "3 Jan, 04:00". On 1d only the UTC date shows, with the year (C-22). The text has the size of chart labels, and gets smaller where it does not fit, so nothing is cut. The large price stays live. The same line shows "Updated 14:32" and "Could not refresh" (3.2), only in `Refreshing` and `Outdated`. The crosshair wins if both apply.

#### Scenario: The information line

- **WHEN** the user holds a finger on a candle
- **THEN** its time, open, high, low and close show in one line, and the large price stays live

### Requirement: F-84 Small candles on Home

MUST: The card is one compact row. On its right are the newest 20 candles of the shared chart (C-1), live, 88 by 44 pt, scaled to their own highest and lowest price. At accessibility text sizes the candles move under the price and keep their size. No price scale, volume, time labels or gestures. Draw all candles as one picture, never one view per candle, at the speed limit in C-32. Do not redraw while another screen covers Home; draw the newest state on return. `Loading`: a gray shape that pulses. `Failed`: the card without candles, and it still opens. All other chart states show the candles without a message. With no price yet, show "--".

This is core: the app is pointless without it.

#### Scenario: Small candles on Home

- **WHEN** Home is open and live
- **THEN** the newest 20 candles show at 88 by 44 pt, drawn as one picture

### Requirement: C-25 Pinch to zoom

MUST: Pinch: Zoom from 20 to 150 candles, starting at 50. The point between the fingers stays in place. With fewer candles than that, show them all.

#### Scenario: Pinch to zoom

- **WHEN** the user pinches around a candle
- **THEN** that candle stays between the fingers, with 20 to 150 candles on screen

### Requirement: C-26 Swipe to move

MUST: Swipe left or right: Move through the candles and stop at both ends. After a quick swipe the chart glides on and slows down (C-55). Near the oldest loaded candle, load older ones (C-41).

#### Scenario: Swipe to move

- **WHEN** the user swipes to the newest candle and further
- **THEN** the chart stops at the end

### Requirement: C-27 Hold for the crosshair

MUST: Press and hold for 0.3 s: Show a crosshair with open, high, low, close and time. Moving the finger moves the crosshair. It disappears on release. While it shows, a new candle does not move the view (C-29).

#### Scenario: Hold for the crosshair

- **WHEN** the user holds for 0.3 s, moves and lets go
- **THEN** the crosshair follows and then disappears

### Requirement: C-28 The Latest button

MUST: "Latest" button: Shown only when the newest candle is off screen. Moves back to it. It never appears while a finger is on the chart or while the chart glides (C-55), only after that ends. A button that already shows stays while the newest candle is off screen.

#### Scenario: The Latest button

- **WHEN** the newest candle is off screen and the user taps "Latest"
- **THEN** the chart moves back to it and the button goes away

#### Scenario: A finger is on the chart

- **WHEN** the newest candle leaves the screen while a finger is on the chart, by a swipe or because a new candle arrives
- **THEN** the "Latest" button does not appear before the finger is lifted

#### Scenario: A new candle while the chart glides

- **WHEN** the newest candle is on screen, the chart glides, and a new candle arrives
- **THEN** the "Latest" button does not appear while the chart glides

### Requirement: C-29 New candles do not move the view

MUST: If the newest candle is on screen, follow it. If the user has scrolled back, a new candle or a refresh must not move what they are looking at. While a finger moves or zooms the chart, holds the crosshair (C-27), or the chart glides (C-55), a new candle does not move the view either. When that stops, follow again if the view shows the newest candle, or the one that was newest when it began.

#### Scenario: New candles do not move the view

- **WHEN** the user has scrolled back and a new candle arrives
- **THEN** the view does not move

#### Scenario: A new candle during a glide

- **WHEN** the newest candle is on screen, the chart glides, and a new candle arrives
- **THEN** the view does not jump, and it follows the newest candle again when the glide stops

#### Scenario: A new candle during the crosshair

- **WHEN** the newest candle is on screen, the user holds the crosshair, and a new candle arrives
- **THEN** the candles stay still under the finger, and the chart follows the newest candle again on release

### Requirement: C-30 Changing interval resets the view

MUST: Changing interval returns to the newest candle and 50 on screen.

#### Scenario: Changing interval resets the view

- **WHEN** the user is scrolled back at 100 candles and taps 1h
- **THEN** the newest 50 candles show

### Requirement: C-33 What is animated

MUST: Animate only the last candle moving to its new price (0.2 s) and the jump to latest. Do not animate loading, interval changes or pinch. The glide after a swipe (C-55) is movement the user started, not an animation, so it is allowed.

#### Scenario: What is animated

- **WHEN** the live price changes
- **THEN** only the last candle moves, in 0.2 s

### Requirement: C-34 Reduce Motion

MUST: With Reduce Motion on, animate nothing. The glide stays, as in iOS lists.

#### Scenario: Reduce Motion

- **WHEN** Reduce Motion is on
- **THEN** nothing is animated, and the glide after a swipe still works

### Requirement: C-37 VoiceOver on the chart

MUST: VoiceOver reads the interval, live price, and the high, low and change on screen. It offers zoom in, zoom out and latest as actions. Details say "up" or "down", so colour is not the only sign.

#### Scenario: VoiceOver on the chart

- **WHEN** VoiceOver reaches the chart
- **THEN** it reads interval, price, high, low and change with "up" or "down", and offers zoom in, zoom out and latest

### Requirement: C-40 One finger, one action

MUST: Any one-finger drag that starts on the chart: Goes to the scroll or the candles, never both, as in 3.3.

#### Scenario: One finger, one action

- **WHEN** a drag starts mostly sideways and then turns down
- **THEN** the candles move and the page does not scroll

### Requirement: C-44 Older page feedback

MUST: While a page loads, show a small spinner at the left edge of the chart. If it fails, show "Couldn’t load older candles" and Retry there, only while that edge is on screen. Do not retry by itself. At the end, show nothing. The live chart keeps working in every case.

#### Scenario: Older page feedback

- **WHEN** an older page fails
- **THEN** "Couldn’t load older candles" and Retry show at the left edge, and the live chart keeps working

### Requirement: C-55 Glide after a swipe

MUST: Glide after a quick swipe: Slows down at the normal iOS scrolling rate (0.998 per millisecond). Any touch, a time tab, "Latest" or opening another screen stops it. At either end it stops without a bounce. If it reaches the oldest loaded candle while older ones are loading, it stops there and does not start again by itself. A new live candle or an added page does not change its speed or make it jump.

#### Scenario: Glide after a swipe

- **WHEN** the user swipes quickly and lets go, then touches the chart
- **THEN** it glides and slows down, and stops at the touch

### Requirement: N-9 Smooth scrolling

MUST: Chart scrolling: Hitch time under 5 ms/s. If this is missed: fix before release.

#### Scenario: Smooth scrolling

- **WHEN** 150 candles are swiped on an iPhone during live updates
- **THEN** hitch time is under 5 ms per second
