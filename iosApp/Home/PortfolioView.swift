import Shared
import SwiftUI

struct PortfolioView: View {
  let portfolio: PortfolioReady
  var isLoading = false

  var body: some View {
    VStack(alignment: .leading, spacing: 0) {
      VStack(alignment: .leading, spacing: 0) {
        HomeTitle()
        Text(portfolio.total)
          .textSize(.filledQuantity)
          .fontWeight(.bold)
          .foregroundStyle(portfolio.isTotalQuiet ? Color.quietText : .mainText)
          .oneLineNumber()
          .grayBar(isShown: isLoading, width: 190)
        line
          .textSize(.small)
          .fontWeight(.semibold)
          .hidden(isLoading)
      }
      .accessibilityElement(children: .combine)
      .accessibilityLabel(
        isLoading
          ? HomeWords.title
          : SpokenWords.item(HomeWords.title, portfolio.spokenTotal.words, spokenLine)
      )
      .accessibilityIdentifier("total")
      VStack(spacing: 0) {
        BalanceRow(
          name: HomeWords.usd, value: portfolio.usd, spokenValue: portfolio.spokenUsd.words
        )
        .grayBar(isShown: isLoading, gap: 4.3)
        BalanceRow(name: HomeWords.btc, value: portfolio.btc, spokenValue: portfolio.spokenBtc)
          .grayBar(isShown: isLoading, gap: 4.3)
      }
      .padding(.top, Layout.balancesTop)
    }
  }

  private var spokenLine: String {
    switch onEnum(of: portfolio.line) {
    case .up(let up): SpokenWords.up(up.spoken.words)
    case .down(let down): SpokenWords.down(down.spoken.words)
    case .same(let same): HomeWords.sinceStart(same.spoken.words)
    case .asOf(let asOf): HomeWords.asOf(asOf.time)
    }
  }

  private var line: some View {
    switch onEnum(of: portfolio.line) {
    case .up(let up):
      Text("\(HomeWords.up) \(HomeWords.sinceStart(up.amount))").foregroundStyle(Color.buy)
    case .down(let down):
      Text("\(HomeWords.down) \(HomeWords.sinceStart(down.amount))").foregroundStyle(Color.sell)
    case .same(let same):
      Text(HomeWords.sinceStart(same.amount)).foregroundStyle(Color.quietText)
    case .asOf(let asOf):
      Text(HomeWords.asOf(asOf.time)).foregroundStyle(Color.quietText)
    }
  }
}

private struct BalanceRow: View {
  let name: String
  let value: String
  let spokenValue: String

  var body: some View {
    OneOrTwoLines {
      Text(name).textSize(.row).fixedSize()
      Spacer(minLength: 0)
      Text(value).textSize(.row).fontWeight(.semibold).oneLineNumber()
    }
    .foregroundStyle(Color.mainText)
    .frame(maxWidth: .infinity, minHeight: Layout.controlHeight, alignment: .leading)
    .accessibilityElement(children: .combine)
    .accessibilityLabel(SpokenWords.item(name, spokenValue))
  }
}

extension SpokenUsd {
  fileprivate var words: String { SpokenWords.usd(dollars, cents: cents) }
}
