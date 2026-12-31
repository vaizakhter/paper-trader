#if DEBUG_TOOLS
  import Shared
  import SwiftUI

  extension DebugScreen {
    /// The real screen with fixed example data. It runs no logic, and its buttons do nothing (F-89).
    @MainActor @ViewBuilder var example: some View {
      switch self {
      case .sampleOpening: HomeScreen(state: SampleStateLoading.shared)
      case .sampleFailed: HomeScreen(state: SampleStateFailed.shared)
      case .sampleOpened: HomeScreen(state: SampleStateOpened(times: 3))
      }
    }
  }
#endif
