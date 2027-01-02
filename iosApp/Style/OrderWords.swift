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
  static let canConfirmWhenBack = "You can confirm when it’s back."
  static let priceJustMoved = "Price just moved"
  static let underMinimumRejected = "The order fell under $5. Nothing was traded."
  static let tooSmallRejected = "The amount is now too small. Nothing was traded."
  static let connectionDropped = "Connection dropped"
  static let connectionLine = "Nothing was traded. Try again soon."
  static let orderFailed = "Order didn’t go through"
  static let saveFailedLine = "Nothing was traded. Please try again."
  static let checkOrder = "Let’s check this order"
  static let unknownLine = "We’re not sure it was saved."
  static let changeAmount = "Change amount"
  static let checkNow = "Check now"
  static let done = "Done"
  static let buyFilled = "Buy order filled"
  static let sellFilled = "Sell order filled"
  static let tick = "✓"
  static let bang = "!"
  static let time = "Time"
  static let newBalances = "New balances"
  static let unchanged = "Balances unchanged"
  static let noValue = "--"

  static func shortConfirm(_ gap: String) -> String {
    "You’re \(gap) short. Lower the amount or wait."
  }

  static func shortRejected(_ gap: String) -> String {
    "You’re \(gap) short. Nothing was traded."
  }

  static func atPrice(_ price: String) -> String { "at \(price)" }

  static func bannerLine(quantity: String, price: String) -> String {
    "\(quantity) \(atPrice(price))"
  }
}
