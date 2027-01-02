import XCTest

@MainActor
final class DebugPageTests: XCTestCase {
  func testF88DebugRowIsLastOnHomeAndOpensTheList() {
    let app = openedApp()

    let row = app.buttons["Debug"]
    XCTAssertGreaterThan(row.frame.minY, app.staticTexts["BTC/USD"].frame.maxY)
    XCTAssertGreaterThanOrEqual(row.frame.minY, app.buttons["Order history"].frame.maxY)
    XCTAssertGreaterThanOrEqual(row.frame.height, 44)
    // F-81: the row can be tapped where it has no letters too.
    row.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.1)).tap()
    XCTAssertTrue(app.switches["Dark"].waitForExistence(timeout: 5))

    XCTAssertTrue(app.staticTexts["Screens"].exists)
    scroll(to: app.switches["Use scenarios"], in: app)
    XCTAssertTrue(app.staticTexts["Scenarios"].exists)
  }

  func testF89EveryStateOpensItsButtonsDoNothingAndItClosesAgain() {
    let app = openedApp()
    openDebugPage(in: app)

    for screen in DebugScreen.allCases {
      scroll(to: app.buttons[screen.rawValue], in: app)
      app.buttons[screen.rawValue].tap()
      let close = app.buttons["Close debug"]
      XCTAssertTrue(close.waitForExistence(timeout: 5), screen.rawValue)
      if screen == .question { app.alerts.buttons["Cancel"].tap() }
      if screen.isDetails {
        // The details cover the page and "Close debug", and only Done takes them away.
        XCTAssertTrue(app.buttons["Done"].waitForExistence(timeout: 5), screen.rawValue)
        checkTexts(of: screen, in: app)
        app.buttons["Done"].tap()
        XCTAssertTrue(app.buttons["Done"].waitForNonExistence(timeout: 5), screen.rawValue)
      } else {
        tapOwnButtons(of: screen, in: app)
        checkTexts(of: screen, in: app)
      }
      XCTAssertGreaterThanOrEqual(close.frame.height, Layout.controlHeight)
      XCTAssertLessThan(close.frame.midX, app.frame.midX)
      XCTAssertGreaterThan(close.frame.minY, app.frame.height * 0.8)
      close.tap()
      XCTAssertTrue(app.buttons[screen.rawValue].waitForExistence(timeout: 5))
    }
  }

  func testF89ACardOfAHistoryExampleOpensNothing() {
    let app = openedApp(showing: .historyAll)

    app.buttons[
      "Buy BTC, Market, 14:45, Not filled, Amount 0.17150000 BTC, Reason Price just moved"
    ].tap()

    XCTAssertFalse(app.buttons["Done"].waitForExistence(timeout: 2))
  }

  func testF89LightAndDarkApplyToTheOpenedScreen() throws {
    let app = openedApp()
    openDebugPage(in: app)

    // The chart background in "App colours and text sizes".
    for (choice, colour) in [("1", "0B0C0E"), ("0", "F2F3F5"), ("1", "0B0C0E")] {
      let dark = app.switches["Dark"]
      if dark.value as? String != choice { dark.switches.firstMatch.tap() }
      app.buttons[DebugScreen.inProfit.rawValue].tap()
      let close = app.buttons["Close debug"]
      XCTAssertTrue(close.waitForExistence(timeout: 5))
      XCTAssertEqual(try edgeColours(), [colour], "Dark: \(choice)")
      try app.performAccessibilityAudit(for: .contrast)
      close.tap()
    }
  }

  func testF89AnExampleDoesNotOpenTheDatabase() throws {
    let app = openedApp()
    waitFor("US dollars", in: app)
    app.terminate()
    let before = try timeOfSave(in: "paper-trader.db")

    let example = openedApp(showing: .inProfit)

    // The real app opens it about 0.3 s after the launch.
    XCTAssertFalse(example.staticTexts["no text"].waitForExistence(timeout: 3))
    XCTAssertEqual(try timeOfSave(in: "paper-trader.db"), before)
  }

  func testF91F92F93AScenarioShowsItsProblemAndLeavesTheRealDataAlone() {
    let app = openedApp()
    waitFor("US dollars", in: app)
    let real = app.staticTexts["total"].label

    openDebugPage(in: app)
    chooseDatabase("Does not open", in: app)
    switchScenarios(in: app)
    waitFor("Couldn’t open your data", in: app)
    XCTAssertTrue(showsDebugLabel(app), "F-93: also without a database")
    // F-94. The price is that of the fake socket, so nothing here comes from Binance.
    waitFor("$51,075.05", in: app)

    openDebugPage(in: app)
    chooseDatabase("Does not match the history", in: app)
    waitFor("Let’s check your data", in: app)

    openDebugPage(in: app)
    chooseDatabase("Opens", in: app)
    waitFor("$0.00 since start", in: app)

    openDebugPage(in: app)
    switchScenarios(in: app)
    waitFor("US dollars", in: app)
    XCTAssertFalse(showsDebugLabel(app))
    XCTAssertEqual(app.staticTexts["total"].label, real)
  }

  func testF93LabelShowsWhileScenariosAreOnAndARestartTurnsThemOff() {
    let app = openedApp()
    XCTAssertFalse(showsDebugLabel(app))

    openDebugPage(in: app)
    switchScenarios(in: app)
    waitFor("$51,075.05", in: app)
    XCTAssertTrue(showsDebugLabel(app), "Home")
    // F-77: at least 15 pt.
    XCTAssertGreaterThanOrEqual(
      app.staticTexts["debugLabel"].frame.height, UIFont.systemFont(ofSize: 15).lineHeight - 0.5)
    openDebugPage(in: app)
    XCTAssertTrue(showsDebugLabel(app), "debug page")
    app.buttons[DebugScreen.inProfit.rawValue].tap()
    XCTAssertTrue(app.buttons["Close debug"].waitForExistence(timeout: 5))
    XCTAssertTrue(showsDebugLabel(app), "example")

    app.terminate()
    let again = openedApp()
    XCTAssertFalse(showsDebugLabel(again))
    openDebugPage(in: again)
    scroll(to: again.switches["Use scenarios"], in: again)
    XCTAssertEqual(again.switches["Use scenarios"].value as? String, "0")
  }

  private func showsDebugLabel(_ app: XCUIApplication) -> Bool {
    app.staticTexts.matching(identifier: "debugLabel").allElementsBoundByIndex.contains {
      $0.isHittable && $0.label == "Debug" && $0.frame.maxY < app.frame.height * 0.2
    }
  }

  private func checkTexts(of screen: DebugScreen, in app: XCUIApplication) {
    for text in texts(of: screen) {
      XCTAssertTrue(showsInFront(text, in: app), "\(screen.rawValue): \(text)")
    }
  }

  private func tapOwnButtons(of screen: DebugScreen, in app: XCUIApplication) {
    let names =
      screen.isHistory
      ? ["Buys", "Sells", "Not filled", "All", "Retry"]
      : [
        "Try again", "Start fresh", "Buy", "Sell", "1 hour", "Change amount", "Check now", "Done",
        "Close",
      ]
    for name in names {
      guard let button = inFront(NSPredicate(format: "label == %@", name), in: app) else {
        continue
      }
      button.tap()
      XCTAssertFalse(app.alerts.firstMatch.waitForExistence(timeout: 1), name)
    }
    if let card = inFront(NSPredicate(format: "label BEGINSWITH 'BTC USD'"), in: app) {
      card.tap()
      XCTAssertFalse(app.buttons["Buy"].waitForExistence(timeout: 1), "the card of an example")
    }
    if screen.isHome,
      let row = inFront(NSPredicate(format: "label == 'Order history'"), in: app)
    {
      row.tap()
      XCTAssertFalse(app.buttons["Back"].waitForExistence(timeout: 1), "the row of an example")
    }
    if screen.isHistory { app.navigationBars.buttons.firstMatch.tap() }
    // F-89: the Back button and the tabs of an example change nothing either.
    if app.buttons["1 hour"].exists {
      XCTAssertFalse(app.buttons["1 hour"].isSelected)
      app.navigationBars.buttons.firstMatch.tap()
    }
  }

  /// The real app behind the debug page can have a button of the same name.
  private func inFront(_ match: NSPredicate, in app: XCUIApplication) -> XCUIElement? {
    app.buttons.matching(match).allElementsBoundByIndex.first(where: \.isHittable)
  }

  private func waitFor(_ text: String, in app: XCUIApplication) {
    XCTAssertTrue(app.staticTexts[text].waitForExistence(timeout: 20), text)
  }

  /// From "What Home shows in each state", F-94, the "Beside the price" column of 2.3, and the
  /// "User sees" table of SM-7.
  private func texts(of screen: DebugScreen) -> [String] {
    switch screen {
    case .newUser: ["$10,000.00", "$0.00 since start", "0.00000000 BTC", "Live"]
    case .inProfit: ["$10,009.73", "▲ $9.73 since start", "0.00998003 BTC", "Live"]
    case .atALoss: ["$9,992.05", "▼ $7.95 since start", "0.00963391 BTC", "Live"]
    case .notLive: ["$10,009.73", "as of 14:32", "$51,075.05", "Reconnecting"]
    case .opening: ["Practice portfolio", "$51,075.05 ▲", "Live"]
    case .noPriceYet: ["$10,000.00", "$0.00 since start", "Connecting"]
    case .cannotOpen, .question: ["Couldn’t open your data", "Nothing was deleted.", "Live"]
    case .doesNotMatch: ["Let’s check your data", "Nothing was deleted.", "Live"]
    case .falling: ["$51,075.05 ▼", "Live"]
    case .waiting: ["as of 14:32", "Waiting"]
    case .offline: ["as of 14:32", "Offline"]
    case .busy: ["as of 14:32", "Retry 14:35"]
    case .bitcoinLive: ["BTC USD", "$51,075.05 ▲", "Live"]
    case .bitcoinFalling: ["BTC USD", "$51,075.05 ▼", "Live"]
    case .bitcoinNotLive: ["BTC USD", "$51,075.05", "Reconnecting"]
    case .bitcoinNoPrice: ["BTC USD", "Connecting"]
    case .bitcoinBusy: ["BTC USD", "$51,075.05", "Retry 14:35"]
    case .bitcoinNoData: ["BTC USD", "$51,075.05 ▲", "Live"]
    case .ticketBuy, .ticketSell, .ticketReady, .ticketNotLive, .ticketNotLiveShare, .ticketWhole,
      .ticketUnderMinimum, .ticketNotEnough, .ticketTooSmall, .ticketNothing:
      ["BTC USD", "Market order"]
    case .confirmBuy, .confirmSell, .confirmMoved, .confirmMinimum, .confirmNotLive,
      .confirmPlacing, .confirmPlacingHide:
      ["Confirm order", "Market"]
    case .filledBuy: ["Buy order filled", "New balances"]
    case .filledSell: ["Sell order filled", "New balances"]
    case .rejectedMoved: ["Price just moved", "You’re $0.10 short. Nothing was traded."]
    case .rejectedMinimum: ["Price just moved", "The order fell under $5. Nothing was traded."]
    case .rejectedSmall:
      ["Price just moved", "The amount is now too small. Nothing was traded."]
    case .rejectedNotLive: ["Connection dropped", "Nothing was traded. Try again soon."]
    case .rejectedSave: ["Order didn’t go through", "Nothing was traded. Please try again."]
    case .unknown: ["Let’s check this order", "We’re not sure it was saved."]
    case .bannerBuy, .bannerSell, .bannerFailed, .bannerUnknown:
      ["BTC USD", title(of: screen), line(of: screen)]
    case .historyAll: ["Order history", "In progress", "Placing", "Today", "Price just moved"]
    case .historyBuys: ["Order history", "Today", "Yesterday", "Filled", "Connection dropped"]
    case .historySells: ["Order history", "Today", "Sell BTC", "$256.05"]
    case .historyNotFilled: ["Order history", "Price just moved", "Connection dropped"]
    case .historyLoading: ["Order history"]
    case .historyNoOrders:
      ["Order history", "No orders yet", "Your buys and sells will show here."]
    case .historyNoBuys: ["Order history", "No buys yet"]
    case .historyNoSells: ["Order history", "No sells yet"]
    case .historyEveryFilled: ["Order history", "Every order filled"]
    case .historyLoadingMore: ["Order history", "Today", "Yesterday"]
    // "Close debug" lies over "Couldn’t load more", which ScreenTests checks.
    case .historyMoreFailed: ["Order history", "Today", "Yesterday"]
    case .historyFailed:
      ["Order history", "Couldn’t load your orders", "They’re still saved on this phone."]
    case .historyFilledDetails: ["Buy order filled", "Balances after"]
    case .historyNotFilledDetails: ["Price just moved", "Nothing was traded."]
    }
  }

  /// The rows of "Banner words and times" and the states table for F-56.
  private func title(of screen: DebugScreen) -> String {
    switch screen {
    case .bannerBuy: "Buy order filled"
    case .bannerSell: "Sell order filled"
    case .bannerFailed: "Price just moved"
    default: "Let’s check this order"
    }
  }

  private func line(of screen: DebugScreen) -> String {
    switch screen {
    case .bannerBuy: "+0.00978951 BTC at $51,075.05"
    case .bannerSell: "-0.00500000 BTC at $51,075.05"
    case .bannerFailed: "You’re $0.10 short. Nothing was traded."
    default: "We’re not sure it was saved."
    }
  }
}
