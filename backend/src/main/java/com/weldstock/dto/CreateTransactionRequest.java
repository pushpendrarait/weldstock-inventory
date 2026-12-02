package com.weldstock.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public class CreateTransactionRequest {

    @NotBlank(message = "txnType (ADD or SELL) is required")
    @JsonAlias("actionType")
    private String txnType;

    @NotBlank(message = "billNumber is required")
    @Size(max = 128, message = "billNumber must not exceed 128 characters")
    private String billNumber;

    @NotBlank(message = "challanNumber is required")
    @Size(max = 128, message = "challanNumber must not exceed 128 characters")
    private String challanNumber;

    @Size(max = 1000, message = "comment must not exceed 1000 characters")
    @JsonAlias("commentText")
    private String comment;

    private String depotId;

    @NotEmpty(message = "At least one transaction item is required")
    @Valid
    private List<TransactionItemRequest> items;

    public CreateTransactionRequest() {}

    public String getTxnType() { return txnType; }
    public void setTxnType(String txnType) { this.txnType = txnType; }

    public String getBillNumber() { return billNumber; }
    public void setBillNumber(String billNumber) { this.billNumber = billNumber; }

    public String getChallanNumber() { return challanNumber; }
    public void setChallanNumber(String challanNumber) { this.challanNumber = challanNumber; }

    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }

    public String getDepotId() { return depotId; }
    public void setDepotId(String depotId) { this.depotId = depotId; }

    public List<TransactionItemRequest> getItems() { return items; }
    public void setItems(List<TransactionItemRequest> items) { this.items = items; }
}
