import Shared
import SwiftUI

struct OrderHistoryPage: View {
  let history: HistoryScreen
  let trader: PaperTrader?
  let openRunning: (Side) -> Void
  @State private var opened: OpenedOrder?
  @State private var top: Int64?
  @State private var height: CGFloat = 0
  @Environment(\.accessibilityReduceMotion) private var reduceMotion

  init(
    history: HistoryScreen, trader: PaperTrader?, opened: OrderCard? = nil,
    openRunning: @escaping (Side) -> Void
  ) {
    self.history = history
    self.trader = trader
    self.openRunning = openRunning
    _opened = State(initialValue: opened.map(OpenedOrder.init))
  }

  var body: some View {
    let rows = rows
    let firstRow = rows.first?.id
    VStack(spacing: 0) {
      if hasFilters {
        HistoryFilters(chosen: history.filter) { trader?.chooseFilter(filter: $0) }
      }
      ScrollView {
        LazyVStack(alignment: .leading, spacing: Layout.largeTabGap) {
          ForEach(rows) { row($0) }
          underRows
          message
        }
        .scrollTargetLayout()
        .contentWidth()
        .padding(.bottom, Layout.cardPadding)
      }
      .scrollPosition(id: $top, anchor: .top)
      // Another filter starts at its newest order, and not as far down as the last one (F-71).
      .id(history.filter)
      .onGeometryChange(for: CGFloat.self) {
        $0.size.height
      } action: {
        height = $0
      }
    }
    .frame(maxWidth: .infinity, maxHeight: .infinity)
    .background(Color.chartBackground)
    .onChange(of: history.filter) { top = nil }
    .onChange(of: firstRow) { old, new in
      if top == nil || top == old { top = new }
    }
    .animation(reduceMotion ? nil : Motion.historyCard, value: firstRow)
    .animation(reduceMotion ? nil : Motion.historyCard, value: history.running == nil)
    .navigationBarTitleDisplayMode(.inline)
    .toolbar {
      ToolbarItem(placement: .principal) {
        Text(HistoryWords.title)
          .textSize(.row)
          .fontWeight(.semibold)
          .foregroundStyle(Color.mainText)
          .oneLineNumber()
          .accessibilityAddTraits(.isHeader)
      }
    }
    .sheet(item: $opened) { OrderDetails(card: $0.card) }
  }

  private var hasFilters: Bool {
    switch onEnum(of: history.list) {
    case .loading, .orders: true
    case .empty(let empty): empty.hasAnyOrder
    case .failed: false
    }
  }

  private var cards: [OrderCard] {
    if case .orders(let orders) = onEnum(of: history.list) { orders.cards } else { [] }
  }

  // The running order has the number that it gets when it is saved, so the same row becomes its card.
  // Under a filter the number can be higher, and then the card is a new row.
  private var rows: [HistoryRow] {
    let saved = cards.enumerated().map { index, card in
      HistoryRow(id: card.number, content: .saved(card, below: cards.count - index - 1))
    }
    guard let running = history.running else { return saved }
    return [HistoryRow(id: (cards.first?.number ?? 0) + 1, content: .running(running))] + saved
  }

  private func row(_ row: HistoryRow) -> some View {
    VStack(alignment: .leading, spacing: Layout.largeTabGap) {
      switch row.content {
      case .running(let running):
        HistoryHeading(word: HistoryWords.inProgress)
        Button {
          openRunning(running.side)
        } label: {
          RunningCardView(running: running, spins: trader != nil)
        }
      case .saved(let card, let below):
        if let heading = card.heading {
          HistoryHeading(word: word(of: heading))
        }
        Button {
          // The buttons of an example do nothing (F-89).
          if trader != nil { opened = OpenedOrder(card: card) }
        } label: {
          OrderCardView(card: card)
        }
        .onAppear { trader?.rowsLeftBelow(count: Int32(below)) }
      }
    }
    .buttonStyle(.plain)
    .transition(.opacity)
  }

  @ViewBuilder private var underRows: some View {
    switch onEnum(of: history.list) {
    case .loading:
      VStack(spacing: Layout.largeTabGap) {
        ForEach(0..<5, id: \.self) { _ in LoadingCard() }
      }
      .padding(.top, Layout.largeTabGap)
      .accessibilityElement(children: .ignore)
      .accessibilityLabel(HistoryWords.loading)
    case .orders(let orders):
      end(orders.end)
    case .empty, .failed:
      EmptyView()
    }
  }

  private func word(of heading: DayHeading) -> String {
    switch onEnum(of: heading) {
    case .today: HistoryWords.today
    case .yesterday: HistoryWords.yesterday
    case .on(let day): day.date
    }
  }

  @ViewBuilder private func end(_ end: ListEnd) -> some View {
    switch end {
    case .nothing:
      EmptyView()
    case .loadingMore:
      ProgressView()
        .frame(maxWidth: .infinity, minHeight: Layout.controlHeight)
        .accessibilityLabel(HistoryWords.loading)
    case .couldNotLoad:
      HStack {
        Text(HistoryWords.couldNotLoadMore).foregroundStyle(Color.quietText)
        Spacer(minLength: Layout.sheetGap)
        Button {
          trader?.retryHistory()
        } label: {
          Text(HistoryWords.retry)
            .fontWeight(.semibold)
            .foregroundStyle(Color.mainText)
            .frame(minWidth: Layout.controlHeight, minHeight: Layout.controlHeight)
            .contentShape(.rect)
        }
      }
      .textSize(.small)
      .padding(.horizontal, Layout.tightGap)
    }
  }

