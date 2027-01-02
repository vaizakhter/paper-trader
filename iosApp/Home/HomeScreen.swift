import Shared
import SwiftUI

struct HomeScreen: View {
  let state: HomeState
  let candles: HomeCandles
  @Binding var isQuestionOpen: Bool
  var tryAgain: () -> Void = {}
  var startFresh: () -> Void = {}
  var openBitcoin: () -> Void = {}

  var body: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: 0) {
        portfolio
        PriceCardView(card: state.card, candles: candles, open: openBitcoin)
          .padding(.top, 14)
        #if DEBUG_TOOLS
          DebugRow()
        #endif
      }
      .padding(.vertical, 16)
      .contentWidth()
    }
    .scrollBounceBehavior(.basedOnSize)
    .background(Color.chartBackground)
    .alert(
      DataProblemWords.question(state.startingBalance), isPresented: $isQuestionOpen
    ) {
      Button(DataProblemWords.startFresh, role: .destructive, action: startFresh)
      Button(DataProblemWords.cancel, role: .cancel) {}
    } message: {
      Text(DataProblemWords.oldDataIsKept)
    }
  }

  @ViewBuilder private var portfolio: some View {
    switch onEnum(of: state.portfolio) {
    case .loading:
      PortfolioView(portfolio: .hidden, isLoading: true)
    case .ready(let ready):
      PortfolioView(portfolio: ready)
    case .failed(let failed):
      HomeTitle()
      DataProblemView(
        problem: text(of: failed.problem), tryAgain: tryAgain,
        askToStartFresh: { isQuestionOpen = true })
    }
  }

  private func text(of problem: DataProblem) -> DataProblemText {
    switch problem {
    case .cannotOpen: .cannotOpen
    case .doesNotMatch: .doesNotMatch
    }
  }
}

struct HomeTitle: View {
  var body: some View {
    Text(HomeWords.title)
      .textSize(.small)
      .foregroundStyle(Color.quietText)
      .padding(.bottom, 4)
  }
}
