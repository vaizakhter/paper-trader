import XCTest

@MainActor
final class TicketTests: XCTestCase {
  // A new user has $10,000 and no BTC, so each side shows its own balance.
  func testF47F10OpensOnTheTappedSideSwitchesAndCloses() {
    let app = openedApp()
    openDebugPage(in: app)
    switchScenarios(in: app)
    openBitcoin(in: app)

    app.buttons["Buy"].tap()
    XCTAssertTrue(app.buttons["Close"].waitForExistence(timeout: 5))
    expectSide("Buy", available: "$10,000.00", order: "Enter an amount", in: app)
    XCTAssertFalse(app.buttons["1 hour"].exists)

    app.buttons["Sell"].tap()
    expectSide("Sell", available: "0.00000000 BTC", order: "Sell BTC", in: app)
    app.buttons["Buy"].tap()
    expectSide("Buy", available: "$10,000.00", order: "Enter an amount", in: app)

    app.buttons["Close"].tap()
    XCTAssertTrue(app.buttons["1 hour"].waitForExistence(timeout: 5))
    XCTAssertFalse(app.buttons["Close"].exists)

    app.buttons["Sell"].tap()
    XCTAssertTrue(app.buttons["Close"].waitForExistence(timeout: 5))
    expectSide("Sell", available: "0.00000000 BTC", order: "Sell BTC", in: app)
  }

  func testF94BuyAndSellAreOffWhenTheDataCannotBeOpened() {
    let app = openedApp()
    openDebugPage(in: app)
    switchScenarios(in: app)
    openDebugPage(in: app)
    chooseDatabase("Does not open", in: app)
    app.swipeDown(velocity: .fast)
    XCTAssertTrue(app.staticTexts["Couldn’t open your data"].waitForExistence(timeout: 20))
    openBitcoin(in: app)

    XCTAssertTrue(app.buttons["Buy"].exists)
    XCTAssertFalse(app.buttons["Buy"].isEnabled)
    XCTAssertFalse(app.buttons["Sell"].isEnabled)
  }

  private func openBitcoin(in app: XCUIApplication) {
    let card = app.buttons["BTC USD, 51,075 dollars, live"]
    XCTAssertTrue(card.waitForExistence(timeout: 20))
    card.tap()
    XCTAssertTrue(app.buttons["Buy"].waitForExistence(timeout: 5))
  }

  private func expectSide(
    _ side: String, available: String, order: String, in app: XCUIApplication
  ) {
    let balance = app.staticTexts["Available, \(available)"]
    XCTAssertTrue(balance.waitForExistence(timeout: 5), available)
    XCTAssertTrue(app.buttons[side].isSelected, side)
    XCTAssertFalse(app.buttons[side == "Buy" ? "Sell" : "Buy"].isSelected, side)
    XCTAssertTrue(app.buttons[order].exists, order)
    XCTAssertFalse(app.buttons[order].isEnabled, order)
  }
}
