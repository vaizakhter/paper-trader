import Shared
import SwiftUI

struct RunningApp: View {
  let paperTrader: PaperTrader
  @State private var home: HomeState
  @State private var isQuestionOpen = false
  @Environment(\.scenePhase) private var scenePhase

  init(paperTrader: PaperTrader) {
    self.paperTrader = paperTrader
    _home = State(initialValue: paperTrader.home.value)
  }

  var body: some View {
    HomeScreen(
      state: home, isQuestionOpen: $isQuestionOpen,
      tryAgain: { paperTrader.tryAgain() }, startFresh: { paperTrader.startFresh() }
    )
    .task {
      for await newState in paperTrader.home {
        home = newState
      }
    }
    .onChange(of: scenePhase, initial: true) { _, phase in
      switch phase {
      case .active:
        paperTrader.readRegion()
        paperTrader.enterForeground()
      case .background:
        paperTrader.enterBackground()
      case .inactive:
        break
      @unknown default:
        break
      }
    }
    .onReceive(changes(of: NSLocale.currentLocaleDidChangeNotification)) { _ in
      paperTrader.readRegion()
    }
    .onReceive(changes(of: .NSSystemTimeZoneDidChange)) { _ in paperTrader.readRegion() }
  }

  private func changes(of name: Notification.Name) -> NotificationCenter.Publisher {
    NotificationCenter.default.publisher(for: name)
  }
}
