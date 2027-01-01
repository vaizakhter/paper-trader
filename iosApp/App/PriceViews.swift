import Shared
import SwiftUI

extension PriceCard {
  /// Without a price, an empty text keeps the line as high as it will be.
  var shownPrice: Text {
    let colour: Color =
      switch statusText {
      case .live: .mainText
      case .connecting, .waiting, .reconnecting, .offline, .busy: .quietText
      }
    let price = Text(price ?? " ").foregroundStyle(colour)
    return switch direction {
    case .up: Text("\(price) \(Text(HomeWords.up).foregroundStyle(Color.buy))")
    case .down: Text("\(price) \(Text(HomeWords.down).foregroundStyle(Color.sell))")
    case nil: price
    }
  }

  var statusText: PriceStatusText {
    switch onEnum(of: status) {
    case .connecting: .connecting
    case .live: .live
    case .waiting: .waiting
    case .reconnecting: .reconnecting
    case .offline: .offline
    case .busy: .busy(retryTime: retryTime ?? "")
    }
  }
}

struct PriceStatusLabel: View {
  let status: PriceStatusText

  var body: some View {
    HStack(spacing: 6) {
      Circle().frame(width: 8, height: 8)
      Text(status.word).textSize(.small)
    }
    .foregroundStyle(status.colour)
  }
}
