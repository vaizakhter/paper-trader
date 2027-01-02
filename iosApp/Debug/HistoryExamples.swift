#if DEBUG_TOOLS
  import Shared

  /// The orders of `design/order-history.png`.
  @MainActor enum HistoryExamples {
    static var inProgress: HistoryScreen {
      history(
        orders(all),
        running: RunningOrder(side: .buy, time: "14:46", price: "$51,075.05", amount: "$500.00"))
    }
    static var buys: HistoryScreen {
      history(orders([movedBuy, yesterdaysBuy, droppedBuy(nil)]), filter: .buys)
    }
    static var sells: HistoryScreen { history(orders([sell(.shared)]), filter: .sells) }
    static var notFilled: HistoryScreen {
      history(orders([movedBuy, droppedBuy(.shared)]), filter: .notFilled)
    }
    static var loading: HistoryScreen { history(HistoryListLoading.shared) }
    static var noOrders: HistoryScreen { history(HistoryListEmpty(hasAnyOrder: false)) }
    static func nothing(for filter: OrderFilter) -> HistoryScreen {
      history(HistoryListEmpty(hasAnyOrder: true), filter: filter)
    }
    static var loadingMore: HistoryScreen { history(orders(all, end: .loadingMore)) }
    static var moreFailed: HistoryScreen { history(orders(all, end: .couldNotLoad)) }
    static var failed: HistoryScreen { history(HistoryListFailed.shared) }

    static var movedBuy: OrderCard {
      OrderCard(
        number: 4, heading: DayHeadingToday.shared, side: .buy, time: "14:45",
        outcome: CardOutcomeNotFilled(
          amount: "0.17150000 BTC", reason: .priceMoved, fullTime: "31 Dec 2026, 14:45:08"))
    }

    static var yesterdaysBuy: OrderCard {
      OrderCard(
        number: 2, heading: DayHeadingYesterday.shared, side: .buy, time: "16:48",
        outcome: CardOutcomeFilled(
          price: "$50,640.20", quantity: "0.01974715", total: "$1,000.00",
          receipt: OrderStepFilled(
            side: .buy, quantity: "+0.01974715 BTC", price: "$50,640.20", total: "-$1,000.00",
            time: "30 Dec 2026, 16:48:08", usd: "$9,000.00", btc: "0.01974715 BTC")))
    }

    private static var all: [OrderCard] { [movedBuy, sell(nil), yesterdaysBuy, droppedBuy(nil)] }

    private static func sell(_ heading: DayHeadingToday?) -> OrderCard {
      OrderCard(
        number: 3, heading: heading, side: .sell, time: "10:21",
        outcome: CardOutcomeFilled(
          price: "$51,210.00", quantity: "0.00500000", total: "$256.05",
          receipt: OrderStepFilled(
            side: .sell, quantity: "-0.00500000 BTC", price: "$51,210.00", total: "+$256.05",
            time: "31 Dec 2026, 10:21:08", usd: "$9,256.05", btc: "0.01474715 BTC")))
    }

    private static func droppedBuy(_ heading: DayHeadingYesterday?) -> OrderCard {
      OrderCard(
        number: 1, heading: heading, side: .buy, time: "11:05",
        outcome: CardOutcomeNotFilled(
          amount: "$500.00", reason: .connectionDropped, fullTime: "30 Dec 2026, 11:05:08"))
    }

    private static func history(
      _ list: HistoryList, filter: OrderFilter = .all, running: RunningOrder? = nil
    ) -> HistoryScreen {
      HistoryScreen(filter: filter, running: running, list: list)
    }

    private static func orders(_ cards: [OrderCard], end: ListEnd = .nothing) -> HistoryList {
      HistoryListOrders(cards: cards, end: end)
    }
  }
#endif
