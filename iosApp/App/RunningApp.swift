import Shared
import SwiftUI

struct RunningApp: View {
  let paperTrader: PaperTrader
  @State private var home: HomeState
  @State private var candles: HomeCandles
  @State private var isQuestionOpen = false
  @State private var isBitcoinOpen = false
  @Environment(\.scenePhase) private var scenePhase

  init(paperTrader: PaperTrader) {
    self.paperTrader = paperTrader
    _home = State(initialValue: paperTrader.home.value)
    _candles = State(initialValue: paperTrader.homeCandles.value)
  }

  var body: some View {
    Screens(
      state: home, candles: candles, isQuestionOpen: $isQuestionOpen,
      isBitcoinOpen: $isBitcoinOpen,
      tryAgain: { paperTrader.tryAgain() }, startFresh: { paperTrader.startFresh() },
      chooseTab: { paperTrader.chooseTab(tab: $0) }
    )
    .task {
      for await newState in paperTrader.home {
        home = newState
      }
    }
    .task {
      for await newCandles in paperTrader.homeCandles {
        candles = newCandles
      }
    }
    .onChange(of: scenePhase, initial: true) { _, phase in
      switch phase {
      case .active:
        paperTrader.readRegion()
        paperTrader.enterForeground()
      case .background:
        paperTrader.enterBackground()
      case .inactive:
        break
      @unknown default:
        break
      }
    }
    .onReceive(changes(of: NSLocale.currentLocaleDidChangeNotification)) { _ in
      paperTrader.readRegion()
    }
    .onReceive(changes(of: .NSSystemTimeZoneDidChange)) { _ in paperTrader.readRegion() }
  }

  private func changes(of name: Notification.Name) -> NotificationCenter.Publisher {
    NotificationCenter.default.publisher(for: name)
  }
}
