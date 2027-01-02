import XCTest

@MainActor
final class ScreenTests: XCTestCase {
  private let normalSize = "UICTContentSizeCategoryL"
  private let largestSize = "UICTContentSizeCategoryAccessibilityXXXL"
  private var cardTops: [String: CGFloat] = [:]

  override func tearDown() async throws {
    XCUIDevice.shared.orientation = .portrait
  }

  // One test for all of them, because opening the app takes most of the time.
  func testB10F90N14N15EveryScreenInEverySizeAndDirection() throws {
    for size in [normalSize, largestSize] {
      try check(nil, in: openedApp(textSize: size), size: size)
      let app = openedApp(showing: DebugScreen.allCases[0], textSize: size)
      for screen in DebugScreen.allCases {
        if screen != DebugScreen.allCases[0] { goToNextScreen(in: app) }
        if size == normalSize || hasOwnLayout(screen) {
          try check(screen, in: app, size: size)
        }
        if screen == .question { app.alerts.buttons["Cancel"].tap() }
        if screen.isDetails { closeDetails(in: app) }
      }
    }
  }

  /// Without a name, it is the real app.
  private func check(_ screen: DebugScreen?, in app: XCUIApplication, size: String) throws {
    let mode = try XCTUnwrap(
      ProcessInfo.processInfo.environment["APPEARANCE"], "tools/full.sh gives the mode")
    // The chart background in "App colours and text sizes".
    let expected = try XCTUnwrap(["dark": "0B0C0E", "light": "F2F3F5"][mode])
    checkNoUSDT(in: app)
    for orientation in hasOwnLayout(screen)
      ? [UIDeviceOrientation.portrait, .landscapeLeft] : [.portrait]
    {
      XCUIDevice.shared.orientation = orientation
      // The system's alert makes everything behind it darker, and the ticket and the details cover
      // the bottom.
      let isCovered =
        screen == .question || screen?.isTicket == true || screen?.isOrder == true
        || screen?.isDetails == true
      let background = isCovered ? nil : expected
      try waitUntilSettled(
        app, landscape: orientation == .landscapeLeft, background: background,
        // The system's spinner in the last row never stops.
        isMoving: screen == nil || screen == .historyLoadingMore)
      let name = "\(screen?.rawValue ?? "Home"), \(size), \(orientation.rawValue)"
      if let screen, orientation == .portrait {
        checkSpokenTexts(of: screen, size: size, in: app)
        checkButtons(of: screen, size: size, in: app)
        checkCardDoesNotJump(screen, size: size, in: app)
        try checkPicture(of: screen, size: size, mode: mode, in: app)
        if size == largestSize && screen == .cannotOpen { checkItScrolls(app) }
      }
      // The page scrolls up and down when it does not fit, and never sideways.
      for text in app.staticTexts.allElementsBoundByIndex {
        XCTAssertTrue(
          text.frame.minX >= 0 && text.frame.maxX <= app.frame.width,
          "\(name): \(text.label) is off the screen")
      }
      try app.performAccessibilityAudit { self.isAllowed($0, on: screen) }
    }
    XCUIDevice.shared.orientation = .portrait
  }

  /// The other states have the same layout, only with other values.
  private func hasOwnLayout(_ screen: DebugScreen?) -> Bool {
    [
      nil, .inProfit, .notLive, .opening, .cannotOpen, .bitcoinLive, .bitcoinNotLive,
      .ticketReady, .confirmMoved, .filledBuy, .rejectedMoved, .bannerBuy, .historyAll,
      .historyFailed, .historyFilledDetails, .historyNotFilledDetails,
    ].contains(screen)
  }

  /// The details cover the place where a double tap opens the next screen.
  private func closeDetails(in app: XCUIApplication) {
    app.buttons["Done"].tap()
    XCTAssertTrue(app.buttons["Done"].waitForNonExistence(timeout: 5))
  }

  private func goToNextScreen(in app: XCUIApplication) {
    let before = labels(in: app)
    // No button is in the margin.
    app.coordinate(withNormalizedOffset: CGVector(dx: 0.01, dy: 0.5)).doubleTap()
    XCTAssertNotEqual(labels(in: app), before)
  }

  private func labels(in app: XCUIApplication) -> [String] {
    app.staticTexts.allElementsBoundByIndex.map(\.label)
      + app.buttons.allElementsBoundByIndex.map(\.label)
  }

  /// The text of the question is drawn by iOS, in its own sizes.
  private func isAllowed(_ issue: XCUIAccessibilityAuditIssue, on screen: DebugScreen?) -> Bool {
    issue.auditType == .dynamicType && screen == .question
  }

