import SwiftUI

/// The text sizes of "App colours and text sizes", in points at the phone's normal text size.
enum TextSize: CGFloat, CaseIterable {
  case chartLabel = 13
  case small = 15
  case row = 16
  case amount = 22
  case filledQuantity = 32
}

extension View {
  /// The system font with equal-width digits. It grows with the user's text size (F-77).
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
