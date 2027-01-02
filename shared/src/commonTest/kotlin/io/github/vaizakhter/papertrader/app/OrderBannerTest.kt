package io.github.vaizakhter.papertrader.app

import io.github.vaizakhter.papertrader.money.Side
import io.github.vaizakhter.papertrader.price.PriceStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OrderBannerTest {
    @Test
    fun `F-62 a filled step gives the side, quantity and price of the banner`() {
        val step =
            OrderStep.Filled(
                side = Side.Sell,
                quantity = "-0.00500000 BTC",
                price = "$51,075.05",
                total = "+$255.37",
                time = "31 Dec 2026, 14:32:08",
                usd = "$9,755.37",
                btc = "0.00478951 BTC",
            )

        assertEquals(
            OrderBanner(
                isFilled = true,
                side = Side.Sell,
                quantity = "-0.00500000 BTC",
                price = "$51,075.05",
                problem = null,
                missing = "",
            ),
            orderBanner(step),
        )
    }

    @Test
    fun `F-56 F-62 each failed step gives its problem word and missing amount`() {
        val cases =
            listOf(
                OrderProblem.Short("$0.10") to
                    OrderBanner(
                        false,
                        null,
                        "",
                        "",
                        ConfirmProblemKind.Short,
                        "$0.10",
                    ),
                OrderProblem.UnderMinimum to
                    OrderBanner(
                        false,
                        null,
                        "",
                        "",
                        ConfirmProblemKind.UnderMinimum,
                        "",
                    ),
                OrderProblem.TooSmall to
                    OrderBanner(false, null, "", "", ConfirmProblemKind.TooSmall, ""),
                OrderProblem.PriceNotLive to
                    OrderBanner(
                        false,
                        null,
                        "",
                        "",
                        ConfirmProblemKind.PriceNotLive,
                        "",
                    ),
                OrderProblem.SaveFailed to
                    OrderBanner(
                        false,
                        null,
                        "",
                        "",
                        ConfirmProblemKind.SaveFailed,
                        "",
                    ),
                OrderProblem.NotSure to
                    OrderBanner(false, null, "", "", ConfirmProblemKind.NotSure, ""),
            )
        for ((problem, expected) in cases) {
            assertEquals(expected, orderBanner(OrderStep.Failed(problem, null)), "$problem")
        }
    }

    @Test
    fun `F-62 a confirm step and no step have no banner`() {
        val card =
            PriceCard(
                price = null,
                direction = null,
                status = PriceStatusConnecting.shared,
                retryTime = null,
            )
        val confirm =
            OrderStep.Confirm(
                side = Side.Buy,
                market = card,
                quantity = TicketNumber.Exact("+0.00978951 BTC"),
                total = TicketNumber.Exact("-$500.00"),
                usdAfter = null,
                btcAfter = null,
                isConfirmOn = true,
                isPlacing = false,
                problem = null,
            )

        assertNull(orderBanner(confirm))
        assertNull(orderBanner(null))
    }
}
