import SwiftUI

struct TransactionReceiptSheet: View {
    @Environment(\.dismiss) private var dismiss

    let receipt: TransactionRecord
    let onViewLedger: () -> Void

    var body: some View {
        let accent: Color = receipt.txnType == .add ? .brandEmerald : .sellCrimson

        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    HStack(spacing: 12) {
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .fill(Color.brandEmeraldLight)
                            .frame(width: 44, height: 44)
                            .overlay(
                                Image(systemName: "checkmark.circle.fill")
                                    .font(.system(size: 22, weight: .bold))
                                    .foregroundColor(.brandEmerald)
                            )

                        VStack(alignment: .leading, spacing: 2) {
                            Text("Inventory Updated")
                                .font(.system(size: 18, weight: .heavy))
                                .foregroundColor(.slate900)
                            Text("\(receipt.txnCode) • \(receipt.txnType.shortLabel)")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(accent)
                        }
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        Text("Bill No: \(receipt.billNumber)")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(.slate900)
                        Text("Challan No: \(receipt.challanNumber)")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(.slate900)
                        if let depotName = receipt.depotName, !depotName.isEmpty {
                            Text("Depot: \(depotName)")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(.instamartOrange)
                        }
                        if let comment = receipt.comment, !comment.isEmpty {
                            Text("Comment: \(comment)")
                                .font(.system(size: 12))
                                .foregroundColor(.slate600)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(12)
                    .background(Color.surfaceMuted)
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .stroke(Color.cardBorder, lineWidth: 1)
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                    Divider().overlay(Color.cardBorder)

                    Text("STOCK MOVEMENTS")
                        .font(.system(size: 11, weight: .bold))
                        .foregroundColor(.slate600)

                    ForEach(receipt.items) { item in
                        HStack {
                            Text("• \(item.productName): \(receipt.txnType.symbol)\(formatQty(item.quantity)) \(item.unit)")
                                .font(.system(size: 13, weight: .medium))
                                .foregroundColor(.slate900)
                            Spacer()
                            Text("\(formatQty(item.stockBefore)) → \(formatQty(item.stockAfter))")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(accent)
                        }
                        .padding(.vertical, 2)
                    }

                    HStack(spacing: 10) {
                        Button {
                            dismiss()
                        } label: {
                            Text("Done")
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
                            dismiss()
                            onViewLedger()
                        } label: {
                            Text("View Ledger")
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(.cardWhite)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 12)
                                .background(Color.brandEmerald)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.top, 8)
                }
                .padding(20)
            }
            .background(Color.cardWhite)
            .navigationTitle("Transaction Receipt")
            .navigationBarTitleDisplayMode(.inline)
        }
        .presentationDetents([.medium, .large])
    }
}