  /// F-78 and "the same layout" of `Loading`. At the largest text, "▲ $9.73 since start" needs a
  /// line more than "as of 14:32", so in profit the card is lower there.
  private func checkCardDoesNotJump(
    _ screen: DebugScreen, size: String, in app: XCUIApplication
  ) {
    guard screen.isHome else { return }
    let card = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'BTC USD'"))
    let top = card.firstMatch.frame.minY
    if screen == .notLive { cardTops[size] = top }
    if screen == .inProfit && size == normalSize { cardTops["profit"] = top }
    guard screen == .opening else { return }
    XCTAssertEqual(top, cardTops[size] ?? 0, accuracy: 0.1, size)
    XCTAssertEqual(cardTops["profit"] ?? 0, cardTops[normalSize] ?? 1, accuracy: 0.1)
  }

  /// The tree also has the texts inside an item, after the items, and VoiceOver skips those.
  private func checkSpokenTexts(of screen: DebugScreen, size: String, in app: XCUIApplication) {
    let question = ["Start again with $10,000?", "Your old data is kept on this phone."]
    // The card and "Order history" are the buttons among the items of Home (F-80), and each order is
    // one button (F-32), with its texts inside it.
    let read = NSPredicate(
      format: """
        elementType == %d OR identifier == 'orderBanner' OR (elementType == %d AND \
        (label BEGINSWITH 'BTC USD' OR label == 'Order history' OR label BEGINSWITH 'Buy BTC, ' \
        OR label BEGINSWITH 'Sell BTC, '))
        """,
      XCUIElement.ElementType.staticText.rawValue, XCUIElement.ElementType.button.rawValue)
    let found = app.descendants(matching: .any).matching(read).allElementsBoundByIndex
    let all = (screen.isDetails ? inDetails(of: screen, found) : found)
      .map { (label: $0.label, frame: $0.frame) }
      .filter { !question.contains($0.label) }
    var items: [(label: String, frame: CGRect)] = []
    var inside: [String] = []
    for text in all {
      if items.contains(where: { $0.frame.contains(text.frame.center) }) {
        inside.append(text.label)
      } else {
        items.append(text)
      }
    }
    expect(inside, textsInsideItems(of: screen), atLeast: 1, on: screen, size: size)
    XCTAssertEqual(app.images.allElementsBoundByIndex.map(\.label), [], screen.rawValue)
    // The title, a heading and a card.
    expect(items.map(\.label), spokenTexts(of: screen), atLeast: 3, on: screen, size: size)
    if [.historyLoading, .historyLoadingMore].contains(screen) {
      let loading = app.descendants(matching: .any).matching(
        NSPredicate(format: "label == 'Loading'"))
      XCTAssertTrue(loading.firstMatch.exists, screen.rawValue)
    }
    let tops = items.map(\.frame.minY)
    XCTAssertEqual(tops, tops.sorted(), screen.rawValue)
  }

  /// The page behind the details is still in the tree, before them.
  private func inDetails(of screen: DebugScreen, _ found: [XCUIElement]) -> [XCUIElement] {
    let title = spokenTexts(of: screen)[0]
    return Array(found.drop { $0.label != title || !$0.isHittable })
  }

  /// A list has only the rows near the screen in its tree. At the largest text, the orders in
  /// progress do not all fit.
  private func expect(
    _ found: [String], _ all: [String], atLeast: Int, on screen: DebugScreen, size: String
  ) {
    guard screen == .historyAll, size == largestSize else {
      return XCTAssertEqual(found, all, screen.rawValue)
    }
    XCTAssertGreaterThanOrEqual(found.count, atLeast, screen.rawValue)
    XCTAssertEqual(found, Array(all.prefix(found.count)), screen.rawValue)
  }

  /// F-80: "Order history" is the last item of Home, in every state.
  private func spokenTexts(of screen: DebugScreen) -> [String] {
    ownSpokenTexts(of: screen) + (screen.isHome ? ["Order history"] : [])
  }

