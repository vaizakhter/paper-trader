import XCTest

@MainActor
final class BitcoinTests: XCTestCase {
  override func tearDown() async throws {
    XCUIDevice.shared.orientation = .portrait
  }

  // The price is that of the fake socket, so both screens can be compared (F-85).
  func testF83F85C2OpensOnceFromHomeShowsTheSamePriceAndKeepsTheChosenTab() {
    let app = openedApp()
    openDebugPage(in: app)
    switchScenarios(in: app)
    let card = app.buttons["BTC USD, 51,075 dollars, live"]
    XCTAssertTrue(card.waitForExistence(timeout: 20))
    XCTAssertTrue(app.staticTexts["$51,075.05"].exists)

    card.doubleTap()

    let title = app.staticTexts["BTC USD"]
    XCTAssertTrue(title.waitForExistence(timeout: 5))
    XCTAssertTrue(app.staticTexts["51,075 dollars, live"].exists)
    XCTAssertTrue(app.staticTexts["$51,075.05"].exists)
    XCTAssertTrue(app.staticTexts["Live"].exists)
    XCTAssertTrue(app.staticTexts["debugLabel"].isHittable, "F-93")

    XCTAssertEqual(chosenTabs(in: app), ["15 minutes"])
    app.buttons["1 hour"].tap()
    XCTAssertEqual(chosenTabs(in: app), ["1 hour"])

    // The tickets they open are built in `add-trading`.
    app.buttons["Buy"].tap()
    app.buttons["Sell"].tap()
    XCTAssertTrue(title.exists)

    app.navigationBars.buttons.firstMatch.tap()
    XCTAssertTrue(card.waitForExistence(timeout: 5))
    XCTAssertTrue(title.waitForNonExistence(timeout: 5), "one Back returns to Home")

    card.tap()
    XCTAssertTrue(title.waitForExistence(timeout: 5))
    XCTAssertEqual(chosenTabs(in: app), ["1 hour"])
    app.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5))
      .press(
        forDuration: 0.05,
        thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)))
    XCTAssertTrue(title.waitForNonExistence(timeout: 5), "the swipe from the left edge")
    XCTAssertTrue(card.isHittable)
  }

  // The drawing of 3.3.
  func test33C24PartsAreInOrderAndNothingScrolls() {
    let app = openedApp(showing: .bitcoinLive)

    let title = app.staticTexts["BTC USD"].frame
    let price = app.staticTexts["$51,075.05 ▲"].frame
    let status = app.staticTexts["Live"].frame
    let tabs = app.buttons["15 minutes"].frame
    let (buy, sell) = (app.buttons["Buy"].frame, app.buttons["Sell"].frame)

    XCTAssertLessThan(title.maxY, price.minY)
    XCTAssertLessThan(price.maxX, status.minX)
    XCTAssertEqual(price.midY, status.midY, accuracy: 2)
    // 3.3: the chart is never under 300 pt.
    XCTAssertGreaterThanOrEqual(tabs.minY - price.maxY, 300)
    XCTAssertLessThan(tabs.maxY, buy.minY)
    XCTAssertEqual(buy.minY, sell.minY)
    XCTAssertLessThan(buy.maxX, sell.minX)
    XCTAssertEqual(app.scrollViews.count, 0)
    XCTAssertEqual(
      app.buttons.allElementsBoundByIndex.dropFirst().map(\.label),
      ["1 minute", "15 minutes", "1 hour", "4 hours", "1 day", "Buy", "Sell"])
    for button in app.buttons.allElementsBoundByIndex {
      XCTAssertGreaterThanOrEqual(button.frame.height, 44, button.label)
      XCTAssertGreaterThanOrEqual(button.frame.width, 44, button.label)
    }
  }

  // The drawing of 3.3, and N-21: the candles start at the edge of the screen, and no candle is
  // under the prices, which are at most 8 pt from the right edge.
  func test33N21TheCandlesReachTheLeftEdgeAndLeaveRoomForThePrices() throws {
    let app = openedApp(showing: .bitcoinLive)
    let isDark = ProcessInfo.processInfo.environment["APPEARANCE"] == "dark"
    // The bytes of a pixel are red, green, blue and opacity, and the last byte is the highest.
    let candles: Set<UInt32> = isDark ? [0xFFA0_D92B, 0xFF6B_7AFF] : [0xFF58_7A0B, 0xFF2C_36C4]
    let top = app.staticTexts["$51,075.05 ▲"].frame.maxY
    let height = app.buttons["15 minutes"].frame.minY - top
    let screen = XCUIScreen.main.screenshot().image
    let strip = { (x: CGFloat) in
      let area = CGRect(x: x, y: top, width: 10, height: height)
        .applying(CGAffineTransform(scaleX: screen.scale, y: screen.scale))
      let image = try XCTUnwrap(screen.cgImage?.cropping(to: area))
      return try self.pixels(of: image, width: image.width, height: image.height)
    }

    XCTAssertFalse(candles.isDisjoint(with: try strip(0)))
    XCTAssertTrue(candles.isDisjoint(with: try strip(app.frame.width - 30)))
  }

  // The "User sees" table of 3.2: Retry is there only when a load failed, and trading still works.
  func test32EachStateOfTheChartHasItsWordsAndRetry() {
    let rows: [(DebugScreen, text: String?, hasRetry: Bool)] = [
      (.bitcoinLive, nil, false), (.chartLoading, nil, false),
      (.chartRefreshing, "Updated 14:32", false),
      (.chartOutdated, "Updated 14:32. Could not refresh.", true),
      (.chartFailed, "Could not load the chart", true),
    ]
    for (screen, text, hasRetry) in rows {
      let app = openedApp(showing: screen)
      if let text { XCTAssertTrue(app.staticTexts[text].isHittable, text) }
      XCTAssertEqual(app.buttons["Retry"].exists, hasRetry, screen.rawValue)
      XCTAssertTrue(app.buttons["Buy"].isEnabled && app.buttons["Sell"].isEnabled)
    }
  }

  // At the largest text in landscape, the middle cannot fit.
  func test33OnlyTheMiddleScrollsAndPriceBuyAndSellStay() {
    let app = openedApp(
      showing: .bitcoinLive, textSize: "UICTContentSizeCategoryAccessibilityXXXL")
    XCUIDevice.shared.orientation = .landscapeLeft
    XCTAssertTrue(app.scrollViews.firstMatch.waitForExistence(timeout: 5))
    let pinned = [app.staticTexts["$51,075.05 ▲"], app.buttons["Buy"], app.buttons["Sell"]]
    let before = pinned.map(\.frame)
    XCTAssertFalse(app.buttons["15 minutes"].isHittable)

    app.scrollViews.firstMatch.swipeUp()

    XCTAssertTrue(app.buttons["15 minutes"].isHittable)
    XCTAssertEqual(pinned.map(\.frame), before)
    for element in pinned {
      XCTAssertTrue(app.frame.contains(element.frame), element.label)
    }
  }

  // The values of "App colours and text sizes".
  func test33C39EachMeaningHasItsColourAndAnOldPriceIsQuiet() throws {
    let isDark = ProcessInfo.processInfo.environment["APPEARANCE"] == "dark"
    let buy = isDark ? "2BD9A0" : "0B7A58"
    let sell = isDark ? "FF7A6B" : "C4362C"
    let quiet = isDark ? "A4AAB3" : "5B626C"
    let waiting = isDark ? "FFC457" : "8A5A00"
    let main = isDark ? "F7F8F8" : "14161A"
    let all: Set = [buy, sell, quiet, waiting, main]
    let rows: [(DebugScreen, [(String, Set<String>)])] = [
      (.bitcoinLive, [("$51,075.05 ▲", [buy, main]), ("Live", [buy])]),
      (.bitcoinFalling, [("$51,075.05 ▼", [sell, main])]),
      (.bitcoinNotLive, [("$51,075.05", [quiet]), ("Reconnecting", [waiting])]),
    ]
    for (screen, texts) in rows {
      let app = openedApp(showing: screen)
      for (text, colour) in texts {
        let found = try colours(of: app.staticTexts[text])
        XCTAssertEqual(all.intersection(found), colour, text)
      }
      XCTAssertTrue(try colours(of: app.buttons["Buy"]).contains(buy))
      XCTAssertTrue(try colours(of: app.buttons["Sell"]).contains(sell))
    }
  }

  // The words that F-80 gives for the tabs. The screen keeps the short ones.
  func testF80VoiceOverReadsEachTimeTabInFullWords() {
    let app = openedApp(showing: .bitcoinLive)

    let tabs = app.buttons.allElementsBoundByIndex.dropFirst().prefix(5).map(\.label)

    XCTAssertEqual(tabs, ["1 minute", "15 minutes", "1 hour", "4 hours", "1 day"])
  }

  private func chosenTabs(in app: XCUIApplication) -> [String] {
    ["1 minute", "15 minutes", "1 hour", "4 hours", "1 day"].filter { app.buttons[$0].isSelected }
  }
}
