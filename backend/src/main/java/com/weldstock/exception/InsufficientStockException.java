package com.weldstock.exception;

import java.util.LinkedHashMap;
import java.util.Map;

public class InsufficientStockException extends RuntimeException {
    private final String productId;
    private final String productName;
    private final int requestedQty;
    private final int availableQty;

    public InsufficientStockException(String productId, String productName, int requestedQty, int availableQty) {
        this(productId, productName, requestedQty, availableQty, null);
    }

    public InsufficientStockException(String productId, String productName, int requestedQty, int availableQty, String depotName) {
        super("Insufficient stock for " + productName + (depotName != null ? " in " + depotName : "")
                + ": requested " + requestedQty + ", available " + availableQty);
        this.productId = productId;
        this.productName = productName;
        this.requestedQty = requestedQty;
        this.availableQty = availableQty;
    }

    public String getProductId() { return productId; }
    public String getProductName() { return productName; }
    public int getRequestedQty() { return requestedQty; }
    public int getAvailableQty() { return availableQty; }

    public Map<String, Object> toDetailsMap() {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("productId", productId);
        details.put("productName", productName);
        details.put("requestedQty", requestedQty);
        details.put("availableQty", availableQty);
        return details;
    }
}
