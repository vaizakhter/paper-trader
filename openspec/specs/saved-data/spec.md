# saved-data Specification

## Purpose

What is kept on the phone, how orders are saved exactly once, and how balances are proven to match the history.

## Requirements

### Requirement: B-3 New users start with $10,000.00

MUST: Start a new user with $10,000.00 and 0 BTC.

This is core: the app is pointless without it.

#### Scenario: New users start with $10,000.00

- **WHEN** the app opens for the first time
- **THEN** balances are $10,000.00 and 0.00000000 BTC

### Requirement: B-8 Data survives a restart

MUST: Save balances, portfolio value and trade history in an on-device database. They survive a restart.

This is core: the app is pointless without it.

#### Scenario: Data survives a restart

- **WHEN** the user buys, closes the app fully and opens it
- **THEN** both balances and the order are the same

### Requirement: F-22 The database refuses negative balances

MUST: The database itself rejects negative balances.

#### Scenario: The database refuses negative balances

- **WHEN** a write of -1 cent is attempted directly
- **THEN** the database rejects it

### Requirement: F-34 Database in a safe folder

MUST: Keep the database in the app's `Application Support` folder, never in a cache or temporary folder. iOS can clear those by itself.

#### Scenario: Database in a safe folder

- **WHEN** the database path is checked
- **THEN** it is in `Application Support`, not in a cache or temporary folder

### Requirement: F-39 Safe SQLite settings are confirmed

MUST: Open SQLite with `journal_mode=WAL`, `synchronous=FULL` and `fullfsync=ON`. Read the settings back after opening. If any is different, treat it as a failed open.

#### Scenario: Safe SQLite settings are confirmed

- **WHEN** `synchronous` reads back as anything but `FULL`
- **THEN** the open counts as failed

### Requirement: F-37 Never on the main thread

MUST: Never read or write the database on the main thread.

#### Scenario: Never on the main thread

- **WHEN** a database call is made from the main thread in a test
- **THEN** the test fails

### Requirement: F-38 One save at a time

MUST: Use one database writer. Saves run one after another.

#### Scenario: One save at a time

- **WHEN** two orders are saved at the same moment
- **THEN** they run one after the other, and both results are right

### Requirement: F-27 No reset without asking

MUST: Never delete or reset saved data without the user confirming.

#### Scenario: No reset without asking

- **WHEN** the database cannot open
- **THEN** nothing is deleted or moved until the user confirms Start fresh

#### Scenario: Only the main file is gone

- **WHEN** the main file is missing or empty, but a `-wal` file with data is still there
- **THEN** it counts as a failed open, and no new balance is created

### Requirement: F-35 Start fresh keeps old files together

MUST: Start fresh closes the database, then moves the main file and its `-wal` and `-shm` files together into `Application Support/old-data/<UTC time>/`. Moving only the main file can lose recent trades. If the app is killed or a move fails halfway, the next opening finishes the move before it creates anything new. The time is when the move is finished, written like `2026-12-31T14-32-08Z`. If that folder exists, add `-2`, `-3` and so on. Never overwrite old data.

#### Scenario: Start fresh keeps old files together

- **WHEN** the user confirms Start fresh
- **THEN** the main, `-wal` and `-shm` files are in `old-data/<UTC time>/`, and a new database starts

#### Scenario: Start fresh is cut off

- **WHEN** the app is killed after only the main file moved
- **THEN** the next opening moves the other files into the same folder, and only then starts a new database

#### Scenario: Two at the same second

- **WHEN** Start fresh runs twice in the same second
- **THEN** both sets of old files are kept, the second in a folder ending in `-2`

### Requirement: F-25 Saving the last price sparingly

MUST: Save the last price, value and time at most every 5 s, with each trade, and on entering background. Never save every price. The shared app logic decides when, not the ledger. If a save fails, keep the last saved price and try again when the next one is due.

#### Scenario: Saving the last price sparingly

- **WHEN** 1,000 prices arrive in 5 s
- **THEN** the price is saved at most once in that time, and once more on entering background

#### Scenario: The last price cannot be saved

- **WHEN** the disk is full while the last price is saved
- **THEN** the app keeps running, trading is not blocked, and the newest price is saved the next time it is due

### Requirement: SM-1 Database states

The app MUST match everything below.

Start: `Opening`

| State | OpenOK | OpenFailed | ReadFailed | Retry | ResetConfirmed |
|---|---|---|---|---|---|
| Opening | Ready | Failed | - | - | - |
| Ready | - | - | Failed | - | - |
| Failed | - | - | - | Opening | Opening |

- `OpenFailed` includes wrong settings (F-39) and balances that do not match the replayed history (X-16).
- `ReadFailed` means the database could not be read again after a save error (see SM-5).
- What `Failed` shows is in F-94 and F-95. `ResetConfirmed` is Start fresh in the question. It moves the old files aside (F-35) and never deletes them.
- Nothing can trade outside `Ready`.

#### Scenario: Example

