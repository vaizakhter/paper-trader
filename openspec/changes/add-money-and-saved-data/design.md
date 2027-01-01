# Design

## Context

Nothing saves data yet except the sample row from setup. `add-home` removes it, when the real Home takes the place of the sample screen.

## Goals / Non-Goals

**Goals:**
- Sums that cannot use floating point by accident.
- One function that saves an order, used by the app, the tests and the fakes.

**Non-Goals:**
- The order state machine and screens (`add-trading`).
- Fees, several coins or cloud backup.

## Decisions

1. **Names for the test writer (R-3).** Tests for this feature are written against these names before the code exists.

```kotlin
value class Cents(val value: Long)
value class Satoshis(val value: Long)
value class Price(val cents: Long)            // USD cents for 1 BTC
enum class Side { Buy, Sell }
sealed interface Amount {                     // what the user asked for, always exact
    data class Usd(val cents: Cents) : Amount
    data class Btc(val satoshis: Satoshis) : Amount
}

// money
sealed interface Quote {
    data class Ok(val usd: Cents, val btc: Satoshis) : Quote
    data object TooSmall : Quote              // one side would be 0
    data object Overflow : Quote
}
fun quote(side: Side, amount: Amount, price: Price): Quote
// F-11, on the USD side of the quote. The ticket and `save` both ask this function (K-4, K-8).
// Selling the whole balance is exempt. `quote` already refuses less than 1 cent.
fun meetsMinimum(side: Side, usd: Cents, wholeBalance: Boolean): Boolean

// amounts as text, also in money (K-16). iOS gives the Region again each time the app returns (F-97).
data class Region(
    val decimalPoint: Char, val thousands: Char,
    val lastGroup: Int, val otherGroups: Int, // 3 and 3, but 3 and 2 in India
    val clock24: Boolean,
    val offsetAt: (Instant) -> Duration,      // the phone's time zone: local time minus UTC
)
fun usdText(value: Cents, region: Region): String        // "$1,234,567.89" and "-$500.00"
fun btcText(value: Satoshis, region: Region): String     // "0.00978951 BTC"
fun priceText(value: Price, region: Region): String      // like usdText
fun timeText(at: Instant, region: Region): String        // "14:32" or "2:32 PM"
fun timeWithSecondsText(at: Instant, region: Region): String   // "14:32:08" or "2:32:08 PM", for the receipt
fun dateText(at: Instant, region: Region): String        // "31 Dec 2026"
enum class AmountUnit { Usd, Btc }
// The amount, or null if the text is refused. Neither ever guesses.
fun readTyped(text: String, unit: AmountUnit, region: Region): Amount?    // F-20
fun readPasted(text: String, unit: AmountUnit, region: Region): Amount?   // F-98

// storage
data class OrderRequest(
    val id: String, val side: Side, val amount: Amount,
    val wholeBalance: Boolean,                // true only for 100%
)
// The table saves them as price_moved, under_minimum, too_small, price_lost and save_failed.
// PriceMoved: the balance is not enough at this price. A sum that overflows (F-16) is always more than
// the balance, so it is PriceMoved too. If several fit, the first of this list wins:
// PriceLost, TooSmall, UnderMinimum, PriceMoved.
enum class Reason { PriceMoved, UnderMinimum, TooSmall, PriceLost, SaveFailed }
data class SavedOrder(
    val number: Long, val id: String, val side: Side, val asked: Amount, val at: Instant,
    val outcome: Outcome,
)
sealed interface Outcome {
    data class Filled(
        val usd: Cents, val btc: Satoshis, val price: Price,
        val usdAfter: Cents, val btcAfter: Satoshis,
    ) : Outcome
    data class NotFilled(val reason: Reason) : Outcome
}
sealed interface SaveResult {
    data class Filled(val order: SavedOrder) : SaveResult
    data class NotFilled(val reason: Reason) : SaveResult
    data object Unknown : SaveResult          // the database could not be read again
}
// DoesNotMatch: the sums of F-45 are wrong. Nothing else is compared, such as a price or a gap in the numbers.
// A row that cannot be read is CannotOpen. After both, save gives Unknown and find throws, as on a closed database.
sealed interface OpenResult { data object Ready : OpenResult; data object CannotOpen : OpenResult; data object DoesNotMatch : OpenResult }
data class LastPrice(val price: Price, val at: Instant)
data class Wallet(val usd: Cents, val btc: Satoshis, val lastPrice: LastPrice?)
interface Ledger {                            // an interface because the fakes replace it (K-2)
    suspend fun open(): OpenResult
    suspend fun startFresh(): OpenResult
    val wallet: StateFlow<Wallet?>            // null until open, then changes only after a save (F-23)
    // Checks the key first (F-66). A null price means not Live: a new order is then PriceLost.
    suspend fun save(order: OrderRequest, price: Price?): SaveResult
    suspend fun saveLastPrice(last: LastPrice): Boolean   // F-25. false if it was not saved
    // null only if the table was read and the order is not there. It throws if it cannot read,
    // because a wrong "not there" could lead to a second trade (SM-5).
    suspend fun find(id: String): SavedOrder?
}
// The app's Ledger. All work runs on `dispatcher`, one call at a time (F-37, F-38).
class SqlLedger(files: DatabaseFiles, clock: Clock, dispatcher: CoroutineDispatcher) : Ledger
// The phone's part of the ledger: one version for iOS, one for tests (K-2).
// Paths are inside the app's folder, such as "paper-trader.db" and "old-data/2026-12-31T14-32-08Z".
interface DatabaseFiles {
    fun openDriver(): SqlDriver               // opens or creates paper-trader.db
    fun exists(path: String): Boolean
    fun size(path: String): Long              // 0 if the file is missing (F-27)
    fun move(from: String, to: String)        // makes missing folders, and fails if `to` exists
}

// SM-1, in app
sealed interface DatabaseState {
    data object Opening : DatabaseState
    data object Ready : DatabaseState
    data class Failed(val problem: DataProblem) : DatabaseState
}
enum class DataProblem { CannotOpen, DoesNotMatch }
sealed interface DatabaseEvent {
    data object OpenOK : DatabaseEvent
    data class OpenFailed(val problem: DataProblem) : DatabaseEvent
    data object ReadFailed : DatabaseEvent    // goes to Failed(CannotOpen)
    data object Retry : DatabaseEvent
    data object ResetConfirmed : DatabaseEvent
}
fun next(state: DatabaseState, event: DatabaseEvent): DatabaseState
// F-25, in app: true if the last save was 5 s ago or more, there was none, or it lies in the future
// because the phone's clock was set back
fun lastPriceIsDue(now: Instant, savedAt: Instant?): Boolean
```

