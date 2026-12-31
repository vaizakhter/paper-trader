import Shared
import SwiftUI

/// Starts the logic and gives its state to the screens. The screens only show what they are given,
/// so the debug page can open them without any logic (F-89).
struct RunningApp: View {
  let paperTrader: PaperTrader
  @State private var state: SampleState = SampleStateLoading.shared

  var body: some View {
    HomeScreen(state: state)
      .task {
        paperTrader.open()
        for await newState in paperTrader.state {
          state = newState
        }
      }
  }
}