  /// All that VoiceOver reads, in its order. From F-80, with the values of "What Home shows in each
  /// state", F-94 and the "Beside the price" column of 2.3. For the orders, from SM-7 and "Order
  /// history layout and details".
  private func ownSpokenTexts(of screen: DebugScreen) -> [String] {
    let dollars = "US dollars, 9,500 dollars"
    let holding = [dollars, "Bitcoin, 0.00998003"]
    let new = [
      "Practice portfolio, 10,000 dollars, 0 dollars since start", "US dollars, 10,000 dollars",
      "Bitcoin, 0.00000000",
    ]
    let profit = ["Practice portfolio, 10,009 dollars 73, up 9 dollars 73 since start"] + holding
    let saved = ["Practice portfolio, 10,009 dollars 73, as of 14:32"] + holding
    let price = "BTC USD, 51,075 dollars"
    return switch screen {
    case .newUser: new + ["\(price), live"]
    case .inProfit, .falling: profit + ["\(price), live"]
    case .atALoss:
      [
        "Practice portfolio, 9,992 dollars 05, down 7 dollars 95 since start", dollars,
        "Bitcoin, 0.00963391", "\(price), live",
      ]
    case .notLive: saved + ["\(price), reconnecting"]
    case .opening: ["Practice portfolio", "\(price), live"]
    case .noPriceYet: new + ["BTC USD, connecting"]
    case .cannotOpen, .question:
      ["Practice portfolio", "Couldn’t open your data", "Nothing was deleted.", "\(price), live"]
    case .doesNotMatch:
      ["Practice portfolio", "Let’s check your data", "Nothing was deleted.", "\(price), live"]
    case .waiting: saved + ["\(price), waiting"]
    case .offline: saved + ["\(price), offline"]
    case .busy: saved + ["\(price), retry 14:35"]
    case .bitcoinLive, .bitcoinFalling: bitcoin("51,075 dollars, live")
    case .bitcoinNotLive: bitcoin("51,075 dollars, reconnecting")
    case .bitcoinNoPrice: bitcoin("connecting")
    case .bitcoinBusy: bitcoin("51,075 dollars, retry 14:35")
    case .bitcoinNoData: bitcoin("51,075 dollars, live")
    case .ticketBuy:
      ticket("51,075 dollars, live", "$10,000.00", "Quantity, about 0.00000000 BTC")
    case .ticketReady:
      ticket("51,075 dollars, live", "$10,000.00", "Quantity, about 0.00978951 BTC")
    case .ticketSell:
      ticket("51,075 dollars, live", "0.00978951 BTC", "Quantity, about 0.00000000 BTC")
    case .ticketNotLive:
      ticket(
        "51,075 dollars, reconnecting", "$10,000.00", "Quantity, about --",
        "Getting the live price…")
    case .ticketNotLiveShare:
      ticket(
        "51,075 dollars, reconnecting", "$10,000.00", "Total, $5,000.00",
        "Getting the live price…", dollar: false)
    case .ticketWhole:
      ticket(
        "51,075 dollars, live", "0.00978951 BTC", "Total, about $499.99", dollar: false)
    case .ticketUnderMinimum:
      ticket("51,075 dollars, live", "$10,000.00", nil, "Minimum is $5")
    case .ticketNotEnough:
      ticket("51,075 dollars, live", "$10,000.00", nil, "Not enough USD")
    case .ticketTooSmall:
      ticket(
        "51,075 dollars, live", "0.00000010 BTC", nil, "Amount is too small", dollar: false)
    case .ticketNothing:
      ticket("51,075 dollars, live", "0.00000000 BTC", nil, "No BTC to sell yet")
    // The market price is read without its arrow, as on the card (F-80).
    case .confirmBuy:
      [
        "BTC USD", "51,075 dollars, live", "Confirm order", "Buy", "Market",
        "Market price, $51,075.05", "Quantity, about +0.00978951 BTC", "Total, -$500.00",
        "Fees, No fees", "USD after, $9,500.00", "BTC after, about 0.00978951 BTC",
        "Final price is set when you confirm.",
      ]
    case .confirmSell:
      [
        "BTC USD", "51,075 dollars, live", "Confirm order", "Sell", "Market",
        "Market price, $51,075.05", "Quantity, -0.00500000 BTC", "Total, about +$255.37",
        "Fees, No fees", "USD after, about $9,755.37", "BTC after, 0.00478951 BTC",
        "Final price is set when you confirm.",
      ]
    case .confirmMoved:
      [
        "BTC USD", "51,090 dollars, live", "Confirm order", "Buy", "Market",
        "Market price, $51,090.00", "Quantity, +0.01000000 BTC", "Total, about -$510.90",
        "Fees, No fees", "USD after, --", "BTC after, --", "Price moved",
        "You’re $0.10 short. Lower the amount or wait.",
      ]
    case .confirmMinimum:
      [
        "BTC USD", "51,075 dollars, live", "Confirm order", "Buy", "Market",
        "Market price, $51,075.05", "Quantity, about +0.00009789 BTC", "Total, -$5.00",
        "Fees, No fees", "USD after, --", "BTC after, --", "Price moved",
        "This order is now under $5. Raise the amount.",
      ]
    case .confirmNotLive:
      [
        "BTC USD", "51,075 dollars, reconnecting", "Confirm order", "Buy", "Market",
        "Market price, $51,075.05", "Quantity, about --", "Total, -$500.00", "Fees, No fees",
        "USD after, --", "BTC after, --", "Getting the live price…",
        "You can confirm when it’s back.",
      ]
    case .confirmPlacing, .confirmPlacingHide:
      [
        "BTC USD", "51,075 dollars, live", "Confirm order", "Buy", "Market",
        "Market price, $51,075.05", "Quantity, about +0.00978951 BTC", "Total, -$500.00",
        "Fees, No fees", "USD after, $9,500.00", "BTC after, about 0.00978951 BTC",
        "Price set when you confirmed.",
      ]
    case .filledBuy:
      [
        "BTC USD", "51,075 dollars, live", "Buy order filled", "+0.00978951 BTC",
        "at $51,075.05", "Total, -$500.00", "Fees, No fees", "Time, 31 Dec 2026, 14:32:08",
        "New balances", "US dollars, $9,500.00", "Bitcoin, 0.00978951 BTC",
      ]
    case .filledSell:
      [
        "BTC USD", "51,075 dollars, live", "Sell order filled", "-0.00500000 BTC",
        "at $51,075.05", "Total, +$255.37", "Fees, No fees", "Time, 31 Dec 2026, 14:32:08",
        "New balances", "US dollars, $9,755.37", "Bitcoin, 0.00478951 BTC",
      ]
    case .rejectedMoved:
      [
        "BTC USD", "51,090 dollars, live", "Price just moved",
        "You’re $0.10 short. Nothing was traded.", "Balances unchanged",
        "US dollars, $510.80", "Bitcoin, 0.00000000 BTC",
      ]
    case .rejectedMinimum:
      [
        "BTC USD", "51,075 dollars, live", "Price just moved",
        "The order fell under $5. Nothing was traded.", "Balances unchanged",
        "US dollars, $10,000.00", "Bitcoin, 0.00000000 BTC",
      ]
    case .rejectedSmall:
      [
        "BTC USD", "51,075 dollars, live", "Price just moved",
        "The amount is now too small. Nothing was traded.", "Balances unchanged",
        "US dollars, $10,000.00", "Bitcoin, 0.00000004 BTC",
      ]
    case .rejectedNotLive:
      [
        "BTC USD", "51,075 dollars, reconnecting", "Connection dropped",
        "Nothing was traded. Try again soon.", "Balances unchanged",
        "US dollars, $10,000.00", "Bitcoin, 0.00000000 BTC",
      ]
    case .rejectedSave:
      [
        "BTC USD", "51,075 dollars, live", "Order didn’t go through",
        "Nothing was traded. Please try again.", "Balances unchanged",
        "US dollars, $10,000.00", "Bitcoin, 0.00000000 BTC",
      ]
    case .unknown:
      [
        "BTC USD", "51,075 dollars, live", "Let’s check this order",
        "We’re not sure it was saved.",
      ]
    case .bannerBuy:
      ["Buy order filled, +0.00978951 BTC at $51,075.05", "51,075 dollars, live"]
    case .bannerSell:
      ["Sell order filled, -0.00500000 BTC at $51,075.05", "51,075 dollars, live"]
    case .bannerFailed:
      // Its line wraps, so it lies over the price too.
      ["Price just moved, You’re $0.10 short. Nothing was traded."]
    case .bannerUnknown:
      ["Let’s check this order, We’re not sure it was saved.", "51,075 dollars, live"]
    case .historyAll:
      [
        "Order history", "In progress",
        "Buy BTC, Market, 14:46, Placing, Price $51,075.05, Amount $500.00",
      ] + allOrders
    case .historyLoadingMore: ["Order history"] + allOrders
    case .historyMoreFailed: ["Order history"] + allOrders + ["Couldn’t load more"]
    case .historyBuys: ["Order history", "Today", movedBuy, "Yesterday", filledBuy, droppedBuy]
    case .historySells: ["Order history", "Today", filledSell]
    case .historyNotFilled: ["Order history", "Today", movedBuy, "Yesterday", droppedBuy]
    case .historyLoading: ["Order history"]
    case .historyNoOrders:
      ["Order history", "No orders yet", "Your buys and sells will show here."]
    case .historyNoBuys: ["Order history", "No buys yet"]
    case .historyNoSells: ["Order history", "No sells yet"]
    case .historyEveryFilled: ["Order history", "Every order filled"]
    case .historyFailed:
      ["Order history", "Couldn’t load your orders", "They’re still saved on this phone."]
    case .historyFilledDetails:
      [
        "Buy order filled", "+0.01974715 BTC", "at $50,640.20", "Total, -$1,000.00",
        "Fees, No fees", "Time, 30 Dec 2026, 16:48:08", "Order number, 2", "Balances after",
        "US dollars, $9,000.00", "Bitcoin, 0.01974715 BTC",
      ]
    case .historyNotFilledDetails:
      [
        "Price just moved", "Nothing was traded.", "Amount, 0.17150000 BTC",
        "Time, 31 Dec 2026, 14:45:08", "Order number, 4",
      ]
    }
  }

