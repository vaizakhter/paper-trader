import Shared
import SwiftUI

extension TicketNumber {
  var shown: String {
    switch onEnum(of: self) {
    case .exact(let exact): exact.text
    case .about(let about): "\(TicketWords.about) \(about.text)"
    case .noNumber: TicketWords.noNumber
    }
  }
}
struct ConfirmSheet: View {
  let step: ConfirmView
  let trader: PaperTrader?
  var placingFixed: Bool?
  @Environment(\.accessibilityReduceMotion) private var reduceMotion
  @State private var showsPlacing = false
  private var isPlacingShown: Bool { placingFixed ?? showsPlacing }
  var body: some View {
    VStack(spacing: Layout.cardPadding) {
      FittedScroll {
        VStack(spacing: Layout.cardPadding) {
          titleRow
          details
          after
          if let problem {
            problemCard(problem).transition(.opacity.combined(with: .offset(y: Motion.warningRise)))
          } else {
            Text(step.isPlacing ? OrderWords.priceSet : OrderWords.finalPrice)
              .textSize(.small).foregroundStyle(Color.quietText)
          }
        }
      }
      VStack(spacing: Layout.tightGap) {
        confirmButton
        if step.isPlacing && !isPlacingShown {
          Color.clear.frame(height: Layout.controlHeight)
        } else if step.isPlacing {
          OrderButton(word: OrderWords.hide, isPrimary: false) { trader?.hide() }
        } else {
          OrderButton(word: DataProblemWords.cancel, isPrimary: false) { trader?.backToTicket() }
        }
      }
    }
    .animation(reduceMotion ? nil : Motion.warning, value: problem?.line)
    .onChange(of: problem?.line) { _, line in
      if let problem, line != nil {
        AccessibilityNotification.Announcement(SpokenWords.item(problem.title, problem.line)).post()
      }
    }
    .task(id: step.isPlacing) {
      showsPlacing = false
      guard step.isPlacing, placingFixed == nil else { return }
      do { try await Task.sleep(for: Motion.placingDelay) } catch { return }
      showsPlacing = true
    }
  }
  private var titleRow: some View {
    OneOrTwoLines {
      Text(OrderWords.confirm).textSize(.amount).fontWeight(.bold)
        .foregroundStyle(Color.mainText).oneLineNumber()
        .frame(maxWidth: .infinity, alignment: .leading)
      HStack(spacing: Layout.tightGap) {
        pill(sideWord, sideColour, sideInk)
        pill(OrderWords.market, .field, .mainText)
      }
    }
    .frame(minHeight: Layout.orderRow)
  }
  private func pill(_ word: String, _ fill: Color, _ ink: Color) -> some View {
    Text(word).textSize(.small).fontWeight(.semibold).foregroundStyle(ink)
      .padding(.horizontal, Layout.tradeButtonGap).frame(minHeight: Layout.orderRow)
      .background(fill, in: .rect(cornerRadius: Layout.largeTabGap))
  }
  private var details: some View {
    VStack(spacing: Layout.sheetGap) {
      OrderRow(name: OrderWords.marketPrice, value: marketValue.0, colour: marketValue.1)
      OrderRow(name: TicketWords.quantity, value: step.quantity.shown)
      OrderRow(name: TicketWords.total, value: step.total.shown)
      OrderRow(name: OrderWords.fees, value: OrderWords.noFees)
    }
    .padding(.horizontal, Layout.cardPadding).padding(.vertical, Layout.sheetGap)
    .background(Color.field, in: .rect(cornerRadius: Layout.corner))
  }
  private var marketValue: (String, Color) {
    let price = step.market.price ?? " "
    return switch step.market.direction {
    case .up: (price + " \(HomeWords.up)", .buy)
    case .down: (price + " \(HomeWords.down)", .sell)
    case nil:
      (price, step.market.statusText.word == PriceStatusText.live.word ? .buy : .mainText)
    }
  }
  private var after: some View {
    VStack(spacing: Layout.tightGap) {
      OrderRow(
        name: OrderWords.usdAfter, value: step.usdAfter?.shown ?? OrderWords.noValue,
        height: Layout.orderRow - Layout.tightGap)
      OrderRow(
        name: OrderWords.btcAfter, value: step.btcAfter?.shown ?? OrderWords.noValue,
        height: Layout.orderRow - Layout.tightGap)
    }
  }
  private var problem: (title: String, line: String)? {
    guard let problem = step.problem else { return nil }
    let words: (title: String, line: String) =
      switch problem.kind {
      case .short: (title: OrderWords.priceMoved, line: OrderWords.shortAsk(problem.missing))
      case .underMinimum: (title: OrderWords.priceMoved, line: OrderWords.underMinimumConfirm)
      case .tooSmall: (title: OrderWords.priceMoved, line: OrderWords.tooSmallRejected)
      case .priceNotLive:
        (title: PriceStatusText.reconnecting.message ?? "", line: OrderWords.canConfirmWhenBack)
      case .saveFailed, .notSure: (title: "", line: "")
      }
    return words.title.isEmpty ? nil : words
  }
  private func problemCard(_ problem: (title: String, line: String)) -> some View {
    VStack(alignment: .leading, spacing: Layout.tightGap) {
      HStack(spacing: Layout.tightGap) {
        Image(systemName: "exclamationmark.circle").accessibilityHidden(true)
        Text(problem.title).fontWeight(.semibold)
      }
      .foregroundStyle(Color.waiting)
      Text(problem.line).foregroundStyle(Color.quietText)
    }
    .textSize(.small).frame(maxWidth: .infinity, alignment: .leading).padding(Layout.cardPadding)
    .overlay {
      RoundedRectangle(cornerRadius: Layout.corner)
        .strokeBorder(Color.waiting, lineWidth: Layout.stroke)
    }
  }
  private var confirmButton: some View {
    let showing = step.isPlacing && isPlacingShown
    let active = step.isConfirmOn || showing
    return Button {
      trader?.confirm()
    } label: {
      HStack(spacing: Layout.tightGap) {
        if showing { Spinner(colour: sideInk, spins: trader != nil) }
        Text(
          showing
            ? OrderWords.placing
            : step.side == .buy ? OrderWords.confirmBuy : OrderWords.confirmSell)
      }
      .textSize(.row).fontWeight(.semibold).oneLineNumber()
      .foregroundStyle(active ? sideInk : Color.quietText)
      .frame(maxWidth: .infinity, minHeight: Layout.mainButtonHeight)
      .background(active ? sideColour : .field, in: .rect(cornerRadius: Layout.corner))
    }
    .disabled(!step.isConfirmOn)
  }
  private var sideWord: String { step.side == .buy ? BitcoinWords.buy : BitcoinWords.sell }
  private var sideColour: Color { step.side == .buy ? .buy : .sell }
  private var sideInk: Color { step.side == .buy ? .onBuy : .onSell }
}
struct ResultFallback: View {
  let end: OrderEnd
  let trader: PaperTrader?
  var body: some View {
    VStack(spacing: Layout.cardPadding) {
      if end.isFilled {
        Text(end.side == .buy ? OrderWords.buyFilled : OrderWords.sellFilled)
          .textSize(.amount).fontWeight(.bold).foregroundStyle(Color.mainText)
        OrderButton(word: OrderWords.done) { trader?.closeOrder() }
      } else if let words = failedWords {
        Text(words.title).textSize(.amount).fontWeight(.bold).foregroundStyle(Color.mainText)
        Text(words.line).textSize(.row).foregroundStyle(Color.quietText)
          .multilineTextAlignment(.center)
        OrderButton(word: words.primary) {
          if words.checks { trader?.checkNow() } else { trader?.backToTicket() }
        }
        OrderButton(word: TicketWords.close, isPrimary: false) { trader?.closeOrder() }
      }
    }
  }
  private var failedWords: (title: String, line: String, primary: String, checks: Bool)? {
    guard let problem = end.problem else { return nil }
    return switch problem.kind {
    case .short:
      (
        OrderWords.priceJustMoved, OrderWords.shortFail(problem.missing),
        OrderWords.changeAmount, false
      )
    case .underMinimum:
      (OrderWords.priceJustMoved, OrderWords.underMinimumRejected, OrderWords.changeAmount, false)
    case .tooSmall:
      (OrderWords.priceJustMoved, OrderWords.tooSmallRejected, OrderWords.changeAmount, false)
    case .priceNotLive:
      (OrderWords.connectionDropped, OrderWords.connectionLine, DataProblemWords.tryAgain, false)
    case .saveFailed:
      (OrderWords.orderFailed, OrderWords.saveFailedLine, DataProblemWords.tryAgain, false)
    case .notSure:
      (OrderWords.checkOrder, OrderWords.unknownLine, OrderWords.checkNow, true)
    }
  }
}
private struct OrderRow: View {
  let name: String
  let value: String
  var height = Layout.orderRow
  var colour: Color?
  var body: some View {
    HStack(spacing: 0) {
      Text(name).textSize(.small).foregroundStyle(Color.quietText).accessibilityHidden(true)
      Spacer(minLength: Layout.sheetGap)
      if value.hasSuffix(OrderWords.noValue) {
        HStack(spacing: Layout.stroke) {
          if value.hasPrefix(TicketWords.about) { Text(TicketWords.about) }
          ForEach(0..<2, id: \.self) { _ in
            RoundedRectangle(cornerRadius: Layout.stroke).fill(colour ?? Color.mainText)
              .frame(width: Layout.sheetGap - Layout.tightGap, height: Layout.stroke * 2)
          }
        }.textSize(.small).fontWeight(.semibold).foregroundStyle(colour ?? Color.mainText)
      } else {
        Text(value).textSize(.small).fontWeight(.semibold)
          .foregroundStyle(colour ?? Color.mainText).oneLineNumber()
      }
    }
    .frame(minHeight: height)
    .accessibilityElement(children: .ignore)
    .accessibilityLabel(
      SpokenWords.item(
        name, value.replacingOccurrences(of: TicketWords.about, with: TicketWords.spokenAbout))
    )
    .accessibilityAddTraits(.isStaticText)
  }
}
private struct OrderButton: View {
  let word: String
  var isPrimary = true
  let action: () -> Void
  var body: some View {
    let height = isPrimary ? Layout.mainButtonHeight : Layout.controlHeight
    return Button(action: action) {
      Text(word).textSize(.row).fontWeight(isPrimary ? .semibold : .regular)
        .foregroundStyle(isPrimary ? Color.chartBackground : Color.quietText)
        .frame(maxWidth: .infinity, minHeight: height)
        .background(isPrimary ? Color.mainText : .clear, in: .rect(cornerRadius: Layout.corner))
        .contentShape(.rect)
    }
  }
}
private struct Spinner: View {
  let colour: Color
  let spins: Bool
  @State private var angle = 0.0
  private var size: CGFloat { Layout.orderRow - Layout.tradeButtonGap }
  var body: some View {
    Circle().trim(from: 0, to: 0.75).stroke(colour, lineWidth: Layout.underline)
      .frame(width: size, height: size)
      .rotationEffect(.degrees(angle))
      .onAppear { if spins { withAnimation(Motion.spinner) { angle = 360 } } }
  }
}
