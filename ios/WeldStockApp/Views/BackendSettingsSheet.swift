import SwiftUI

struct BackendSettingsSheet: View {
    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var appStore: AppStore

    @State private var inputUrl = ""
    @State private var isChecking = false
    @State private var statusBanner: String?

    var body: some View {
        let normalized = WeldApiClient.normalizeBaseUrl(inputUrl)
        let isFirebasePreset = normalized == WeldApiClient.firebaseSparkUrl
        let isRenderPreset = normalized == WeldApiClient.renderProdUrl
        let isSimulatorPreset = normalized == WeldApiClient.simulatorLocalUrl

        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Firebase Spark (Default) or Legacy Render Fallback")
                            .font(.system(size: 12))
                            .foregroundColor(.slate600)
                    }

                    // Live Health Status Card
                    let isConnected = appStore.isBackendConnected
                    let health = appStore.healthStatus
                    let dotColor: Color = isChecking ? .electricBlue : (isConnected ? .brandEmerald : .instamartOrange)

                    VStack(alignment: .leading, spacing: 8) {
                        HStack(spacing: 8) {
                            Circle()
                                .fill(dotColor)
                                .frame(width: 9, height: 9)
                            Text(healthHeadline(isChecking: isChecking, isConnected: isConnected, health: health))
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(isConnected ? .brandEmeraldDark : .instamartOrange)
                        }

                        Text("Service: \(health?.service ?? "firebase-weldstock-pushp") | DB: \(health?.database ?? "Pending")")
                            .font(.system(size: 11, design: .monospaced))
                            .foregroundColor(.slate600)

                        if let health {
                            HStack(spacing: 6) {
                                healthCountChip(label: "Depots", count: health.depotsCount)
                                healthCountChip(label: "Categories", count: health.categoriesCount)
                                healthCountChip(label: "Products", count: health.productsCount)
                                healthCountChip(label: "Txns", count: health.transactionsCount)
                            }
                            .padding(.top, 2)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(12)
                    .background(isConnected ? Color.brandEmeraldLight : Color.amberTint)
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .stroke(isConnected ? Color.brandEmeraldBorder : Color.amberBorder, lineWidth: 1)
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

                    Text("QUICK PRESETS")
                        .font(.system(size: 11, weight: .bold))
                        .foregroundColor(.slate600)

                    HStack(spacing: 8) {
                        presetButton(label: "Firebase Spark", selected: isFirebasePreset) {
                            inputUrl = WeldApiClient.firebaseSparkUrl
                            statusBanner = nil
                        }
                        presetButton(label: "Render Fallback", selected: isRenderPreset) {
                            inputUrl = WeldApiClient.renderProdUrl
                            statusBanner = nil
                        }
                        presetButton(label: "Simulator", selected: isSimulatorPreset) {
                            inputUrl = WeldApiClient.simulatorLocalUrl
                            statusBanner = nil
                        }
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        Text("Cloud Mode / Base URL")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundColor(.slate600)
                        TextField(WeldApiClient.firebaseSparkUrl, text: $inputUrl)
                            .keyboardType(.URL)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled(true)
                            .padding(12)
                            .background(Color.surfaceMuted)
                            .overlay(
                                RoundedRectangle(cornerRadius: 12, style: .continuous)
                                    .stroke(Color.cardBorder, lineWidth: 1)
                            )
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .onChange(of: inputUrl) { _ in statusBanner = nil }
                    }

                    if let statusBanner {
                        Text(statusBanner)
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(appStore.isBackendConnected ? .brandEmeraldDark : .instamartOrange)
                    }

                    HStack(spacing: 10) {
                        Button {
                            dismiss()
                        } label: {
                            Text("Close")
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(.slate600)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 12)
                                .background(Color.cardWhite)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                                        .stroke(Color.cardBorder, lineWidth: 1)
                                )
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                        .buttonStyle(.plain)

                        Button {
                            pingAndSave()
                        } label: {
                            HStack(spacing: 6) {
                                if isChecking {
                                    ProgressView().tint(.cardWhite)
                                }
                                Text(isChecking ? "Pinging..." : "Ping & Save")
                                    .font(.system(size: 14, weight: .bold))
                                    .foregroundColor(.cardWhite)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                            .background(Color.brandEmerald)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .disabled(isChecking)
                    }
                }
                .padding(20)
            }
            .background(Color.cardWhite)
            .navigationTitle("Backend Server Settings")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
        }
        .task {
            inputUrl = appStore.backendUrl
            isChecking = true
            await appStore.checkHealth()
            isChecking = false
        }
    }

    private func healthHeadline(isChecking: Bool, isConnected: Bool, health: HealthStatus?) -> String {
        if isChecking { return "Checking Cloud health..." }
        if isConnected { return "Cloud Online • \(health?.latencyMs ?? 0)ms" }
        return "Cloud Unreachable / Retrying"
    }

    @ViewBuilder
    private func healthCountChip(label: String, count: Int) -> some View {
        VStack(spacing: 2) {
            Text("\(count)")
                .font(.system(size: 13, weight: .heavy))
                .foregroundColor(.slate900)
            Text(label)
                .font(.system(size: 9, weight: .semibold))
                .foregroundColor(.slate600)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 6)
        .background(Color.cardWhite.opacity(0.85))
        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
    }

    @ViewBuilder
    private func presetButton(label: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(label)
                .font(.system(size: 12, weight: .bold))
                .foregroundColor(selected ? .brandEmeraldDark : .slate600)
                .lineLimit(1)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 10)
                .padding(.horizontal, 8)
                .background(selected ? Color.brandEmeraldLight : Color.surfaceMuted)
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .stroke(selected ? Color.brandEmerald : Color.cardBorder, lineWidth: 1)
                )
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    private func pingAndSave() {
        let clean = WeldApiClient.normalizeBaseUrl(inputUrl)
        let lower = clean.lowercased()
        guard !clean.isEmpty,
              lower.hasPrefix("firebase://") || lower.hasPrefix("http://") || lower.hasPrefix("https://") else {
            statusBanner = "Enter firebase://weldstock-pushp or a valid http(s):// URL"
            return
        }
        inputUrl = clean
        isChecking = true
        statusBanner = lower.hasPrefix("firebase://")
            ? "Pinging Cloud Firestore (\(clean))..."
            : "Pinging \(clean)/api/v1/health..."
        Task {
            let res = await appStore.updateBackendUrl(clean)
            isChecking = false
            if let res, res.isOnline {
                statusBanner = "Connected (\(res.database)) in \(res.latencyMs)ms"
            } else {
                statusBanner = "Saved endpoint, but health check did not respond yet."
            }
        }
    }
}
