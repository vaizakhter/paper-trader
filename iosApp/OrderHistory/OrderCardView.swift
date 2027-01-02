import Shared
import SwiftUI

struct OrderCardView: View {
  let card: OrderCard

  var body: some View {
    switch onEnum(of: card.outcome) {
    case .filled(let filled):
      CardLayout(
        side: card.side, time: card.time, word: HistoryWords.filled, wordColour: .mainText,
        values: [
          (HistoryWords.price, filled.price), (TicketWords.quantity, filled.quantity),
          (TicketWords.total, filled.total),
        ])
    case .notFilled(let notFilled):
      CardLayout(
        side: card.side, time: card.time, word: HistoryWords.notFilled, wordColour: .waiting,
        values: [
          (HistoryWords.amount, notFilled.amount), (HistoryWords.reason, notFilled.reason.title),
        ])
    }
  }
}

struct RunningCardView: View {
  let running: RunningOrder
  let spins: Bool

  var body: some View {
    CardLayout(
      side: running.side, time: running.time, word: HistoryWords.placing, wordColour: .quietText,
      values: [(HistoryWords.price, running.price), (HistoryWords.amount, running.amount)],
      border: running.side.colour, spins: spins, isRunning: true)
  }
}

extension Side {
  var colour: Color { self == .buy ? .buy : .sell }
}

extension NotFilledReason {
  var title: String {
    switch self {
    case .priceMoved: OrderWords.priceJustMoved
    case .connectionDropped: OrderWords.connectionDropped
    case .didNotGoThrough: OrderWords.orderFailed
    }
  }
}

private struct CardLayout: View {
  let side: Side
  let time: String
  let word: String
  let wordColour: Color
  let values: [(name: String, value: String)]
  var border = Color.line
  var spins = false
  var isRunning = false
  @Environment(\.dynamicTypeSize) private var textSize

  var body: some View {
    VStack(alignment: .leading, spacing: Layout.sheetGap) {
      HStack(spacing: Layout.sheetGap) {
        Image(systemName: side == .buy ? "arrow.down" : "arrow.up")
          .font(.system(size: TextSize.small.rawValue, weight: .semibold))
          .foregroundStyle(side.colour)
          .frame(width: Layout.orderIcon, height: Layout.orderIcon)
          .background(side.colour.opacity(0.15), in: .circle)
        VStack(alignment: .leading, spacing: 0) {
          Text(title).textSize(.row).fontWeight(.semibold).foregroundStyle(Color.mainText)
          Text(HistoryWords.market(time)).textSize(.chartLabel).foregroundStyle(Color.quietText)
        }
        if !textSize.isAccessibilitySize {
          Spacer(minLength: 0)
          status
        }
      }
      if textSize.isAccessibilitySize {
        status
        ForEach(values, id: \.name) { item in
          HStack {
            name(item.name)
            Spacer(minLength: Layout.sheetGap)
            value(item.value)
          }
        }
      } else {
        HStack(spacing: 0) {
          ForEach(Array(values.enumerated()), id: \.element.name) { index, item in
            if index > 0 { Spacer(minLength: Layout.largeTabGap) }
            VStack(alignment: index == values.count - 1 ? .trailing : .leading, spacing: 0) {
              name(item.name)
              value(item.value)
            }
          }
        }
      }
    }
    .padding(Layout.cardPadding)
    .frame(maxWidth: .infinity, alignment: .leading)
    .background(Color.sheet, in: .rect(cornerRadius: Layout.orderCorner))
    .overlay {
      RoundedRectangle(cornerRadius: Layout.orderCorner)
        .strokeBorder(border, lineWidth: Layout.stroke)
    }
    .contentShape(.rect)
    .accessibilityElement(children: .ignore)
    .accessibilityLabel(spoken)
  }

  private var title: String { side == .buy ? TicketWords.buyBtc : TicketWords.sellBtc }

  private var spoken: String {
    let read = values.map { item in
      let unit = item.name == TicketWords.quantity ? " \(TicketWords.btc)" : ""
      return "\(item.name) \(item.value)\(unit)"
    }
    return ([title, OrderWords.market, time, word] + read).joined(separator: ", ")
  }

  private var status: some View {
    HStack(spacing: Layout.sheetGap) {
      if isRunning { Spinner(colour: .quietText, spins: spins, size: Layout.sheetGap) }
      Text(word).textSize(.small).fontWeight(.semibold).foregroundStyle(wordColour)
    }
  }

  private func name(_ text: String) -> some View {
    Text(text).textSize(.chartLabel).foregroundStyle(Color.quietText)
  }

  private func value(_ text: String) -> some View {
    Text(text).textSize(.small).fontWeight(.semibold).foregroundStyle(Color.mainText)
      .oneLineNumber()
  }
}

struct LoadingCard: View {
  var body: some View {
    VStack(alignment: .leading, spacing: Layout.cardPadding) {
      HStack(spacing: Layout.sheetGap) {
        Circle().fill(Color.line).frame(width: Layout.orderIcon, height: Layout.orderIcon)
        bar(width: 96)
      }
      HStack {
        bar(width: 80)
        Spacer()
        bar(width: 90)
        Spacer()
        bar(width: 60)
      }
    }
    .pulsing()
    .padding(Layout.cardPadding)
    .background(Color.sheet, in: .rect(cornerRadius: Layout.orderCorner))
    .overlay {
      RoundedRectangle(cornerRadius: Layout.orderCorner)
        .strokeBorder(Color.line, lineWidth: Layout.stroke)
    }
  }

  private func bar(width: CGFloat) -> some View {
    Capsule().fill(Color.line).frame(width: width, height: Layout.corner)
  }
}
