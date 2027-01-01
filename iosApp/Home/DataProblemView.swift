import SwiftUI

struct DataProblemView: View {
  let problem: DataProblemText
  let tryAgain: () -> Void
  let askToStartFresh: () -> Void

  var body: some View {
    VStack(spacing: 8) {
      Image(systemName: "exclamationmark.circle")
        .textSize(.filledQuantity)
        .foregroundStyle(Color.waiting)
        .accessibilityHidden(true)
      Text(problem.title)
        .textSize(.amount)
        .fontWeight(.semibold)
        .foregroundStyle(Color.mainText)
      Text(DataProblemWords.nothingDeleted)
        .textSize(.row)
        .foregroundStyle(Color.quietText)
      Button(action: tryAgain) {
        Text(DataProblemWords.tryAgain)
          .fontWeight(.semibold)
          .foregroundStyle(Color.chartBackground)
          .frame(maxWidth: .infinity, minHeight: Layout.mainButtonHeight)
          .background(Color.mainText, in: .rect(cornerRadius: Layout.corner))
      }
      .padding(.top, 8)
      Button(action: askToStartFresh) {
        Text(DataProblemWords.startFresh)
          .foregroundStyle(Color.quietText)
          .frame(maxWidth: .infinity, minHeight: Layout.controlHeight)
          .contentShape(.rect)
      }
    }
    .textSize(.row)
    .multilineTextAlignment(.center)
    .frame(maxWidth: .infinity)
    .padding(.top, 16)
    .onAppear {
      AccessibilityNotification.Announcement(
        "\(problem.title). \(DataProblemWords.nothingDeleted)"
      ).post()
    }
  }
}
