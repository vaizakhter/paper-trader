import Shared
import SwiftUI

struct Screens: View {
  let state: HomeState
  @Binding var isQuestionOpen: Bool
  @Binding var isBitcoinOpen: Bool
  var tryAgain: () -> Void = {}
  var startFresh: () -> Void = {}
  var chooseTab: (TimeTab) -> Void = { _ in }
  var ticket: TicketState?
  var order: OrderStep?
  var placingFixed: Bool? = nil
  var trader: PaperTrader?

  var body: some View {
    NavigationStack {
      HomeScreen(
        state: state, isQuestionOpen: $isQuestionOpen,
        tryAgain: tryAgain, startFresh: startFresh, openBitcoin: { isBitcoinOpen = true }
      )
      .toolbar(.hidden, for: .navigationBar)
      // A flag, and not a path, so that a second tap cannot push a second screen (F-83).
      .navigationDestination(isPresented: $isBitcoinOpen) {
        BitcoinScreen(
          card: state.card, chart: state.chart, chooseTab: chooseTab,
          canTrade: !(state.portfolio is PortfolioFailed), ticket: ticket, order: order,
          placingFixed: placingFixed, trader: trader)
      }
    }
  }
}
