import XCTest

@MainActor
final class BannerTests: XCTestCase {
  private let banner = "orderBanner"

  // F-62: a result that arrives while the sheet is closed shows the filled banner; it leaves
  // after 4 s and counts as Dismiss.
  func testF62FilledBannerShowsForFourSecondsThenLeaves() {
    let app = openedBuyHiddenWhileSaving()
    let banner = app.buttons[self.banner]
    XCTAssertTrue(banner.waitForExistence(timeout: 10))
    XCTAssertEqual(banner.label, "Buy order filled, +0.00978951 BTC at $51,075.05")
    XCTAssertTrue(app.buttons["Buy"].waitForExistence(timeout: 5), "the sheet is closed")

    Thread.sleep(forTimeInterval: 1.5)
    XCTAssertTrue(banner.exists, "the filled banner stays before 4 s")
    XCTAssertTrue(banner.waitForNonExistence(timeout: 4), "the filled banner leaves after 4 s")

    app.buttons["Buy"].tap()
    XCTAssertTrue(app.buttons["Close"].waitForExistence(timeout: 5), "seeing it through is Dismiss")
    XCTAssertTrue(app.buttons["Enter an amount"].exists)
  }

  // F-62: swiping the filled banner up leaves it before 4 s and counts as Dismiss.
  func testF62FilledBannerSwipeUpDismisses() {
    let app = openedBuyHiddenWhileSaving()
    let banner = app.buttons[self.banner]
    XCTAssertTrue(banner.waitForExistence(timeout: 10))
    XCTAssertEqual(banner.label, "Buy order filled, +0.00978951 BTC at $51,075.05")

    let start = banner.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.6))
    let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.05))
    start.press(forDuration: 0.05, thenDragTo: end)

    XCTAssertTrue(banner.waitForNonExistence(timeout: 2), "swiping up leaves before 4 s")
    app.buttons["Buy"].tap()
    XCTAssertTrue(app.buttons["Close"].waitForExistence(timeout: 5), "the result was dismissed")
    XCTAssertTrue(app.buttons["Enter an amount"].exists)
  }

  // F-62: on Home a swipe up only dismisses; it is not also a tap, which would open Bitcoin.
  func testF62SwipeUpOnHomeStaysOnHome() {
    let app = openedBuyHiddenWhileSaving()
    app.navigationBars.buttons.firstMatch.tap()
    let banner = app.buttons[self.banner]
    XCTAssertTrue(banner.waitForExistence(timeout: 10))

    let start = banner.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.6))
    let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0))
    start.press(forDuration: 0.05, thenDragTo: end)

    XCTAssertTrue(banner.waitForNonExistence(timeout: 2), "swiping up leaves before 4 s")
    XCTAssertFalse(app.buttons["Buy"].waitForExistence(timeout: 2), "Home stays open")
    XCTAssertFalse(app.buttons["Done"].exists, "the result does not open")
  }

  // F-62: the banner floats, so the price below it does not move.
  func testF62BannerMovesNothing() {
    let app = openedBuyHiddenWhileSaving()
    let price = app.staticTexts["51,075 dollars, live"]
    XCTAssertTrue(price.waitForExistence(timeout: 2))
    let before = price.frame
    XCTAssertFalse(app.buttons[banner].exists)

    XCTAssertTrue(app.buttons[banner].waitForExistence(timeout: 10))
    Thread.sleep(forTimeInterval: 1)

    XCTAssertEqual(price.frame, before)
  }

  // F-62: the 4 s belong to the result, so going back to Home does not start them again.
  func testF62GoingHomeDoesNotRestartTheFourSeconds() {
    let app = openedBuyHiddenWhileSaving()
    let banner = app.buttons[self.banner]
    XCTAssertTrue(banner.waitForExistence(timeout: 10))
    Thread.sleep(forTimeInterval: 1.5)
    XCTAssertTrue(banner.exists)

    // The banner lies over the Back button, so this goes back from the left edge.
    let edge = app.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5))
    edge.press(
      forDuration: 0.05,
      thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)))
    XCTAssertTrue(app.buttons["Buy"].waitForNonExistence(timeout: 2), "Home is open")
    XCTAssertTrue(banner.exists, "the banner is still there on Home")
    let homeAt = Date()

    XCTAssertTrue(banner.waitForNonExistence(timeout: 6))
    // A restart on Home would keep it for 4 s from there.
    XCTAssertLessThan(Date().timeIntervalSince(homeAt), 3.5)
  }

  // F-19 F-62: a tap on the filled banner opens the Order filled screen, never both.
  func testF62FilledBannerTapOpensTheResultScreen() {
    let app = openedBuyHiddenWhileSaving()
    let banner = app.buttons[self.banner]
    XCTAssertTrue(banner.waitForExistence(timeout: 10))

    banner.tap()

    XCTAssertTrue(app.buttons["Done"].waitForExistence(timeout: 5))
    XCTAssertTrue(app.staticTexts["Buy order filled"].exists)
    XCTAssertFalse(banner.exists)
    app.buttons["Done"].tap()
    XCTAssertTrue(app.buttons["Buy"].waitForExistence(timeout: 5))
    XCTAssertFalse(app.buttons["Done"].exists)
  }

  // F-62: while the sheet is open, the result stays in the sheet and the banner never shows.
  func testF62BannerNeverShowsWhileTheSheetIsOpen() {
    let app = openedTicket(saving: "Takes 4 s")
    app.buttons["Confirm buy"].tap()
    XCTAssertTrue(app.buttons["Hide"].waitForExistence(timeout: 5), "the placing step is open")
    XCTAssertFalse(app.buttons[banner].exists, "no banner while the sheet is open")

    XCTAssertTrue(app.buttons["Done"].waitForExistence(timeout: 10), "the result is in the sheet")
    XCTAssertTrue(app.staticTexts["Buy order filled"].exists)
    XCTAssertFalse(app.buttons[banner].exists, "no banner beside the result screen")
  }

  /// A buy of $500 hidden while placing, with the "Takes 4 s" saving scenario.
  private func openedBuyHiddenWhileSaving() -> XCUIApplication {
    let app = openedTicket(saving: "Takes 4 s")
    app.buttons["Confirm buy"].tap()
    XCTAssertTrue(app.buttons["Hide"].waitForExistence(timeout: 5))
    app.buttons["Hide"].tap()
    XCTAssertTrue(app.buttons["Buy"].waitForExistence(timeout: 5), "hiding closes the sheet")
    return app
  }

  private func openedTicket(saving: String) -> XCUIApplication {
    let app = openedApp()
    openDebugPage(in: app)
    chooseSaving(saving, in: app)
    switchScenarios(in: app)
    let card = app.buttons["BTC USD, 51,075 dollars, live"]
    XCTAssertTrue(card.waitForExistence(timeout: 20))
    card.tap()
    XCTAssertTrue(app.buttons["Buy"].waitForExistence(timeout: 5))
    app.buttons["Buy"].tap()
    XCTAssertTrue(app.buttons["Close"].waitForExistence(timeout: 5))
    type("500", in: app)
    app.buttons["Buy BTC"].tap()
    XCTAssertTrue(app.buttons["Confirm buy"].waitForExistence(timeout: 5))
    return app
  }

  private func type(_ text: String, in app: XCUIApplication) {
    let field = app.textFields["Amount"]
    field.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
    XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5))
    settle(app)
    field.typeText(text)
    settle(app)
  }

  private func settle(_ app: XCUIApplication) {
    let pad = app.keyboards.firstMatch
    let close = app.buttons["Close"]
    var top = close.frame.minY
    for _ in 0..<40 {
      _ = app.staticTexts["nothing here"].waitForExistence(timeout: 0.3)
      let isUp = !pad.exists || pad.frame.minY < app.frame.height
      if isUp && close.frame.minY == top { return }
      top = close.frame.minY
    }
    XCTFail("The sheet keeps moving")
  }
}

