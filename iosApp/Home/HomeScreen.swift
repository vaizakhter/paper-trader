import Shared
import SwiftUI

/// Shows the saved row that proves the versions (K-15), until `add-home` builds the real screen.
struct HomeScreen: View {
  let paperTrader: PaperTrader
  @State private var state: SampleState = SampleStateLoading.shared

  var body: some View {
    Text(text)
      .textSize(.row)
      .foregroundStyle(Color.mainText)
      .accessibilityIdentifier("sample")
      .contentWidth()
      .frame(maxHeight: .infinity)
      .background(Color.chartBackground)
      .task {
        paperTrader.open()
        for await newState in paperTrader.state {
          state = newState
        }
      }
  }

  private var text: String {
    switch onEnum(of: state) {
    case .loading: "Opening"
    case .failed: "Could not open"
    case .opened(let opened): "Opened: \(opened.times)"
    }
  }
}
