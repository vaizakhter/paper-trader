#if DEBUG_TOOLS
  /// The screen tests are built with this file too (F-90), and they cannot import `Shared`.
  enum DebugScreen: String, CaseIterable, Identifiable {
    case sampleOpening = "Sample, opening"
    case sampleFailed = "Sample, could not open"
    case sampleOpened = "Sample, opened"

    static let launchArgument = "debugScreen"

    var id: Self { self }
  }
#endif
