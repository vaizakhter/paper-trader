import SwiftUI

enum Layout {
  static let sideMargin: CGFloat = 20
  static let mainButtonHeight: CGFloat = 56
  static let controlHeight: CGFloat = 44
  static let contentWidth: CGFloat = 600
  static let cardPadding: CGFloat = 16
  static let corner: CGFloat = 14
  static let balancesTop: CGFloat = 12
  static let smallCandlesWidth: CGFloat = 88
  static let smallCandlesHeight: CGFloat = 44
  static let chartLineOpacity = 0.6
  static let volumeOpacity = 0.5
  static let notLiveChartOpacity = 0.45
  static let smallestInformationLine = 0.4
  static let chartLabelGap: CGFloat = 8
  static let priceGap: CGFloat = 7
  static let chartHeight: CGFloat = 300
  static let underline: CGFloat = 2
  static let tabsBottom: CGFloat = 36
  static let largeTabGap: CGFloat = 8
  static let tradeButtonGap: CGFloat = 10
  static let barPadding: CGFloat = 12
}

extension View {
  func contentWidth() -> some View {
    frame(maxWidth: Layout.contentWidth)
      .padding(.horizontal, Layout.sideMargin)
      .frame(maxWidth: .infinity)
  }
}
