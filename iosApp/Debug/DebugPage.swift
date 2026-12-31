#if DEBUG_TOOLS
  import Shared
  import SwiftUI

  /// The list with every screen state and every fake (F-88). Standard list parts only.
  struct DebugPage: View {
    @Binding var scenarios: ScenarioChoices
    @Environment(\.colorScheme) private var phoneScheme
    @State private var chosenScheme: ColorScheme?
    @State private var openScreen: DebugScreen?

    var body: some View {
      List {
        Picker("Light or dark", selection: scheme) {
          Text("Light").tag(ColorScheme.light)
          Text("Dark").tag(ColorScheme.dark)
        }
        .pickerStyle(.segmented)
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
        }
      }
      .debugLabel(isShown: scenarios.areOn)
      .fullScreenCover(item: $openScreen) { screen in
        screen.example
          .overlay(alignment: .bottomLeading) { closeButton }
          .debugLabel(isShown: scenarios.areOn)
          .preferredColorScheme(scheme.wrappedValue)
      }
    }

    private var scheme: Binding<ColorScheme> {
      Binding(get: { chosenScheme ?? phoneScheme }, set: { chosenScheme = $0 })
    }

    private var closeButton: some View {
      Button("Close debug") { openScreen = nil }
        .buttonStyle(.bordered)
        .padding(.leading, Layout.sideMargin)
    }

    private func text(of choice: DatabaseChoice) -> String {
      switch choice {
      case .opens: "Opens"
      case .doesNotOpen: "Does not open"
      }
    }
  }
#endif