  private let movedBuy =
    "Buy BTC, Market, 14:45, Not filled, Amount 0.17150000 BTC, Reason Price just moved"
  private let filledSell =
    "Sell BTC, Market, 10:21, Filled, Price $51,210.00, Quantity 0.00500000 BTC, Total $256.05"
  private let filledBuy =
    "Buy BTC, Market, 16:48, Filled, Price $50,640.20, Quantity 0.01974715 BTC, Total $1,000.00"
  private let droppedBuy =
    "Buy BTC, Market, 11:05, Not filled, Amount $500.00, Reason Connection dropped"
  private var allOrders: [String] {
    ["Today", movedBuy, filledSell, "Yesterday", filledBuy, droppedBuy]
  }

  /// F-80: the title, then the price and status. The tabs and Buy and Sell are buttons.
  private func bitcoin(_ price: String) -> [String] { ["BTC USD", price] }

  /// "Order ticket layout": the price line, then the parts of the sheet that exist by now.
  private func ticket(
    _ price: String, _ available: String, _ quantity: String?, _ message: String? = nil,
    dollar: Bool = true
  ) -> [String] {
    bitcoin(price) + ["Market order", "Amount"]
      + (dollar ? ["$"] : [])
      + ["Available, \(available)", quantity, message].compactMap { $0 }
  }

