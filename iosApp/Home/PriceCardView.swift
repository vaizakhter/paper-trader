import Shared
import SwiftUI

struct PriceCardView: View {
  let card: PriceCard
  let candles: HomeCandles
  var open: () -> Void = {}
  @Environment(\.dynamicTypeSize) private var textSize

  var body: some View {
    Button(action: open) { content }
      .buttonStyle(.plain)
      .accessibilityLabel(
        SpokenWords.item(
          SpokenWords.market, card.spokenDollars.map { SpokenWords.usd($0) },
          card.statusText.spoken))
  }

  private var content: some View {
    let layout =
      textSize.isAccessibilitySize
      ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8)) : AnyLayout(HStackLayout())
    return layout {
      texts.frame(maxWidth: .infinity, alignment: .leading)
      SmallCandles(candles: candles, isFaded: !(card.status is PriceStatusLive))
    }
    .padding(Layout.cardPadding)
    .frame(maxWidth: .infinity, alignment: .leading)
    .background(Color.sheet, in: .rect(cornerRadius: Layout.corner))
  }

  private var texts: some View {
    VStack(alignment: .leading, spacing: 2) {
      OneOrTwoLines {
        Text(HomeWords.market).textSize(.row).fontWeight(.semibold)
          .foregroundStyle(Color.mainText)
        PriceStatusLabel(status: card.statusText)
      }
      card.shownPrice(ifNone: HomeWords.noPrice)
        .textSize(.row)
        .oneLineNumber()
    }
  }
}
