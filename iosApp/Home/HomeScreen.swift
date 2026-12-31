import Shared
import SwiftUI

struct HomeScreen: View {
  let state: SampleState

  var body: some View {
    VStack(spacing: 0) {
      Text(text)
        .textSize(.row)
        .foregroundStyle(Color.mainText)
        .accessibilityIdentifier("sample")
        .frame(maxHeight: .infinity)
      #if DEBUG_TOOLS
        DebugRow()
      #endif
    }
    .contentWidth()
    .background(Color.chartBackground)
  }

  private var text: String {
    switch onEnum(of: state) {
    case .loading: "Opening"
    case .failed: "Could not open"
    case .opened(let opened): "Opened: \(opened.times)"
    }
  }
}
