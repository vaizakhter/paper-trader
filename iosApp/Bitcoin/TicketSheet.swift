import Shared
import SwiftUI

struct TicketSheet: View {
  let state: TicketState
  let trader: PaperTrader?
  @State private var text: String
  @State private var edits = 0
  @State private var partsHeight = CGFloat.infinity
  @FocusState private var isTyping: Bool
  @Environment(\.dynamicTypeSize) private var textSize

  init(state: TicketState, trader: PaperTrader?) {
    self.state = state
    self.trader = trader
    _text = State(initialValue: Self.digits(of: state.field))
  }

  var body: some View {
    VStack(spacing: Layout.sheetGap) {
      // The parts scroll when they do not fit, and the button stays below them (F-54). With
      // ViewThatFits here, Xcode's audit of Dynamic Type fails.
      ScrollView {
        parts.onGeometryChange(for: CGFloat.self) {
          $0.size.height
        } action: {
          partsHeight = $0
        }
      }
      .scrollBounceBehavior(.basedOnSize)
      .frame(maxHeight: partsHeight)
      orderButton
    }
    .padding(.vertical, Layout.cardPadding)
    .contentWidth()
    .frame(maxWidth: Layout.contentWidth + 2 * Layout.sideMargin)
    .background {
      UnevenRoundedRectangle(
        topLeadingRadius: Layout.sheetCorner, topTrailingRadius: Layout.sheetCorner
      )
      .fill(Color.sheet.shadow(.drop(color: .line, radius: 1)))
      .ignoresSafeArea(edges: .bottom)
    }
    .frame(maxWidth: .infinity)
    .sensoryFeedback(.impact(weight: .light), trigger: state.side)
    .sensoryFeedback(.impact(weight: .light), trigger: state.share)
    .onChange(of: Self.digits(of: state.field)) { _, new in
      if trader == nil { text = new } else { send { _ in } }
    }
    .onChange(of: message) {
      if let message { AccessibilityNotification.Announcement(message).post() }
    }
  }

  private var parts: some View {
    VStack(alignment: .leading, spacing: Layout.sheetGap) {
      topRow
      quiet(TicketWords.marketOrder)
      amountRow
      row(TicketWords.available, state.available ?? " ")
      shares
      // The message takes this row's place, but "≈ --" stays when the price is not live (F-51).
      if state.problem == nil || state.problem == .priceNotLive {
        row(state.unit == .usd ? TicketWords.quantity : TicketWords.total, result)
      }
      if let message { warning(message) }
    }
  }

  private var topRow: some View {
    HStack(spacing: Layout.sheetGap) {
      HStack(spacing: 0) {
        sideButton(BitcoinWords.buy, .buy, fill: .buy, ink: .onBuy)
        sideButton(BitcoinWords.sell, .sell, fill: .sell, ink: .onSell)
      }
      .padding(Layout.segmentInset)
      .background(Color.field, in: .rect(cornerRadius: Layout.corner))
      Button {
        trader?.closeTicket()
      } label: {
        Image(systemName: "xmark")
          .textSize(.row)
          .foregroundStyle(Color.mainText)
          // At exactly 44 pt, iOS measures 43.9999 here.
          .frame(width: Layout.mainButtonHeight, height: Layout.mainButtonHeight)
          .contentShape(.rect)
      }
      .accessibilityLabel(TicketWords.close)
    }
  }

  private func sideButton(_ word: String, _ side: Side, fill: Color, ink: Color) -> some View {
    segment(word, isChosen: state.side == side, fill: fill, ink: ink) {
      send { $0.switchSide(side: side) }
    }
    .frame(maxWidth: .infinity)
  }

  private func segment(
    _ word: String, isChosen: Bool, fill: Color, ink: Color, tap: @escaping () -> Void
  ) -> some View {
    Button(action: tap) {
      Text(word)
        .textSize(.small)
        .fontWeight(.semibold)
        .oneLineNumber()
        .foregroundStyle(isChosen ? ink : .quietText)
        .frame(minWidth: Layout.controlHeight, maxWidth: .infinity)
        .frame(minHeight: Layout.controlHeight)
        .background(isChosen ? fill : .clear, in: .rect(cornerRadius: Layout.corner))
        .contentShape(.rect)
    }
    .accessibilityAddTraits(isChosen ? .isSelected : [])
  }

