# money Specification

## Purpose

The sums of the app: how amounts are stored, traded and rounded, so that no cent or satoshi is lost.

## Requirements

### Requirement: F-13 Whole cents and satoshis only

MUST: Money is whole cents, BTC is whole satoshis, both 64-bit integers. No floating point.

#### Scenario: Whole cents and satoshis only

- **WHEN** the money code is scanned
- **THEN** no floating-point type is found

### Requirement: F-14 Buying rounds against the user

MUST: Buy in USD: spend exactly that USD, round the BTC received down. Buy in BTC: receive exactly that BTC, round the USD cost up.

#### Scenario: Buying rounds against the user

- **WHEN** the user buys $500.00 at $51,075.05
- **THEN** they get 0.00978951 BTC, and buying 0.01 BTC costs $510.76

### Requirement: F-15 Selling rounds against the user

MUST: Sell in BTC: sell exactly that BTC, round the USD received down. Sell in USD: receive exactly that USD, round the BTC used up.

#### Scenario: Selling rounds against the user

- **WHEN** the user sells 0.005 BTC at $51,075.05
- **THEN** they get $255.37, and selling for $200.00 uses 0.00391581 BTC

### Requirement: F-16 Overflow rejects the trade

MUST: Arithmetic overflow rejects the trade.

#### Scenario: Overflow rejects the trade

- **WHEN** a sum would pass the largest 64-bit number
- **THEN** the trade is rejected and nothing changes

### Requirement: F-11 Minimum order of $5.00

MUST: Minimum order is $5.00, measured on the USD side of the order at the execution price; exactly $5.00 is allowed. The 100% Sell button is exempt if it returns at least $0.01, so a small balance can always be sold.

#### Scenario: Minimum order of $5.00

- **WHEN** orders of $4.99 and $5.00 are checked
- **THEN** $4.99 is refused and $5.00 is accepted, while selling 100% of a balance worth $0.40 is accepted

### Requirement: M-3 Trades never create value

MUST: A trade never creates value. At its own price, rounding costs the user less than 1 cent.

#### Scenario: Trades never create value

- **WHEN** any amount is traded at any price
- **THEN** the user never gains from rounding and loses less than 1 cent

### Requirement: M-4 The typed amount is exact

MUST: The amount the user typed is executed exactly. Only the other side is rounded.

#### Scenario: The typed amount is exact

- **WHEN** the user buys exactly $500.00
- **THEN** exactly $500.00 is taken, and only the BTC side is rounded

### Requirement: M-5 100% leaves nothing behind

MUST: 100% Buy leaves exactly $0.00. 100% Sell leaves exactly 0 BTC.

#### Scenario: 100% leaves nothing behind

- **WHEN** the user buys with 100% of $10,000.00
- **THEN** the USD balance is exactly $0.00

### Requirement: Worked money examples

The app MUST match everything below.

Worked examples at $51,075.05:

| Order | USD | BTC |
|---|---|---|
| Buy $500 | 500.00 | 0.00978951 |
| Buy 0.01 BTC | 510.76 | 0.01000000 |
| Sell $200 | 200.00 | 0.00391581 |
| Sell $100 | 100.00 | 0.00195791 |
| Buy 0.2 BTC (sum only, it costs more than $10,000) | 10,215.01 | 0.20000000 |
| Sell 0.005 BTC | 255.37 | 0.00500000 |

#### Scenario: Example

- **WHEN** each row is calculated at $51,075.05
- **THEN** the result equals the table to the cent and the satoshi
