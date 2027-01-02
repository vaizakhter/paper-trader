import Shared
import SwiftUI

struct OpenedOrder: Identifiable {
  let card: OrderCard
  var id: Int64 { card.number }
}

struct OrderDetails: View {
  let card: OrderCard
  @Environment(\.dismiss) private var dismiss

  var body: some View {
    Group {
      switch onEnum(of: card.outcome) {
      case .filled(let filled):
        FilledSheet(step: filled.receipt, orderNumber: String(card.number)) { dismiss() }
      case .notFilled(let notFilled):
        notFilledDetails(notFilled)
      }
    }
    .padding(.vertical, Layout.cardPadding)
    .contentWidth()
    .presentationDetents([.height(Layout.resultHeight + 2 * Layout.cardPadding)])
    .presentationCornerRadius(Layout.sheetCorner)
    .presentationBackground(Color.sheet)
  }

  private func notFilledDetails(_ order: CardOutcomeNotFilled) -> some View {
    VStack(spacing: 0) {
      FittedScroll {
        VStack(spacing: 0) {
          FailureIcon().padding(.top, Layout.failureTop)
          Text(order.reason.title).textSize(.amount).fontWeight(.bold)
            .foregroundStyle(Color.mainText)
            .padding(.top, Layout.cardPadding + Layout.largeTabGap)
          Text(HistoryWords.nothingTraded).textSize(.row).foregroundStyle(Color.quietText)
            .padding(.top, Layout.largeTabGap)
          VStack(spacing: Layout.tradeButtonGap) {
            OrderRow(name: HistoryWords.amount, value: order.amount, height: Layout.resultRow)
            OrderRow(name: OrderWords.time, value: order.fullTime, height: Layout.resultRow)
            OrderRow(
              name: HistoryWords.orderNumber, value: String(card.number), height: Layout.resultRow)
          }
          .padding(.horizontal, Layout.cardPadding).padding(.vertical, Layout.sheetGap)
          .background(Color.field, in: .rect(cornerRadius: Layout.corner))
          .padding(.top, Layout.cardPadding + Layout.sheetGap)
        }
        .multilineTextAlignment(.center)
      }
      Spacer(minLength: Layout.cardPadding)
      OrderButton(word: OrderWords.done) { dismiss() }
    }
    .frame(maxHeight: Layout.resultHeight)
  }
}
