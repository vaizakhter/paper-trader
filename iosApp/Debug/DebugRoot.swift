#if DEBUG_TOOLS
  import Shared
  import SwiftUI

  struct ScenarioChoices: Equatable {
    var areOn = false
    var database = DatabaseChoice.opens
    var saving = SavingChoice.real
  }

  struct DebugRoot: View {
    @State private var paperTrader: PaperTrader
    @State private var scenarios = ScenarioChoices()
    @State private var isPageOpen = false
    @State private var example = UserDefaults.standard.string(forKey: DebugScreen.launchArgument)
      .flatMap(DebugScreen.init)

    init(paperTrader: PaperTrader) {
      _paperTrader = State(initialValue: paperTrader)
    }

    var body: some View {
      if let example {
        DebugExample(screen: example)
          .id(example)
          // Opening the app again for each screen took half the time of the screen tests.
          .simultaneousGesture(TapGesture(count: 2).onEnded { self.example = example.next })
          // Without this, the gray bars pulse, and no two pictures of them are equal (R-18).
          .transaction { $0.animation = nil }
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
      isPageOpen = false
      // Swift cannot see that each call only adds work to the one queue of `PaperTrader`.
      nonisolated(unsafe) let old = paperTrader
      Task {
        do {
          paperTrader = try await RestartAppKt.restartAppWithSaving(
            old: old, scenario: scenarios.areOn ? scenarios.database : nil,
            saving: scenarios.areOn ? scenarios.saving : nil)
        } catch {
          fatalError("The app did not restart: \(error)")
        }
      }
    }
  }

  extension View {
    func debugLabel(isShown: Bool) -> some View {
      safeAreaInset(edge: .top, spacing: 0) {
        if isShown {
          Text("Debug")
            .textSize(.small)
            .foregroundStyle(Color.mainText)
            .accessibilityIdentifier("debugLabel")
        }
      }
    }
  }
#endif