The tables, for tests that write directly:

| Table | Columns |
|---|---|
| `wallet`, always one row | `usd`, `btc`, `last_price`, `last_price_at` |
| `orders` | `number`, `id`, `status`, `reason`, `side`, `asked_unit` (`usd` or `btc`), `asked`, `usd`, `btc`, `price`, `at`, `usd_after`, `btc_after` |

Amounts are whole cents and satoshis, and times are UTC milliseconds. The version of the database is `PRAGMA user_version`, now 1.

2. **Multiply first, divide last, on whole numbers.** BTC = cents x 100,000,000 / price. The remainder decides rounding up. Overflow is checked before multiplying.
3. **The rules are also in the database.** Checks on the tables refuse negative balances, empty amounts and repeated keys, so wrong code cannot save them.
4. **Balances are saved and also replayed.** Reading only the balance is fast, and the replay at opening proves it. Working balances out from the ledger every time was rejected, because it gets slower with each order.
5. **There is no upgrade code.** This is the first version of the database, so there is nothing to upgrade from.

Every example must fail for at least one planted bug. "Sell $100" catches normal rounding, which "Sell $200" lets pass. "Buy 0.2 BTC" catches floating point, which the other rows let pass.

Bugs to plant for MT-10: round in the user's favour; use normal rounding; always round up; always round down; use floating point; skip the minimum; skip the balance recheck; allow a repeated order ID; use an old balance from memory; use the popup's opening price; save without a transaction; count a not filled order in the replay; save an unknown result as not filled; check the key last; ask for a live price before checking the key; check the key outside the transaction; accept a repeated key with a changed amount.

**Database settings in tests:** MT-2, MT-3, MT-4 and T-17 use `synchronous=OFF`, because they test sums and order, not power loss. At about 4 ms per safe save, 50,000 orders would take over 3 minutes and 1,000,000 over an hour, which does not fit the gates. MT-5, MT-6, MT-7 and T-6 use the real settings (F-39).

When a fuzz test fails, it prints its seed. Rerun with that seed, fix the cause, and keep that case as a permanent test.

6. **Start fresh can be finished later (F-35).** The files first go into `old-data/unfinished/`, and renaming that folder to the time is the last step. So the next opening sees from the folder alone that a move was cut off. Deciding by which files are missing was rejected, because SQLite also makes and removes `-wal` and `-shm` by itself.

## Risks / Trade-offs

- [Floating point slips in through a helper] → `tools/rules.sh` searches for it, and the example "Buy 0.2 BTC" fails.
- [`fullfsync` cannot be proven without cutting power] → Say so, and never claim it is proven.
