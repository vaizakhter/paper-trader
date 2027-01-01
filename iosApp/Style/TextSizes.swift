import SwiftUI

enum TextSize: CGFloat, CaseIterable {
  case chartLabel = 13
  case small = 15
  case row = 16
  case amount = 22
  case filledQuantity = 32
  case total = 38

  fileprivate static let largestChartLabel = chartLabel.rawValue * 1.5
}

extension View {
  func textSize(_ size: TextSize) -> some View {
    modifier(GrowingText(size: size))
  }
}

private struct GrowingText: ViewModifier {
  private let size: TextSize
  @ScaledMetric private var points: CGFloat

  init(size: TextSize) {
    self.size = size
    _points = ScaledMetric(wrappedValue: size.rawValue)
  }

  func body(content: Content) -> some View {
    content.font(.system(size: grown).monospacedDigit())
  }

  private var grown: CGFloat {
    size == .chartLabel ? min(points, TextSize.largestChartLabel) : points
  }
}
