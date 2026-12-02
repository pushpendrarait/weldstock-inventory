package com.weldstock.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class CreateDepotRequest {

    @NotBlank(message = "Depot name is required")
    @Size(min = 2, max = 120, message = "Depot name must be between 2 and 120 characters")
    private String name;

    @Size(max = 32)
    private String code;

    @Size(max = 255)
    private String location;

    public CreateDepotRequest() {}

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
}
