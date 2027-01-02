import Shared
import SwiftUI

/// The one file that knows how the chart is drawn, so the tool can be replaced (C-35).
struct CandleChart: View {
  let places: ChartPlaces
  let isFaded: Bool
  var crosshair: CGFloat?

  var body: some View {
    ZStack(alignment: .topLeading) {
      Canvas { context, size in
        for line in places.lines {
          context.fill(
            Path(CGRect(x: 0, y: line.y, width: size.width, height: 1)),
            with: .color(.line.opacity(Layout.chartLineOpacity)))
        }
        if let crosshair = crosshair.map({ min(max($0, 0), size.width) }) {
          context.stroke(
            Path { $0.addLines([.init(x: crosshair, y: 0), .init(x: crosshair, y: size.height)]) },
            with: .color(.quietText), lineWidth: 1)
        }
      }
      CandlePicture(places: places, hasVolume: true)
        .opacity(isFaded ? Layout.notLiveChartOpacity : 1)
    }
    .clipped()
    .accessibilityHidden(true)
  }
}

struct CandlePicture: View {
  let places: ChartPlaces
  let hasVolume: Bool
  @Environment(\.accessibilityDifferentiateWithoutColor) private var needsShapes
  @Environment(\.displayScale) private var displayScale

  var body: some View {
    Canvas { context, size in
      for rises in [true, false] {
        let candles = places.candles.filter { $0.rises == rises }
        let colour = GraphicsContext.Shading.color(rises ? .buy : .sell)
        context.stroke(
          Path { path in for candle in candles { addWick(of: candle, to: &path) } }, with: colour,
          lineWidth: 1)
        let bodies = Path { path in for candle in candles { path.addRect(body(of: candle)) } }
        if rises && needsShapes {
          context.stroke(bodies, with: colour, lineWidth: 1)
        } else {
          context.fill(bodies, with: colour)
        }
        if hasVolume {
          context.fill(
            Path { path in for candle in candles { path.addRect(volume(of: candle)) } },
            with: .color((rises ? Color.buy : .sell).opacity(Layout.volumeOpacity)))
        }
      }
      if hasVolume, let price = places.livePrice?.doubleValue {
        context.stroke(
          Path { $0.addLines([.init(x: 0, y: price), .init(x: size.width, y: price)]) },
          with: .color(.mainText), style: StrokeStyle(lineWidth: 1, dash: [3, 3]))
      }
    }
  }

  // Two lines, so a hollow body stays empty.
  private func addWick(of candle: CandlePlace, to path: inout Path) {
    path.addLines([.init(x: candle.x, y: candle.high), .init(x: candle.x, y: candle.bodyTop)])
    path.addLines([.init(x: candle.x, y: candle.bodyBottom), .init(x: candle.x, y: candle.low)])
  }

  private func body(of candle: CandlePlace) -> CGRect {
    let inset = candle.rises && needsShapes ? min(0.5, candle.width / 4) : 0
    return CGRect(
      x: candle.x - candle.width / 2, y: candle.bodyTop, width: candle.width,
      height: candle.bodyBottom - candle.bodyTop
    ).insetBy(dx: inset, dy: 0)
  }

  private func volume(of candle: CandlePlace) -> CGRect {
    CGRect(
      x: candle.x - candle.width / 2, y: candle.volumeTop, width: candle.width,
      height: places.volumeBottom - candle.volumeTop)
  }
}
