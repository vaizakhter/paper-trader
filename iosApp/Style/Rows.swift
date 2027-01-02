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
  @Environment(\.isScrolledDown) private var isScrolledDown
  var body: some View {
    ContentHeight {
      ScrollView {
        content.onGeometryChange(for: Bool.self) {
          $0.frame(in: .scrollView).minY < -1
        } action: {
          isScrolledDown.wrappedValue = $0
        }
      }
      .scrollBounceBehavior(.basedOnSize)
    }
  }
}

/// As high as the content of its scroll view, at most the space that there is. A height that is
/// measured and then set is a moment too late, and the sheet jumps.
private struct ContentHeight: SwiftUI.Layout {
  func sizeThatFits(proposal: ProposedViewSize, subviews: LayoutSubviews, cache: inout ()) -> CGSize
  {
    let whole = subviews[0].sizeThatFits(ProposedViewSize(width: proposal.width, height: nil))
    return CGSize(width: whole.width, height: min(whole.height, proposal.height ?? .infinity))
  }

  func placeSubviews(
    in bounds: CGRect, proposal: ProposedViewSize, subviews: LayoutSubviews, cache: inout ()
  ) {
    subviews[0].place(at: bounds.origin, proposal: ProposedViewSize(bounds.size))
  }
}
