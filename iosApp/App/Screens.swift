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
  var banner: OrderStep?
  var placingFixed: Bool? = nil
  var trader: PaperTrader?
  @Environment(\.accessibilityReduceMotion) private var reduceMotion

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
    .overlay(alignment: .top) { floatingBanner }
    .modifier(
      BannerTime(
        banner: bannerShown, isLive: trader != nil, dismiss: { trader?.bannerSeen() }))
  }

  private var floatingBanner: some View {
    ZStack {
      if let bannerShown {
        BannerView(
          banner: bannerShown,
          open: {
            if trader != nil {
              isBitcoinOpen = true
              trader?.openResult()
            }
          },
          dismiss: { trader?.bannerSeen() }
        )
        .transition(
          reduceMotion
            ? .identity
            : .move(edge: .top).combined(with: .offset(y: -Layout.statusBar)))
      }
    }
    .animation(reduceMotion ? nil : Motion.banner, value: bannerShown)
    .accessibilitySortPriority(1)
  }

  private var bannerShown: BannerText? { banner.flatMap(BannerText.init) }
}
