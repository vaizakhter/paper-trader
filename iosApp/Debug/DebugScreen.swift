#if DEBUG_TOOLS
  /// The screen tests are built with this file too (F-90), and they cannot import `Shared`.
  enum DebugScreen: String, CaseIterable, Identifiable {
    case newUser = "Home, new user"
    case inProfit = "Home, in profit"
    case atALoss = "Home, at a loss"
    case notLive = "Home, price not live"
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
    case bitcoinNoData = "Bitcoin, data cannot be opened"
    case ticketBuy = "Order ticket, buy, empty"
    case ticketSell = "Order ticket, sell, empty"
    case ticketReady = "Order ticket, buy, ready"
    case ticketNotLive = "Order ticket, price not live"
    case ticketNotLiveShare = "Order ticket, price not live with a share"
    case ticketWhole = "Order ticket, sell, whole balance"
    case ticketUnderMinimum = "Order ticket, buy, under the minimum"
    case ticketNotEnough = "Order ticket, buy, not enough"
    case ticketTooSmall = "Order ticket, sell, too small"
    case ticketNothing = "Order ticket, sell, nothing to spend"
    case confirmBuy = "Confirm, buy"
    case confirmSell = "Confirm, sell"
    case confirmMoved = "Confirm, price moved"
    case confirmMinimum = "Confirm, under $5"
    case confirmNotLive = "Confirm, price not live"
    case confirmPlacing = "Confirm, placing"
    case confirmPlacingHide = "Confirm, placing with Hide"
    case filledBuy = "Order filled, buy"
    case filledSell = "Order filled, sell"
    case rejectedMoved = "Order rejected, price moved"
    case rejectedMinimum = "Order rejected, under $5"
    case rejectedSmall = "Order rejected, too small"
    case rejectedNotLive = "Order rejected, connection dropped"
    case rejectedSave = "Order rejected, save failed"
    case unknown = "Order, result unknown"
    case bannerBuy = "Banner, buy filled"
    case bannerSell = "Banner, sell filled"
    case bannerFailed = "Banner, not filled"
    case bannerUnknown = "Banner, unknown"
    case historyAll = "Order history, in progress"
    case historyBuys = "Order history, Buys"
    case historySells = "Order history, Sells"
    case historyNotFilled = "Order history, Not filled"
    case historyLoading = "Order history, loading"
    case historyNoOrders = "Order history, no orders"
    case historyNoBuys = "Order history, no buys"
    case historyNoSells = "Order history, no sells"
    case historyEveryFilled = "Order history, every order filled"
    case historyLoadingMore = "Order history, loading more"
    case historyMoreFailed = "Order history, could not load more"
    case historyFailed = "Order history, could not load"
    case historyFilledDetails = "Order details, filled"
    case historyNotFilledDetails = "Order details, not filled"

    static let launchArgument = "debugScreen"

    var id: Self { self }

    var isBitcoin: Bool {
      [
        .bitcoinLive, .bitcoinFalling, .bitcoinNotLive, .bitcoinNoPrice, .bitcoinBusy,
        .bitcoinNoData,
      ]
      .contains(self) || isTicket || isOrder || isBanner
    }

    static let orderCases: [Self] = [
      .confirmBuy, .confirmSell, .confirmMoved, .confirmMinimum, .confirmNotLive,
      .confirmPlacing, .confirmPlacingHide, .filledBuy, .filledSell, .rejectedMoved,
      .rejectedMinimum, .rejectedSmall, .rejectedNotLive, .rejectedSave, .unknown,
    ]

    var isOrder: Bool { Self.orderCases.contains(self) }

    static let bannerCases: [Self] = [.bannerBuy, .bannerSell, .bannerFailed, .bannerUnknown]

    var isBanner: Bool { Self.bannerCases.contains(self) }

    static let historyCases: [Self] = [
      .historyAll, .historyBuys, .historySells, .historyNotFilled, .historyLoading,
      .historyNoOrders, .historyNoBuys, .historyNoSells, .historyEveryFilled,
      .historyLoadingMore, .historyMoreFailed, .historyFailed, .historyFilledDetails,
      .historyNotFilledDetails,
    ]

    var isHistory: Bool { Self.historyCases.contains(self) }

    var isTicket: Bool {
      [
        .ticketBuy, .ticketSell, .ticketReady, .ticketNotLive, .ticketNotLiveShare, .ticketWhole,
        .ticketUnderMinimum, .ticketNotEnough, .ticketTooSmall, .ticketNothing,
      ]
      .contains(self)
    }

    var next: Self? { Self.allCases.drop { $0 != self }.dropFirst().first }
  }
#endif
