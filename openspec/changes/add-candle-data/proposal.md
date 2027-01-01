# Proposal

Feature 8 of 11. Needs: 3 add-live-price.

## Why

The chart needs correct candles before anyone draws them. Building the data first lets it be tested against Binance's own history.

## What Changes

- Fetching, saving and checking candles, and the chart states.
- Joining live candles to loaded ones.
- Loading older pages.

## Capabilities

### New Capabilities
- `candle-data`: Loading, saving, joining and extending the past and live candles that the chart shows.

### Modified Capabilities

None.

## Impact

New: `shared/.../chart`, saved Binance history in `testdata/`. Adds a candle table.