- **WHEN** the database is `Failed` and the user taps Try again
- **THEN** the state is `Opening`, then `Ready` or `Failed`

### Requirement: Accepted limits of saved data

The app MUST match everything below.

**Accepted limits:** no cloud sync, no cloud backup of our own, and no encryption, because this is play money. `fullfsync` protects against sudden power loss, but we cannot test real power loss, so never claim it is proven.

#### Scenario: Example

- **WHEN** the README and app text are read
- **THEN** neither claims cloud backup, encryption or proven safety against power loss

### Requirement: X-12 Database cannot open

MUST: Database cannot open. The app does this: Block trading, keep the file. The user sees: "Couldn’t open your data", Try again or Start fresh (F-94).

#### Scenario: Database cannot open

- **WHEN** the file is damaged
- **THEN** trading is blocked, the file is kept, and the user can try again or start fresh

#### Scenario: Database from a newer version, or read-only

- **WHEN** the file was saved by a newer version of the app, or cannot be written to
- **THEN** it counts as a failed open, the file is not deleted, and no saved data in it is changed

### Requirement: F-17 Every order has its own key

MUST: Every order has an idempotency key: a random UUID, also its order ID. The same key can never create a second order, however many times it is sent. The rules are in F-66 to F-69.

#### Scenario: Every order has its own key

- **WHEN** the same order is sent 100 times
- **THEN** exactly one order exists

### Requirement: F-21 Trade, balances and price saved together

MUST: Save the trade, both balances and last price in one transaction.

#### Scenario: Trade, balances and price saved together

- **WHEN** the save fails after the order row is written
- **THEN** no order row, balance or price from it remains

### Requirement: F-29 Every field of an order is saved

MUST: Save every field in "Fields of a saved order" for each order. The database itself rejects a filled order with an empty or zero amount, and a not filled order that has a price or a balance. Write "is not empty" checks as well as "above 0" checks: SQLite lets an empty value pass "above 0".

#### Scenario: Every field of an order is saved

- **WHEN** a filled order with an empty amount is written directly
- **THEN** the database rejects it

### Requirement: Fields of a saved order

The app MUST match everything below.

The ledger is the saved list of orders, shown on the Order history page. A **trade** is a filled order. Only trades change balances, and they prove that the balances are right (M-2). Filled and not filled orders share one table and one number sequence, so paging stays simple. The paging rules in `order-history` apply to every saved order. The running order is not in the table and not counted in a page.

| Field | Saved as | Example |
|---|---|---|
| Order number | Integer that always increases | 12 |
| Status | `filled` or `not_filled` | filled |
| Reason | Only if not filled: `price_moved`, `under_minimum`, `too_small`, `price_lost` or `save_failed` | empty |
| Amount asked for | The exact side (M-4), in cents or satoshis, with its unit | $500.00 |
| Order ID | The idempotency key. Unique text (UUID), never empty | Used by M-7 |
| Side | `buy` or `sell` | buy |
| USD amount | Whole cents. Empty if not filled | $500.00 |
| BTC amount | Whole satoshis. Empty if not filled | 0.00978951 BTC |
| Price used | Whole cents. Empty if not filled | $51,075.05 |
| Time | UTC milliseconds, shown in the phone's time zone | 31 Dec 2026, 14:32:08 |
| USD after the trade | Whole cents. Empty if not filled | $9,500.00 |
| BTC after the trade | Whole satoshis. Empty if not filled | 0.00978951 BTC |

#### Scenario: Example

- **WHEN** a $500 buy fills at $51,075.05
- **THEN** every field in the table is saved with the value in the Example column

### Requirement: F-30 Orders are never changed or deleted

MUST: Never edit or delete a saved order. The app has no code that does so.

#### Scenario: Orders are never changed or deleted

- **WHEN** the source and SQL are scanned
- **THEN** no code edits or deletes an order

### Requirement: F-65 Not filled orders are saved too

MUST: Save a not filled order with its reason, in its own save after the trade is rolled back. If that save also fails, show the result as usual and do not retry. The app then does not send this key again: a new Confirm is a new order with a new key. Never save an unknown result as not filled.

#### Scenario: Not filled orders are saved too

- **WHEN** an order is refused because the price moved
- **THEN** it is saved as not filled with its reason, and balances are unchanged

### Requirement: F-66 The key is checked first

MUST: Check the key first, before price, balance or minimum, inside the same database transaction that saves the order. If the key is already saved, return the saved result and change nothing. This needs no live price. Only a new order needs one, and without it the new order is saved as not filled with `price_lost`.

#### Scenario: The key is checked first

- **WHEN** a saved key is sent again after the balance ran out
- **THEN** the first result comes back, not "not enough"

#### Scenario: A finished order arrives again without a live price

- **WHEN** a filled order is sent again while the price is not `Live`
- **THEN** its saved "filled" result comes back, and balances do not change

#### Scenario: A new order arrives without a live price

- **WHEN** an order with a new key is sent while the price is not `Live`
- **THEN** it is saved as not filled with `price_lost`, and balances do not change

