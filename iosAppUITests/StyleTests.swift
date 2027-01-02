import SwiftUI
import XCTest

/// The expected values come from "App colours and text sizes" and N-21 in the spec.
@MainActor
final class StyleTests: XCTestCase {
  private let colours: [(name: String, colour: Color, dark: String, light: String)] = [
    ("Chart background", .chartBackground, "0B0C0E", "F2F3F5"),
    ("Sheet", .sheet, "141619", "FFFFFF"),
    ("Fields and boxes", .field, "1E2126", "F3F4F6"),
    ("Lines", .line, "2B2F36", "E1E4E8"),
    ("Main text", .mainText, "F7F8F8", "14161A"),
    ("Quiet text", .quietText, "A4AAB3", "5B626C"),
    ("Buy", .buy, "2BD9A0", "0B7A58"),
    ("Text on buy", .onBuy, "04231A", "FFFFFF"),
    ("Sell", .sell, "FF7A6B", "C4362C"),
    ("Text on sell", .onSell, "2B0603", "FFFFFF"),
    ("Waiting", .waiting, "FFC457", "8A5A00"),
    ("Error", .error, "FF8F82", "B72E25"),
  ]

  func testEveryColourHasItsDarkAndLightValue() {
    for row in colours {
      XCTAssertEqual(hex(row.colour, .dark), row.dark, "\(row.name), dark")
      XCTAssertEqual(hex(row.colour, .light), row.light, "\(row.name), light")
    }
  }

  func testF77EveryTextColourCanBeRead() {
    let texts: [Color] = [.mainText, .quietText, .buy, .sell, .waiting, .error]
    var pairs: [(Color, Color)] = [(.onBuy, .buy), (.onSell, .sell)]
    for text in texts {
      pairs += [(text, .chartBackground), (text, .sheet), (text, .field)]
    }
    for scheme in [ColorScheme.dark, .light] {
      for (text, background) in pairs {
        XCTAssertGreaterThanOrEqual(
          contrast(text, background, scheme), 4.5,
          "\(hex(text, scheme)) on \(hex(background, scheme))")
      }
    }
  }

  func testTextSizesAreThoseOfTheSpec() {
    let sizes: [(TextSize, CGFloat)] = [
      (.chartLabel, 13), (.small, 15), (.row, 16), (.amount, 22), (.filledQuantity, 32),
      (.total, 38),
    ]
    XCTAssertEqual(TextSize.allCases.count, sizes.count)
    for (size, points) in sizes {
      let expected = drawn(Text("USD").font(.system(size: points)))
      XCTAssertEqual(drawn(Text("USD").textSize(size)), expected, "\(points) pt")
    }
  }

  func testF77EveryTextSizeGrowsWithTheUsersTextSize() {
    for size in TextSize.allCases {
      let normal = drawn(Text("$1").textSize(size))
      let largest = drawn(Text("$1").textSize(size).dynamicTypeSize(.accessibility5))
      XCTAssertGreaterThan(largest.height, normal.height * 1.3, "\(size)")
    }
  }

  func testF77EveryTextSizeIsSmallerForAUserWhoChoseSmallerText() {
    for size in TextSize.allCases {
      let normal = drawn(Text("$1").textSize(size))
      let smallest = drawn(Text("$1").textSize(size).dynamicTypeSize(.xSmall))
      XCTAssertLessThan(smallest.height, normal.height, "\(size)")
    }
  }

  func testF78ChartLabelsStopGrowingAtOneAndAHalfTimes() {
    let largest = drawn(Text("USD").textSize(.chartLabel).dynamicTypeSize(.accessibility5))

    // 1.5 times 13 pt.
    XCTAssertEqual(largest, drawn(Text("USD").font(.system(size: 19.5).monospacedDigit())))
  }

  func testF78ARowBecomesTwoLinesAtTheAccessibilityTextSizes() {
    let word = Color.clear.frame(width: 50, height: 20)
    let row = OneOrTwoLines {
      word
      word
    }

    XCTAssertEqual(drawn(row.dynamicTypeSize(.xxxLarge)).height, 20)
    for size in [DynamicTypeSize.accessibility1, .accessibility5] {
      XCTAssertGreaterThanOrEqual(drawn(row.dynamicTypeSize(size)).height, 40)
      XCTAssertEqual(drawn(row.dynamicTypeSize(size)).width, 50)
    }
  }

  func testDigitsHaveEqualWidthSoPricesDoNotShake() {
    for size in TextSize.allCases {
      XCTAssertEqual(
        drawn(Text("$11,111.11").textSize(size)), drawn(Text("$48,088.88").textSize(size)))
    }
  }

  func testN21ContentIsAtMost600WideAndCentred() {
    // The side margin is 20.
    let cases: [(window: CGFloat, left: CGFloat, width: CGFloat)] = [
      (375, 20, 335), (639, 20, 599), (640, 20, 600), (641, 20.5, 600), (1024, 212, 600),
    ]
    for (window, left, width) in cases {
      let content = frameOfContent(inWindow: window)
      XCTAssertEqual(content.minX, left, accuracy: 0.5, "window \(window)")
      XCTAssertEqual(content.width, width, accuracy: 0.5, "window \(window)")
    }
  }

  // 3.9 and C-39.
  func test39C39TheChartHasTheOpacitiesOfTheSpec() {
    XCTAssertEqual(Layout.volumeOpacity, 0.5)
    XCTAssertEqual(Layout.notLiveChartOpacity, 0.45)
    XCTAssertEqual(Layout.chartLineOpacity, 0.6)
  }

  func testControlHeightsAreThoseOfTheSpec() {
    XCTAssertTrue((54...56).contains(Layout.mainButtonHeight))
    XCTAssertEqual(Layout.controlHeight, 44)
  }

  private func drawn(_ view: some View) -> CGSize {
    ImageRenderer(content: view.fixedSize()).uiImage?.size ?? .zero
  }

  private func frameOfContent(inWindow width: CGFloat) -> CGRect {
    var frame = CGRect.zero
    let record = { (geometry: GeometryProxy) in
      frame = geometry.frame(in: .global)
      return Color.clear
    }
    let content = GeometryReader { geometry in record(geometry) }
    let renderer = ImageRenderer(content: content.contentWidth().frame(width: width, height: 10))
    _ = renderer.uiImage
    return frame
  }

  private func resolved(_ colour: Color, _ scheme: ColorScheme) -> Color.Resolved {
    var environment = EnvironmentValues()
    environment.colorScheme = scheme
    return colour.resolve(in: environment)
  }

  private func hex(_ colour: Color, _ scheme: ColorScheme) -> String {
    let parts = resolved(colour, scheme)
    return [parts.red, parts.green, parts.blue]
      .map { String(format: "%02X", Int(($0 * 255).rounded())) }.joined()
  }

  /// The contrast formula of WCAG 2.
  private func contrast(_ one: Color, _ other: Color, _ scheme: ColorScheme) -> Float {
    let light = [one, other].map { colour in
      let parts = resolved(colour, scheme)
      return 0.2126 * parts.linearRed + 0.7152 * parts.linearGreen + 0.0722 * parts.linearBlue
    }
    return (max(light[0], light[1]) + 0.05) / (min(light[0], light[1]) + 0.05)
  }
}
