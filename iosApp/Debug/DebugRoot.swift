#if DEBUG_TOOLS
  import Shared
  import SwiftUI

  struct ScenarioChoices: Equatable {
    var areOn = false
    var database = DatabaseChoice.opens
  }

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
