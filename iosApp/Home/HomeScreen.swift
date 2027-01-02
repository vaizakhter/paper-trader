import Shared
import SwiftUI

struct HomeScreen: View {
  let state: HomeState
  @Binding var isQuestionOpen: Bool
  var tryAgain: () -> Void = {}
  var startFresh: () -> Void = {}
  var openBitcoin: () -> Void = {}
  var openHistory: () -> Void = {}

  var body: some View {
    ScrollView {
      VStack(alignment: .leading, spacing: 0) {
        portfolio
        PriceCardView(card: state.card, open: openBitcoin)
          .padding(.top, 14)
        historyRow
          .padding(.top, Layout.tradeButtonGap)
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

  private var historyRow: some View {
    Button(action: openHistory) {
      HStack {
        Text(HistoryWords.title).textSize(.row).fontWeight(.semibold)
          .foregroundStyle(Color.mainText)
        Spacer(minLength: Layout.sheetGap)
        Image(systemName: "chevron.right").textSize(.small).foregroundStyle(Color.quietText)
          .accessibilityHidden(true)
      }
      .padding(.horizontal, Layout.cardPadding)
      .frame(minHeight: Layout.mainButtonHeight)
      .background(Color.sheet, in: .rect(cornerRadius: Layout.corner))
    }
    .buttonStyle(.plain)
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
