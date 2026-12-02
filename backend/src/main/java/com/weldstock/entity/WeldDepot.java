package com.weldstock.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "weld_depots")
public class WeldDepot {

    @Id
    @Column(name = "depot_id", nullable = false, length = 255)
    private String depotId;

    @Column(name = "name", nullable = false, length = 255, unique = true)
    private String name;

    @Column(name = "code", length = 64)
    private String code;

    @Column(name = "location", length = 255)
    private String location;

    @Column(name = "is_default", nullable = false)
    private boolean defaultDepot;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "created_by", length = 255)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private long createdAt;

    @Column(name = "updated_at", nullable = false)
    private long updatedAt;

    public WeldDepot() {}

    public String getDepotId() { return depotId; }
    public void setDepotId(String depotId) { this.depotId = depotId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }

    public boolean isDefaultDepot() { return defaultDepot; }
    public void setDefaultDepot(boolean defaultDepot) { this.defaultDepot = defaultDepot; }

    public int getDisplayOrder() { return displayOrder; }
    public void setDisplayOrder(int displayOrder) { this.displayOrder = displayOrder; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public long getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(long updatedAt) { this.updatedAt = updatedAt; }
}
