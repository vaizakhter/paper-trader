import Shared
import SwiftUI

extension PortfolioReady {
  /// Nobody sees or hears these amounts. Only their size counts, for the gray bars.
  static var hidden: PortfolioReady {
    PortfolioReady(
      total: "$10,000.00", isTotalQuiet: false, line: PortfolioLineSame(amount: "$0.00"),
      usd: "$10,000.00", btc: "0.00000000 BTC")
  }
}

extension View {
  @ViewBuilder func hidden(_ isHidden: Bool) -> some View {
    if isHidden { hidden() } else { self }
  }

  @ViewBuilder func grayBar(
    isShown: Bool, width: CGFloat = .infinity, gap: CGFloat = 0
  ) -> some View {
    if isShown {
      hidden()
        .background(alignment: .leading) {
          RoundedRectangle(cornerRadius: 6)
            .fill(Color.line)
            .frame(maxWidth: width)
            .padding(.vertical, gap)
            .pulsing()
        }
    } else {
      self
    }
  }
}
