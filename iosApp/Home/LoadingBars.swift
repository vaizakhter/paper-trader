import SwiftUI

struct LoadingBars: View {
  var body: some View {
    VStack(alignment: .leading, spacing: 0) {
      bar(as: .filledQuantity).frame(maxWidth: 190)
      Text(" ").textSize(.small)
      VStack(spacing: 0) {
        bar(as: .row).frame(minHeight: Layout.controlHeight)
        bar(as: .row).frame(minHeight: Layout.controlHeight)
      }
      .padding(.top, Layout.balancesTop)
    }
    .pulsing()
    .accessibilityHidden(true)
  }

  /// An empty text is as high as the real one, so nothing jumps when the values come.
  private func bar(as size: TextSize) -> some View {
    Text(" ")
      .textSize(size)
      .padding(.vertical, size == .row ? 8 : 0)
      .frame(maxWidth: .infinity)
      .background(Color.line, in: .rect(cornerRadius: 6))
  }
}
