import SwiftUI

struct LedgerView: View {
    @EnvironmentObject private var appStore: AppStore

    @Binding var selectedDepotFilterId: String?

    @State private var searchQuery = ""
    @State private var typeFilter: CartMode?

    private var filteredTransactions: [TransactionRecord] {
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        return appStore.transactions.filter { txn in
            let matchesType = typeFilter == nil || txn.txnType == typeFilter
            let matchesDepot = selectedDepotFilterId == nil || txn.depotId == selectedDepotFilterId
            let matchesQuery = q.isEmpty ||
                txn.billNumber.localizedCaseInsensitiveContains(q) ||
                txn.challanNumber.localizedCaseInsensitiveContains(q) ||
                txn.txnCode.localizedCaseInsensitiveContains(q) ||
                (txn.depotName?.localizedCaseInsensitiveContains(q) ?? false) ||
                (txn.comment?.localizedCaseInsensitiveContains(q) ?? false) ||
                txn.items.contains(where: { $0.productName.localizedCaseInsensitiveContains(q) })
            return matchesType && matchesDepot && matchesQuery
        }
    }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Inventory Ledger")
                            .font(.system(size: 18, weight: .heavy))
                            .foregroundColor(.slate900)
                        Text("Committed Bill & Challan stock movements")
                            .font(.system(size: 12))
                            .foregroundColor(.slate600)
                    }

                    Spacer()

                    Button {
                        Task {
                            await appStore.refreshLedger(
                                typeFilter: typeFilter,
                                query: searchQuery,
                                depotId: selectedDepotFilterId
                            )
                        }
                    } label: {
                        Text(appStore.isLedgerLoading ? "Syncing..." : "Refresh")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundColor(.brandEmerald)
                    }
                    .buttonStyle(.plain)
                }

                // Search Bar
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundColor(.slate600)
                    TextField("Search Bill No., Challan No., product, depot...", text: $searchQuery)
                        .font(.system(size: 13))
                        .autocorrectionDisabled(true)
                    if !searchQuery.isEmpty {
                        Button("Clear") { searchQuery = "" }
                            .font(.system(size: 12, weight: .bold))
                            .foregroundColor(.brandEmerald)
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .background(Color.cardWhite)
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .stroke(Color.cardBorder, lineWidth: 1)
                )
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                // Type Filter Chips
                HStack(spacing: 8) {
                    filterChip(label: "All", selected: typeFilter == nil) { typeFilter = nil }
                    filterChip(label: "+ Added", selected: typeFilter == .add) { typeFilter = .add }
                    filterChip(label: "- Sold", selected: typeFilter == .sell) { typeFilter = .sell }
                }

                // Depot Filter Chips
                if !appStore.depots.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            filterChip(label: "All Depots", selected: selectedDepotFilterId == nil) {
                                selectedDepotFilterId = nil
                                Task { await appStore.refreshLedger(depotId: nil) }
                            }
                            ForEach(appStore.depots) { depot in
                                filterChip(
                                    label: depot.name,
                                    selected: selectedDepotFilterId == depot.depotId
                                ) {
                                    selectedDepotFilterId = depot.depotId
                                    Task { await appStore.refreshLedger(depotId: depot.depotId) }
                                }
                            }
                        }
                    }
                }

                if appStore.isLedgerLoading && appStore.transactions.isEmpty {
                    HStack {
                        Spacer()
                        ProgressView().tint(.brandEmerald).padding(32)
                        Spacer()
                    }
                } else if filteredTransactions.isEmpty {
                    VStack(spacing: 6) {
                        Text("No Transactions Found")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundColor(.slate900)
                        Text("Completed ADD (+) and SELL (-) checkouts will appear here.")
                            .font(.system(size: 12))
                            .foregroundColor(.slate600)
                            .multilineTextAlignment(.center)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(20)
                    .background(Color.cardWhite)
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .stroke(Color.cardBorder, lineWidth: 1)
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                } else {
                    ForEach(filteredTransactions) { txn in
                        transactionCard(txn)
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 14)
            .padding(.bottom, 24)
        }
        .background(Color.marketBg)
        .refreshable {
            await appStore.refreshLedger(
                typeFilter: typeFilter,
                query: searchQuery,
                depotId: selectedDepotFilterId
            )
        }
    }

    @ViewBuilder
    private func filterChip(label: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(label)
                .font(.system(size: 12, weight: .bold))
                .foregroundColor(selected ? .cardWhite : .slate600)
                .padding(.horizontal, 14)
                .padding(.vertical, 7)
                .background(selected ? Color.brandEmerald : Color.cardWhite)
                .overlay(
                    Capsule().stroke(selected ? Color.brandEmerald : Color.cardBorder, lineWidth: 1)
                )
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder
    private func transactionCard(_ txn: TransactionRecord) -> some View {
        let isAdd = txn.txnType == .add
        let badgeColor: Color = isAdd ? .brandEmerald : .sellCrimson
        let badgeBg: Color = isAdd ? .brandEmeraldLight : .sellCrimsonLight
        let badgeBorder: Color = isAdd ? .brandEmeraldBorder : .sellCrimsonBorder

        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(txn.txnCode.isEmpty ? txn.txnId : txn.txnCode)
                        .font(.system(size: 14, weight: .heavy))
                        .foregroundColor(.slate900)
                    Text("\(WeldTimestampFormatter.format(epochMs: txn.createdAt)) • by \(txn.createdByUsername)")
                        .font(.system(size: 11))
                        .foregroundColor(.slate400)
                    if let depotName = txn.depotName, !depotName.isEmpty {
                        Text("Depot: \(depotName)")
                            .font(.system(size: 11, weight: .bold))
                            .foregroundColor(.instamartOrange)
                    }
                }

                Spacer()

                Text("\(txn.txnType.shortLabel) (\(formatQty(txn.totalUnits)))")
                    .font(.system(size: 11, weight: .heavy))
                    .foregroundColor(badgeColor)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(badgeBg)
                    .overlay(
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .stroke(badgeBorder, lineWidth: 1)
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
            }

            HStack(spacing: 10) {
                Text("Bill: \(txn.billNumber)")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(.slate900)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Text("Challan: \(txn.challanNumber)")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(.slate900)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 7)
            .background(Color.surfaceMuted)
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

            if let comment = txn.comment, !comment.isEmpty {
                Text("Note: \(comment)")
                    .font(.system(size: 12))
                    .foregroundColor(.slate600)
            }

            if !txn.items.isEmpty {
                Divider().overlay(Color.cardBorder)
                ForEach(txn.items) { line in
                    HStack {
                        Text("\(line.productName) (\(txn.txnType.symbol)\(formatQty(line.quantity)) \(line.unit))")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundColor(.slate900)
                        Spacer()
                        Text("\(formatQty(line.stockBefore)) → \(formatQty(line.stockAfter))")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundColor(badgeColor)
                    }
                }
            }
        }
        .padding(14)
        .background(Color.cardWhite)
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .stroke(Color.cardBorder, lineWidth: 1)
        )
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
    }
}
