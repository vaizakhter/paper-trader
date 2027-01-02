import SwiftUI

/// One line, and two lines at the accessibility text sizes (F-78).
struct OneOrTwoLines<Content: View>: View {
  @ViewBuilder let content: Content
  @Environment(\.dynamicTypeSize) private var textSize

  var body: some View {
    if textSize.isAccessibilitySize {
      VStack(alignment: .leading, spacing: 0) { content }
    } else {
      HStack(spacing: 10) { content }
    }
  }
}

extension View {
  func oneLineNumber() -> some View {
    lineLimit(1).minimumScaleFactor(0.3)
  }
}

extension EnvironmentValues {
  /// Tells the sheet whether its parts are scrolled down.
  @Entry var isScrolledDown: Binding<Bool> = .constant(false)
}

/// Scrolls only when the content does not fit. With ViewThatFits here, Xcode's audit of Dynamic Type
/// fails.
struct FittedScroll<Content: View>: View {
  @ViewBuilder let content: Content
  @State private var height = CGFloat.infinity
  @Environment(\.isScrolledDown) private var isScrolledDown
  var body: some View {
    ScrollView {
      content.onGeometryChange(for: CGFloat.self) {
        $0.size.height
      } action: {
        height = $0
      }
      .onGeometryChange(for: Bool.self) {
        $0.frame(in: .scrollView).minY < -1
      } action: {
        isScrolledDown.wrappedValue = $0
      }
    }
    .scrollBounceBehavior(.basedOnSize).frame(maxHeight: height)
  }
}
