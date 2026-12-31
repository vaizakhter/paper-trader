#if DEBUG_TOOLS
  import SwiftUI

  extension EnvironmentValues {
    /// Whether the debug page is open. Only the running app has it, so an example has no "Debug"
    /// row (F-90).
    @Entry var isDebugPageOpen: Binding<Bool>?
  }

  /// The last row on Home (F-88).
  struct DebugRow: View {
    @Environment(\.isDebugPageOpen) private var isPageOpen

    var body: some View {
      if let isPageOpen {
        Button {
          isPageOpen.wrappedValue = true
        } label: {
          Text("Debug")
            .textSize(.row)
            .foregroundStyle(Color.mainText)
            .frame(maxWidth: .infinity, minHeight: Layout.controlHeight, alignment: .leading)
        }
      }
    }
  }
#endif