@MainActor
final class BannerRulesTests: XCTestCase {
  // "Banner words and times": filled leaves after 4 s or swiped up; Not filled is swiped up; Unknown
  // leaves on tap only. With VoiceOver on the banner stays until dismissed.
  func testF62BannerRulesMatchTheTable() {
    for kind in BannerKind.allCases {
      let filled = kind == .filledBuy || kind == .filledSell
      XCTAssertEqual(
        BannerRules.autoLeaves(kind, isLive: true, voiceOver: false), filled, "\(kind)")
      XCTAssertFalse(BannerRules.autoLeaves(kind, isLive: false, voiceOver: false), "\(kind)")
      XCTAssertFalse(BannerRules.autoLeaves(kind, isLive: true, voiceOver: true), "\(kind)")
      XCTAssertEqual(BannerRules.swipeLeaves(kind), kind != .unknown, "\(kind)")
    }
  }

  /// The words of F-56 and "Banner words and times".
  func testF56BannerWordsAreExact() {
    XCTAssertEqual(OrderWords.buyFilled, "Buy order filled")
    XCTAssertEqual(OrderWords.sellFilled, "Sell order filled")
    XCTAssertEqual(OrderWords.priceJustMoved, "Price just moved")
    XCTAssertEqual(OrderWords.connectionDropped, "Connection dropped")
    XCTAssertEqual(OrderWords.checkOrder, "Let’s check this order")
    XCTAssertEqual(OrderWords.orderFailed, "Order didn’t go through")
    XCTAssertEqual(OrderWords.unknownLine, "We’re not sure it was saved.")
    XCTAssertEqual(
      OrderWords.shortRejected("$0.10"), "You’re $0.10 short. Nothing was traded.")
    XCTAssertEqual(
      OrderWords.shortRejected("0.00000576 BTC"),
      "You’re 0.00000576 BTC short. Nothing was traded.")
    XCTAssertEqual(
      OrderWords.underMinimumRejected, "The order fell under $5. Nothing was traded.")
    XCTAssertEqual(OrderWords.tooSmallRejected, "The amount is now too small. Nothing was traded.")
    XCTAssertEqual(OrderWords.connectionLine, "Nothing was traded. Try again soon.")
    XCTAssertEqual(OrderWords.saveFailedLine, "Nothing was traded. Please try again.")
    XCTAssertEqual(
      OrderWords.bannerLine(quantity: "+0.00978951 BTC", price: "$51,075.05"),
      "+0.00978951 BTC at $51,075.05")
    XCTAssertEqual(
      OrderWords.bannerLine(quantity: "-0.00500000 BTC", price: "$51,075.05"),
      "-0.00500000 BTC at $51,075.05")
  }
}