  private var amountRow: some View {
    OneOrTwoLines {
      // F-55: the reading-order check ranks items by their top edge, and the amount beside the
      // smaller label is taller, so the label starts higher.
      quiet(TicketWords.amount)
        .padding(.bottom, textSize.isAccessibilitySize ? 0 : Layout.amountLabelPad)
      HStack(spacing: 0) {
        Spacer(minLength: 0)
        if case .about = onEnum(of: state.field) {
          Text("\(TicketWords.about) ").accessibilityLabel(TicketWords.spokenAbout)
        }
        if state.unit == .usd && state.problem != .checkAmount && !isNoNumber {
          Text(TicketWords.dollar)
            .foregroundStyle(text.isEmpty ? Color.quietText : .mainText)
        }
        // The hidden text gives the field the width of its number, so "$" stays beside it. Without
        // room for the caret, the field shrinks its digits.
        Text(text.isEmpty ? (isNoNumber ? TicketWords.noNumber : TicketWords.zero) : text)
          .oneLineNumber()
          .padding(.trailing, Layout.caretRoom)
          .hidden()
          .overlay {
            TextField(isNoNumber ? TicketWords.noNumber : TicketWords.zero, text: typed)
              .keyboardType(.decimalPad)
              .focused($isTyping)
              .multilineTextAlignment(.leading)
              .minimumScaleFactor(0.3)
              .frame(minHeight: Layout.controlHeight)
              .accessibilityLabel(TicketWords.amount)
          }
      }
      .textSize(.amount)
      .fontWeight(.bold)
      .foregroundStyle(Color.mainText)
      .frame(minHeight: Layout.controlHeight)
      HStack(spacing: 0) {
        unitButton(TicketWords.usd, .usd)
        unitButton(TicketWords.btc, .btc)
      }
      .fixedSize(horizontal: !textSize.isAccessibilitySize, vertical: false)
      .disabled(!state.isUnitSwitchOn)
    }
    .padding(.leading, Layout.cardPadding)
    .padding(Layout.segmentInset * 2)
    .background(Color.field, in: .rect(cornerRadius: Layout.corner))
    .overlay {
      RoundedRectangle(cornerRadius: Layout.corner)
        .strokeBorder(isTyping ? sideColour : .clear)
    }
    .contentShape(.rect)
    .onTapGesture { isTyping = true }
  }

  private func unitButton(_ word: String, _ unit: AmountUnit) -> some View {
    segment(word, isChosen: state.unit == unit, fill: .line, ink: .mainText) {
      send { $0.switchUnit(unit: unit) }
    }
  }

  private var shares: some View {
    Group {
      if textSize.isAccessibilitySize {
        VStack(spacing: Layout.shareGap) {
          HStack(spacing: Layout.shareGap) {
            shareButton(TicketWords.quarter, .quarter)
            shareButton(TicketWords.half, .half)
          }
          HStack(spacing: Layout.shareGap) {
            shareButton(TicketWords.threeQuarters, .threeQuarters)
            shareButton(TicketWords.max, .max)
          }
        }
      } else {
        HStack(spacing: Layout.shareGap) {
          shareButton(TicketWords.quarter, .quarter)
          shareButton(TicketWords.half, .half)
          shareButton(TicketWords.threeQuarters, .threeQuarters)
          shareButton(TicketWords.max, .max)
        }
      }
    }
    .textSize(.small)
    .fontWeight(.semibold)
    .disabled(!state.areSharesOn)
  }

  private func shareButton(_ word: String, _ share: Share) -> some View {
    Button {
      isTyping = false
      send { $0.chooseShare(share: share) }
    } label: {
      Text(word)
        .oneLineNumber()
        .foregroundStyle(state.areSharesOn ? Color.mainText : .quietText)
        .frame(maxWidth: .infinity, minHeight: Layout.controlHeight)
        .overlay {
          RoundedRectangle(cornerRadius: Layout.corner)
            .strokeBorder(state.share == share ? sideColour : .line)
        }
        .contentShape(.rect)
    }
    .accessibilityLabel(word)
    .accessibilityAddTraits(state.share == share ? .isSelected : [])
  }

  private var orderButton: some View {
    // A tap does nothing until the order can be confirmed.
    Button {
    } label: {
      Text(orderWords)
        .textSize(.row)
        .fontWeight(.semibold)
        .oneLineNumber()
        .foregroundStyle(
          state.isOrderOn ? (state.side == .buy ? Color.onBuy : .onSell) : .quietText
        )
        .frame(maxWidth: .infinity, minHeight: Layout.mainButtonHeight)
        .background(
          state.isOrderOn ? sideColour : .field,
          in: .rect(cornerRadius: Layout.corner))
    }
    .disabled(!state.isOrderOn)
  }

  private func quiet(_ words: String) -> some View {
    Text(words).textSize(.small).foregroundStyle(Color.quietText)
  }

