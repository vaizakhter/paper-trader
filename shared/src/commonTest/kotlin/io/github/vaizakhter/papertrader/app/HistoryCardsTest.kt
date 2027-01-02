package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Region
import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.orders.DayHeading
import io.github.vaizakhter.papertrader.orders.DayHeading.On
import io.github.vaizakhter.papertrader.orders.DayHeading.Today
import io.github.vaizakhter.papertrader.orders.DayHeading.Yesterday
import io.github.vaizakhter.papertrader.orders.btc
import io.github.vaizakhter.papertrader.orders.usd
import io.github.vaizakhter.papertrader.storage.OrderFilter
import io.github.vaizakhter.papertrader.storage.Reason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class HistoryCardsTest {
    private val minus5 = STEP_REGION.copy(offsetAt = { (-5).hours })

    // Summer time in Germany started on 29 March 2026 at 01:00 UTC.
    private val germanSpring: Region =
        STEP_REGION.copy(
            offsetAt = { if (it < Instant.parse("2026-03-29T01:00:00Z")) 1.hours else 2.hours },
        )

    private fun HistoryApp.assertHeadings(vararg expected: Pair<Long, DayHeading?>) =
        assertEquals(expected.toList(), headings)

    // 0.005 BTC at $51,210.00 is $256.05: $10,256.05 and 0.00500000 BTC after it.
    // $500.00 at $51,075.05 is 0.00978951 BTC (B-4): $9,756.05 and 0.01478951 BTC after it.
    @Test
    fun `M-11 a filled card has the values and balances of its own order`() =
        historyTest(
            btcSats = 1_000_000,
            seed = {
                given(Side.Sell, btc(500_000), 5_121_000, "2026-12-31T10:21:07Z")
                given(Side.Buy, usd(50_000), STEP_PRICE, "2026-12-31T14:32:08Z")
            },
        ) {
            val sell =
                OrderCard(
                    number = 1,
                    heading = null,
                    side = Side.Sell,
                    time = "10:21",
                    outcome =
                        CardOutcome.Filled(
                            price = "$51,210.00",
                            quantity = "0.00500000",
                            total = "$256.05",
                            receipt =
                                OrderStep.Filled(
                                    side = Side.Sell,
                                    quantity = "-0.00500000 BTC",
                                    price = "$51,210.00",
                                    total = "+$256.05",
                                    time = "31 Dec 2026, 10:21:07",
                                    usd = "$10,256.05",
                                    btc = "0.00500000 BTC",
                                ),
                        ),
                )
            val buy =
                OrderCard(
                    number = 2,
                    heading = Today,
                    side = Side.Buy,
                    time = "14:32",
                    outcome =
                        CardOutcome.Filled(
                            price = "$51,075.05",
                            quantity = "0.00978951",
                            total = "$500.00",
                            receipt =
                                OrderStep.Filled(
                                    side = Side.Buy,
                                    quantity = "+0.00978951 BTC",
                                    price = "$51,075.05",
                                    total = "-$500.00",
                                    time = "31 Dec 2026, 14:32:08",
                                    usd = "$9,756.05",
                                    btc = "0.01478951 BTC",
                                ),
                        ),
                )

            act { openHistory() }
            assertEquals(listOf(buy, sell), cards)

            trade()
            assertEquals(listOf(buy.copy(heading = null), sell), cards.drop(1))
        }

    @Test
    fun `M-11 the card of a new order has the same receipt as the Order filled screen`() =
        historyTest {
            act { openHistory() }

            trade()

            val outcome = cards.single().outcome as CardOutcome.Filled
            assertEquals<OrderStep?>(app.order.value, outcome.receipt)
            assertEquals("$9,500.00", outcome.receipt.usd)
            assertEquals("0.00978951 BTC", outcome.receipt.btc)
        }

    @Test
    fun `F-32 a not filled card has the amount as it was asked and the full time`() =
        historyTest(
            seed = {
                given(
                    Side.Sell,
                    usd(50_000),
                    at = "2026-12-31T09:05:03Z",
                    reason = Reason.PriceLost,
                )
                given(
                    amount = btc(17_150_000),
                    at = "2026-12-31T14:45:08Z",
                    reason = Reason.TooSmall,
                )
            },
        ) {
            act { openHistory() }

            val dropped =
                CardOutcome.NotFilled(
                    "$500.00",
                    NotFilledReason.ConnectionDropped,
                    "31 Dec 2026, 09:05:03",
                )
            val moved =
                CardOutcome.NotFilled(
                    "0.17150000 BTC",
                    NotFilledReason.PriceMoved,
                    "31 Dec 2026, 14:45:08",
                )
            assertEquals(
                listOf(
                    OrderCard(2, Today, Side.Buy, "14:45", moved),
                    OrderCard(1, null, Side.Sell, "09:05", dropped),
                ),
                cards,
            )
        }

    @Test
    fun `F-72 each day has one heading above its first card`() =
        historyTest(
            seed = {
                given(at = "2026-12-29T08:00:00Z")
                given(at = "2026-12-29T23:59:59Z")
                given(at = "2026-12-30T00:00:00Z")
                given(at = "2026-12-30T23:59:59Z")
                given(at = "2026-12-31T00:00:00Z")
                given(at = "2026-12-31T12:00:00Z")
            },
        ) {
            act { openHistory() }

            assertHeadings(
                6L to Today,
                5L to null,
                4L to Yesterday,
                3L to null,
                2L to On("29 Dec 2026"),
                1L to null,
            )
        }

    @Test
    fun `F-72 the headings follow the cards of the filter`() =
        historyTest(
            btcSats = 1_000_000,
            seed = {
                given(Side.Sell, at = "2026-12-30T10:00:00Z")
                given(Side.Buy, at = "2026-12-30T11:00:00Z")
                given(Side.Sell, at = "2026-12-31T10:00:00Z")
                given(Side.Buy, at = "2026-12-31T11:00:00Z")
            },
        ) {
            act { openHistory() }
            assertHeadings(4L to Today, 3L to null, 2L to Yesterday, 1L to null)

            act { chooseFilter(OrderFilter.Sells) }

            assertHeadings(3L to Today, 1L to Yesterday)
        }

    @Test
    fun `F-72 the next page continues the day of the last card`() =
        historyTest(seed = { givenBuys(51) }) {
            act { openHistory() }

            act { rowsLeftBelow(10) }

            assertEquals(listOf(51L to Today), headings.filter { it.second != null })
            assertEquals(51, cards.size)
        }

    @Test
    fun `F-72 a new order takes over the heading of its day`() =
        historyTest(seed = { given(at = "2026-12-31T10:00:00Z") }) {
            act { openHistory() }
            assertHeadings(1L to Today)

            trade()

            assertHeadings(2L to Today, 1L to null)
        }

    @Test
    fun `F-24 a clock that went back repeats a heading and moves no order`() =
        historyTest(
            seed = {
                given(at = "2026-12-30T12:00:00Z")
                given(at = "2026-12-31T12:00:00Z")
                given(at = "2026-12-30T13:00:00Z")
                given(at = "2026-12-31T09:00:00Z")
            },
        ) {
            act { openHistory() }

            assertHeadings(4L to Today, 3L to Yesterday, 2L to Today, 1L to Yesterday)
        }

    @Test
    fun `F-72 the headings change at each midnight while the page is open`() =
        historyTest(
            now = "2026-12-31T23:58:00Z",
            seed = {
                given(at = "2026-12-30T12:00:00Z")
                given(at = "2026-12-31T12:00:00Z")
            },
        ) {
            act { openHistory() }
            waitUntil("2026-12-31T23:59:59.999Z")
            assertHeadings(2L to Today, 1L to Yesterday)

            waitUntil("2027-01-01T00:00:01Z")
            assertHeadings(2L to Yesterday, 1L to On("30 Dec 2026"))

            waitUntil("2027-01-01T23:59:59.999Z")
            assertHeadings(2L to Yesterday, 1L to On("30 Dec 2026"))

            waitUntil("2027-01-02T00:00:01Z")
            assertHeadings(2L to On("31 Dec 2026"), 1L to On("30 Dec 2026"))
        }

    @Test
    fun `F-72 the headings are right when the app returns on the next day`() =
        historyTest(
            seed = {
                given(at = "2026-12-30T12:00:00Z")
                given(at = "2026-12-31T12:00:00Z")
            },
        ) {
            act { openHistory() }
            assertHeadings(2L to Today, 1L to Yesterday)
            act { enterBackground() }
            setClock("2027-01-01T23:58:00Z")

            act { enterForeground() }

            assertHeadings(2L to Yesterday, 1L to On("30 Dec 2026"))
            waitUntil("2027-01-02T00:00:01Z")
            assertHeadings(2L to On("31 Dec 2026"), 1L to On("30 Dec 2026"))
        }

    // Midnight is 05:00 UTC at -5:00.
    @Test
    fun `F-72 days and times are those of the time zone of the phone`() =
        historyTest(
            now = "2027-01-01T04:58:00Z",
            region = minus5,
            seed = {
                given(at = "2026-12-31T04:59:59Z", reason = Reason.PriceMoved)
                given(at = "2026-12-31T05:00:00Z", reason = Reason.PriceMoved)
            },
        ) {
            act { openHistory() }

            assertHeadings(2L to Today, 1L to Yesterday)
            assertEquals(listOf("00:00", "23:59"), cards.map { it.time })
            assertEquals(
                listOf("31 Dec 2026, 00:00:00", "30 Dec 2026, 23:59:59"),
                cards.map { (it.outcome as CardOutcome.NotFilled).fullTime },
            )
            waitUntil("2027-01-01T05:00:01Z")
            assertHeadings(2L to Yesterday, 1L to On("30 Dec 2026"))
        }

    // 29 March lasts from 28 March 23:00 UTC until 29 March 22:00 UTC.
    @Test
    fun `F-72 midnight comes after 23 hours when summer time starts`() =
        historyTest(
            now = "2026-03-28T23:30:00Z",
            region = germanSpring,
            seed = { given(at = "2026-03-28T23:10:00Z") },
        ) {
            act { openHistory() }
            waitUntil("2026-03-29T21:59:59.999Z")
            assertHeadings(1L to Today)

            waitUntil("2026-03-29T22:00:01Z")

            assertHeadings(1L to Yesterday)
        }

    // 02:00 UTC on 31 December is 21:00 on 30 December at -5:00.
    @Test
    fun `F-72 the headings use the new time zone when the app returns`() =
        historyTest(seed = { given(at = "2026-12-31T02:00:00Z") }) {
            act { openHistory() }
            assertHeadings(1L to Today)
            act { enterBackground() }
            act { changeRegion(minus5) }

            act { enterForeground() }

            assertHeadings(1L to Yesterday)
        }
}
