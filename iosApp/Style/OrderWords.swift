enum OrderWords {
  static let confirm = "Confirm order"
  static let market = "Market"
  static let marketPrice = "Market price"
  static let fees = "Fees"
  static let noFees = "No fees"
  static let usdAfter = "USD after"
  static let btcAfter = "BTC after"
  static let finalPrice = "Final price is set when you confirm."
  static let priceSet = "Price set when you confirmed."
  static let confirmBuy = "Confirm buy"
  static let confirmSell = "Confirm sell"
  static let placing = "Placing order"
  static let hide = "Hide"
  static let priceMoved = "Price moved"
  static let underMinimumConfirm = "This order is now under $5. Raise the amount."
  static let gettingLive = "Getting the live price…"
  static let canConfirmWhenBack = "You can confirm when it’s back."
  static let tooSmallRejected = "The amount is now too small. Nothing was traded."
  static let noValue = "--"
  static let done = "Done"
  static let buyFilled = "Buy order filled"
  static let sellFilled = "Sell order filled"
  static let orderFailed = "Order didn’t go through"
  static let priceJustMoved = "Price just moved"
  static let connectionDropped = "Connection dropped"
  static let checkOrder = "Let’s check this order"
  static let underMinimumRejected = "The order fell under $5. Nothing was traded."
  static let notTradedSoon = "Nothing was traded. Try again soon."
  static let notTradedAgain = "Nothing was traded. Please try again."
  static let notSureSaved = "We’re not sure it was saved."
  static let tick = "✓"
  static let bang = "!"

  static func shortConfirm(_ missing: String) -> String {
    "You’re \(missing) short. Lower the amount or wait."
  }

  static func shortRejected(_ missing: String) -> String {
    "You’re \(missing) short. Nothing was traded."
  }

  static func bannerLine(quantity: String, price: String) -> String {
    "\(quantity) at \(price)"
  }
}
