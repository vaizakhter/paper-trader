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

extension OrderProblem {
  var title: String {
    switch onEnum(of: self) {
    case .short, .underMinimum, .tooSmall: OrderWords.priceJustMoved
    case .priceNotLive: OrderWords.connectionDropped
    case .saveFailed: OrderWords.orderFailed
    case .notSure: OrderWords.checkOrder
    }
  }

  var line: String {
    switch onEnum(of: self) {
    case .short(let short): OrderWords.shortRejected(short.missing)
    case .underMinimum: OrderWords.underMinimumRejected
    case .tooSmall: OrderWords.tooSmallRejected
    case .priceNotLive: OrderWords.connectionLine
    case .saveFailed: OrderWords.saveFailedLine
    case .notSure: OrderWords.unknownLine
    }
  }
}

struct ConfirmSheet: View {
  let step: OrderStepConfirm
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
    .animation(reduceMotion ? nil : Motion.warning, value: problemKind)
    // The kind, because the missing amount in the words follows the price (F-55).
    .onChange(of: problemKind) {
      if let problem {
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
      OrderRow(
        name: OrderWords.marketPrice, value: marketValue.0, colour: marketValue.1,
        spoken: step.market.price)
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
      switch onEnum(of: problem) {
      case .short(let short):
        (title: OrderWords.priceMoved, line: OrderWords.shortConfirm(short.missing))
      case .underMinimum: (title: OrderWords.priceMoved, line: OrderWords.underMinimumConfirm)
      case .tooSmall: (title: OrderWords.priceMoved, line: OrderWords.tooSmallRejected)
      case .priceNotLive:
        (title: PriceStatusText.reconnecting.message ?? "", line: OrderWords.canConfirmWhenBack)
      case .saveFailed, .notSure: (title: "", line: "")
      }
    return words.title.isEmpty ? nil : words
  }
  private var problemKind: ObjectIdentifier? {
    problem == nil ? nil : step.problem.map { ObjectIdentifier(type(of: $0)) }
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

struct FilledSheet: View {
  let step: OrderStepFilled
  var orderNumber: String?
  let done: () -> Void
  @Environment(\.accessibilityReduceMotion) private var reduceMotion
  @State private var animate = false
  var body: some View {
    VStack(spacing: 0) {
      FittedScroll { parts }
      Spacer(minLength: Layout.cardPadding)
      OrderButton(word: OrderWords.done, action: done)
    }
    .frame(maxHeight: Layout.resultHeight)
    .task(id: spoken) {
      if orderNumber == nil { AccessibilityNotification.Announcement(spoken).post() }
    }
    .onAppear { animate = true }
  }
  private var parts: some View {
    VStack(spacing: 0) {
      filledIcon.padding(.top, Layout.sheetCorner + Layout.tightGap)
        .animation(animation(Motion.receiptCircle), value: animate)
      titleBlock.padding(.top, Layout.cardPadding + Layout.tightGap)
        .opacity(animate ? 1 : 0).offset(y: animate ? 0 : Motion.warningRise)
        .animation(animation(Motion.receiptRise(0)), value: animate)
      detailsCard.padding(.top, Layout.cardPadding + Layout.sheetGap)
        .opacity(animate ? 1 : 0).offset(y: animate ? 0 : Motion.warningRise)
        .animation(animation(Motion.receiptRise(1)), value: animate)
      BalancesCard(
        title: orderNumber == nil ? OrderWords.newBalances : HistoryWords.balancesAfter,
        usd: step.usd, btc: step.btc
      )
      .padding(.top, Layout.sheetGap)
      .opacity(animate ? 1 : 0).offset(y: animate ? 0 : Motion.warningRise)
      .animation(animation(Motion.receiptRise(2)), value: animate)
    }
  }
  private var filledIcon: some View {
    ZStack {
      Circle().fill(Color.buy).scaleEffect(animate ? 1 : 0)
        .animation(animation(Motion.receiptCircle), value: animate)
      Circle().stroke(Color.buy, lineWidth: Layout.underline)
        .scaleEffect(animate ? 1.55 : 0.9).opacity(animate ? 0 : 1)
        .animation(animation(Motion.receiptRing), value: animate)
      TickShape().trim(from: 0, to: animate ? 1 : 0)
        .stroke(
          Color.onBuy,
          style: StrokeStyle(lineWidth: Layout.tickLine, lineCap: .round, lineJoin: .round)
        )
        .frame(width: Layout.iconSize * 0.42, height: Layout.iconSize * 0.42)
        .animation(animation(Motion.receiptTick), value: animate)
    }
    .frame(width: Layout.iconSize, height: Layout.iconSize).accessibilityHidden(true)
  }
  private var title: String { step.side == .buy ? OrderWords.buyFilled : OrderWords.sellFilled }
  private var titleBlock: some View {
    VStack(spacing: 0) {
      Text(title).textSize(.row).fontWeight(.semibold).foregroundStyle(Color.quietText)
      Text(step.quantity).textSize(.filledQuantity).fontWeight(.bold).oneLineNumber()
        .foregroundStyle(Color.mainText).padding(.top, Layout.tightGap)
      Text(OrderWords.atPrice(step.price)).textSize(.row).foregroundStyle(Color.quietText)
        .padding(.top, Layout.tightGap)
    }
  }
  private var detailsCard: some View {
    VStack(spacing: Layout.tradeButtonGap) {
      OrderRow(name: TicketWords.total, value: step.total, height: Layout.resultRow)
      OrderRow(name: OrderWords.fees, value: OrderWords.noFees, height: Layout.resultRow)
      OrderRow(name: OrderWords.time, value: step.time, height: Layout.resultRow)
      if let orderNumber {
        OrderRow(name: HistoryWords.orderNumber, value: orderNumber, height: Layout.resultRow)
      }
    }
    .padding(.horizontal, Layout.cardPadding).padding(.vertical, Layout.sheetGap)
    .background(Color.field, in: .rect(cornerRadius: Layout.corner))
  }
  private var spoken: String {
    SpokenWords.item(title, step.quantity, OrderWords.atPrice(step.price))
  }
  private func animation(_ motion: Animation) -> Animation? {
    reduceMotion || orderNumber != nil ? nil : motion
  }
}

struct FailedSheet: View {
  let step: OrderStepFailed
  let trader: PaperTrader?
  @Environment(\.accessibilityReduceMotion) private var reduceMotion
  @State private var animate = false
  var body: some View {
    VStack(spacing: 0) {
      FittedScroll { parts }
      Spacer(minLength: Layout.cardPadding)
      VStack(spacing: Layout.tightGap) {
        OrderButton(word: words.primary) {
          if words.checks { trader?.checkNow() } else { trader?.backToTicket() }
        }
        OrderButton(word: TicketWords.close, isPrimary: false) { trader?.closeOrder() }
      }
    }
    .frame(maxHeight: Layout.resultHeight)
    .task(id: spoken) { AccessibilityNotification.Announcement(spoken).post() }
    .onAppear { animate = true }
  }
  private var parts: some View {
    VStack(spacing: 0) {
      FailureIcon()
        .scaleEffect(animate ? 1 : 0.01)
        .animation(reduceMotion ? nil : Motion.failure, value: animate)
        .padding(.top, Layout.failureTop)
      Text(words.title).textSize(.amount).fontWeight(.bold).foregroundStyle(Color.mainText)
        .multilineTextAlignment(.center)
        .padding(.top, Layout.cardPadding + Layout.largeTabGap)
      Text(words.line).textSize(.row).foregroundStyle(Color.quietText)
        .multilineTextAlignment(.center).padding(.top, Layout.largeTabGap)
      if let balances = step.balances {
        BalancesCard(title: OrderWords.unchanged, usd: balances.usd, btc: balances.btc)
          .padding(.top, Layout.cardPadding + Layout.sheetGap)
      }
    }
  }
  private var words: (title: String, line: String, primary: String, checks: Bool) {
    let (title, line) = (step.problem.title, step.problem.line)
    return switch onEnum(of: step.problem) {
    case .short, .underMinimum, .tooSmall: (title, line, OrderWords.changeAmount, false)
    case .priceNotLive, .saveFailed: (title, line, DataProblemWords.tryAgain, false)
    case .notSure: (title, line, OrderWords.checkNow, true)
    }
  }
  private var spoken: String { SpokenWords.item(words.title, words.line) }
}

struct FailureIcon: View {
  var body: some View {
    ZStack {
      Circle().stroke(Color.waiting, lineWidth: Layout.tightGap)
      RoundedRectangle(cornerRadius: Layout.underline).fill(Color.waiting)
        .frame(width: Layout.tightGap + 1, height: Layout.iconSize * 0.3)
        .offset(y: -Layout.tightGap)
      Circle().fill(Color.waiting).frame(width: Layout.tightGap + 1, height: Layout.tightGap + 1)
        .offset(y: Layout.iconSize * 0.22)
    }
    .frame(width: Layout.iconSize, height: Layout.iconSize)
    .accessibilityHidden(true)
  }
}

private struct BalancesCard: View {
  let title: String
  let usd: String
  let btc: String
  var body: some View {
    VStack(alignment: .leading, spacing: Layout.tightGap) {
      Text(title).textSize(.small).foregroundStyle(Color.quietText)
      OneOrTwoLines {
        Text(usd).oneLineNumber().accessibilityLabel(SpokenWords.item(HomeWords.usd, usd))
          .frame(maxWidth: .infinity, alignment: .leading)
        Text(btc).oneLineNumber().accessibilityLabel(SpokenWords.item(HomeWords.btc, btc))
          .layoutPriority(1)
      }.textSize(.row).fontWeight(.semibold).foregroundStyle(Color.mainText)
    }
    .padding(.horizontal, Layout.cardPadding).padding(.vertical, Layout.cardPadding)
    .frame(maxWidth: .infinity, alignment: .leading)
    .background(Color.field, in: .rect(cornerRadius: Layout.corner))
  }
}

private struct TickShape: Shape {
  func path(in rect: CGRect) -> Path {
    var path = Path()
    path.move(to: CGPoint(x: rect.minX + rect.width * 0.1, y: rect.midY))
    path.addLine(to: CGPoint(x: rect.minX + rect.width * 0.4, y: rect.maxY - rect.height * 0.15))
    path.addLine(to: CGPoint(x: rect.maxX - rect.width * 0.08, y: rect.minY + rect.height * 0.15))
    return path
  }
}

struct OrderRow: View {
  let name: String
  let value: String
  var height = Layout.orderRow
  var colour: Color?
  var spoken: String?
  var body: some View {
    OneOrTwoLines {
      Text(name).textSize(.small).foregroundStyle(Color.quietText).accessibilityHidden(true)
        .frame(maxWidth: .infinity, alignment: .leading)
      // The value gets its room first, so that it is never smaller than it must be (F-77).
      shownValue.layoutPriority(1)
    }
    .frame(minHeight: height)
    .accessibilityElement(children: .ignore)
    .accessibilityLabel(
      SpokenWords.item(
        name,
        (spoken ?? value).replacingOccurrences(
          of: TicketWords.about, with: TicketWords.spokenAbout))
    )
    .accessibilityAddTraits(.isStaticText)
  }

  @ViewBuilder private var shownValue: some View {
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
        .foregroundStyle(colour ?? Color.mainText)
        .oneLineNumber()
    }
  }
}

struct OrderButton: View {
  let word: String
  var isPrimary = true
  let action: () -> Void
  var body: some View {
    Button(action: action) {
      Text(word).textSize(.row).fontWeight(isPrimary ? .semibold : .regular)
        .foregroundStyle(isPrimary ? Color.chartBackground : Color.quietText)
        .frame(
          maxWidth: .infinity,
          minHeight: isPrimary ? Layout.mainButtonHeight : Layout.controlHeight
        )
        .background(isPrimary ? Color.mainText : .clear, in: .rect(cornerRadius: Layout.corner))
        .contentShape(.rect)
    }
  }
}

struct Spinner: View {
  let colour: Color
  let spins: Bool
  var size = Layout.sheetCorner - Layout.tightGap
  @State private var angle = 0.0
  var body: some View {
    Circle().trim(from: 0, to: 0.75).stroke(colour, lineWidth: Layout.underline)
      .frame(width: size, height: size)
      .rotationEffect(.degrees(angle))
      .onAppear { if spins { withAnimation(Motion.spinner) { angle = 360 } } }
  }
}
