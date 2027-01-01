import SwiftUI

extension View {
  func pulsing() -> some View {
    modifier(Pulse())
  }
}

private struct Pulse: ViewModifier {
  @Environment(\.accessibilityReduceMotion) private var reduceMotion
  @State private var isFull = false

  func body(content: Content) -> some View {
    content
      .opacity(isFull || reduceMotion ? 1 : 0.4)
      .onAppear {
        withAnimation(.easeInOut(duration: 0.8).repeatForever()) { isFull = true }
      }
  }
}
