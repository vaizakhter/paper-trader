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

  // F-50 and F-52: $500 at $51,075.05 is 0.00978951 BTC, rounded down (F-48's example).
  func testF50F52TypingShowsTheQuantityAndTurnsTheButtonOn() {
    let app = openedTicket("Buy")
    XCTAssertFalse(app.buttons["Enter an amount"].isEnabled)
    XCTAssertFalse(app.staticTexts["Minimum is $5"].exists)

    type("500", in: app)

    XCTAssertEqual(amount(in: app), "500")
    XCTAssertTrue(app.staticTexts["Quantity, about 0.00978951 BTC"].waitForExistence(timeout: 5))
    XCTAssertTrue(app.buttons["Buy BTC"].isEnabled)
  }

  // X-14: the lowest amount that is refused, and the one that is not.
  func testX14TheMinimumAndTheBalanceShowTheirReasonAndTurnTheButtonOff() {
    let app = openedTicket("Buy")

    type("4", in: app)
    XCTAssertTrue(app.staticTexts["Minimum is $5"].waitForExistence(timeout: 5))
    XCTAssertFalse(app.buttons["Buy BTC"].isEnabled)

    type("\u{8}5", in: app)
    XCTAssertTrue(app.buttons["Buy BTC"].waitForExistence(timeout: 5))
    XCTAssertTrue(app.buttons["Buy BTC"].isEnabled)
    XCTAssertFalse(app.staticTexts["Minimum is $5"].exists)

    type("\u{8}10001", in: app)
    XCTAssertTrue(app.staticTexts["Not enough USD"].waitForExistence(timeout: 5))
    XCTAssertFalse(app.buttons["Buy BTC"].isEnabled)
  }

  // F-50: each key is answered by the state of its own edit, never by an older one.
  func testF50FastTypingAndDeletingKeepsEveryKey() {
    let app = openedTicket("Buy")

    type("12345678", in: app)
    XCTAssertEqual(amount(in: app), "12345678")
    type(String(repeating: "\u{8}", count: 5), in: app)
    XCTAssertEqual(amount(in: app), "123")
    XCTAssertTrue(app.staticTexts["Quantity, about 0.00240822 BTC"].waitForExistence(timeout: 5))
    type(String(repeating: "\u{8}", count: 3), in: app)

    XCTAssertEqual(amount(in: app), "")
    XCTAssertTrue(app.buttons["Enter an amount"].waitForExistence(timeout: 5))
    XCTAssertFalse(app.buttons["Enter an amount"].isEnabled)
  }

  // F-10: 50% of $10,000.00 is $5,000.00, it closes the pad, and typing cancels it.
  func testF10AShareFillsTheFieldAndTypingCancelsIt() {
    let app = openedTicket("Buy")
    type("5", in: app)
    XCTAssertTrue(app.keyboards.firstMatch.exists)

    app.buttons["50%"].tap()
    XCTAssertTrue(app.buttons["50%"].isSelected)
    XCTAssertEqual(amount(in: app), "5000.00")
    XCTAssertTrue(app.staticTexts["Quantity, about 0.09789515 BTC"].waitForExistence(timeout: 5))
    XCTAssertTrue(app.keyboards.firstMatch.waitForNonExistence(timeout: 5))

    type(String(repeating: "\u{8}", count: 7) + "7", in: app)

    XCTAssertEqual(amount(in: app), "7")
    XCTAssertFalse(app.buttons["50%"].isSelected)
    XCTAssertTrue(app.staticTexts["Quantity, about 0.00013705 BTC"].waitForExistence(timeout: 5))
  }

  // F-47: the side changes, and the amount, the percentage and the pad go, but not the unit.
  func testF47SwitchingSideClearsTheAmountAndThePercentageAndKeepsTheUnit() {
    let app = openedTicket("Buy")
    app.buttons["BTC"].tap()
    type("1", in: app)
    XCTAssertEqual(amount(in: app), "1")

    app.buttons["Sell"].tap()

    XCTAssertTrue(app.buttons["Sell"].isSelected)
    XCTAssertTrue(app.buttons["BTC"].isSelected)
    XCTAssertFalse(app.buttons["USD"].isSelected)
    XCTAssertTrue(app.staticTexts["No BTC to sell yet"].waitForExistence(timeout: 5))
    XCTAssertTrue(app.staticTexts["Available, 0.00000000 BTC"].exists)
    XCTAssertTrue(amount(in: app).isEmpty || amount(in: app) == "0")

    app.buttons["Buy"].tap()
    app.buttons["25%"].tap()
    XCTAssertTrue(app.buttons["25%"].isSelected)
    app.buttons["Sell"].tap()
    app.buttons["Buy"].tap()
    XCTAssertFalse(app.buttons["25%"].isSelected)
    XCTAssertTrue(app.buttons["Enter an amount"].waitForExistence(timeout: 5))
  }

  // F-48: $500 buys 0.00978951 BTC, which costs $500.00 (a buy rounds up); switching back shows
  // $499.99, rounded down, which is 0.00978931 BTC.
  func testF48SwitchingTheUnitConvertsTheAmount() {
    let app = openedTicket("Buy")
    type("500", in: app)

    app.buttons["BTC"].tap()
    XCTAssertTrue(app.buttons["BTC"].isSelected)
    XCTAssertEqual(amount(in: app), "0.00978951")
    XCTAssertTrue(app.staticTexts["Total, about $500.00"].waitForExistence(timeout: 5))

    app.buttons["USD"].tap()
    XCTAssertEqual(amount(in: app), "499.99")
    XCTAssertTrue(app.staticTexts["Quantity, about 0.00978931 BTC"].waitForExistence(timeout: 5))
  }

  // F-50 and F-98.
  func testF98APasteOfTextThatIsNoAmountShowsCheckTheAmount() {
    let app = openedTicket("Buy")

    paste("1.000,50", in: app)

    XCTAssertTrue(app.staticTexts["Check the amount"].waitForExistence(timeout: 5))
    XCTAssertFalse(app.buttons["Buy BTC"].isEnabled)

    type(String(repeating: "\u{8}", count: 8), in: app)
    type("5", in: app)
    XCTAssertFalse(app.staticTexts["Check the amount"].exists)
  }

  // F-50: pasted letters are checked, while the same letters typed are only ignored.
  func testF50F98APasteOfLettersShowsCheckTheAmount() {
    let app = openedTicket("Buy")

    paste("abc", in: app)

    XCTAssertTrue(app.staticTexts["Check the amount"].waitForExistence(timeout: 5))
    XCTAssertFalse(app.buttons["Buy BTC"].isEnabled)

    type(String(repeating: "\u{8}", count: 3) + "5", in: app)
    XCTAssertFalse(app.staticTexts["Check the amount"].exists)
    XCTAssertEqual(amount(in: app), "5")
  }

  func testF98APasteWithADollarSignAndThousandsIsRead() {
    let app = openedTicket("Buy")

    paste(" $1,000.50 ", in: app)

    XCTAssertEqual(amount(in: app), "1000.50")
    XCTAssertTrue(app.staticTexts["Quantity, about 0.01958882 BTC"].waitForExistence(timeout: 5))
    XCTAssertTrue(app.buttons["Buy BTC"].isEnabled)
  }

  // F-53, F-54: at the largest text the ticket scrolls, and only a swipe from its top closes it.
  func testF53F54ScrollingBackUpKeepsTheTicketAndThenASwipeClosesIt() {
    let app = openedTicket("Buy", textSize: "UICTContentSizeCategoryAccessibilityXXXL")
    let close = app.buttons["Close"]
    settle(app)
    let top = close.frame.minY

    drag(from: 0.7, to: 0.45, in: app)
    XCTAssertLessThan(close.frame.minY, top, "the ticket scrolls")
    drag(from: 0.4, to: 0.75, in: app)
    XCTAssertFalse(close.waitForNonExistence(timeout: 2), "scrolling up does not close it")
    XCTAssertEqual(close.frame.minY, top, accuracy: 1)

    drag(from: 0.4, to: 0.75, in: app)
    XCTAssertTrue(close.waitForNonExistence(timeout: 5), "a swipe from the top closes it")
  }

  private func drag(from start: CGFloat, to end: CGFloat, in app: XCUIApplication) {
    app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: start)).press(
      forDuration: 0.05,
      thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: end)))
  }

  private func openedTicket(
    _ side: String, textSize: String = "UICTContentSizeCategoryL"
  ) -> XCUIApplication {
    let app = openedApp(textSize: textSize)
    openDebugPage(in: app)
    switchScenarios(in: app)
    openBitcoin(in: app)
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
    if !app.keyboards.firstMatch.exists { tap(field) }
    XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5))
    settle(app)
    field.typeText(text)
    settle(app)
  }

  /// A tap at the end puts the caret there; an empty field has no middle to stay in.
  private func tap(_ field: XCUIElement) {
    let value = field.value as? String ?? ""
    let isNumber = !value.isEmpty && value != "0" && value.allSatisfy { $0.isNumber || $0 == "." }
    let dx = isNumber ? 0.99 : 0.5
    field.coordinate(withNormalizedOffset: CGVector(dx: dx, dy: 0.5)).tap()
  }

  /// Cmd+V does nothing in the simulator without a hardware keyboard, so this uses the field's
  /// own menu.
  private func paste(_ text: String, in app: XCUIApplication) {
    UIPasteboard.general.string = text
    let field = app.textFields["Amount"]
    tap(field)
    XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5))
    settle(app)
    field.press(forDuration: 1.5)
    XCTAssertTrue(app.menuItems["Paste"].waitForExistence(timeout: 5))
    app.menuItems["Paste"].tap()
    settle(app)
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
