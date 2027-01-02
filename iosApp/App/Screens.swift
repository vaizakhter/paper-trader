import Shared
import SwiftUI

struct Screens: View {
  let state: HomeState
  let candles: HomeCandles
  let bigChart: BigChart
  @Binding var isQuestionOpen: Bool
  @Binding var isBitcoinOpen: Bool
  var tryAgain: () -> Void = {}
  var startFresh: () -> Void = {}
  var chooseTab: (TimeTab) -> Void = { _ in }
  var retryChart: () -> Void = {}

  var body: some View {
    NavigationStack {
      HomeScreen(
        state: state, candles: candles, isQuestionOpen: $isQuestionOpen,
        tryAgain: tryAgain, startFresh: startFresh, openBitcoin: { isBitcoinOpen = true }
      )
      .toolbar(.hidden, for: .navigationBar)
      // A flag, and not a path, so that a second tap cannot push a second screen (F-83).
      .navigationDestination(isPresented: $isBitcoinOpen) {
        BitcoinScreen(
          card: state.card, area: state.chart, chart: bigChart,
          chooseTab: chooseTab, retryChart: retryChart)
      }
    }
  }
}
