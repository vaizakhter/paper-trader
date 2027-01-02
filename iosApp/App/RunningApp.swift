import Shared
import SwiftUI

struct RunningApp: View {
  let paperTrader: PaperTrader
  @State private var home: HomeState
  @State private var candles: HomeCandles
  @State private var bigChart: BigChart
  @State private var isQuestionOpen = false
  @State private var isBitcoinOpen = false
  @Environment(\.scenePhase) private var scenePhase

  init(paperTrader: PaperTrader) {
    self.paperTrader = paperTrader
    _home = State(initialValue: paperTrader.home.value)
    _candles = State(initialValue: paperTrader.homeCandles.value)
    _bigChart = State(initialValue: paperTrader.bigChart.value)
  }

  var body: some View {
    Screens(
      state: home, candles: candles, bigChart: bigChart,
      isQuestionOpen: $isQuestionOpen, isBitcoinOpen: $isBitcoinOpen,
      tryAgain: { paperTrader.tryAgain() }, startFresh: { paperTrader.startFresh() },
      chooseTab: { paperTrader.chooseTab(tab: $0) },
      retryChart: { paperTrader.retryChart() }
    )
    .task {
      for await newState in paperTrader.home {
        home = newState
      }
    }
    // Only the chart on the screen that shows is drawn again (F-84).
    .task(id: isBitcoinOpen) {
      if isBitcoinOpen {
        for await newChart in paperTrader.bigChart { bigChart = newChart }
      } else {
        for await newCandles in paperTrader.homeCandles { candles = newCandles }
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