  /// "Home layout", with the values of "What Home shows in each state" and 2.3.
  private func textsInsideItems(of screen: DebugScreen) -> [String] {
    let balances = ["US dollars", "$9,500.00", "Bitcoin", "0.00998003 BTC"]
    let new = [
      "Practice portfolio", "$10,000.00", "$0.00 since start", "US dollars", "$10,000.00",
      "Bitcoin", "0.00000000 BTC",
    ]
    let profit = ["Practice portfolio", "$10,009.73", "▲ $9.73 since start"] + balances
    let saved = ["Practice portfolio", "$10,009.73", "as of 14:32"] + balances
    let live = ["BTC/USD", "Live", "$51,075.05 ▲"]
    let moved = [
      "Buy BTC", "Market · 14:45", "Not filled", "Amount", "0.17150000 BTC", "Reason",
      "Price just moved",
    ]
    let sold = [
      "Sell BTC", "Market · 10:21", "Filled", "Price", "$51,210.00", "Quantity", "0.00500000",
      "Total", "$256.05",
    ]
    let bought = [
      "Buy BTC", "Market · 16:48", "Filled", "Price", "$50,640.20", "Quantity", "0.01974715",
      "Total", "$1,000.00",
    ]
    let dropped = [
      "Buy BTC", "Market · 11:05", "Not filled", "Amount", "$500.00", "Reason",
      "Connection dropped",
    ]
    return switch screen {
    case .newUser: new + live
    case .inProfit: profit + live
    case .falling: profit + ["BTC/USD", "Live", "$51,075.05 ▼"]
    case .atALoss:
      [
        "Practice portfolio", "$9,992.05", "▼ $7.95 since start", "US dollars", "$9,500.00",
        "Bitcoin", "0.00963391 BTC",
      ] + live
    case .notLive: saved + ["BTC/USD", "Reconnecting", "$51,075.05"]
    case .noPriceYet: new + ["BTC/USD", "Connecting", " "]
    case .opening, .cannotOpen, .doesNotMatch, .question: live
    case .waiting: saved + ["BTC/USD", "Waiting", "$51,075.05"]
    case .offline: saved + ["BTC/USD", "Offline", "$51,075.05"]
    case .busy: saved + ["BTC/USD", "Retry 14:35", "$51,075.05"]
    case .bitcoinLive: ["$51,075.05 ▲", "Live"]
    case .bitcoinFalling: ["$51,075.05 ▼", "Live"]
    case .bitcoinNotLive: ["$51,075.05", "Reconnecting"]
    case .bitcoinNoPrice: [" ", "Connecting"]
    case .bitcoinBusy: ["$51,075.05", "Retry 14:35"]
    case .bitcoinNoData: ["$51,075.05 ▲", "Live"]
    case .ticketBuy:
      ["$51,075.05 ▲", "Live", "Available", "$10,000.00", "Quantity", "≈ 0.00000000 BTC"]
    case .ticketReady:
      ["$51,075.05 ▲", "Live", "Available", "$10,000.00", "Quantity", "≈ 0.00978951 BTC"]
    case .ticketUnderMinimum, .ticketNotEnough:
      ["$51,075.05 ▲", "Live", "Available", "$10,000.00"]
    case .ticketSell:
      [
        "$51,075.05 ▲", "Live", "Available", "0.00978951 BTC",
        "Quantity", "≈ 0.00000000 BTC",
      ]
    case .ticketWhole:
      ["$51,075.05 ▲", "Live", "Available", "0.00978951 BTC", "Total", "≈ $499.99"]
    case .ticketNothing: ["$51,075.05 ▲", "Live", "Available", "0.00000000 BTC"]
    case .ticketTooSmall: ["$51,075.05 ▲", "Live", "Available", "0.00000010 BTC"]
    case .ticketNotLive:
      ["$51,075.05", "Reconnecting", "Available", "$10,000.00", "Quantity", "≈ --"]
    case .ticketNotLiveShare:
      [
        "$51,075.05", "Reconnecting", "Available", "$10,000.00", "Total", "$5,000.00",
      ]
    case .confirmBuy:
      [
        "$51,075.05 ▲", "Live", "Market price", "$51,075.05 ▲", "Quantity",
        "≈ +0.00978951 BTC", "Total", "-$500.00", "Fees", "No fees", "USD after", "$9,500.00",
        "BTC after", "≈ 0.00978951 BTC",
      ]
    case .confirmSell:
      [
        "$51,075.05 ▲", "Live", "Market price", "$51,075.05 ▲", "Quantity", "-0.00500000 BTC",
        "Total", "≈ +$255.37", "Fees", "No fees", "USD after", "≈ $9,755.37", "BTC after",
        "0.00478951 BTC",
      ]
    case .confirmMoved:
      [
        "$51,090.00 ▲", "Live", "Market price", "$51,090.00 ▲", "Quantity",
        "+0.01000000 BTC", "Total", "≈ -$510.90", "Fees", "No fees", "USD after", "BTC after",
      ]
    case .confirmMinimum:
      [
        "$51,075.05 ▲", "Live", "Market price", "$51,075.05 ▲", "Quantity",
        "≈ +0.00009789 BTC", "Total", "-$5.00", "Fees", "No fees", "USD after", "BTC after",
      ]
    case .confirmNotLive:
      [
        "$51,075.05", "Reconnecting", "Market price", "$51,075.05", "Quantity", "≈",
        "Total", "-$500.00", "Fees", "No fees", "USD after", "BTC after",
      ]
    case .confirmPlacing, .confirmPlacingHide:
      [
        "$51,075.05 ▲", "Live", "Market price", "$51,075.05", "Quantity",
        "≈ +0.00978951 BTC", "Total", "-$500.00", "Fees", "No fees", "USD after", "$9,500.00",
        "BTC after", "≈ 0.00978951 BTC",
      ]
    case .filledBuy:
      [
        "$51,075.05 ▲", "Live", "Total", "-$500.00", "Fees", "No fees", "Time",
        "31 Dec 2026, 14:32:08",
      ]
    case .filledSell:
      [
        "$51,075.05 ▲", "Live", "Total", "+$255.37", "Fees", "No fees", "Time",
        "31 Dec 2026, 14:32:08",
      ]
    case .rejectedMoved:
      ["$51,090.00 ▲", "Live"]
    case .rejectedMinimum, .rejectedSmall, .rejectedSave, .unknown:
      ["$51,075.05 ▲", "Live"]
    case .rejectedNotLive:
      ["$51,075.05", "Reconnecting"]
    // The banner lies over the title (F-62).
    case .bannerBuy:
      ["BTC USD", "Buy order filled", "✓", "+0.00978951 BTC at $51,075.05", "$51,075.05 ▲", "Live"]
    case .bannerSell:
      [
        "BTC USD", "Sell order filled", "✓", "-0.00500000 BTC at $51,075.05", "$51,075.05 ▲",
        "Live",
      ]
    case .bannerFailed:
      [
        "BTC USD", "51,075 dollars, live", "Price just moved", "!",
        "You’re $0.10 short. Nothing was traded.",
        "$51,075.05 ▲", "Live",
      ]
    case .bannerUnknown:
      [
        "BTC USD", "Let’s check this order", "!", "We’re not sure it was saved.", "$51,075.05 ▲",
        "Live",
      ]
    case .historyAll:
      ["Buy BTC", "Market · 14:46", "Placing", "Price", "$51,075.05", "Amount", "$500.00"]
        + moved + sold + bought + dropped
    case .historyLoadingMore, .historyMoreFailed: moved + sold + bought + dropped
    case .historyBuys: moved + bought + dropped
    case .historySells: sold
    case .historyNotFilled: moved + dropped
    case .historyLoading, .historyNoOrders, .historyNoBuys, .historyNoSells, .historyEveryFilled,
      .historyFailed:
      []
    case .historyFilledDetails:
      [
        "Total", "-$1,000.00", "Fees", "No fees", "Time", "30 Dec 2026, 16:48:08", "Order number",
        "2",
      ]
    case .historyNotFilledDetails:
      ["Amount", "0.17150000 BTC", "Time", "31 Dec 2026, 14:45:08", "Order number", "4"]
    }
  }

