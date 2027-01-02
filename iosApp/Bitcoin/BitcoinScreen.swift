import Shared
import SwiftUI

struct BitcoinScreen: View {
  let card: PriceCard
  let chart: ChartArea
  let chooseTab: (TimeTab) -> Void
  @State private var bottomInset: CGFloat = 0

  var body: some View {
    VStack(spacing: 0) {
      priceRow
        .contentWidth()
        .padding(.vertical, 8)
      // A scroll view only when the chart and the tabs do not fit, so nothing bounces (3.3).
      ViewThatFits(in: .vertical) {
        middle
        ScrollView { middle }
      }
      tradeBar
    }
    .background(Color.chartBackground)
    .onGeometryChange(for: CGFloat.self) {
      $0.safeAreaInsets.bottom
    } action: {
      bottomInset = $0
    }
    .navigationBarTitleDisplayMode(.inline)
    .toolbar {
      ToolbarItem(placement: .principal) {
        Text(HomeWords.market)
          .textSize(.row)
          .fontWeight(.semibold)
          .foregroundStyle(Color.mainText)
          .oneLineNumber()
          .accessibilityLabel(SpokenWords.market)
          .accessibilityAddTraits(.isHeader)
      }
    }
  }

  private var priceRow: some View {
    OneOrTwoLines {
      // An empty text keeps the line as high as it will be.
      card.shownPrice(ifNone: " ")
        .textSize(.total)
        .fontWeight(.bold)
        .oneLineNumber()
        .frame(maxWidth: .infinity, alignment: .leading)
      PriceStatusLabel(status: card.statusText)
    }
    .accessibilityElement(children: .combine)
    .accessibilityLabel(
      SpokenWords.item(card.spokenDollars.map { SpokenWords.usd($0) }, card.statusText.spoken))
  }

  private var middle: some View {
    VStack(spacing: 0) {
      // The place of the candles.
      Color.clear
        .frame(
          minHeight: Layout.chartHeight, idealHeight: Layout.chartHeight, maxHeight: .infinity
        )
        .opacity(chart.isFaded ? Layout.notLiveChartOpacity : 1)
      TimeTabs(chosen: chart.tab, choose: chooseTab)
        .contentWidth()
        .padding(.bottom, Layout.tabsBottom)
    }
  }

  private var tradeBar: some View {
    VStack(spacing: 0) {
      Color.line.frame(height: 1)
      HStack(spacing: Layout.tradeButtonGap) {
        tradeButton(BitcoinWords.buy, fill: .buy, text: .onBuy)
        tradeButton(BitcoinWords.sell, fill: .sell, text: .onSell)
      }
      .contentWidth()
      .padding(.top, Layout.barPadding)
      // Without a home indicator, the buttons would touch the edge.
      .padding(.bottom, bottomInset > 0 ? 0 : Layout.barPadding)
    }
  }

  /// The ticket that these open is built in `add-trading`.
  private func tradeButton(_ word: String, fill: Color, text: Color) -> some View {
    Button {
    } label: {
      Text(word)
        .textSize(.row)
        .fontWeight(.semibold)
        .foregroundStyle(text)
        .frame(maxWidth: .infinity, minHeight: Layout.mainButtonHeight)
        .background(fill, in: .rect(cornerRadius: Layout.corner))
    }
  }
}