### Requirement: F-68 A key cannot be reused for another order

MUST: Same key with a different side, amount or unit: refuse it with `save_failed` and change nothing, not even a new row. Only wrong code can do this. The screen shows the "Save failed" result. The price is not compared, because each order uses the price at its own Confirm.

#### Scenario: A key cannot be reused for another order

- **WHEN** the key of a $500 buy is sent with $600
- **THEN** it is refused, and nothing changes

### Requirement: F-69 The database blocks a second copy

MUST: The database column is unique and cannot be empty, so a second copy is impossible even if the code is wrong.

#### Scenario: The database blocks a second copy

- **WHEN** a second row with the same key is written directly
- **THEN** the database rejects it

### Requirement: When the same order arrives twice

The app MUST match everything below.

**When the same order arrives twice**

| Case | Result |
|---|---|
| Double tap on Confirm, or the same order from two threads | One order. Both get the same result. |
| Sent again after it filled | The saved result, also when the price is not live. Balances do not change. |
| Sent again after it was not filled | The saved "not filled" result. It does not run again. |
| App killed before the save finished | Nothing was saved. The app never resends by itself. |
| App killed after the save finished | The order is on the Order history page. |
| Result unknown | Look for the key in the database (X-11). Never send the order again. |
| Try again or Change amount after a failure | A new order with a new key. This is safe, because the first order is known not to have filled. |
| Two orders for the same amount, made on purpose | Two keys, two orders. Never block an order because it looks like the last one. |

#### Scenario: Example

- **WHEN** each case in the table happens
- **THEN** the result is the one in the table

### Requirement: M-1 Balances are never negative

MUST: No balance is ever negative.

#### Scenario: Balances are never negative

- **WHEN** 1,000,000 random orders run
- **THEN** no balance was ever below zero

### Requirement: M-2 Balances equal the replayed history

MUST: Balances always equal the starting $10,000.00 and 0 BTC plus every saved trade replayed in order, to the exact cent and satoshi.

#### Scenario: Balances equal the replayed history

- **WHEN** every saved trade is replayed from $10,000.00 and 0 BTC
- **THEN** the result equals the saved balances exactly

### Requirement: M-6 A failed order changes nothing

MUST: A rejected or failed order changes nothing.

#### Scenario: A failed order changes nothing

- **WHEN** an order is rejected or its save fails
- **THEN** both balances are exactly as before

### Requirement: M-7 One key executes once

MUST: One idempotency key can execute once at most.

#### Scenario: One key executes once

- **WHEN** one key is sent from four threads at once
- **THEN** it executes once and all four get the same result

### Requirement: M-8 All or nothing

MUST: The trade and both balances are saved together or not at all. Once a receipt is shown, that trade survives the app being killed.

#### Scenario: All or nothing

- **WHEN** the app is killed at any point during a save
- **THEN** after opening, the trade and both balances are all there or all absent

### Requirement: M-10 Balances are read inside the save

MUST: Balances for a trade are read from the database inside the same transaction, never from the screen or memory.

#### Scenario: Balances are read inside the save

- **WHEN** the balance in memory is out of date
- **THEN** the order uses the balance from the database

### Requirement: X-9 App killed during a trade

MUST: App killed during a trade. The app does this: Transaction is fully saved or not saved. The user sees: Correct balances on next open.

#### Scenario: App killed during a trade

- **WHEN** the app is killed while saving
- **THEN** the next open shows correct balances

### Requirement: X-15 Phone clock changes

MUST: Phone clock changed. The app does this: Trade order is unaffected. The user sees: Nothing.

#### Scenario: Phone clock changes

- **WHEN** the clock is set back one day between two orders
- **THEN** the newer order still has the higher number and stays first

### Requirement: F-24 Order by number, not by time

MUST: Order the history by sequence number, newest first. Changing the phone clock must not reorder them.

#### Scenario: Order by number, not by time

- **WHEN** two orders have the same time
- **THEN** the one saved later comes first

### Requirement: F-31 Only filled orders count

MUST: Replay for M-2 and X-16 reads filled orders only. A not filled order never affects a balance.

#### Scenario: Only filled orders count

- **WHEN** a not filled order is in the ledger
- **THEN** the replay ignores it

### Requirement: F-45 Every trade is checked

MUST: The check that balances match the ledger (M-2, X-16) covers every trade, not only loaded pages. It starts at $10,000.00 and 0 BTC and adds the filled orders one by one in the order of their numbers. After each one the sums must equal the balances saved with that order, and at the end the saved balances. It runs without holding all trades in memory.

#### Scenario: Every trade is checked

- **WHEN** 100,000 orders are saved
- **THEN** the check covers all of them without holding them all in memory

### Requirement: X-16 Balances do not match the history

MUST: Balances do not match replayed history. The app does this: Block trading, keep all data. The user sees: "Let’s check your data", Try again or Start fresh (F-94).

#### Scenario: Balances do not match the history

- **WHEN** a balance is changed directly in the file
- **THEN** trading is blocked and all data is kept