  /// F-81 asks for 44 by 44 pt.
  private func checkButtons(of screen: DebugScreen, size: String, in app: XCUIApplication) {
    guard screen != .question else { return }
    let all = app.buttons.allElementsBoundByIndex
    let buttons = screen.isDetails ? all.filter(\.isHittable) : all
    // Back, the four filters and a card.
    expect(buttons.map(\.label), buttonLabels(of: screen), atLeast: 6, on: screen, size: size)
    if screen.isHistory {
      let chosen = buttons.filter(\.isSelected).map(\.label)
      XCTAssertEqual(chosen, chosenFilter(of: screen).map { [$0] } ?? [], screen.rawValue)
    }
    for button in buttons {
      XCTAssertGreaterThanOrEqual(button.frame.height, 44, button.label)
      XCTAssertGreaterThanOrEqual(button.frame.width, 44, button.label)
    }
  }

  private func buttonLabels(of screen: DebugScreen) -> [String] {
    if screen.isOrder {
      return switch screen {
      case .confirmSell: ["Confirm sell", "Cancel"]
      case .confirmPlacing: ["Confirm buy"]
      case .confirmPlacingHide: ["Placing order", "Hide"]
      case .filledBuy, .filledSell: ["Done"]
      case .rejectedMoved, .rejectedMinimum, .rejectedSmall: ["Change amount", "Close"]
      case .rejectedNotLive, .rejectedSave: ["Try again", "Close"]
      case .unknown: ["Check now", "Close"]
      default: ["Confirm buy", "Cancel"]
      }
    }
    if screen.isTicket {
      // XCTest lists the button outside the scroll view before the buttons inside it.
      return [
        orderWords(of: screen), "Buy", "Sell", "Close", "USD", "BTC", "25%", "50%", "75%", "Max",
      ]
    }
    if screen.isBanner {
      let banner = spokenTexts(of: screen)[0]
      return [
        banner, "Back", "1 minute", "15 minutes", "1 hour", "4 hours", "1 day", "Buy", "Sell",
      ]
    }
    if screen.isBitcoin {
      return ["Back", "1 minute", "15 minutes", "1 hour", "4 hours", "1 day", "Buy", "Sell"]
    }
    if screen.isDetails { return ["Done"] }
    if screen.isHistory {
      let filters = chosenFilter(of: screen) == nil ? [] : ["All", "Buys", "Sells", "Not filled"]
      let orders = spokenTexts(of: screen).filter { $0.contains(" BTC, Market, ") }
      let retry = [.historyMoreFailed, .historyFailed].contains(screen) ? ["Retry"] : []
      return ["Back"] + filters + orders + retry
    }
    // The card and "Order history" are the other buttons of Home (F-80).
    let cards = spokenTexts(of: screen).suffix(2)
    let isProblem = [.cannotOpen, .doesNotMatch].contains(screen)
    return (isProblem ? ["Try again", "Start fresh"] : []) + cards
  }

