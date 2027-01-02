import SwiftUI

enum Layout {
  static let sideMargin: CGFloat = 20
  static let mainButtonHeight: CGFloat = 56
  static let controlHeight: CGFloat = 44
  static let contentWidth: CGFloat = 600
  static let cardPadding: CGFloat = 16
  static let corner: CGFloat = 14
  static let balancesTop: CGFloat = 12
  static let chartHeight: CGFloat = 300
  static let notLiveChartOpacity = 0.45
  static let underline: CGFloat = 2
  static let tabsBottom: CGFloat = 36
  static let largeTabGap: CGFloat = 8
  static let tradeButtonGap: CGFloat = 10
  static let barPadding: CGFloat = 12
  static let sheetCorner: CGFloat = 22
  static let sheetGap: CGFloat = 12
  static let segmentInset: CGFloat = 3
  static let shareGap: CGFloat = 10
  static let caretRoom: CGFloat = 12
  static let amountLabelPad: CGFloat = 9
  static let orderRow: CGFloat = 28
  static let tightGap: CGFloat = 4
  static let swipeDistance: CGFloat = 60
  static let stroke: CGFloat = 1
  static let filterGap: CGFloat = 24
  static let orderIcon: CGFloat = 36
  static let orderCorner: CGFloat = 16
  static let historyRetryPad: CGFloat = 28
  static let bannerIcon: CGFloat = 24
  /// The tallest status bar, so that the banner slides in from outside the screen.
  static let statusBar: CGFloat = 62
  static let resultRow: CGFloat = 26
  static let resultHeight: CGFloat = 573
  static let iconSize: CGFloat = 96
  static let tickLine: CGFloat = 5
  static let failureTop: CGFloat = 45
}

extension View {
  func contentWidth() -> some View {
    frame(maxWidth: Layout.contentWidth)
      .padding(.horizontal, Layout.sideMargin)
      .frame(maxWidth: .infinity)
  }

  func sheetChrome() -> some View {
    padding(.vertical, Layout.cardPadding).contentWidth()
      .frame(maxWidth: Layout.contentWidth + 2 * Layout.sideMargin)
      .background {
        UnevenRoundedRectangle(
          topLeadingRadius: Layout.sheetCorner, topTrailingRadius: Layout.sheetCorner
        )
        .fill(Color.sheet.shadow(.drop(color: .line, radius: 1)))
        .ignoresSafeArea(edges: .bottom)
      }
      .frame(maxWidth: .infinity)
  }
}
