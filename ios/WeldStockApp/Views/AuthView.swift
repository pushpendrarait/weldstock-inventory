import SwiftUI

struct AuthView: View {
    @EnvironmentObject private var appStore: AppStore
    let onOpenServerSettings: () -> Void

    @State private var selectedTab = 0 // 0: Sign In, 1: Create Account
    @State private var isSubmitting = false
    @State private var showPassword = false

    // Sign In
    @State private var loginUsername = ""
    @State private var loginPassword = ""
    @State private var authError: String?

    // Create Account
    @State private var regFullName = ""
    @State private var regBusinessName = ""
    @State private var regUsername = ""
    @State private var regPassword = ""

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                // Top Header with Server Status & Settings Gear
                HStack {
                    Button(action: onOpenServerSettings) {
                        HStack(spacing: 6) {
                            Circle()
                                .fill(appStore.isBackendConnected ? Color.brandEmerald : Color.instamartAmber)
                                .frame(width: 8, height: 8)
                            Text(appStore.isBackendConnected ? "Cloud API Online" : "Warming / Tap to Check")
                                .font(.system(size: 11, weight: .semibold))
                                .foregroundColor(.slate600)
                        }
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(Color.cardWhite)
                        .overlay(
                            Capsule().stroke(Color.cardBorder, lineWidth: 1)
                        )
                        .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)

                    Spacer()

                    Button(action: onOpenServerSettings) {
                        Image(systemName: "gearshape.fill")
                            .font(.system(size: 17, weight: .semibold))
                            .foregroundColor(.slate900)
                            .frame(width: 40, height: 40)
                            .background(Color.cardWhite)
                            .overlay(
                                Circle().stroke(Color.cardBorder, lineWidth: 1)
                            )
                            .clipShape(Circle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Backend Server Settings")
                }

                // Brand Hero Banner
                VStack(alignment: .leading, spacing: 6) {
                    Text("WELDING CONSUMABLES DEPOT")
                        .font(.system(size: 10, weight: .heavy))
                        .foregroundColor(.slate900)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(Color.instamartAmber)
                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))

                    Text("WeldStock Inventory")
                        .font(.system(size: 25, weight: .heavy))
                        .foregroundColor(.cardWhite)

                    Text("Category-first electrode, filler wire & safety gear stock control with Bill & Challan ledger.")
                        .font(.system(size: 13))
                        .foregroundColor(Color.white.opacity(0.92))
                        .fixedSize(horizontal: false, vertical: true)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(20)
                .background(Color.brandEmerald)
                .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))

                // Main Auth Card
                VStack(alignment: .leading, spacing: 14) {
                    // Segmented Login / Sign Up Switch
                    HStack(spacing: 4) {
                        authTabButton(title: "Sign In", index: 0)
                        authTabButton(title: "Create Account", index: 1)
                    }
                    .padding(4)
                    .background(Color.marketBg)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                    if selectedTab == 0 {
                        signInForm
                    } else {
                        registerForm
                    }
                }
                .padding(18)
                .background(Color.cardWhite)
                .overlay(
                    RoundedRectangle(cornerRadius: 20, style: .continuous)
                        .stroke(Color.cardBorder, lineWidth: 1)
                )
                .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))

                Text("API Endpoint: \(appStore.backendUrl)")
                    .font(.system(size: 11))
                    .foregroundColor(.slate400)
                    .padding(.horizontal, 4)
            }
            .padding(20)
        }
        .background(Color.marketBg.ignoresSafeArea())
    }

    @ViewBuilder
    private func authTabButton(title: String, index: Int) -> some View {
        let active = selectedTab == index
        Button {
            selectedTab = index
            authError = nil
        } label: {
            Text(title)
                .font(.system(size: 13, weight: .bold))
                .foregroundColor(active ? .cardWhite : .slate600)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 10)
                .background(active ? Color.brandEmerald : Color.marketBg)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    private var signInForm: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 6) {
                Text("Username")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(.slate600)
                TextField("e.g., operator1", text: $loginUsername)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled(true)
                    .padding(12)
                    .background(Color.surfaceMuted)
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .stroke(Color.cardBorder, lineWidth: 1)
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .onChange(of: loginUsername) { _ in authError = nil }
            }

            passwordField(label: "Password", text: $loginPassword)

            if let authError {
                ErrorBannerView(message: authError)
            }

            Button {
                submitLogin()
            } label: {
                HStack(spacing: 8) {
                    if isSubmitting {
                        ProgressView().tint(.cardWhite)
                    }
                    Text(isSubmitting ? "Signing In..." : "Sign In")
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(.cardWhite)
                }
                .frame(maxWidth: .infinity)
                .frame(height: 50)
                .background(Color.brandEmerald)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(isSubmitting)

            // Quick Fill Demo Operator & Admin Credentials
            VStack(alignment: .leading, spacing: 8) {
                Text("QUICK TEST CREDENTIALS")
                    .font(.system(size: 10, weight: .heavy))
                    .foregroundColor(.slate600)

                HStack(spacing: 8) {
                    Button {
                        loginUsername = "operator1"
                        loginPassword = "WeldStock@2026"
                        authError = nil
                    } label: {
                        Text("Fill Operator (operator1)")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundColor(.brandEmeraldDark)
                            .frame(maxWidth: .infinity)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 9)
                            .background(Color.brandEmeraldLight)
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .stroke(Color.brandEmeraldBorder, lineWidth: 1)
                            )
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                    .buttonStyle(.plain)

                    Button {
                        loginUsername = "admin"
                        loginPassword = "WeldAdmin@2026"
                        authError = nil
                    } label: {
                        Text("Admin (admin)")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundColor(.instamartOrange)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 9)
                            .background(Color.amberTint)
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .stroke(Color.amberBorder, lineWidth: 1)
                            )
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }

                Text("Demo operator: operator1 / WeldStock@2026 • Admin: admin / WeldAdmin@2026")
                    .font(.system(size: 11))
                    .foregroundColor(.slate400)
            }
            .padding(12)
            .background(Color.surfaceMuted)
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .stroke(Color.cardBorder, lineWidth: 1)
            )
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
    }

    private var registerForm: some View {
        VStack(alignment: .leading, spacing: 12) {
            labeledInput(label: "Full Name *", placeholder: "e.g., Ramesh Kumar", text: $regFullName, autocap: .words, disableAutocorrection: false)
            labeledInput(label: "Business / Depot Name (Optional)", placeholder: "e.g., Bharat Welding Hardware", text: $regBusinessName, autocap: .words, disableAutocorrection: false)
            labeledInput(label: "Username *", placeholder: "e.g., welder_amit", text: $regUsername, autocap: .never, disableAutocorrection: true)
            passwordField(label: "Password (min 6 chars) *", text: $regPassword)

            if let authError {
                ErrorBannerView(message: authError)
            }

            Button {
                submitRegister()
            } label: {
                HStack(spacing: 8) {
                    if isSubmitting {
                        ProgressView().tint(.cardWhite)
                    }
                    Text(isSubmitting ? "Creating Account..." : "Create Account & Enter")
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(.cardWhite)
                }
                .frame(maxWidth: .infinity)
                .frame(height: 50)
                .background(Color.brandEmerald)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(isSubmitting)
        }
    }

    @ViewBuilder
    private func labeledInput(
        label: String,
        placeholder: String,
        text: Binding<String>,
        autocap: TextInputAutocapitalization,
        disableAutocorrection: Bool
    ) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.system(size: 12, weight: .bold))
                .foregroundColor(.slate600)
            TextField(placeholder, text: text)
                .textInputAutocapitalization(autocap)
                .autocorrectionDisabled(disableAutocorrection)
                .padding(12)
                .background(Color.surfaceMuted)
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .stroke(Color.cardBorder, lineWidth: 1)
                )
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .onChange(of: text.wrappedValue) { _ in authError = nil }
        }
    }

    @ViewBuilder
    private func passwordField(label: String, text: Binding<String>) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.system(size: 12, weight: .bold))
                .foregroundColor(.slate600)

            HStack {
                if showPassword {
                    TextField("Enter password", text: text)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled(true)
                } else {
                    SecureField("Enter password", text: text)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled(true)
                }

                Button {
                    showPassword.toggle()
                } label: {
                    Text(showPassword ? "Hide" : "Show")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(.brandEmerald)
                }
                .buttonStyle(.plain)
            }
            .padding(12)
            .background(Color.surfaceMuted)
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .stroke(Color.cardBorder, lineWidth: 1)
            )
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            .onChange(of: text.wrappedValue) { _ in authError = nil }
        }
    }

    private func submitLogin() {
        let user = loginUsername.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !user.isEmpty, !loginPassword.isEmpty else {
            authError = "Please enter username and password"
            return
        }
        isSubmitting = true
        authError = nil
        Task {
            do {
                _ = try await appStore.login(username: user, password: loginPassword)
            } catch {
                authError = error.localizedDescription
            }
            isSubmitting = false
        }
    }

    private func submitRegister() {
        let cleanName = regFullName.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanUser = regUsername.trimmingCharacters(in: .whitespacesAndNewlines)
        let usernameAllowed = cleanUser.range(of: "^[a-zA-Z0-9._-]+$", options: .regularExpression) != nil

        if cleanName.count < 2 {
            authError = "Full Name must be at least 2 characters"
            return
        }
        if cleanUser.count < 3 {
            authError = "Username must be at least 3 characters"
            return
        }
        if !usernameAllowed {
            authError = "Username may only contain letters, numbers, dots, underscores, or hyphens"
            return
        }
        if regPassword.count < 6 {
            authError = "Password must be at least 6 characters"
            return
        }

        isSubmitting = true
        authError = nil
        Task {
            do {
                _ = try await appStore.register(
                    fullName: cleanName,
                    businessName: regBusinessName,
                    username: cleanUser,
                    password: regPassword
                )
            } catch {
                authError = error.localizedDescription
            }
            isSubmitting = false
        }
    }
}
