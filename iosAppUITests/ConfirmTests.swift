import XCTest

@MainActor
final class ConfirmTests: XCTestCase {
  // F-28, F-53, F-19: the Confirm step, Cancel keeps the amount, Confirm finishes and Done closes.
  func testF28F53ConfirmCancelKeepsAmountAndDoneReturnsToChart() {
    let app = openedTicket("Buy")
    type("500", in: app)

    app.buttons["Buy BTC"].tap()
    XCTAssertTrue(app.staticTexts["Confirm order"].waitForExistence(timeout: 5))
    XCTAssertTrue(app.staticTexts["Final price is set when you confirm."].exists)
    XCTAssertTrue(app.staticTexts["Quantity, about +0.00978951 BTC"].exists)
    XCTAssertTrue(app.staticTexts["Total, -$500.00"].exists)
    XCTAssertTrue(app.staticTexts["USD after, $9,500.00"].exists)
    XCTAssertTrue(app.buttons["Confirm buy"].isEnabled)
    XCTAssertTrue(app.buttons["Cancel"].exists)

    app.buttons["Cancel"].tap()
    XCTAssertTrue(app.buttons["Buy BTC"].waitForExistence(timeout: 5))
    XCTAssertEqual(amount(in: app), "500")
    XCTAssertFalse(app.staticTexts["Confirm order"].exists)

    app.buttons["Buy BTC"].tap()
    XCTAssertTrue(app.buttons["Confirm buy"].waitForExistence(timeout: 5))
    app.buttons["Confirm buy"].tap()
    XCTAssertTrue(app.staticTexts["Buy order filled"].waitForExistence(timeout: 5))
    XCTAssertTrue(app.staticTexts["Total, -$500.00"].exists)
    XCTAssertTrue(app.staticTexts["New balances"].exists)
    app.buttons["Done"].tap()
    XCTAssertTrue(app.buttons["Sell"].waitForExistence(timeout: 5))
    XCTAssertFalse(app.staticTexts["Buy order filled"].exists)

    app.navigationBars.buttons.firstMatch.tap()
    XCTAssertTrue(app.staticTexts["$9,500.00"].waitForExistence(timeout: 5))
    XCTAssertTrue(app.staticTexts["0.00978951 BTC"].exists)
  }

  // F-53: ticket swipe down closes and discards; Confirm swipe down does nothing.
  func testF53SwipeDownTicketAndConfirm() {
    let app = openedTicket("Buy")
    type("500", in: app)

    swipeDown(in: app)
    XCTAssertTrue(app.buttons["Buy"].waitForExistence(timeout: 5))
    app.buttons["Buy"].tap()
    XCTAssertTrue(app.buttons["Close"].waitForExistence(timeout: 5))
    XCTAssertTrue(amount(in: app).isEmpty)

    type("500", in: app)
    app.buttons["Buy BTC"].tap()
    XCTAssertTrue(app.staticTexts["Confirm order"].waitForExistence(timeout: 5))
    swipeDown(in: app)
    XCTAssertTrue(app.staticTexts["Confirm order"].exists)
    XCTAssertTrue(app.buttons["Cancel"].exists)
  }

  // F-28: Confirm is off with the reason when the order no longer fits.
  func testF28ConfirmOffShowsReasonAndButtonIsOff() {
    let app = openedApp(showing: .confirmMoved)
    XCTAssertTrue(app.staticTexts["Confirm order"].waitForExistence(timeout: 5))
    XCTAssertFalse(app.buttons["Confirm buy"].isEnabled)
    XCTAssertTrue(app.staticTexts["Price moved"].exists)
    XCTAssertTrue(app.staticTexts["You’re $0.10 short. Lower the amount or wait."].exists)
  }

  // F-28: before 0.3 s the button is off, Cancel is hidden and neither spinner nor Hide shows.
  func testF28PlacingStartIsButtonOffAndNoControls() {
    let app = openedApp(showing: .confirmPlacing)
    XCTAssertTrue(app.staticTexts["Confirm order"].waitForExistence(timeout: 5))
    XCTAssertFalse(app.buttons["Confirm buy"].isEnabled)
    XCTAssertFalse(app.buttons["Cancel"].exists)
    XCTAssertFalse(app.buttons["Hide"].exists)
    XCTAssertTrue(app.staticTexts["Price set when you confirmed."].exists)
  }

  // F-28: after 0.3 s the placing button shows a spinner and Hide replaces Cancel.
  func testF28PlacingShowsPlacingOrderAndHide() {
    let app = openedApp(showing: .confirmPlacingHide)
    XCTAssertTrue(app.buttons["Placing order"].waitForExistence(timeout: 5))
    XCTAssertTrue(app.buttons["Hide"].exists)
    XCTAssertFalse(app.buttons["Cancel"].exists)
    XCTAssertFalse(app.buttons["Placing order"].isEnabled)
    XCTAssertTrue(app.staticTexts["Price set when you confirmed."].exists)
  }

  private func openedTicket(_ side: String) -> XCUIApplication {
    let app = openedApp()
    openDebugPage(in: app)
    switchScenarios(in: app)
    let card = app.buttons["BTC USD, 51,075 dollars, live"]
    XCTAssertTrue(card.waitForExistence(timeout: 20))
    card.tap()
    XCTAssertTrue(app.buttons[side].waitForExistence(timeout: 5))
    app.buttons[side].tap()
    XCTAssertTrue(app.buttons["Close"].waitForExistence(timeout: 5))
    return app
  }

  private func amount(in app: XCUIApplication) -> String {
    let value = app.textFields["Amount"].value as? String ?? ""
    return value == "0" ? "" : value
  }

  private func type(_ text: String, in app: XCUIApplication) {
    let field = app.textFields["Amount"]
    if !app.keyboards.firstMatch.exists {
      field.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
    }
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

  private func swipeDown(in app: XCUIApplication) {
    let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.55))
    let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.85))
    start.press(forDuration: 0.05, thenDragTo: end)
  }
}
