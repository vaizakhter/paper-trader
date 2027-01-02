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
      try deleteSavedData()
      let home = openedApp(textSize: size)
      // B-3 and F-73: what a new user sees. A data problem has no such line.
      XCTAssertTrue(home.staticTexts["$0.00 since start"].waitForExistence(timeout: 20))
      try check(nil, in: home, size: size)
      let app = openedApp(showing: DebugScreen.allCases[0], textSize: size)
      for screen in DebugScreen.allCases {
        if screen != DebugScreen.allCases[0] { goToNextScreen(in: app) }
        if size == normalSize || hasOwnLayout(screen) {
          try check(screen, in: app, size: size)
        }
        if screen == .question { app.alerts.buttons["Cancel"].tap() }
      }
    }
  }

  /// The test before this one can leave data that the app cannot open.
  private func deleteSavedData() throws {
    XCUIApplication().terminate()
    let database = try appFolder().appending(path: "paper-trader.db").path(percentEncoded: false)
    for file in [database, "\(database)-wal", "\(database)-shm"]
    where FileManager.default.fileExists(atPath: file) {
      try FileManager.default.removeItem(atPath: file)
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
      // The system's alert makes everything behind it darker.
      let background = screen == .question ? nil : expected
      try waitUntilSettled(
        app, landscape: orientation == .landscapeLeft, background: background,
        isMoving: screen == nil)
      let name = "\(screen?.rawValue ?? "Home"), \(size), \(orientation.rawValue)"
      if let screen, orientation == .portrait {
        checkSpokenTexts(of: screen, in: app)
        checkButtons(of: screen, in: app)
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
      .chartOutdated, .chartFailed,
    ]
    .contains(screen)
  }

  private func goToNextScreen(in app: XCUIApplication) {
    let before = app.staticTexts.allElementsBoundByIndex.map(\.label)
    // No button is in the margin.
    app.coordinate(withNormalizedOffset: CGVector(dx: 0.01, dy: 0.5)).doubleTap()
    XCTAssertNotEqual(app.staticTexts.allElementsBoundByIndex.map(\.label), before)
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
    guard !screen.isBitcoin else { return }
    let card = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'BTC USD'"))
    let top = card.firstMatch.frame.minY
    if screen == .notLive { cardTops[size] = top }
    if screen == .inProfit && size == normalSize { cardTops["profit"] = top }
    guard screen == .opening else { return }
    XCTAssertEqual(top, cardTops[size] ?? 0, accuracy: 0.1, size)
    XCTAssertEqual(cardTops["profit"] ?? 0, cardTops[normalSize] ?? 1, accuracy: 0.1)
  }

  /// The tree also has the texts inside an item, after the items, and VoiceOver skips those.
  private func checkSpokenTexts(of screen: DebugScreen, in app: XCUIApplication) {
    let question = ["Start again with $10,000?", "Your old data is kept on this phone."]
    // The card is the one button among the items of Home (F-83), with its texts inside it.
    let read = NSPredicate(
      format: "elementType == %d OR (elementType == %d AND label BEGINSWITH 'BTC USD')",
      XCUIElement.ElementType.staticText.rawValue, XCUIElement.ElementType.button.rawValue)
    let all = app.descendants(matching: .any).matching(read).allElementsBoundByIndex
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
    XCTAssertEqual(inside, textsInsideItems(of: screen), screen.rawValue)
    XCTAssertEqual(app.images.allElementsBoundByIndex.map(\.label), [], screen.rawValue)
    XCTAssertEqual(items.map(\.label), spokenTexts(of: screen), screen.rawValue)
    let tops = items.map(\.frame.minY)
    XCTAssertEqual(tops, tops.sorted(), screen.rawValue)
  }

  /// All that VoiceOver reads, in its order. From F-80, with the values of "What Home shows in each
  /// state", F-94 and the "Beside the price" column of 2.3.
  private func spokenTexts(of screen: DebugScreen) -> [String] {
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
    case .inProfit, .falling, .candlesLoading, .noCandles: profit + ["\(price), live"]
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
    case .bitcoinLive, .bitcoinFalling, .chartLoading: bitcoin("51,075 dollars, live")
    case .chartRefreshing: bitcoin("51,075 dollars, live") + ["Updated 14:32"]
    case .chartOutdated:
      bitcoin("51,075 dollars, live") + ["Updated 14:32. Could not refresh."]
    case .chartFailed: bitcoin("51,075 dollars, live") + ["Could not load the chart"]
    case .bitcoinNotLive: bitcoin("51,075 dollars, reconnecting")
    case .bitcoinNoPrice: bitcoin("connecting")
    case .bitcoinBusy: bitcoin("51,075 dollars, retry 14:35")
    }
  }

  /// F-80: the title, then the price and status. The tabs and Buy and Sell are buttons.
  private func bitcoin(_ price: String) -> [String] { ["BTC USD", price] }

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
    return switch screen {
    case .newUser: new + live
    case .inProfit, .candlesLoading, .noCandles: profit + live
    case .falling: profit + ["BTC/USD", "Live", "$51,075.05 ▼"]
    case .atALoss:
      [
        "Practice portfolio", "$9,992.05", "▼ $7.95 since start", "US dollars", "$9,500.00",
        "Bitcoin", "0.00963391 BTC",
      ] + live
    case .notLive: saved + ["BTC/USD", "Reconnecting", "$51,075.05"]
    case .noPriceYet: new + ["BTC/USD", "Connecting", "--"]
    case .opening, .cannotOpen, .doesNotMatch, .question: live
    case .waiting: saved + ["BTC/USD", "Waiting", "$51,075.05"]
    case .offline: saved + ["BTC/USD", "Offline", "$51,075.05"]
    case .busy: saved + ["BTC/USD", "Retry 14:35", "$51,075.05"]
    case .bitcoinLive, .chartRefreshing, .chartOutdated, .chartLoading, .chartFailed:
      ["$51,075.05 ▲", "Live"]
    case .bitcoinFalling: ["$51,075.05 ▼", "Live"]
    case .bitcoinNotLive: ["$51,075.05", "Reconnecting"]
    case .bitcoinNoPrice: [" ", "Connecting"]
    case .bitcoinBusy: ["$51,075.05", "Retry 14:35"]
    }
  }

  /// F-81 asks for 44 by 44 pt.
  private func checkButtons(of screen: DebugScreen, in app: XCUIApplication) {
    guard screen != .question else { return }
    let buttons = app.buttons.allElementsBoundByIndex
    XCTAssertEqual(buttons.map(\.label), buttonLabels(of: screen), screen.rawValue)
    for button in buttons {
      XCTAssertGreaterThanOrEqual(button.frame.height, 44, button.label)
      XCTAssertGreaterThanOrEqual(button.frame.width, 44, button.label)
    }
  }

  private func buttonLabels(of screen: DebugScreen) -> [String] {
    if screen.isBitcoin {
      let retry = [.chartOutdated, .chartFailed].contains(screen) ? ["Retry"] : []
      return ["Back"] + retry + [
        "1 minute", "15 minutes", "1 hour", "4 hours", "1 day", "Buy", "Sell",
      ]
    }
    // The card is the one other button of Home (F-83).
    let card = spokenTexts(of: screen).suffix(1)
    let isProblem = [.cannotOpen, .doesNotMatch].contains(screen)
    return (isProblem ? ["Try again", "Start fresh"] : []) + card
  }

  /// F-78. The card is last, and only a 13-inch iPad, 1366 pt high or more, has room for it.
  private func checkItScrolls(_ app: XCUIApplication) {
    let card = app.buttons["BTC USD, 51,075 dollars, live"]
    guard app.frame.height < 1366 else {
      return XCTAssertLessThanOrEqual(card.frame.maxY, app.frame.maxY)
    }
    XCTAssertGreaterThan(card.frame.maxY, app.frame.maxY)
    app.swipeUp()
    XCTAssertLessThanOrEqual(card.frame.maxY, app.frame.maxY)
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
        path: "../screenshots/\(screen.isBitcoin ? "bitcoin-screen" : "home")/\(fileName)")
    guard let approved = UIImage(contentsOfFile: file.path(percentEncoded: false)) else {
      return XCTFail("There is no approved picture \(fileName)")
    }
    let share = try shareOfDifferentPixels(picture, approved)
    XCTAssertLessThanOrEqual(share, 0.001, "\(fileName) differs from the approved picture")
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
