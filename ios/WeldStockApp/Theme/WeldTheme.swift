import SwiftUI

extension Color {
    // Bright BigBasket & Swiggy Instamart Commerce Palette
    static let marketBg = Color(hex: "#F4F6F9")
    static let cardWhite = Color(hex: "#FFFFFF")
    static let cardBorder = Color(hex: "#E2E8F0")
    static let surfaceMuted = Color(hex: "#F8FAFC")

    // Brand Emerald (Stock-In / Primary CTA)
    static let brandEmerald = Color(hex: "#0C831F")
    static let brandEmeraldDark = Color(hex: "#096818")
    static let brandEmeraldLight = Color(hex: "#ECFDF5")
    static let brandEmeraldBorder = Color(hex: "#A7F3D0")

    // Industrial Amber / Swiggy Instamart Orange Accent
    static let instamartAmber = Color(hex: "#F59E0B")
    static let instamartOrange = Color(hex: "#EA580C")
    static let amberTint = Color(hex: "#FFFBEB")
    static let amberBorder = Color(hex: "#FDE68A")

    // Stock-Out / Sell Crimson
    static let sellCrimson = Color(hex: "#DC2626")
    static let sellCrimsonLight = Color(hex: "#FEF2F2")
    static let sellCrimsonBorder = Color(hex: "#FECACA")

    // Electric Info Accent
    static let electricBlue = Color(hex: "#1D4ED8")
    static let electricBlueTint = Color(hex: "#EFF6FF")

    // Deep Slate Typography
    static let slate900 = Color(hex: "#0F172A")
    static let slate600 = Color(hex: "#475569")
    static let slate400 = Color(hex: "#94A3B8")

    init(hex: String, fallback: Color = Color(red: 12.0 / 255.0, green: 131.0 / 255.0, blue: 31.0 / 255.0)) {
        let cleaned = hex.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "#", with: "")
        guard let value = UInt64(cleaned, radix: 16) else {
            self = fallback
            return
        }

        switch cleaned.count {
        case 6:
            let r = Double((value >> 16) & 0xFF) / 255.0
            let g = Double((value >> 8) & 0xFF) / 255.0
            let b = Double(value & 0xFF) / 255.0
            self.init(red: r, green: g, blue: b)
        case 8:
            let a = Double((value >> 24) & 0xFF) / 255.0
            let r = Double((value >> 16) & 0xFF) / 255.0
            let g = Double((value >> 8) & 0xFF) / 255.0
            let b = Double(value & 0xFF) / 255.0
            self.init(red: r, green: g, blue: b, opacity: a)
        default:
            self = fallback
        }
    }
}

enum CategoryIconHelper {
    static func sfSymbolName(for iconKey: String) -> String {
        let key = iconKey.lowercased()
        if key.contains("wire") {
            return "record.circle"
        }
        if key.contains("disc") || key.contains("grinding") || key.contains("cutting") {
            return "gearshape.fill"
        }
        if key.contains("shield") || key.contains("safety") || key.contains("helmet") {
            return "shield.lefthalf.filled"
        }
        if key.contains("cable") || key.contains("holder") || key.contains("spare") {
            return "wrench.and.screwdriver.fill"
        }
        if key.contains("gauge") || key.contains("gas") || key.contains("torch") {
            return "speedometer"
        }
        return "flame.fill"
    }
}

enum WeldTimestampFormatter {
    private static let formatter: DateFormatter = {
        let fmt = DateFormatter()
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.dateFormat = "dd MMM, hh:mm a"
        return fmt
    }()

    static func format(epochMs: Int64) -> String {
        guard epochMs > 0 else { return "Just now" }
        let date = Date(timeIntervalSince1970: TimeInterval(epochMs) / 1000.0)
        return formatter.string(from: date)
    }
}
