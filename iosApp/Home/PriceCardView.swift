import Shared
import SwiftUI

struct PriceCardView: View {
  let card: PriceCard
  var open: () -> Void = {}
  @Environment(\.accessibilityReduceMotion) private var reduceMotion

  var body: some View {
    Button(action: open) { content }
      .buttonStyle(.plain)
      .accessibilityLabel(
        SpokenWords.item(
          SpokenWords.market, card.spokenDollars.map { SpokenWords.usd($0) },
          card.statusText.spoken))
  }

  private var content: some View {
    VStack(alignment: .leading, spacing: 2) {
      OneOrTwoLines {
        Text(HomeWords.market).textSize(.row).fontWeight(.semibold)
          .foregroundStyle(Color.mainText)
        PriceStatusLabel(status: card.statusText)
      }
      card.shownPrice
        .textSize(.row)
        .oneLineNumber()
        .contentTransition(.interpolate)
        .animation(reduceMotion ? nil : Motion.step, value: card.direction)
    }
    .padding(Layout.cardPadding)
    .frame(maxWidth: .infinity, alignment: .leading)
    .background(Color.sheet, in: .rect(cornerRadius: Layout.corner))
  }
}
