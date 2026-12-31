import Shared
import SwiftUI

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
