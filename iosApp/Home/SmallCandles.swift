import Shared
import SwiftUI

struct SmallCandles: View {
  let candles: HomeCandles
  let isFaded: Bool
  @Environment(\.displayScale) private var displayScale

  var body: some View {
    switch onEnum(of: candles) {
    case .loading:
      RoundedRectangle(cornerRadius: 6).fill(Color.line).pulsing().smallCandlesSize()
    case .nothing:
      EmptyView()
    case .shown(let shown):
      if let places = ChartPlacesKt.placeSmallCandles(
        newest: shown.newest, pixel: 1 / displayScale)
      {
        CandlePicture(places: places, hasVolume: false)
          .opacity(isFaded ? Layout.notLiveChartOpacity : 1)
          .smallCandlesSize()
      }
    }
  }
}

extension View {
  fileprivate func smallCandlesSize() -> some View {
    frame(width: Layout.smallCandlesWidth, height: Layout.smallCandlesHeight)
      .accessibilityHidden(true)
  }
}
