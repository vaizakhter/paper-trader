#if DEBUG_TOOLS
  /// The names of "States listed in Screens". The screen tests are built with this file too, so a
  /// state is defined once (F-90). Each feature adds its own states here.
  enum DebugScreen: String, CaseIterable, Identifiable {
    case sampleOpening = "Sample, opening"
    case sampleFailed = "Sample, could not open"
    case sampleOpened = "Sample, opened"

    /// The tests open the app with this argument and a name, and get only that screen.
    static let launchArgument = "debugScreen"

    var id: Self { self }
  }
#endif
