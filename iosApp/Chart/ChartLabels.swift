import Shared
import SwiftUI

struct ChartLabels: View {
  let places: ChartPlaces
  let prices: [String]
  let times: [TimeLabel]
  let candlesWidth: CGFloat

  var body: some View {
    GeometryReader { area in
      ForEach(Array(zip(places.lines, prices)), id: \.1) { line, price in
        Text(price)
          .position(x: (candlesWidth + area.size.width) / 2, y: line.y)
      }
      ForEach(Array(times.enumerated()), id: \.offset) { _, label in
        Text(label.text)
          .position(x: label.x, y: (places.volumeBottom + area.size.height) / 2)
      }
    }
    .lineLimit(1)
    .textSize(.chartLabel)
    .foregroundStyle(Color.quietText)
    .accessibilityHidden(true)
  }
}