  private func row(_ name: String, _ value: String) -> some View {
    OneOrTwoLines {
      quiet(name).frame(maxWidth: .infinity, alignment: .leading)
      Text(value).textSize(.small).foregroundStyle(Color.mainText).oneLineNumber()
    }
    .accessibilityElement(children: .ignore)
    .accessibilityLabel(
      SpokenWords.item(
        name, value.replacingOccurrences(of: TicketWords.about, with: TicketWords.spokenAbout))
    )
    .accessibilityAddTraits(.isStaticText)
  }

  private func warning(_ words: String) -> some View {
    HStack(spacing: 6) {
      Image(systemName: "exclamationmark.circle").accessibilityHidden(true)
      Text(words)
    }
    .textSize(.small)
    .foregroundStyle(state.problem == .priceNotLive ? Color.waiting : .error)
  }

  private var sideColour: Color { state.side == .buy ? .buy : .sell }

  private var result: String {
    switch onEnum(of: state.result) {
    case .exact(let exact): exact.text
    case .about(let about): "\(TicketWords.about) \(about.text)"
    case .noNumber: TicketWords.noNumber
    }
  }

  private var message: String? {
    guard let problem = state.problem else { return nil }
    let isBuy = state.side == .buy
    return switch problem {
    case .nothingToSpend: isBuy ? TicketWords.noUsd : TicketWords.noBtc
    case .underMinimum: TicketWords.underMinimum
    case .notEnough: isBuy ? TicketWords.notEnoughUsd : TicketWords.notEnoughBtc
    case .tooSmall: TicketWords.tooSmall
    case .checkAmount: TicketWords.checkAmount
    case .priceNotLive: state.market.statusText.message
    }
  }

  private var isNoNumber: Bool {
    switch onEnum(of: state.field) {
    case .noNumber: true
    case .exact, .about: false
    }
  }

  private var orderWords: String {
    let isEmpty = Self.digits(of: state.field).isEmpty && state.field is TicketNumberExact
    if isEmpty && state.problem != .nothingToSpend { return TicketWords.enterAmount }
    return state.side == .buy ? TicketWords.buyBtc : TicketWords.sellBtc
  }

  private static func digits(of number: TicketNumber) -> String {
    switch onEnum(of: number) {
    case .exact(let exact): exact.text
    case .about(let about): about.text
    case .noNumber: ""
    }
  }

  /// Only an edit by the user comes through here. Sending a shown text back would cancel a
  /// percentage.
  private var typed: Binding<String> {
    Binding(
      get: { text },
      set: { new in
        // An example of the debug page has no app behind it (F-89).
        guard trader != nil, new != text else { return }
        let isPaste = Self.pasted(from: text, to: new)
        text = new
        send { isPaste ? $0.pasteAmount(text: new) : $0.typeAmount(text: new) }
      })
  }

  /// The state arrives a moment later, so only the answer to the newest edit sets the field. A state
  /// that arrives after newer typing is not used: it only asks again.
  private func send(_ action: (PaperTrader) -> Void) {
    guard let trader else { return }
    action(trader)
    edits += 1
    let edit = edits
    // Swift cannot see that each call only adds work to the one queue of `PaperTrader`.
    nonisolated(unsafe) let asked = trader
    Task {
      do {
        let now = try await asked.ticketNow()
        guard edit == edits else { return }
        if let now { text = Self.digits(of: now.field) }
      } catch is CancellationError {
        // The app was closed, and this sheet goes with it.
        return
      } catch {
        fatalError("The ticket did not answer: \(error)")
      }
    }
  }

  /// SwiftUI does not say that text was pasted. More than one new character is always a paste.
  /// A single new character is a paste when it is what the pasteboard holds (F-50, F-98).
  private static func pasted(from old: String, to new: String) -> Bool {
    let start = zip(old, new).prefix { $0 == $1 }.count
    let end = zip(old.reversed(), new.reversed()).prefix { $0 == $1 }.count
    let inserted = new.count - start - min(end, min(old.count, new.count) - start)
    if inserted > 1 { return true }
    guard inserted == 1, new.count == old.count + 1 else { return false }
    let at = new.index(new.startIndex, offsetBy: start)
    guard new[new.index(after: at)...] == old[old.index(old.startIndex, offsetBy: start)...]
    else { return false }
    let character = new[at]
    // A decimal pad types only digits and a decimal point; anything else came from a paste,
    // unless another app holds the same character and the user typed it on a full keyboard.
    guard !character.isNumber, character != ".", character != "," else { return false }
    return UIPasteboard.general.string == String(character)
  }
}
