#if DEBUG_TOOLS
  import Shared
  import SwiftUI

  struct DebugPage: View {
    @Binding var scenarios: ScenarioChoices
    @Environment(\.colorScheme) private var phoneScheme
    @State private var chosenDark: Bool?
    @State private var openScreen: DebugScreen?

    var body: some View {
      List {
        Toggle("Dark", isOn: isDark)
        Section("Screens") {
          ForEach(DebugScreen.allCases) { screen in
            Button(screen.rawValue) { openScreen = screen }
          }
        }
        Section("Scenarios") {
          Toggle("Use scenarios", isOn: $scenarios.areOn)
          Picker("Database", selection: $scenarios.database) {
            ForEach(DatabaseChoice.allCases, id: \.self) { Text(text(of: $0)) }
          }
          Picker("Saving an order", selection: $scenarios.saving) {
            ForEach(SavingChoice.allCases, id: \.self) { Text(text(of: $0)) }
          }
        }
      }
      .debugLabel(isShown: scenarios.areOn)
      .fullScreenCover(item: $openScreen) { screen in
        DebugExample(screen: screen)
          .overlay(alignment: .bottomLeading) { closeButton }
          .debugLabel(isShown: scenarios.areOn)
          .preferredColorScheme(isDark.wrappedValue ? .dark : .light)
      }
    }

    private var isDark: Binding<Bool> {
      Binding(get: { chosenDark ?? (phoneScheme == .dark) }, set: { chosenDark = $0 })
    }

    private var closeButton: some View {
      Button("Close debug") { openScreen = nil }
        .buttonStyle(.bordered)
        .foregroundStyle(Color.mainText)
        .controlSize(.large)
        .padding(.leading, Layout.sideMargin)
    }

    private func text(of choice: DatabaseChoice) -> String {
      switch choice {
      case .opens: "Opens"
      case .doesNotOpen: "Does not open"
      case .doesNotMatch: "Does not match the history"
      }
    }

    private func text(of choice: SavingChoice) -> String {
      switch choice {
      case .real: "Real"
      case .takes4Seconds: "Takes 4 s"
      case .fails: "Fails"
      case .resultUnknown: "Result unknown"
      }
    }
  }
#endif
