#if DEBUG_TOOLS
  import Shared
  import SwiftUI

  struct DebugExample: View {
    let screen: DebugScreen
    @State private var isQuestionOpen: Bool
    @State private var isBitcoinOpen: Bool
    @State private var isHistoryOpen: Bool

    init(screen: DebugScreen) {
      self.screen = screen
      _isQuestionOpen = State(initialValue: screen == .question)
      _isBitcoinOpen = State(initialValue: screen.isBitcoin)
      _isHistoryOpen = State(initialValue: screen.isHistory)
    }

    /// The buttons of an example do nothing (F-89), so an alert can close but not open.
    var body: some View {
      Screens(
        state: state,
        isQuestionOpen: Binding(
          get: { isQuestionOpen }, set: { isQuestionOpen = isQuestionOpen && $0 }),
        isBitcoinOpen: Binding(
          get: { isBitcoinOpen }, set: { isBitcoinOpen = screen.isBitcoin && $0 }),
        isHistoryOpen: Binding(
          get: { isHistoryOpen }, set: { isHistoryOpen = screen.isHistory && $0 }),
        ticket: ticket, order: orderStep, banner: banner,
        placingFixed: screen == .confirmPlacing
          ? false
          : screen == .confirmPlacingHide ? true : nil,
        history: screen.history,
        openedOrder: screen.openedOrder
      )
      // The system's Back button cannot be turned off, so the screen opens again (F-89).
      .onChange(of: isBitcoinOpen) { isBitcoinOpen = screen.isBitcoin }
      .onChange(of: isHistoryOpen) { isHistoryOpen = screen.isHistory }
    }

    /// The numbers are the examples of B-7, F-73, F-75 and 2.3.
    private var state: HomeState {
      switch screen {
      case .bitcoinLive, .ticketBuy, .ticketSell, .ticketReady, .ticketWhole, .ticketUnderMinimum,
        .ticketNotEnough, .ticketTooSmall, .ticketNothing, .confirmBuy, .confirmSell,
        .confirmPlacing, .confirmPlacingHide, .confirmMinimum, .filledBuy, .filledSell,
        .rejectedMinimum, .rejectedSmall, .rejectedSave, .unknown, .bannerBuy, .bannerSell,
        .bannerFailed, .bannerUnknown, .historyAll, .historyBuys, .historySells,
        .historyNotFilled, .historyLoading, .historyNoOrders, .historyNoBuys, .historyNoSells,
        .historyEveryFilled, .historyLoadingMore, .historyMoreFailed, .historyFailed,
        .historyFilledDetails, .historyNotFilledDetails:
        example(portfolio: fresh, card: live)
      case .confirmMoved, .rejectedMoved:
        example(portfolio: fresh, card: moved)
      case .ticketNotLive, .ticketNotLiveShare, .confirmNotLive, .rejectedNotLive:
        example(portfolio: saved, card: old)
      case .bitcoinNoData:
        example(portfolio: PortfolioFailed(problem: .cannotOpen), card: live)
      case .bitcoinFalling:
        example(portfolio: profit, card: card(PriceStatusLive.shared, direction: .down))
      case .bitcoinNotLive:
        example(portfolio: saved, card: card(PriceStatusReconnecting.shared))
      case .bitcoinNoPrice:
        example(portfolio: fresh, card: noPrice)
      case .bitcoinBusy:
        example(portfolio: saved, card: card(PriceStatusBusy(left: 0), retryTime: "14:35"))
      case .newUser:
        example(portfolio: fresh, card: live)
      case .inProfit:
        example(portfolio: profit, card: live)
      case .atALoss:
        example(
          portfolio: PortfolioReady(
            total: "$9,992.05",
            isTotalQuiet: false, line: PortfolioLineDown(amount: "$7.95"),
            usd: "$9,500.00",
            btc: "0.00963391 BTC"), card: live)
      case .notLive:
        example(portfolio: saved, card: card(PriceStatusReconnecting.shared))
      case .opening:
        example(portfolio: PortfolioLoading.shared, card: live)
      case .noPriceYet:
        example(portfolio: fresh, card: noPrice)
      case .cannotOpen, .question:
        example(portfolio: PortfolioFailed(problem: .cannotOpen), card: live)
      case .doesNotMatch:
        example(portfolio: PortfolioFailed(problem: .doesNotMatch), card: live)
      case .falling:
        example(portfolio: profit, card: card(PriceStatusLive.shared, direction: .down))
      case .waiting:
        example(portfolio: saved, card: card(PriceStatusWaiting.shared))
      case .offline:
        example(portfolio: saved, card: card(PriceStatusOffline.shared))
      case .busy:
        example(portfolio: saved, card: card(PriceStatusBusy(left: 0), retryTime: "14:35"))
      }
    }

    /// The values are the examples of "Order ticket layout" and "Words for every order state".
    private var ticket: TicketState? {
      let empty = TicketNumberExact(text: "")
      let zero = TicketNumberAbout(text: "0.00000000 BTC")
      return switch screen {
      case .ticketBuy: ticket(.buy, field: empty, result: zero)
      case .ticketSell: ticket(.sell, field: empty, result: zero)
      case .ticketReady:
        ticket(
          .buy, field: TicketNumberExact(text: "500"),
          result: TicketNumberAbout(text: "0.00978951 BTC"), isReady: true)
      case .ticketNotLive:
        ticket(
          .buy, field: TicketNumberExact(text: "500"), result: TicketNumberNoNumber.shared,
          problem: .priceNotLive)
      case .ticketNotLiveShare:
        ticket(
          .buy, unit: .btc, field: TicketNumberNoNumber.shared,
          result: TicketNumberExact(text: "$5,000.00"), share: .half, problem: .priceNotLive)
      case .ticketWhole:
        ticket(
          .sell, unit: .btc, field: TicketNumberExact(text: "0.00978951"),
          result: TicketNumberAbout(text: "$499.99"), share: .max, isReady: true)
      case .ticketUnderMinimum:
        ticket(
          .buy, field: TicketNumberExact(text: "4"), result: zero, problem: .underMinimum)
      case .ticketNotEnough:
        ticket(
          .buy, field: TicketNumberExact(text: "20000"), result: zero, problem: .notEnough)
      case .ticketTooSmall:
        ticket(
          .sell, unit: .btc, field: TicketNumberExact(text: "0.00000010"),
          result: zero, share: .max, problem: .tooSmall)
      case .ticketNothing:
        ticket(.sell, field: empty, result: zero, problem: .nothingToSpend)
      default: nil
      }
    }

    private var orderStep: OrderStep? { orderStep(of: screen) }

    private func orderStep(of screen: DebugScreen) -> OrderStep? {
      switch screen {
      case .confirmBuy:
        confirm(
          .buy, about("+0.00978951 BTC"), exact("-$500.00"),
          usd: exact("$9,500.00"), btc: about("0.00978951 BTC"))
      case .confirmSell:
        confirm(
          .sell, exact("-0.00500000 BTC"), about("+$255.37"),
          usd: about("$9,755.37"), btc: exact("0.00478951 BTC"))
      case .confirmMoved:
        confirm(
          .buy, exact("+0.01000000 BTC"), about("-$510.90"), market: moved, on: false,
          problem: OrderProblemShort(missing: "$0.10"))
      case .confirmMinimum:
        confirm(
          .buy, about("+0.00009789 BTC"), exact("-$5.00"), market: live, on: false,
          problem: OrderProblemUnderMinimum.shared)
      case .confirmNotLive:
        confirm(
          .buy, TicketNumberNoNumber.shared, exact("-$500.00"), market: old, on: false,
          problem: OrderProblemPriceNotLive.shared)
      case .confirmPlacing, .confirmPlacingHide:
        confirm(
          .buy, about("+0.00978951 BTC"), exact("-$500.00"),
          market: card(PriceStatusLive.shared), usd: exact("$9,500.00"),
          btc: about("0.00978951 BTC"), on: false, placing: true)
      case .filledBuy:
        OrderStepFilled(
          side: .buy, quantity: "+0.00978951 BTC", price: "$51,075.05",
          total: "-$500.00", time: "31 Dec 2026, 14:32:08", usd: "$9,500.00",
          btc: "0.00978951 BTC")
      case .filledSell:
        OrderStepFilled(
          side: .sell, quantity: "-0.00500000 BTC", price: "$51,075.05",
          total: "+$255.37", time: "31 Dec 2026, 14:32:08", usd: "$9,755.37",
          btc: "0.00478951 BTC")
      case .rejectedMoved:
        OrderStepFailed(
          problem: OrderProblemShort(missing: "$0.10"),
          balances: BalanceTexts(usd: "$510.80", btc: "0.00000000 BTC"))
      case .rejectedMinimum:
        OrderStepFailed(problem: OrderProblemUnderMinimum.shared, balances: sats)
      case .rejectedSmall:
        OrderStepFailed(problem: OrderProblemTooSmall.shared, balances: small)
      case .rejectedNotLive:
        OrderStepFailed(problem: OrderProblemPriceNotLive.shared, balances: sats)
      case .rejectedSave:
        OrderStepFailed(problem: OrderProblemSaveFailed.shared, balances: sats)
      case .unknown:
        OrderStepFailed(problem: OrderProblemNotSure.shared, balances: nil)
      default: nil
      }
    }
    /// The rows of "Banner words and times" and the states table for F-56.
    private var banner: OrderStep? {
      switch screen {
      case .bannerBuy: orderStep(of: .filledBuy)
      case .bannerSell: orderStep(of: .filledSell)
      case .bannerFailed: orderStep(of: .rejectedMoved)
      case .bannerUnknown: orderStep(of: .unknown)
      default: nil
      }
    }

    private var sats: BalanceTexts { BalanceTexts(usd: "$10,000.00", btc: "0.00000000 BTC") }
    private var small: BalanceTexts {
      BalanceTexts(usd: "$10,000.00", btc: "0.00000004 BTC")
    }
    private func exact(_ text: String) -> TicketNumber { TicketNumberExact(text: text) }
    private func about(_ text: String) -> TicketNumber { TicketNumberAbout(text: text) }
    private var moved: PriceCard {
      card(PriceStatusLive.shared, direction: .up, price: "$51,090.00")
    }
    private var old: PriceCard { card(PriceStatusReconnecting.shared) }
    private func confirm(
      _ side: Side, _ quantity: TicketNumber, _ total: TicketNumber, market: PriceCard? = nil,
      usd: TicketNumber? = nil, btc: TicketNumber? = nil, on: Bool = true, placing: Bool = false,
      problem: OrderProblem? = nil
    ) -> OrderStepConfirm {
      OrderStepConfirm(
        side: side, market: market ?? live, quantity: quantity, total: total,
        usdAfter: usd, btcAfter: btc, isConfirmOn: on, isPlacing: placing, problem: problem)
    }
    private func ticket(
      _ side: Side, unit: AmountUnit = .usd, field: TicketNumber, result: TicketNumber,
      share: Share? = nil, isReady: Bool = false, problem: TicketProblem? = nil
    ) -> TicketState {
      let isLive = screen != .ticketNotLive && screen != .ticketNotLiveShare
      let hasNothing = problem == .nothingToSpend
      return TicketState(
        side: side, unit: unit, field: field, result: result, market: state.card,
        available: available(side, of: screen), share: share,
        isOrderOn: isReady, isUnitSwitchOn: isLive, areSharesOn: isLive && !hasNothing,
        problem: problem)
    }

    private func available(_ side: Side, of screen: DebugScreen) -> String {
      switch screen {
      case .ticketTooSmall: "0.00000010 BTC"
      case .ticketNothing: "0.00000000 BTC"
      default: side == .buy ? "$10,000.00" : "0.00978951 BTC"
      }
    }

    private func example(portfolio: Portfolio, card: PriceCard) -> HomeState {
      HomeState(
        portfolio: portfolio, card: card,
        chart: ChartArea(tab: .fifteenMinutes, isFaded: !(card.status is PriceStatusLive)),
        startingBalance: "$10,000")
    }

    private var noPrice: PriceCard {
      PriceCard(price: nil, direction: nil, status: PriceStatusConnecting.shared, retryTime: nil)
    }

    private var fresh: PortfolioReady {
      PortfolioReady(
        total: "$10,000.00",
        isTotalQuiet: false, line: PortfolioLineSame(amount: "$0.00"),
        usd: "$10,000.00",
        btc: "0.00000000 BTC")
    }

    private var profit: PortfolioReady {
      holding(PortfolioLineUp(amount: "$9.73"), isTotalQuiet: false)
    }

    private var saved: PortfolioReady {
      holding(PortfolioLineAsOf(time: "14:32"), isTotalQuiet: true)
    }

    private var live: PriceCard { card(PriceStatusLive.shared, direction: .up) }

    private func holding(_ line: PortfolioLine, isTotalQuiet: Bool) -> PortfolioReady {
      PortfolioReady(
        total: "$10,009.73",
        isTotalQuiet: isTotalQuiet, line: line,
        usd: "$9,500.00",
        btc: "0.00998003 BTC")
    }

    private func card(
      _ status: PriceStatus, direction: PriceDirection? = nil, retryTime: String? = nil,
      price: String = "$51,075.05"
    ) -> PriceCard {
      PriceCard(price: price, direction: direction, status: status, retryTime: retryTime)
    }
  }
#endif
