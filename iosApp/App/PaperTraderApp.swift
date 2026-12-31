import Shared
import SwiftUI

@main
struct PaperTraderApp: App {
  private let paperTrader = CreatePaperTraderKt.createPaperTrader()

  var body: some Scene {
    WindowGroup {
      HomeScreen(paperTrader: paperTrader)
    }
  }
}
