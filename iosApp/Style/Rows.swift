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

struct FittedScroll<Content: View>: View {
  @ViewBuilder let content: Content
  @State private var height = CGFloat.infinity
  var body: some View {
    ScrollView {
      content.onGeometryChange(for: CGFloat.self) {
        $0.size.height
      } action: {
        height = $0
      }
    }
    .scrollBounceBehavior(.basedOnSize).frame(maxHeight: height)
  }
}
