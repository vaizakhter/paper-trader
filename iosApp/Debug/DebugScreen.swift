#if DEBUG_TOOLS
  /// The screen tests are built with this file too (F-90), and they cannot import `Shared`.
  enum DebugScreen: String, CaseIterable, Identifiable {
    case newUser = "Home, new user"
    case inProfit = "Home, in profit"
    case atALoss = "Home, at a loss"
    // The screen tests look for other words on the next screen, so these two are not in a row.
    case candlesLoading = "Small candles, loading"
    case notLive = "Home, price not live"
    case noCandles = "Small candles, failed"
    case opening = "Home, opening"
    case noPriceYet = "Home, no price yet"
    case cannotOpen = "Home, data cannot be opened"
    case doesNotMatch = "Home, data does not match"
    case question = "Home, start fresh question"
    case falling = "Price status, live and falling"
    case waiting = "Price status, waiting"
    case offline = "Price status, offline"
    case busy = "Price status, busy"
    case bitcoinLive = "Bitcoin, live"
    case bitcoinFalling = "Bitcoin, live and falling"
    case bitcoinNotLive = "Bitcoin, price not live"
    case bitcoinNoPrice = "Bitcoin, no price yet"
    case bitcoinBusy = "Bitcoin, busy"
    case chartRefreshing = "Bitcoin, chart refreshing"
    case chartOutdated = "Bitcoin, chart could not refresh"
    case chartLoading = "Bitcoin, chart loading"
    case chartFailed = "Bitcoin, chart failed"

    static let launchArgument = "debugScreen"

    var id: Self { self }

    var isBitcoin: Bool {
      rawValue.hasPrefix("Bitcoin")
    }

    var next: Self? { Self.allCases.drop { $0 != self }.dropFirst().first }
  }
#endif