  /// SM-7: without any order, and when the orders did not load, there are no filters.
  private func chosenFilter(of screen: DebugScreen) -> String? {
    switch screen {
    case .historyNoOrders, .historyFailed, .historyFilledDetails, .historyNotFilledDetails: nil
    case .historyBuys, .historyNoBuys: "Buys"
    case .historySells, .historyNoSells: "Sells"
    case .historyNotFilled, .historyEveryFilled: "Not filled"
    default: "All"
    }
  }

  private func orderWords(of screen: DebugScreen) -> String {
    switch screen {
    case .ticketBuy, .ticketSell: "Enter an amount"
    case .ticketReady, .ticketNotLive, .ticketNotLiveShare, .ticketUnderMinimum,
      .ticketNotEnough:
      "Buy BTC"
    default: "Sell BTC"
    }
  }

  /// F-78. The card and "Order history" are last, and on this screen they are below the edge.
  private func checkItScrolls(_ app: XCUIApplication) {
    let card = app.buttons["BTC USD, 51,075 dollars, live"]
    XCTAssertGreaterThan(card.frame.maxY, app.frame.maxY)
    app.swipeUp()
    XCTAssertLessThanOrEqual(card.frame.maxY, app.frame.maxY)
    XCTAssertLessThanOrEqual(app.buttons["Order history"].frame.maxY, app.frame.maxY)
    app.swipeDown()
  }

