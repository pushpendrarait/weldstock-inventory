import SwiftUI

struct CartCheckoutView: View {
    @EnvironmentObject private var appStore: AppStore

    let onBrowseCategories: () -> Void
    let onQuantityBadgeTap: (CartItem) -> Void
    let onTransactionSuccess: (TransactionRecord) -> Void

    @State private var billNumber = ""
    @State private var challanNumber = ""
    @State private var comment = ""
    @State private var isSubmitting = false
    @State private var checkoutError: String?
    @State private var insufficientStockAlertMessage: String?

    var body: some View {
        let cartState = appStore.cartState

        if cartState.isEmpty || cartState.mode == nil {
            emptyCartState
        } else if let activeMode = cartState.mode {
            checkoutList(cartState: cartState, activeMode: activeMode)
        }
    }

    private var emptyCartState: some View {
        VStack(spacing: 14) {
            Spacer()
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .fill(Color.brandEmeraldLight)
                .frame(width: 72, height: 72)
                .overlay(
                    Image(systemName: "cart.fill")
                        .font(.system(size: 32, weight: .semibold))
                        .foregroundColor(.brandEmerald)
                )

            Text("Your Inventory Cart is Empty")
                .font(.system(size: 18, weight: .heavy))
                .foregroundColor(.slate900)

            Text("Pick a category and tap + ADD or - SELL on any welding consumable.")
                .font(.system(size: 13))
                .foregroundColor(.slate600)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 28)

            Button(action: onBrowseCategories) {
                Text("Browse Categories")
                    .font(.system(size: 14, weight: .bold))
                    .foregroundColor(.cardWhite)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 12)
                    .background(Color.brandEmerald)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
            .buttonStyle(.plain)
            .padding(.top, 4)

            Spacer()
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color.marketBg)
    }

    @ViewBuilder
    private func checkoutList(cartState: CartState, activeMode: CartMode) -> some View {
        let modeColor: Color = activeMode == .add ? .brandEmerald : .sellCrimson
        let stockViolations = activeMode == .sell
            ? cartState.itemList.filter { $0.quantity > $0.product.stockQuantity + 1e-6 }
            : []

        ScrollView {
            LazyVStack(spacing: 12) {
                // Header + Uniform Cart-Level Mode Toggle
                VStack(alignment: .leading, spacing: 12) {
                    HStack(alignment: .top) {
                        VStack(alignment: .leading, spacing: 3) {
                            Text("Single-Mode Inventory Cart")
                                .font(.system(size: 16, weight: .heavy))
                                .foregroundColor(.slate900)
                            Text("\(cartState.distinctItemCount) product(s) • \(formatQty(cartState.totalUnits)) total units")
                                .font(.system(size: 12))
                                .foregroundColor(.slate600)
                            if let depotName = appStore.selectedDepot?.name, !depotName.isEmpty {
                                Text("Target Depot: \(depotName)")
                                    .font(.system(size: 11, weight: .bold))
                                    .foregroundColor(.instamartOrange)
                            }
                        }

                        Spacer()

                        Button("Clear All") {
                            appStore.clearCart()
                            checkoutError = nil
                        }
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(.sellCrimson)
                    }

                    // Uniform Mode Switcher
                    HStack(spacing: 6) {
                        let isAdd = activeMode == .add
                        Button {
                            appStore.switchCartModeUniformly(.add)
                            checkoutError = nil
                        } label: {
                            Text(CartMode.add.fullLabel)
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(isAdd ? .cardWhite : .slate600)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 10)
                                .background(isAdd ? Color.brandEmerald : Color.marketBg)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                        .buttonStyle(.plain)

                        let isSell = activeMode == .sell
                        Button {
                            appStore.switchCartModeUniformly(.sell)
                            checkoutError = nil
                        } label: {
                            Text(CartMode.sell.fullLabel)
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(isSell ? .cardWhite : .slate600)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 10)
                                .background(isSell ? Color.sellCrimson : Color.marketBg)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(4)
                    .background(Color.marketBg)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                .padding(14)
                .background(Color.cardWhite)
                .overlay(
                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .stroke(Color.cardBorder, lineWidth: 1)
                )
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))

                if let first = stockViolations.first {
                    ErrorBannerView(
                        message: "Stock Alert: \"\(first.product.name)\" requests \(formatQty(first.quantity)) \(first.product.unit), but only \(formatQty(first.product.stockQuantity)) available. Reduce quantity before checkout."
                    )
                }

                // Cart Line Items
                ForEach(cartState.itemList) { item in
                    let exceeds = activeMode == .sell && item.quantity > item.product.stockQuantity + 1e-6
                    let projected = activeMode == .add
                        ? roundQty(item.product.stockQuantity + item.quantity)
                        : roundQty(max(0.0, item.product.stockQuantity - item.quantity))

                    VStack(alignment: .leading, spacing: 10) {
                        HStack(alignment: .top) {
                            VStack(alignment: .leading, spacing: 3) {
                                Text(item.product.name)
                                    .font(.system(size: 15, weight: .bold))
                                    .foregroundColor(.slate900)
                                Text("Stock: \(formatQty(item.product.stockQuantity)) → \(formatQty(projected)) \(item.product.unit)")
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundColor(exceeds ? .sellCrimson : .brandEmeraldDark)
                            }
                            Spacer()
                            Button {
                                appStore.removeCartItem(productId: item.product.productId)
                            } label: {
                                Image(systemName: "trash.fill")
                                    .font(.system(size: 15))
                                    .foregroundColor(.slate400)
                                    .padding(6)
                            }
                            .buttonStyle(.plain)
                        }

                        HStack {
                            Text("Tap qty to type exact number")
                                .font(.system(size: 11))
                                .foregroundColor(.slate400)

                            Spacer()

                            HStack(spacing: 0) {
                                Button {
                                    appStore.updateCartItemQuantity(
                                        productId: item.product.productId,
                                        newQuantity: roundQty(item.quantity - 1.0)
                                    )
                                } label: {
                                    Text("−")
                                        .font(.system(size: 16, weight: .heavy))
                                        .foregroundColor(modeColor)
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 6)
                                }
                                .buttonStyle(.plain)

                                Button {
                                    onQuantityBadgeTap(item)
                                } label: {
                                    Text("\(activeMode.symbol)\(formatQty(item.quantity)) \(item.product.unit)")
                                        .font(.system(size: 13, weight: .bold))
                                        .foregroundColor(.slate900)
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 6)
                                }
                                .buttonStyle(.plain)

                                Button {
                                    appStore.updateCartItemQuantity(
                                        productId: item.product.productId,
                                        newQuantity: roundQty(item.quantity + 1.0)
                                    )
                                } label: {
                                    Text("+")
                                        .font(.system(size: 16, weight: .heavy))
                                        .foregroundColor(modeColor)
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 6)
                                }
                                .buttonStyle(.plain)
                            }
                            .background(modeColor.opacity(0.12))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .stroke(modeColor, lineWidth: 1)
                            )
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                    }
                    .padding(14)
                    .background(Color.cardWhite)
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .stroke(exceeds ? Color.sellCrimson : Color.cardBorder, lineWidth: 1)
                    )
                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                }

                // Mandatory Bill & Challan Documentation BEFORE Finish CTA
                VStack(alignment: .leading, spacing: 12) {
                    Text("Dispatch / Receipt Documentation")
                        .font(.system(size: 15, weight: .heavy))
                        .foregroundColor(.slate900)

                    docField(label: "Bill Number *", placeholder: "e.g., INV-2026-0412", text: $billNumber)
                    docField(label: "Challan Number *", placeholder: "e.g., CH-2026-0198", text: $challanNumber)

                    VStack(alignment: .leading, spacing: 5) {
                        Text("Comment (Optional)")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundColor(.slate600)
                        TextField("Party name, site note, or vehicle number", text: $comment, axis: .vertical)
                            .lineLimit(2...4)
                            .padding(11)
                            .background(Color.surfaceMuted)
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .stroke(Color.cardBorder, lineWidth: 1)
                            )
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .onChange(of: comment) { newVal in
                                if newVal.count > 500 { comment = String(newVal.prefix(500)) }
                            }
                    }

                    if let checkoutError {
                        ErrorBannerView(message: checkoutError)
                    }

                    let finishLabel = activeMode == .add
                        ? "Finish & Add to Inventory (+)"
                        : "Finish & Sell / Check Out (-)"

                    Button {
                        submitCheckout(stockViolations: stockViolations)
                    } label: {
                        HStack(spacing: 8) {
                            if isSubmitting {
                                ProgressView().tint(.cardWhite)
                            }
                            Text(isSubmitting ? "Submitting..." : finishLabel)
                                .font(.system(size: 15, weight: .heavy))
                                .foregroundColor(.cardWhite)
                        }
                        .frame(maxWidth: .infinity)
                        .frame(height: 52)
                        .background(modeColor)
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .disabled(isSubmitting)
                }
                .padding(16)
                .background(Color.cardWhite)
                .overlay(
                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .stroke(Color.cardBorder, lineWidth: 1)
                )
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            }
            .padding(16)
        }
        .background(Color.marketBg)
        .alert("Insufficient Stock", isPresented: Binding(
            get: { insufficientStockAlertMessage != nil },
            set: { if !$0 { insufficientStockAlertMessage = nil } }
        )) {
            Button("OK", role: .cancel) {
                insufficientStockAlertMessage = nil
            }
        } message: {
            Text(insufficientStockAlertMessage ?? "")
        }
    }

    @ViewBuilder
    private func docField(label: String, placeholder: String, text: Binding<String>) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            Text(label)
                .font(.system(size: 12, weight: .bold))
                .foregroundColor(.slate600)
            TextField(placeholder, text: text)
                .textInputAutocapitalization(.characters)
                .autocorrectionDisabled(true)
                .padding(11)
                .background(Color.surfaceMuted)
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .stroke(Color.cardBorder, lineWidth: 1)
                )
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                .onChange(of: text.wrappedValue) { _ in checkoutError = nil }
        }
    }

    private func submitCheckout(stockViolations: [CartItem]) {
        let cleanBill = billNumber.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanChallan = challanNumber.trimmingCharacters(in: .whitespacesAndNewlines)

        guard !cleanBill.isEmpty else {
            checkoutError = "Bill Number is required before finishing"
            return
        }
        guard !cleanChallan.isEmpty else {
            checkoutError = "Challan Number is required before finishing"
            return
        }
        if let first = stockViolations.first {
            checkoutError = "Reduce quantity for \(first.product.name) to <= \(formatQty(first.product.stockQuantity))"
            return
        }

        isSubmitting = true
        checkoutError = nil

        Task {
            do {
                let record = try await appStore.submitCheckout(
                    billNumber: cleanBill,
                    challanNumber: cleanChallan,
                    comment: comment
                )
                isSubmitting = false
                billNumber = ""
                challanNumber = ""
                comment = ""
                onTransactionSuccess(record)
            } catch let apiErr as WeldApiError where apiErr.isInsufficientStock {
                isSubmitting = false
                let friendly = apiErr.errorDescription ?? apiErr.message
                checkoutError = friendly
                insufficientStockAlertMessage = "\(friendly)\n\nLive depot stock has been refreshed. Adjust the cart quantity and retry."
            } catch {
                isSubmitting = false
                checkoutError = error.localizedDescription
            }
        }
    }
}
