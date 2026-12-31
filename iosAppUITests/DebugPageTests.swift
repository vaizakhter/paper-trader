import XCTest

@MainActor
final class DebugPageTests: XCTestCase {
  func testF88DebugRowIsLastOnHomeAndOpensTheList() {
    let app = openedApp()

    let row = app.buttons["Debug"]
    XCTAssertGreaterThan(row.frame.minY, app.staticTexts["sample"].frame.maxY)
    XCTAssertGreaterThanOrEqual(row.frame.height, Layout.controlHeight)
    openPage(in: app)

    XCTAssertTrue(app.staticTexts["Screens"].exists)
    XCTAssertTrue(app.staticTexts["Scenarios"].exists)
  }

  func testF89EveryStateOpensAndClosesAgain() {
    let app = openedApp()
    openPage(in: app)

    for screen in DebugScreen.allCases {
      app.buttons[screen.rawValue].tap()
      let close = app.buttons["Close debug"]
      XCTAssertTrue(close.waitForExistence(timeout: 5), screen.rawValue)
      XCTAssertTrue(
        inFront("sample", in: app).contains { $0.label == exampleText(of: screen) }, screen.rawValue
      )
      let buttons = app.buttons.allElementsBoundByIndex.filter(\.isHittable)
      XCTAssertEqual(buttons.map(\.label), ["Close debug"], screen.rawValue)
      XCTAssertGreaterThanOrEqual(close.frame.height, Layout.controlHeight)
      XCTAssertLessThan(close.frame.midX, app.frame.midX)
      XCTAssertGreaterThan(close.frame.minY, app.frame.height * 0.8)
      close.tap()
      XCTAssertTrue(app.buttons[screen.rawValue].waitForExistence(timeout: 5))
    }
  }

  func testF89LightAndDarkApplyToTheOpenedScreen() throws {
    let app = openedApp()
    openPage(in: app)

    // The chart background in "App colours and text sizes".
    for (choice, colour) in [("1", "0B0C0E"), ("0", "F2F3F5"), ("1", "0B0C0E")] {
      let dark = app.switches["Dark"]
      if dark.value as? String != choice { dark.switches.firstMatch.tap() }
      app.buttons[DebugScreen.sampleOpened.rawValue].tap()
      let close = app.buttons["Close debug"]
      XCTAssertTrue(close.waitForExistence(timeout: 5))
      XCTAssertEqual(try edgeColours(), [colour], "Dark: \(choice)")
      try app.performAccessibilityAudit(for: .contrast)
      close.tap()
    }
  }

  func testF89AnExampleDoesNotOpenTheDatabase() throws {
    let before = try openings(in: openedApp())
    _ = openedApp(showing: .sampleOpened)
    let after = try openings(in: openedApp())

    XCTAssertEqual(after, before + 1)
  }

  func testF91DatabaseThatDoesNotOpen() {
    let app = openedApp()
    openPage(in: app)
    XCTAssertTrue(app.buttons["Database, Opens"].exists)

    chooseDatabase("Does not open", in: app)
    switchScenarios(in: app)
    waitForSample("Could not open", in: app)

    openPage(in: app)
    chooseDatabase("Opens", in: app)
    waitForSample("Opened: ", in: app)
  }

  // Each file counts its own openings. With one file, the numbers would go on together.
  func testF92ScenariosHaveTheirOwnDatabase() throws {
    let app = openedApp()
    let real = try openings(in: app)

    let debug = try openingsAfterSwitch(in: app)
    XCTAssertEqual(try openingsAfterSwitch(in: app), real + 1)
    XCTAssertEqual(try openingsAfterSwitch(in: app), debug + 1)
    XCTAssertEqual(try openingsAfterSwitch(in: app), real + 2)
  }

  func testF93LabelShowsWhileScenariosAreOnAndARestartTurnsThemOff() {
    let app = openedApp()
    XCTAssertFalse(showsDebugLabel(app))

    openPage(in: app)
    switchScenarios(in: app)
    waitForSample("Opened: ", in: app)
    XCTAssertTrue(showsDebugLabel(app), "Home")
    // F-77: at least 15 pt.
    XCTAssertGreaterThanOrEqual(
      app.staticTexts["debugLabel"].frame.height, UIFont.systemFont(ofSize: 15).lineHeight - 0.5)
    openPage(in: app)
    XCTAssertTrue(showsDebugLabel(app), "debug page")
    app.buttons[DebugScreen.sampleOpened.rawValue].tap()
    XCTAssertTrue(app.buttons["Close debug"].waitForExistence(timeout: 5))
    XCTAssertTrue(showsDebugLabel(app), "example")

    app.terminate()
    let again = openedApp()
    XCTAssertFalse(showsDebugLabel(again))
    openPage(in: again)
    XCTAssertEqual(again.switches["Use scenarios"].value as? String, "0")
  }

  private func openPage(in app: XCUIApplication) {
    app.buttons["Debug"].tap()
    XCTAssertTrue(app.switches["Use scenarios"].waitForExistence(timeout: 5))
  }

  private func switchScenarios(in app: XCUIApplication) {
    app.switches["Use scenarios"].switches.firstMatch.tap()
  }

  private func chooseDatabase(_ choice: String, in app: XCUIApplication) {
    app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Database'")).firstMatch.tap()
    app.buttons[choice].tap()
  }

  private func openingsAfterSwitch(in app: XCUIApplication) throws -> Int {
    let wasOn = showsDebugLabel(app)
    openPage(in: app)
    switchScenarios(in: app)
    XCTAssertTrue(app.switches["Use scenarios"].waitForNonExistence(timeout: 5))
    XCTAssertNotEqual(showsDebugLabel(app), wasOn)
    return try openings(in: app)
  }

  private func showsDebugLabel(_ app: XCUIApplication) -> Bool {
    inFront("debugLabel", in: app).contains {
      $0.label == "Debug" && $0.frame.maxY < app.frame.height * 0.2
    }
  }

  /// The texts behind a sheet are still in the tree, but nobody can touch them.
  private func inFront(_ identifier: String, in app: XCUIApplication) -> [XCUIElement] {
    app.staticTexts.matching(identifier: identifier).allElementsBoundByIndex.filter(\.isHittable)
  }

  private func waitForSample(_ start: String, in app: XCUIApplication) {
    let right = NSPredicate(format: "label BEGINSWITH %@", start)
    wait(for: [expectation(for: right, evaluatedWith: app.staticTexts["sample"])], timeout: 20)
  }

  /// The words of the sample screen. No spec has them.
  private func exampleText(of screen: DebugScreen) -> String {
    switch screen {
    case .sampleOpening: "Opening"
    case .sampleFailed: "Could not open"
    case .sampleOpened: "Opened: 3"
    }
  }
}