  /// In the middle of an empty page, and under a running order.
  private func inTheMiddle(_ message: some View) -> some View {
    message
      .padding(.top, history.running == nil ? 0 : Layout.cardPadding)
      .frame(
        maxWidth: .infinity,
        minHeight: history.running == nil ? max(0, height - Layout.cardPadding) : nil)
  }

  @ViewBuilder private var message: some View {
    switch onEnum(of: history.list) {
    case .loading, .orders:
      EmptyView()
    case .empty(let empty):
      if empty.hasAnyOrder {
        inTheMiddle(Text(noMatch).textSize(.row).foregroundStyle(Color.quietText))
      } else if history.running == nil {
        inTheMiddle(
          HistoryMessage(title: HistoryWords.noOrders, line: HistoryWords.noOrdersLine))
      }
    case .failed:
      inTheMiddle(
        HistoryMessage(
          title: HistoryWords.couldNotLoad, line: HistoryWords.stillSaved,
          retry: { trader?.retryHistory() }))
    }
  }

  private var noMatch: String {
    switch history.filter {
    case .buys: HistoryWords.noBuys
    case .sells: HistoryWords.noSells
    case .all, .notFilled: HistoryWords.everyFilled
    }
  }
}

private struct HistoryRow: Identifiable {
  enum Content {
    case running(RunningOrder)
    case saved(OrderCard, below: Int)
  }

  let id: Int64
  let content: Content
}

private struct HistoryHeading: View {
  let word: String

  var body: some View {
    Text(word)
      .textSize(.small)
      .fontWeight(.semibold)
      .foregroundStyle(Color.quietText)
      .padding(.top, Layout.cardPadding)
      .padding(.leading, Layout.tightGap)
      .accessibilityAddTraits(.isHeader)
  }
}

private struct HistoryMessage: View {
  let title: String
  let line: String
  var retry: (() -> Void)?

  var body: some View {
    VStack(spacing: Layout.largeTabGap) {
      Image(systemName: "doc.text")
        .textSize(.total)
        .foregroundStyle(Color.quietText)
        .padding(.bottom, Layout.largeTabGap)
        .accessibilityHidden(true)
      Text(title).textSize(.row).fontWeight(.semibold).foregroundStyle(Color.mainText)
      Text(line).textSize(.small).foregroundStyle(Color.quietText)
      if let retry {
        Button(action: retry) {
          Text(HistoryWords.retry)
            .textSize(.small)
            .fontWeight(.semibold)
            .foregroundStyle(Color.chartBackground)
            .padding(.horizontal, Layout.historyRetryPad)
            .frame(minHeight: Layout.controlHeight)
            .background(Color.mainText, in: .rect(cornerRadius: Layout.corner))
        }
        .padding(.top, Layout.largeTabGap)
      }
    }
    .multilineTextAlignment(.center)
  }
}

private struct HistoryFilters: View {
  let chosen: OrderFilter
  let choose: (OrderFilter) -> Void
  @Environment(\.accessibilityReduceMotion) private var reduceMotion

  var body: some View {
    ScrollView(.horizontal) {
      HStack(spacing: 0) {
        ForEach(OrderFilter.allCases, id: \.self) { filter in
          button(filter)
        }
      }
      .padding(.horizontal, Layout.sideMargin - Layout.filterGap / 2)
    }
    .frame(maxWidth: Layout.contentWidth + 2 * Layout.sideMargin)
    .frame(maxWidth: .infinity)
    .scrollIndicators(.hidden)
    .scrollBounceBehavior(.basedOnSize, axes: .horizontal)
    .background(alignment: .bottom) { Color.line.frame(height: Layout.stroke) }
    .animation(reduceMotion ? nil : Motion.filter, value: chosen)
  }

  private func button(_ filter: OrderFilter) -> some View {
    Button {
      choose(filter)
    } label: {
      Text(word(of: filter))
        .textSize(.small)
        .fontWeight(.semibold)
        .foregroundStyle(filter == chosen ? Color.mainText : .quietText)
        .frame(minHeight: Layout.controlHeight)
        .overlay(alignment: .bottom) {
          Color.mainText.frame(height: Layout.underline).opacity(filter == chosen ? 1 : 0)
        }
        .padding(.horizontal, Layout.filterGap / 2)
        .frame(minWidth: Layout.controlHeight)
        .contentShape(.rect)
    }
    .accessibilityAddTraits(filter == chosen ? .isSelected : [])
  }

  private func word(of filter: OrderFilter) -> String {
    switch filter {
    case .all: HistoryWords.all
    case .buys: HistoryWords.buys
    case .sells: HistoryWords.sells
    case .notFilled: HistoryWords.notFilled
    }
  }
}
