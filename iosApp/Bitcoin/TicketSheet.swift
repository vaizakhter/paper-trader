import Shared
import SwiftUI

struct TicketSheet: View {
  let state: TicketState
  let trader: PaperTrader?
  @State private var partsHeight = CGFloat.infinity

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
  }

  private var parts: some View {
    VStack(alignment: .leading, spacing: Layout.sheetGap) {
      topRow
      quiet(TicketWords.marketOrder)
      row(TicketWords.available, state.available ?? " ")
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
    let isChosen = state.side == side
    return Button {
      trader?.switchSide(side: side)
    } label: {
      Text(word)
        .textSize(.small)
        .fontWeight(.semibold)
        .oneLineNumber()
        .foregroundStyle(isChosen ? ink : .quietText)
        .frame(maxWidth: .infinity, minHeight: Layout.controlHeight)
        .background(isChosen ? fill : .clear, in: .rect(cornerRadius: Layout.corner))
        .contentShape(.rect)
    }
    .accessibilityAddTraits(isChosen ? .isSelected : [])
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
          state.isOrderOn ? (state.side == .buy ? Color.buy : .sell) : .field,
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
    .accessibilityElement(children: .combine)
  }

  private var orderWords: String {
    if case .exact(let field) = onEnum(of: state.field), field.text.isEmpty,
      state.problem != .nothingToSpend
    {
      return TicketWords.enterAmount
    }
    return state.side == .buy ? TicketWords.buyBtc : TicketWords.sellBtc
  }
}
