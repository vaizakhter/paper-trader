import Shared
import SwiftUI

@main
struct PaperTraderApp: App {
  private let paperTrader = CreatePaperTraderKt.createPaperTrader()

  var body: some Scene {
    WindowGroup {
      #if DEBUG_TOOLS
        DebugRoot(paperTrader: paperTrader)
      #else
        RunningApp(paperTrader: paperTrader)
      #endif
    }
  }
}
