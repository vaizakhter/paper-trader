import Shared
import SwiftUI

struct RunningApp: View {
  let paperTrader: PaperTrader
  @State private var home: HomeState
  @State private var ticket: TicketState?
  @State private var order: OrderStep?
  @State private var banner: OrderStep?
  @State private var isQuestionOpen = false
  @State private var isBitcoinOpen = false
  @State private var history: HistoryScreen?
  @State private var isHistoryOpen = false
  @Environment(\.scenePhase) private var scenePhase

  init(paperTrader: PaperTrader) {
    self.paperTrader = paperTrader
    _home = State(initialValue: paperTrader.home.value)
  }

  var body: some View {
    Screens(
      state: home, isQuestionOpen: $isQuestionOpen, isBitcoinOpen: $isBitcoinOpen,
      isHistoryOpen: $isHistoryOpen,
      tryAgain: { paperTrader.tryAgain() }, startFresh: { paperTrader.startFresh() },
      openHistory: {
        paperTrader.openHistory()
        // The loop below gets the new state too late for the first picture of the page.
        history = paperTrader.history.value
      },
      chooseTab: { paperTrader.chooseTab(tab: $0) }, ticket: ticket, order: order, banner: banner,
      history: history, trader: paperTrader
    )
    .task {
      for await newState in paperTrader.home {
        home = newState
      }
    }
    .task {
      for await _ in paperTrader.ticket { readSteps() }
    }
    .task {
      for await _ in paperTrader.order { readSteps() }
    }
    .task {
      for await _ in paperTrader.banner { readSteps() }
    }
    .task {
      for await newHistory in paperTrader.history {
        history = newHistory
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

  /// The three together, so that the sheet hardly ever closes for a moment between the ticket and the
  /// order. The banner first: when it opens, Kotlin sets the order before it clears the banner.
  private func readSteps() {
    ticket = paperTrader.ticket.value
    banner = paperTrader.banner.value
    order = paperTrader.order.value
  }

  private func changes(of name: Notification.Name) -> NotificationCenter.Publisher {
    NotificationCenter.default.publisher(for: name)
  }
}
