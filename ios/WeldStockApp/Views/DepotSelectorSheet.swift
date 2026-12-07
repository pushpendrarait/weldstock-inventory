import SwiftUI

struct DepotSelectorSheet: View {
    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var appStore: AppStore

    let isAdmin: Bool
    let onSelectDepot: (Depot) -> Void

    @State private var showCreateForm = false
    @State private var newName = ""
    @State private var newCode = ""
    @State private var newLocation = ""
    @State private var isCreating = false
    @State private var errorMessage: String?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Text("Stock quantities & transactions are tracked per depot")
                        .font(.system(size: 12))
                        .foregroundColor(.slate600)

                    ForEach(appStore.depots) { depot in
                        let isSelected = appStore.selectedDepot?.depotId == depot.depotId

                        Button {
                            onSelectDepot(depot)
                            dismiss()
                        } label: {
                            HStack(spacing: 10) {
                                VStack(alignment: .leading, spacing: 3) {
                                    HStack(spacing: 6) {
                                        Text(depot.name)
                                            .font(.system(size: 14, weight: .heavy))
                                            .foregroundColor(.slate900)
                                        if !depot.code.isEmpty {
                                            Text(depot.code)
                                                .font(.system(size: 10, weight: .bold))
                                                .foregroundColor(.slate600)
                                                .padding(.horizontal, 6)
                                                .padding(.vertical, 2)
                                                .background(Color.cardWhite)
                                                .overlay(
                                                    RoundedRectangle(cornerRadius: 6, style: .continuous)
                                                        .stroke(Color.cardBorder, lineWidth: 1)
                                                )
                                                .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                                        }
                                    }

                                    if !depot.location.isEmpty {
                                        Text(depot.location)
                                            .font(.system(size: 11))
                                            .foregroundColor(.slate600)
                                    }

                                    Text("\(depot.productCount) SKUs • \(formatQty(depot.totalStock)) units in stock")
                                        .font(.system(size: 11, weight: .semibold))
                                        .foregroundColor(isSelected ? .brandEmerald : .slate600)
                                }

                                Spacer()

                                if isSelected {
                                    Text("ACTIVE")
                                        .font(.system(size: 10, weight: .heavy))
                                        .foregroundColor(.cardWhite)
                                        .padding(.horizontal, 8)
                                        .padding(.vertical, 4)
                                        .background(Color.brandEmerald)
                                        .clipShape(Capsule())
                                }
                            }
                            .padding(12)
                            .background(isSelected ? Color.brandEmeraldLight : Color.surfaceMuted)
                            .overlay(
                                RoundedRectangle(cornerRadius: 14, style: .continuous)
                                    .stroke(isSelected ? Color.brandEmerald : Color.cardBorder, lineWidth: isSelected ? 1.5 : 1)
                            )
                            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }

                    if isAdmin {
                        if !showCreateForm {
                            Button {
                                showCreateForm = true
                                errorMessage = nil
                            } label: {
                                Text("+ Add New Depot (Admin)")
                                    .font(.system(size: 14, weight: .heavy))
                                    .foregroundColor(.brandEmerald)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 12)
                                    .background(Color.cardWhite)
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                                            .stroke(Color.brandEmerald, lineWidth: 1)
                                    )
                                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                            }
                            .buttonStyle(.plain)
                            .padding(.top, 4)
                        } else {
                            createDepotForm
                        }
                    } else {
                        Text("Tip: Login as Admin to add new depots or edit/delete products.")
                            .font(.system(size: 11))
                            .foregroundColor(.slate400)
                            .padding(.top, 4)
                    }
                }
                .padding(18)
            }
            .background(Color.cardWhite)
            .navigationTitle("Select Warehouse Depot")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
        }
    }

    private var createDepotForm: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Create New Depot")
                .font(.system(size: 13, weight: .heavy))
                .foregroundColor(.slate900)

            TextField("Depot Name * (e.g. Pune Chakan Depot)", text: $newName)
                .padding(10)
                .background(Color.cardWhite)
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .stroke(Color.cardBorder, lineWidth: 1)
                )
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                .onChange(of: newName) { _ in errorMessage = nil }

            HStack(spacing: 8) {
                TextField("Code (PUN-04)", text: $newCode)
                    .textInputAutocapitalization(.characters)
                    .padding(10)
                    .background(Color.cardWhite)
                    .overlay(
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .stroke(Color.cardBorder, lineWidth: 1)
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                TextField("Location / City", text: $newLocation)
                    .padding(10)
                    .background(Color.cardWhite)
                    .overlay(
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .stroke(Color.cardBorder, lineWidth: 1)
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            }

            if let errorMessage {
                ErrorBannerView(message: errorMessage)
            }

            HStack(spacing: 8) {
                Button {
                    showCreateForm = false
                    errorMessage = nil
                } label: {
                    Text("Cancel")
                        .font(.system(size: 13, weight: .bold))
                        .foregroundColor(.slate600)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                        .background(Color.cardWhite)
                        .overlay(
                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                .stroke(Color.cardBorder, lineWidth: 1)
                        )
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
                .buttonStyle(.plain)

                Button {
                    createDepot()
                } label: {
                    HStack(spacing: 6) {
                        if isCreating {
                            ProgressView().tint(.cardWhite)
                        }
                        Text("Create & Switch")
                            .font(.system(size: 13, weight: .bold))
                            .foregroundColor(.cardWhite)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background(Color.brandEmerald)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
                .buttonStyle(.plain)
                .disabled(isCreating)
            }
        }
        .padding(12)
        .background(Color.surfaceMuted)
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .stroke(Color.cardBorder, lineWidth: 1)
        )
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .padding(.top, 4)
    }

    private func createDepot() {
        let cleanName = newName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard cleanName.count >= 2 else {
            errorMessage = "Enter a valid depot name"
            return
        }
        isCreating = true
        errorMessage = nil
        Task {
            do {
                let created = try await appStore.createDepot(
                    name: cleanName,
                    code: newCode.trimmingCharacters(in: .whitespacesAndNewlines),
                    location: newLocation.trimmingCharacters(in: .whitespacesAndNewlines)
                )
                isCreating = false
                appStore.showToast("Created depot \(created.name)")
                dismiss()
            } catch {
                isCreating = false
                errorMessage = error.localizedDescription
            }
        }
    }
}
