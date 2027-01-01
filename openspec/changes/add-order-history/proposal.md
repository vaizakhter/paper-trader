# Proposal

Feature 7 of 11. Needs: 2 add-money-and-saved-data, 6 add-trading.

## Why

The history proves to the user where their balance came from, including orders that did not go through.

## What Changes

- Reading the ledger page by page.
- Cards, days, filters and details.

## Capabilities

### New Capabilities
- `order-history`: The list of every order, filled or not, with paging, filters, days and details.

### Modified Capabilities

None.

## Impact

New: `iosApp/OrderHistory`, paging queries in `shared/.../storage`, and the Order history row on Home.
