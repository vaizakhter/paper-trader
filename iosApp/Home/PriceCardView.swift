import Shared
import SwiftUI

struct PriceCardView: View {
  let card: PriceCard
  let candles: HomeCandles
  @Environment(\.dynamicTypeSize) private var textSize

  var body: some View {
    let layout =
      textSize.isAccessibilitySize
      ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8)) : AnyLayout(HStackLayout())
    layout {
      texts.frame(maxWidth: .infinity, alignment: .leading)
      SmallCandles(candles: candles)
        .opacity(card.status is PriceStatusLive ? 1 : Layout.notLiveChartOpacity)
    }
    .padding(Layout.cardPadding)
    .frame(maxWidth: .infinity, alignment: .leading)
    .background(Color.sheet, in: .rect(cornerRadius: Layout.corner))
    .accessibilityElement(children: .combine)
    .accessibilityLabel(
      SpokenWords.item(
        SpokenWords.market, card.spokenDollars.map { SpokenWords.usd($0) }, status.spoken))
  }

  private var texts: some View {
    VStack(alignment: .leading, spacing: 2) {
      OneOrTwoLines {
        Text(HomeWords.market).textSize(.row).fontWeight(.semibold)
          .foregroundStyle(Color.mainText)
        HStack(spacing: 6) {
          Circle().frame(width: 8, height: 8)
          Text(status.word).textSize(.small)
        }
        .foregroundStyle(status.colour)
      }
      price
        .textSize(.row)
        .oneLineNumber()
    }
  }

  private var price: Text {
    let price = Text(card.price ?? HomeWords.noPrice).foregroundStyle(priceColour)
    return switch card.direction {
    case .up: Text("\(price) \(Text(HomeWords.up).foregroundStyle(Color.buy))")
    case .down: Text("\(price) \(Text(HomeWords.down).foregroundStyle(Color.sell))")
    case nil: price
    }
  }

  private var status: PriceStatusText {
    switch onEnum(of: card.status) {
    case .connecting: .connecting
    case .live: .live
    case .waiting: .waiting
    case .reconnecting: .reconnecting
    case .offline: .offline
    case .busy: .busy(retryTime: card.retryTime ?? "")
    }
  }

  private var priceColour: Color {
    switch status {
    case .live: .mainText
    case .connecting, .waiting, .reconnecting, .offline, .busy: .quietText
    }
  }
}
