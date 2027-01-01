import SwiftUI
import XCTest

/// The expected values come from the table of 2.3 in the spec.
final class PriceStatusTextTests: XCTestCase {
  func test23EveryStatusHasItsWordMessageAndColour() {
    let getting = "Getting the live price…"
    let rows: [(status: PriceStatusText, word: String, message: String?, colour: Color)] = [
      (.connecting, "Connecting", getting, .waiting),
      (.live, "Live", nil, .buy),
      (.waiting, "Waiting", getting, .waiting),
      (.reconnecting, "Reconnecting", getting, .waiting),
      (.offline, "Offline", "Offline. Trading paused.", .waiting),
      (
        .busy(retryTime: "14:35"), "Retry 14:35", "Price service busy. Retrying at 14:35",
        .waiting
      ),
    ]
    for row in rows {
      XCTAssertEqual(row.status.word, row.word)
      XCTAssertEqual(row.status.message, row.message, row.word)
      XCTAssertEqual(row.status.colour, row.colour, row.word)
    }
  }

  func testF80VoiceOverReadsTheWordOfTheStatus() {
    XCTAssertEqual(PriceStatusText.live.spoken, "live")
    XCTAssertEqual(PriceStatusText.busy(retryTime: "2:35 PM").spoken, "retry 2:35 PM")
  }
}
