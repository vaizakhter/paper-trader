#if DEBUG_TOOLS
  import SwiftUI

  extension EnvironmentValues {
    @Entry var isDebugPageOpen: Binding<Bool>?
  }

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
            .contentShape(.rect)
        }
      }
    }
  }
#endif
