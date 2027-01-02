enum ChartWords {
  static let couldNotLoad = "Could not load the chart"
  static let retry = "Retry"

  static func updated(_ time: String) -> String { "Updated \(time)" }
  static func couldNotRefresh(_ time: String) -> String {
    "\(updated(time)). Could not refresh."
  }

  static func candle(
    time: String, open: String, high: String, low: String, close: String
  ) -> String {
    "\(time)  O \(open)  H \(high)  L \(low)  C \(close)"
  }
}
