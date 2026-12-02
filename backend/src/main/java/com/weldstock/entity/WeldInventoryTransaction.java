package com.weldstock.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "weld_inventory_transactions")
public class WeldInventoryTransaction {

    @Id
    @Column(name = "txn_id", nullable = false, length = 255)
    private String txnId;

    @Column(name = "txn_type", nullable = false, length = 16)
    private String txnType;

    @Column(name = "bill_number", nullable = false, length = 128)
    private String billNumber;

    @Column(name = "challan_number", nullable = false, length = 128)
    private String challanNumber;

    @Column(name = "comment_text", columnDefinition = "TEXT")
    private String commentText;

    @Column(name = "total_items", nullable = false)
    private int totalItems;

    @Column(name = "total_units", nullable = false)
    private int totalUnits;

    @Column(name = "created_by_uid", nullable = false, length = 255)
    private String createdByUid;

    @Column(name = "created_by_username", nullable = false, length = 255)
    private String createdByUsername;

    @Column(name = "created_at", nullable = false)
    private long createdAt;

    @Column(name = "depot_id", length = 255)
    private String depotId;

    @Column(name = "depot_name", length = 255)
    private String depotName;

    public WeldInventoryTransaction() {}

    public String getTxnId() { return txnId; }
    public void setTxnId(String txnId) { this.txnId = txnId; }

    public String getTxnType() { return txnType; }
    public void setTxnType(String txnType) { this.txnType = txnType; }

    public String getBillNumber() { return billNumber; }
    public void setBillNumber(String billNumber) { this.billNumber = billNumber; }

    public String getChallanNumber() { return challanNumber; }
    public void setChallanNumber(String challanNumber) { this.challanNumber = challanNumber; }

    public String getCommentText() { return commentText; }
    public void setCommentText(String commentText) { this.commentText = commentText; }

    public int getTotalItems() { return totalItems; }
    public void setTotalItems(int totalItems) { this.totalItems = totalItems; }

    public int getTotalUnits() { return totalUnits; }
    public void setTotalUnits(int totalUnits) { this.totalUnits = totalUnits; }

    public String getCreatedByUid() { return createdByUid; }
    public void setCreatedByUid(String createdByUid) { this.createdByUid = createdByUid; }

    public String getCreatedByUsername() { return createdByUsername; }
    public void setCreatedByUsername(String createdByUsername) { this.createdByUsername = createdByUsername; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public String getDepotId() { return depotId; }
    public void setDepotId(String depotId) { this.depotId = depotId; }

    public String getDepotName() { return depotName; }
    public void setDepotName(String depotName) { this.depotName = depotName; }
}
