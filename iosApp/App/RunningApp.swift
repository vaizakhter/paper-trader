import Shared
import SwiftUI

struct RunningApp: View {
  let paperTrader: PaperTrader
  @State private var home: HomeState
  @State private var ticket: TicketState?
  @State private var confirm: ConfirmView?
  @State private var end: OrderEnd?
  @State private var banner: OrderBanner?
  @State private var isQuestionOpen = false
  @State private var isBitcoinOpen = false
  @Environment(\.scenePhase) private var scenePhase

  init(paperTrader: PaperTrader) {
    self.paperTrader = paperTrader
    _home = State(initialValue: paperTrader.home.value)
  }

  var body: some View {
    Screens(
      state: home, isQuestionOpen: $isQuestionOpen, isBitcoinOpen: $isBitcoinOpen,
      tryAgain: { paperTrader.tryAgain() }, startFresh: { paperTrader.startFresh() },
      chooseTab: { paperTrader.chooseTab(tab: $0) }, ticket: ticket, confirm: confirm, end: end,
      banner: banner, placingFixed: nil, trader: paperTrader
    )
    .task {
      for await newState in paperTrader.home {
        home = newState
      }
    }
    .task {
      for await newTicket in paperTrader.ticket {
        ticket = newTicket
      }
    }
    .task {
      for await step in paperTrader.confirmStep {
        confirm = step
      }
    }
    .task {
      for await step in paperTrader.endStep {
        end = step
      }
    }
    .task {
      for await step in paperTrader.bannerStep {
        banner = step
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
