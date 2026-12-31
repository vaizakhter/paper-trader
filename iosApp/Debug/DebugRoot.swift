#if DEBUG_TOOLS
  import Shared
  import SwiftUI

  /// The choices of "Choices listed in Scenarios". They are never saved, so opening the app again
  /// turns scenarios off (F-93).
  struct ScenarioChoices: Equatable {
    var areOn = false
    var database = DatabaseChoice.opens
  }

  /// The running app with the debug page. A test that names a screen gets only that screen (F-90).
  struct DebugRoot: View {
    @State private var paperTrader: PaperTrader
    @State private var scenarios = ScenarioChoices()
    @State private var isPageOpen = false

    init(paperTrader: PaperTrader) {
      _paperTrader = State(initialValue: paperTrader)
    }

    var body: some View {
      if let name = UserDefaults.standard.string(forKey: DebugScreen.launchArgument) {
        DebugScreen(rawValue: name)?.example
      } else {
        RunningApp(paperTrader: paperTrader)
          .id(ObjectIdentifier(paperTrader))
          .environment(\.isDebugPageOpen, $isPageOpen)
          .debugLabel(isShown: scenarios.areOn)
          .sheet(isPresented: $isPageOpen) { DebugPage(scenarios: $scenarios) }
          .onChange(of: scenarios) { old, new in
            if old.areOn || new.areOn { restart() }
          }
      }
    }

    /// Starts new logic and goes back to Home. Scenarios have their own database (F-92).
    private func restart() {
      paperTrader.close()
      paperTrader =
        scenarios.areOn
        ? CreateScenarioAppKt.createScenarioApp(database: scenarios.database)
        : CreatePaperTraderKt.createPaperTrader()
      isPageOpen = false
    }
  }

  extension View {
    /// Stays at the top of every screen while scenarios are on (F-93).
    func debugLabel(isShown: Bool) -> some View {
      safeAreaInset(edge: .top, spacing: 0) {
        if isShown {
          Text("Debug")
            .textSize(.chartLabel)
            .foregroundStyle(Color.mainText)
            .accessibilityIdentifier("debugLabel")
        }
      }
    }
  }
#endif
