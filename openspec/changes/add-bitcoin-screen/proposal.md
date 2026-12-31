# Proposal

Feature 5 of 10. Needs: 3 add-live-price.

## Why

Buying needs a screen with the price in view, and the chart needs correct candles before anyone draws them. Building the data first lets it be tested against Binance's own history.

## What Changes

- Fetching, saving and checking candles, and the chart states.
- Joining live candles to loaded ones.
- Loading older pages.
- The screen around the chart, with a placeholder for the chart itself.

## Capabilities

### New Capabilities
- `candle-data`: Loading, saving, joining and extending the past and live candles that the chart shows.
- `bitcoin-screen`: The screen for BTC/USD, with the large price, the chart area, the time tabs, Buy and Sell.

### Modified Capabilities

None.

## Impact

New: `shared/.../chart`, `iosApp/Bitcoin`, saved Binance history in `testdata/`. Adds a candle table.
