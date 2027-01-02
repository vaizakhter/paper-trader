import XCTest

@MainActor
final class HistoryFilterTests: XCTestCase {
  // F-71: another filter starts again at its newest order, however far down the last one was.
  func testF71AnotherFilterStartsAtItsNewestOrder() {
    let app = openedApp()
    openDebugPage(in: app)
    switchScenarios(in: app)
    let card = app.buttons["BTC USD, 51,075 dollars, live"]
    XCTAssertTrue(card.waitForExistence(timeout: 20))
    card.tap()
    // More orders than fit on the screen.
    for _ in 0..<9 { buy(in: app) }
    app.navigationBars.buttons.firstMatch.tap()
    let history = app.buttons["Order history"]
    XCTAssertTrue(history.waitForExistence(timeout: 5))
    history.tap()
    let today = app.staticTexts["Today"]
    XCTAssertTrue(today.waitForExistence(timeout: 5))
    let top = today.frame.minY

    app.swipeUp()
    XCTAssertFalse(today.exists && today.isHittable, "the list is scrolled down")
    app.buttons["Buys"].tap()

    XCTAssertTrue(today.waitForExistence(timeout: 5))
    XCTAssertEqual(today.frame.minY, top, accuracy: 1)
  }

  private func buy(in app: XCUIApplication) {
    for button in ["Buy", "25%", "Buy BTC", "Confirm buy", "Done"] {
      XCTAssertTrue(app.buttons[button].waitForExistence(timeout: 10), button)
      app.buttons[button].tap()
    }
  }
}
