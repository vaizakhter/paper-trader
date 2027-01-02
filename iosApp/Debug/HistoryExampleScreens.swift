#if DEBUG_TOOLS
  import Shared

  extension DebugScreen {
    @MainActor var history: HistoryScreen? {
      switch self {
      case .historyAll, .historyFilledDetails, .historyNotFilledDetails:
        HistoryExamples.inProgress
      case .historyBuys: HistoryExamples.buys
      case .historySells: HistoryExamples.sells
      case .historyNotFilled: HistoryExamples.notFilled
      case .historyLoading: HistoryExamples.loading
      case .historyNoOrders: HistoryExamples.noOrders
      case .historyNoBuys: HistoryExamples.nothing(for: .buys)
      case .historyNoSells: HistoryExamples.nothing(for: .sells)
      case .historyEveryFilled: HistoryExamples.nothing(for: .notFilled)
      case .historyLoadingMore: HistoryExamples.loadingMore
      case .historyMoreFailed: HistoryExamples.moreFailed
      case .historyFailed: HistoryExamples.failed
      default: nil
      }
    }

    @MainActor var openedOrder: OrderCard? {
      switch self {
      case .historyFilledDetails: HistoryExamples.yesterdaysBuy
      case .historyNotFilledDetails: HistoryExamples.movedBuy
      default: nil
      }
    }
  }
#endif