  private func checkNoUSDT(in app: XCUIApplication) {
    let texts = app.descendants(matching: .any)
      .matching(NSPredicate(format: "label CONTAINS[c] 'USDT' OR value CONTAINS[c] 'USDT'"))
    XCTAssertEqual(texts.count, 0)
  }

  private func checkPicture(
    of screen: DebugScreen, size: String, mode: String, in app: XCUIApplication
  ) throws {
    XCTAssertFalse(app.buttons["Debug"].exists || app.buttons["Close debug"].exists)
    let name = screen.rawValue + (size == largestSize ? ", largest text" : "")
    let fileName = "\(name)-\(mode).png"
      .lowercased().replacingOccurrences(of: ", ", with: "-")
      .replacingOccurrences(of: " ", with: "-")
    let picture = try halfSizePicture(of: app)
    let attachment = XCTAttachment(
      data: try XCTUnwrap(picture.pngData()), uniformTypeIdentifier: "public.png")
    attachment.name = fileName
    attachment.lifetime = .keepAlways
    add(attachment)

    // The approved pictures of this part are from the iPhone 17e only (R-18).
    guard app.frame.size == CGSize(width: 390, height: 844) else { return }
    let file = URL(filePath: #filePath).deletingLastPathComponent()
      .appending(
        path: "../screenshots/\(folder(of: screen))/\(fileName)")
    guard let approved = UIImage(contentsOfFile: file.path(percentEncoded: false)) else {
      return XCTFail("There is no approved picture \(fileName)")
    }
    let share = try shareOfDifferentPixels(picture, approved)
    XCTAssertLessThanOrEqual(share, 0.001, "\(fileName) differs from the approved picture")
  }

  private func folder(of screen: DebugScreen) -> String {
    if screen.isBanner { return "banner" }
    if screen.isHistory { return "order-history" }
    return screen.isTicket || screen.isOrder
      ? "ticket" : screen.isBitcoin ? "bitcoin-screen" : "home"
  }

  /// Saved at 2 pixels per point (R-18).
  private func halfSizePicture(of app: XCUIApplication) throws -> UIImage {
    let format = UIGraphicsImageRendererFormat()
    format.scale = 2
    format.opaque = true
    format.preferredRange = .standard
    let image = XCUIScreen.main.screenshot().image
    return UIGraphicsImageRenderer(size: app.frame.size, format: format).image { _ in
      image.draw(in: CGRect(origin: .zero, size: app.frame.size))
    }
  }

  /// iOS draws the clock at the top and the home bar at the bottom, and both change by themselves.
  private func shareOfDifferentPixels(_ one: UIImage, _ other: UIImage) throws -> Double {
    let images = try [one, other].map { try XCTUnwrap($0.cgImage) }
    let (width, height) = (images[0].width, images[0].height)
    guard images[1].width == width, images[1].height == height else { return 1 }
    let pixels = try images.map { try self.pixels(of: $0, width: width, height: height) }
    let (statusBar, homeBar) = (47 * 2, 34 * 2)
    let compared = statusBar * width..<(height - homeBar) * width
    return Double(compared.filter { pixels[0][$0] != pixels[1][$0] }.count) / Double(compared.count)
  }
}

extension CGRect {
  fileprivate var center: CGPoint { CGPoint(x: midX, y: midY) }
}
