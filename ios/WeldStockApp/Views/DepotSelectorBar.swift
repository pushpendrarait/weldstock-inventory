import SwiftUI

struct DepotSelectorBar: View {
    let selectedDepot: Depot?
    let depotCount: Int
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            VStack(spacing: 0) {
                HStack(spacing: 10) {
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .fill(Color.amberTint)
                        .frame(width: 34, height: 34)
                        .overlay(
                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                .stroke(Color.amberBorder, lineWidth: 1)
                        )
                        .overlay(
                            Image(systemName: "building.2.fill")
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundColor(.instamartOrange)
                        )

                    VStack(alignment: .leading, spacing: 1) {
                        HStack(spacing: 6) {
                            Text("ACTIVE DEPOT")
                                .font(.system(size: 10, weight: .heavy))
                                .foregroundColor(.instamartOrange)
                            if let code = selectedDepot?.code, !code.isEmpty {
                                Text("• \(code)")
                                    .font(.system(size: 10, weight: .bold))
                                    .foregroundColor(.slate600)
                            }
                        }

                        Text(selectedDepot?.name ?? "Select Warehouse Depot")
                            .font(.system(size: 14, weight: .heavy))
                            .foregroundColor(.slate900)
                            .lineLimit(1)

                        if let depot = selectedDepot {
                            Text("\(depot.productCount) SKUs • \(formatQty(depot.totalStock)) units in depot")
                                .font(.system(size: 11))
                                .foregroundColor(.slate600)
                                .lineLimit(1)
                        }
                    }

                    Spacer(minLength: 6)

                    Text(depotCount > 1 ? "Switch (\(depotCount)) ▾" : "Depots ▾")
                        .font(.system(size: 11, weight: .heavy))
                        .foregroundColor(.brandEmerald)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(Color.brandEmeraldLight)
                        .overlay(
                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                .stroke(Color.brandEmeraldBorder, lineWidth: 1)
                        )
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .background(Color.cardWhite)

                Divider().overlay(Color.cardBorder)
            }
        }
        .buttonStyle(.plain)
    }
}
