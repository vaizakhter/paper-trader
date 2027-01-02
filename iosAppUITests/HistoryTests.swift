import XCTest

/// 25% of $10,000.00 is $2,500.00. At the scenario price of $51,075.05 that buys 0.04894757 BTC,
/// rounded down. Selling all of it gives $2,499.99, rounded down.
@MainActor
final class HistoryTests: XCTestCase {
  private let bought = "Filled, Price $51,075.05, Quantity 0.04894757 BTC, Total $2,500.00"
  private let sold = "Filled, Price $51,075.05, Quantity 0.04894757 BTC, Total $2,499.99"
  private let filters = ["All", "Buys", "Sells", "Not filled"]

  func testF64SM7ThePageOpensFromHomeAndSaysNoOrdersYet() {
    let app = openedScenario()
    XCTAssertGreaterThanOrEqual(app.buttons["Order history"].frame.height, 44)

    openHistory(in: app)

    XCTAssertTrue(app.staticTexts["No orders yet"].waitForExistence(timeout: 5))
    XCTAssertTrue(app.staticTexts["Your buys and sells will show here."].exists)
    for filter in filters { XCTAssertFalse(app.buttons[filter].exists, filter) }
  }

  func testF64F72M11ABuyIsUnderTodayWithTheTimeOfItsReceipt() {
    let app = openedScenario()
    let time = buyAndReadTime(in: app)
    goHome(in: app)

    openHistory(in: app)

    let card = app.buttons["Buy BTC, Market, \(minutes(of: time)), \(bought)"]
    XCTAssertTrue(card.waitForExistence(timeout: 5))
    XCTAssertEqual(chosenFilters(in: app), ["All"])
    XCTAssertLessThan(app.staticTexts["Today"].frame.maxY, card.frame.minY)
    XCTAssertFalse(app.staticTexts["In progress"].exists)
  }

