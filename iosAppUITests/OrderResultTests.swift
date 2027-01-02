import XCTest

@MainActor
final class OrderResultTests: XCTestCase {
  // F-56, F-53: save failed shows exact words, swipe does nothing, Try again keeps the amount.
  func testF56F53SaveFailedWordsSwipeAndTryAgain() {
    let app = openedWithSaving("Fails")
    buy(app)
    XCTAssertTrue(app.staticTexts["Order didn’t go through"].waitForExistence(timeout: 10))
    XCTAssertTrue(app.staticTexts["Nothing was traded. Please try again."].exists)
    XCTAssertTrue(app.staticTexts["Balances unchanged"].exists)
    XCTAssertTrue(app.staticTexts["US dollars, $10,000.00"].exists)
    XCTAssertTrue(app.buttons["Try again"].exists)
    XCTAssertTrue(app.buttons["Close"].exists)
    swipeDown(in: app)
    XCTAssertTrue(app.staticTexts["Order didn’t go through"].exists)
    app.buttons["Try again"].tap()
    XCTAssertTrue(app.buttons["Buy BTC"].waitForExistence(timeout: 5))
    XCTAssertEqual(amount(in: app), "500")
  }

  // X-11, F-56: unknown never says unchanged; Check now reads the database and shows the saved failure.
  func testF56X11UnknownThenCheckNow() {
    let app = openedWithSaving("Result unknown")
    buy(app)
    XCTAssertTrue(app.staticTexts["Let’s check this order"].waitForExistence(timeout: 10))
    XCTAssertTrue(app.staticTexts["We’re not sure it was saved."].exists)
    XCTAssertFalse(app.staticTexts["Balances unchanged"].exists)
    XCTAssertTrue(app.buttons["Check now"].exists)
    XCTAssertTrue(app.buttons["Close"].exists)
    app.buttons["Check now"].tap()
    XCTAssertTrue(app.staticTexts["Order didn’t go through"].waitForExistence(timeout: 10))
    XCTAssertTrue(app.staticTexts["Nothing was traded. Please try again."].exists)
    XCTAssertTrue(app.staticTexts["Balances unchanged"].exists)
    app.buttons["Close"].tap()
    XCTAssertTrue(app.buttons["Sell"].waitForExistence(timeout: 5))
  }

  // F-61, F-19, F-57: Hide while placing closes the sheet, Buy reopens it, receipt swipe closes.
  func testF61F19HideWhilePlacingAndReceiptSwipe() {
    let app = openedWithSaving("Takes 4 s")
    buy(app)
    XCTAssertTrue(app.buttons["Placing order"].waitForExistence(timeout: 5))
    XCTAssertTrue(app.buttons["Hide"].exists)
    app.buttons["Hide"].tap()
    XCTAssertTrue(app.buttons["Buy"].waitForExistence(timeout: 5))
    XCTAssertFalse(app.buttons["Hide"].exists)
    app.buttons["Buy"].tap()
    XCTAssertTrue(app.staticTexts["Buy order filled"].waitForExistence(timeout: 10))
    swipeDown(in: app)
    XCTAssertTrue(app.buttons["Sell"].waitForExistence(timeout: 5))
    XCTAssertFalse(app.staticTexts["Buy order filled"].exists)
  }

  private func openedWithSaving(_ choice: String) -> XCUIApplication {
    let app = openedApp()
    openDebugPage(in: app)
    switchScenarios(in: app)
    openDebugPage(in: app)
    let row = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Saving an order'"))
      .firstMatch
    scroll(to: row, in: app)
    row.tap()
    app.buttons[choice].tap()
    let card = app.buttons["BTC USD, 51,075 dollars, live"]
    XCTAssertTrue(card.waitForExistence(timeout: 20))
    card.tap()
    XCTAssertTrue(app.buttons["Buy"].waitForExistence(timeout: 5))
    return app
  }

  private func buy(_ app: XCUIApplication) {
    app.buttons["Buy"].tap()
    XCTAssertTrue(app.buttons["Close"].waitForExistence(timeout: 5))
    let field = app.textFields["Amount"]
    field.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
    XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5))
    settle(app)
    field.typeText("500")
    settle(app)
    app.buttons["Buy BTC"].tap()
    XCTAssertTrue(app.buttons["Confirm buy"].waitForExistence(timeout: 5))
    app.buttons["Confirm buy"].tap()
  }

  private func amount(in app: XCUIApplication) -> String {
    let value = app.textFields["Amount"].value as? String ?? ""
    return value == "0" ? "" : value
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

  private func swipeDown(in app: XCUIApplication) {
    let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.55))
    let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.85))
    start.press(forDuration: 0.05, thenDragTo: end)
  }
}
