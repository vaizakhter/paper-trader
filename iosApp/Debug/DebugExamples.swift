#if DEBUG_TOOLS
  import Shared
  import SwiftUI

  struct DebugExample: View {
    let screen: DebugScreen
    @State private var isQuestionOpen: Bool
    @State private var isBitcoinOpen: Bool

    init(screen: DebugScreen) {
      self.screen = screen
      _isQuestionOpen = State(initialValue: screen == .question)
      _isBitcoinOpen = State(initialValue: screen.isBitcoin)
    }

    /// The buttons of an example do nothing (F-89), so an alert can close but not open.
    var body: some View {
      Screens(
        state: state,
        isQuestionOpen: Binding(
          get: { isQuestionOpen }, set: { isQuestionOpen = isQuestionOpen && $0 }),
        isBitcoinOpen: Binding(
          get: { isBitcoinOpen }, set: { isBitcoinOpen = screen.isBitcoin && $0 }),
        ticket: ticket
      )
      // The system's Back button cannot be turned off, so the screen opens again (F-89).
      .onChange(of: isBitcoinOpen) { isBitcoinOpen = screen.isBitcoin }
    }

    /// The numbers are the examples of B-7, F-73, F-75 and 2.3.
    private var state: HomeState {
      switch screen {
      case .bitcoinLive, .ticketBuy, .ticketSell, .ticketReady:
        example(portfolio: profit, card: live)
      case .ticketNotLive:
        example(portfolio: saved, card: card(PriceStatusReconnecting.shared))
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
        ticket(.buy, field: empty, result: TicketNumberNoNumber.shared)
      default: nil
      }
    }

    private func ticket(
      _ side: Side, field: TicketNumber, result: TicketNumber, isReady: Bool = false
    ) -> TicketState {
      let isLive = screen != .ticketNotLive
      return TicketState(
        side: side, unit: .usd, field: field, result: result, market: state.card,
        available: side == .buy ? "$10,000.00" : "0.00978951 BTC", share: nil,
        isOrderOn: isReady, isUnitSwitchOn: isLive, areSharesOn: isLive, problem: nil)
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
      _ status: PriceStatus, direction: PriceDirection? = nil, retryTime: String? = nil
    ) -> PriceCard {
      PriceCard(price: "$51,075.05", direction: direction, status: status, retryTime: retryTime)
    }
  }
#endif
