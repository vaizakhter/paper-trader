import XCTest

@MainActor
final class HomeTests: XCTestCase {
  func testHomeLayoutF86PartsAreInOrderWithoutBuySellOrTabBar() throws {
    let app = openedApp(showing: .inProfit)

    // The order of the drawing in "Home layout".
    let order = [
      "Practice portfolio", "$10,009.73", "▲ $9.73 since start", "US dollars", "Bitcoin",
      "BTC/USD", "$51,075.05 ▲",
    ]
    let tops = order.map { app.staticTexts[$0].frame.minY }
    XCTAssertEqual(tops, tops.sorted())
    XCTAssertEqual(Set(tops).count, order.count)
    for (name, value) in [("US dollars", "$9,500.00"), ("Bitcoin", "0.00998003 BTC")] {
      let (left, right) = (app.staticTexts[name].frame, app.staticTexts[value].frame)
      XCTAssertEqual(left.midY, right.midY, accuracy: 1)
      XCTAssertLessThan(left.maxX, right.minX)
    }
    let heights = order.map { ($0, app.staticTexts[$0].frame.height) }
    XCTAssertEqual(heights.max { $0.1 < $1.1 }?.0, "$10,009.73")
    XCTAssertEqual(
      app.buttons.allElementsBoundByIndex.map(\.label),
      ["BTC USD, 51,075 dollars, live", "Order history"])
    XCTAssertGreaterThanOrEqual(
      app.buttons["Order history"].frame.minY,
      app.buttons["BTC USD, 51,075 dollars, live"].frame.maxY)
    XCTAssertEqual(app.tabBars.count, 0)
  }

  // The values of "App colours and text sizes".
  func testF75AndF2623EachMeaningHasItsColour() throws {
    let isDark = ProcessInfo.processInfo.environment["APPEARANCE"] == "dark"
    let buy = isDark ? "2BD9A0" : "0B7A58"
    let sell = isDark ? "FF7A6B" : "C4362C"
    let quiet = isDark ? "A4AAB3" : "5B626C"
    let waiting = isDark ? "FFC457" : "8A5A00"
    let main = isDark ? "F7F8F8" : "14161A"
    let rows: [(DebugScreen, text: String, Set<String>)] = [
      (.inProfit, "▲ $9.73 since start", [buy]), (.inProfit, "$51,075.05 ▲", [buy, main]),
      (.inProfit, "Live", [buy]),
      (.atALoss, "▼ $7.95 since start", [sell]), (.falling, "$51,075.05 ▼", [sell, main]),
      (.newUser, "$0.00 since start", [quiet]), (.newUser, "$10,000.00", [main]),
      (.notLive, "$10,009.73", [quiet]), (.notLive, "as of 14:32", [quiet]),
      (.notLive, "$9,500.00", [main]), (.notLive, "$51,075.05", [quiet]),
      (.notLive, "Reconnecting", [waiting]), (.noPriceYet, "$10,000.00", [main]),
    ]
    let all: Set = [buy, sell, quiet, waiting, main]
    for (screen, texts) in Dictionary(grouping: rows, by: \.0) {
      let app = openedApp(showing: screen)
      for (_, text, colour) in texts {
        let found = try colours(of: app.staticTexts[text].firstMatch)
        XCTAssertEqual(all.intersection(found), colour, text)
      }
    }
  }

  func testF94NoAmountShowsWhileTheDataCannotBeUsed() {
    for screen in [DebugScreen.cannotOpen, .doesNotMatch, .opening] {
      let app = openedApp(showing: screen)

      let amounts = app.staticTexts.matching(
        NSPredicate(format: "label CONTAINS '$' OR label ENDSWITH ' BTC'"))

      XCTAssertEqual(
        amounts.allElementsBoundByIndex.map(\.label), ["$51,075.05 ▲"], screen.rawValue)
    }
  }

