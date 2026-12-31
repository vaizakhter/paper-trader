import SwiftUI

/// Every colour of the app, from "App colours and text sizes". Each follows light and dark by itself.
extension Color {
  static let chartBackground = Color(dark: 0x0B0C0E, light: 0xF2F3F5)
  static let sheet = Color(dark: 0x141619, light: 0xFFFFFF)
  static let field = Color(dark: 0x1E2126, light: 0xF3F4F6)
  static let line = Color(dark: 0x2B2F36, light: 0xE1E4E8)
  static let mainText = Color(dark: 0xF7F8F8, light: 0x14161A)
  static let quietText = Color(dark: 0xA4AAB3, light: 0x5B626C)
  static let buy = Color(dark: 0x2BD9A0, light: 0x0B7A58)
  static let onBuy = Color(dark: 0x04231A, light: 0xFFFFFF)
  static let sell = Color(dark: 0xFF7A6B, light: 0xC4362C)
  static let onSell = Color(dark: 0x2B0603, light: 0xFFFFFF)
  static let waiting = Color(dark: 0xFFC457, light: 0x8A5A00)
  static let error = Color(dark: 0xFF8F82, light: 0xB72E25)

  private init(dark: UInt32, light: UInt32) {
    self.init(
      uiColor: UIColor { traits in
        let hex = traits.userInterfaceStyle == .dark ? dark : light
        return UIColor(
          red: CGFloat(hex >> 16) / 255, green: CGFloat(hex >> 8 & 0xFF) / 255,
          blue: CGFloat(hex & 0xFF) / 255, alpha: 1)
      })
  }
}
