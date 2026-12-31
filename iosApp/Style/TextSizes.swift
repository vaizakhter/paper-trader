import SwiftUI

enum TextSize: CGFloat, CaseIterable {
  case chartLabel = 13
  case small = 15
  case row = 16
  case amount = 22
  case filledQuantity = 32
}

extension View {
  func textSize(_ size: TextSize) -> some View {
    modifier(GrowingText(size: size))
  }
}

private struct GrowingText: ViewModifier {
  @ScaledMetric private var points: CGFloat

  init(size: TextSize) {
    _points = ScaledMetric(wrappedValue: size.rawValue)
  }

  func body(content: Content) -> some View {
    content.font(.system(size: points).monospacedDigit())
  }
}
