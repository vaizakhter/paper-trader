#if DEBUG_TOOLS
  import Shared
  import SwiftUI

  extension DebugScreen {
    @MainActor @ViewBuilder var example: some View {
      switch self {
      case .sampleOpening: HomeScreen(state: SampleStateLoading.shared)
      case .sampleFailed: HomeScreen(state: SampleStateFailed.shared)
      case .sampleOpened: HomeScreen(state: SampleStateOpened(times: 3))
      }
    }
  }
#endif