  func testF95StartFreshAsksFirstAndCancelChangesNothing() {
    let app = appWithDatabase("Does not match the history", showing: "Let’s check your data")

    // F-81: the button can be tapped where it has no letters too.
    app.buttons["Start fresh"].coordinate(withNormalizedOffset: CGVector(dx: 0.03, dy: 0.1)).tap()
    let question = app.alerts["Start again with $10,000?"]
    XCTAssertTrue(question.waitForExistence(timeout: 5))
    XCTAssertTrue(question.staticTexts["Your old data is kept on this phone."].exists)
    question.buttons["Cancel"].tap()
    XCTAssertTrue(question.waitForNonExistence(timeout: 5))
    XCTAssertTrue(app.staticTexts["Let’s check your data"].isHittable)

    app.buttons["Try again"].tap()
    XCTAssertTrue(app.staticTexts["Let’s check your data"].waitForExistence(timeout: 5))
    XCTAssertFalse(app.staticTexts["US dollars"].exists)

    app.buttons["Start fresh"].tap()
    question.buttons["Start fresh"].tap()
    XCTAssertTrue(app.staticTexts["$0.00 since start"].waitForExistence(timeout: 10))
    XCTAssertTrue(app.staticTexts["0.00000000 BTC"].exists)
    XCTAssertFalse(app.buttons["Try again"].exists)
  }

  func testF95TryAgainShowsTheBalancesWhenTheDatabaseOpensAgain() throws {
    let app = appWithDatabase("Does not open", showing: "Couldn’t open your data")
    let damaged = try appFolder().appending(path: "scenarios/debug.sqlite")
    try FileManager.default.removeItem(at: damaged)

    app.buttons["Try again"].tap()

    XCTAssertTrue(app.staticTexts["$0.00 since start"].waitForExistence(timeout: 10))
    XCTAssertTrue(app.staticTexts["$10,000.00"].exists)
  }

  // While prices arrive, saves are at least 5 s apart (F-25), and the limit here leaves 1 s for a
  // slow write. Only leaving the app saves sooner.
  func testF25X8LeavingTheAppSavesThePriceAndReturningIsLiveAgain() throws {
    let app = appWithDatabase("Opens", showing: "$51,075.05")
    let regular = try nextSave(after: timeOfSave(in: "scenarios/debug.sqlite"))

    XCUIDevice.shared.press(.home)
    let last = try nextSave(after: regular)

    XCTAssertLessThan(last.timeIntervalSince(regular), 4)
    app.activate()
    XCTAssertTrue(app.staticTexts["Live"].waitForExistence(timeout: 10))
  }

  func testGrayBarsPulse() {
    let app = openedApp()
    openDebugPage(in: app)
    app.buttons[DebugScreen.opening.rawValue].tap()
    XCTAssertTrue(app.buttons["Close debug"].waitForExistence(timeout: 5))

    let pictures = (0..<4).map { _ in XCUIScreen.main.screenshot().pngRepresentation }

    XCTAssertGreaterThan(Set(pictures).count, 1)
  }

  // "App and versions" in docs/code.md. Release is called "Paper Trader".
  func testN23TheDebugAppHasItsOwnName() {
    XCTAssertEqual(openedApp().label, "Paper Trader D")
  }

  private func nextSave(after time: Date) throws -> Date {
    let isLater = NSPredicate { _, _ in
      (try? self.timeOfSave(in: "scenarios/debug.sqlite")).map { $0 > time } ?? false
    }
    wait(for: [XCTNSPredicateExpectation(predicate: isLater, object: nil)], timeout: 15)
    return try timeOfSave(in: "scenarios/debug.sqlite")
  }

  private func appWithDatabase(_ choice: String, showing text: String) -> XCUIApplication {
    let app = openedApp()
    openDebugPage(in: app)
    chooseDatabase(choice, in: app)
    switchScenarios(in: app)
    XCTAssertTrue(app.staticTexts[text].waitForExistence(timeout: 20))
    return app
  }
}
