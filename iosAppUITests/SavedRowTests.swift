import XCTest

final class SavedRowTests: XCTestCase {
  // K-15: the row saved at the first opening is still there at the second.
  @MainActor
  func testK15OpeningAgainCountsOneMore() throws {
    let app = XCUIApplication()

    app.launch()
    let first = try openings(in: app)
    app.terminate()
    app.launch()
    let second = try openings(in: app)

    XCTAssertEqual(second, first + 1)
  }

  @MainActor
  private func openings(in app: XCUIApplication) throws -> Int {
    let text = app.staticTexts["sample"]
    let opened = NSPredicate(format: "label BEGINSWITH 'Opened: '")
    let result = XCTWaiter.wait(
      for: [expectation(for: opened, evaluatedWith: text)], timeout: 20)
    XCTAssertEqual(result, .completed)
    return try XCTUnwrap(Int(text.label.dropFirst("Opened: ".count)))
  }
}
