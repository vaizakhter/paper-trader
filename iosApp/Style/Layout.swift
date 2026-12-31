import SwiftUI

enum Layout {
  static let sideMargin: CGFloat = 20
  static let mainButtonHeight: CGFloat = 56
  static let controlHeight: CGFloat = 44
  static let contentWidth: CGFloat = 600
}

extension View {
  /// Everything except the chart is at most 600 points wide and centred, in any window (N-21).
  func contentWidth() -> some View {
    frame(maxWidth: Layout.contentWidth)
      .padding(.horizontal, Layout.sideMargin)
      .frame(maxWidth: .infinity)
  }
}