  func testF32M11DetailsShowTheReceiptAndCloseWithDoneOrASwipe() {
    let app = openedScenario()
    let time = buyAndReadTime(in: app)
    goHome(in: app)
    openHistory(in: app)
    let card = order("Buy", bought, in: app)
    XCTAssertTrue(card.waitForExistence(timeout: 5))

    card.tap()

    let done = app.buttons["Done"]
    XCTAssertTrue(done.waitForExistence(timeout: 5))
    for text in receipt + [time, "Balances after", "Order number, 1"] {
      XCTAssertTrue(app.staticTexts[text].exists, text)
    }
    XCTAssertFalse(app.staticTexts["New balances"].exists)
    done.tap()
    XCTAssertTrue(done.waitForNonExistence(timeout: 5), "Done closes the details")
    XCTAssertTrue(card.isHittable)

    card.tap()
    XCTAssertTrue(done.waitForExistence(timeout: 5))
    app.staticTexts["Buy order filled"].coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
      .press(
        forDuration: 0.05,
        thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.98)))
    XCTAssertTrue(done.waitForNonExistence(timeout: 5), "a swipe down closes the details")
    XCTAssertTrue(card.isHittable)
  }

  func testF70SM7AFilterWithoutOrdersSaysSo() {
    let app = openedScenario()
    _ = buyAndReadTime(in: app)
    goHome(in: app)
    openHistory(in: app)
    let card = order("Buy", bought, in: app)
    XCTAssertTrue(card.waitForExistence(timeout: 5))

    for (filter, words) in [("Sells", "No sells yet"), ("Not filled", "Every order filled")] {
      app.buttons[filter].tap()
      XCTAssertTrue(app.staticTexts[words].waitForExistence(timeout: 5), words)
      XCTAssertEqual(chosenFilters(in: app), [filter])
      XCTAssertFalse(card.exists, filter)
      XCTAssertFalse(app.staticTexts["Today"].exists, filter)
    }

    app.buttons["Buys"].tap()
    XCTAssertTrue(card.waitForExistence(timeout: 5))
    XCTAssertEqual(chosenFilters(in: app), ["Buys"])
  }

  func testB9F70F71OrdersAreNewestFirstAndEachFilterShowsItsSide() {
    let app = openedScenario()
    _ = buyAndReadTime(in: app)
    confirm("Sell", share: "Max", in: app)
    XCTAssertTrue(app.staticTexts["Sell order filled"].waitForExistence(timeout: 10))
    app.buttons["Done"].tap()
    goHome(in: app)
    openHistory(in: app)
    let (buy, sell) = (order("Buy", bought, in: app), order("Sell", sold, in: app))

    XCTAssertTrue(buy.waitForExistence(timeout: 5))
    XCTAssertTrue(sell.exists)
    XCTAssertLessThan(sell.frame.maxY, buy.frame.minY)
    XCTAssertEqual(app.staticTexts.matching(NSPredicate(format: "label == 'Today'")).count, 1)

    app.buttons["Sells"].tap()
    XCTAssertTrue(buy.waitForNonExistence(timeout: 5))
    XCTAssertTrue(sell.waitForExistence(timeout: 5))

    app.buttons["Buys"].tap()
    XCTAssertTrue(sell.waitForNonExistence(timeout: 5))
    XCTAssertTrue(buy.waitForExistence(timeout: 5))
  }

  func testF64LeavingAndReturningOpensOnAllAgain() {
    let app = openedScenario()
    _ = buyAndReadTime(in: app)
    goHome(in: app)
    openHistory(in: app)
    XCTAssertTrue(app.buttons["Sells"].waitForExistence(timeout: 5))
    app.buttons["Sells"].tap()
    XCTAssertTrue(app.staticTexts["No sells yet"].waitForExistence(timeout: 5))

    goHome(in: app)
    openHistory(in: app)

    XCTAssertTrue(order("Buy", bought, in: app).waitForExistence(timeout: 5))
    XCTAssertEqual(chosenFilters(in: app), ["All"])
    XCTAssertFalse(app.staticTexts["No sells yet"].exists)
  }

  // The save takes 4 s from Confirm, so nothing here waits longer than it must.
  func testF64SM7ASavingOrderIsInProgressAndThenUnderToday() {
    let app = openedHistoryWhileSaving()
    let running = order("Buy", placing, in: app)

    XCTAssertTrue(running.exists || running.waitForExistence(timeout: 2))
    let heading = app.staticTexts["In progress"]
    XCTAssertTrue(heading.exists)
    XCTAssertFalse(app.staticTexts["No orders yet"].exists)

    let card = order("Buy", bought, in: app)
    XCTAssertTrue(card.waitForExistence(timeout: 10))
    XCTAssertTrue(heading.waitForNonExistence(timeout: 5))
    XCTAssertFalse(running.exists)
    XCTAssertLessThan(app.staticTexts["Today"].frame.maxY, card.frame.minY)
  }

  // "New balances" is only on the result of the running order. The details say "Balances after".
  func testF64F61ATapOnTheOrderInProgressOpensTheRunningOrder() {
    let app = openedHistoryWhileSaving()
    let running = order("Buy", placing, in: app)
    XCTAssertTrue(running.exists || running.waitForExistence(timeout: 2))

    running.tap()

    XCTAssertTrue(app.staticTexts["New balances"].waitForExistence(timeout: 10))
    XCTAssertTrue(app.staticTexts["Buy order filled"].exists)
    XCTAssertFalse(app.buttons["orderBanner"].exists)
  }

  // SM-7: if the result could not be saved, the card goes away. This scenario saves no row at all.
  func testSM7AnOrderThatWasNotSavedLeavesNoCard() {
    let app = openedScenario(saving: "Fails")
    openBitcoin(in: app)
    confirm("Buy", share: "25%", in: app)
    XCTAssertTrue(app.staticTexts["Order didn’t go through"].waitForExistence(timeout: 10))
    app.buttons["Close"].tap()
    XCTAssertTrue(app.buttons["Buy"].waitForExistence(timeout: 5))
    goHome(in: app)

    openHistory(in: app)

    XCTAssertTrue(app.staticTexts["No orders yet"].waitForExistence(timeout: 5))
    XCTAssertFalse(app.staticTexts["In progress"].exists)
  }

  private let placing = "Placing, Price $51,075.05, Amount $2,500.00"
  private let receipt = [
    "Buy order filled", "+0.04894757 BTC", "at $51,075.05", "Total, -$2,500.00", "Fees, No fees",
    "US dollars, $7,500.00", "Bitcoin, 0.04894757 BTC",
  ]

  private func openedScenario(saving: String? = nil) -> XCUIApplication {
    let app = openedApp()
    openDebugPage(in: app)
    // Another choice while scenarios are on starts with a new database.
    if let saving { chooseSaving(saving, in: app) }
    switchScenarios(in: app)
    XCTAssertTrue(app.buttons["BTC USD, 51,075 dollars, live"].waitForExistence(timeout: 20))
    return app
  }

  private func openedHistoryWhileSaving() -> XCUIApplication {
    let app = openedScenario(saving: "Takes 4 s")
    openBitcoin(in: app)
    confirm("Buy", share: "25%", in: app)
    let hide = app.buttons["Hide"]
    XCTAssertTrue(hide.waitForExistence(timeout: 2))
    hide.tap()
    goHome(in: app)
    openHistory(in: app)
    return app
  }

  private func openBitcoin(in app: XCUIApplication) {
    app.buttons["BTC USD, 51,075 dollars, live"].tap()
    XCTAssertTrue(app.buttons["Buy"].waitForExistence(timeout: 5))
  }

  private func confirm(_ side: String, share: String, in app: XCUIApplication) {
    app.buttons[side].tap()
    XCTAssertTrue(app.buttons[share].waitForExistence(timeout: 5))
    app.buttons[share].tap()
    XCTAssertTrue(app.buttons["\(side) BTC"].waitForExistence(timeout: 5))
    app.buttons["\(side) BTC"].tap()
    let confirm = app.buttons["Confirm \(side.lowercased())"]
    XCTAssertTrue(confirm.waitForExistence(timeout: 5))
    confirm.tap()
  }

  /// Leaves the Bitcoin screen open. The label is such as "Time, 31 Dec 2026, 14:32:08".
  private func buyAndReadTime(in app: XCUIApplication) -> String {
    openBitcoin(in: app)
    confirm("Buy", share: "25%", in: app)
    XCTAssertTrue(app.staticTexts["New balances"].waitForExistence(timeout: 10))
    for text in receipt { XCTAssertTrue(app.staticTexts[text].exists, text) }
    let time = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH 'Time, '"))
      .firstMatch.label
    app.buttons["Done"].tap()
    XCTAssertTrue(app.buttons["Buy"].waitForExistence(timeout: 5))
    return time
  }

  /// A card has the time without the date and the seconds, on a 12 or 24 hour clock.
  private func minutes(of time: String) -> String {
    time.replacing(#/^.*, /#, with: "").replacing(#/:\d\d(?=$| )/#, with: "")
  }

  private func goHome(in app: XCUIApplication) {
    let back = app.navigationBars.buttons.firstMatch
    XCTAssertTrue(back.exists || back.waitForExistence(timeout: 5))
    back.tap()
  }

  private func openHistory(in app: XCUIApplication) {
    let row = app.buttons["Order history"]
    XCTAssertTrue(row.exists || row.waitForExistence(timeout: 5))
    row.tap()
    let title = app.navigationBars.staticTexts["Order history"]
    XCTAssertTrue(title.exists || title.waitForExistence(timeout: 5))
  }

  private func order(_ side: String, _ ending: String, in app: XCUIApplication) -> XCUIElement {
    app.buttons.matching(
      NSPredicate(
        format: "label BEGINSWITH %@ AND label ENDSWITH %@", "\(side) BTC, Market, ", ending)
    ).firstMatch
  }

  private func chosenFilters(in app: XCUIApplication) -> [String] {
    filters.filter { app.buttons[$0].isSelected }
  }
}
