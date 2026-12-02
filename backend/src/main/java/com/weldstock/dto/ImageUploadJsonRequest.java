package com.weldstock.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;

public class ImageUploadJsonRequest {

    @NotBlank(message = "imageBase64 is required")
    private String imageBase64;

    @JsonAlias("imageContentType")
    private String contentType;

    public ImageUploadJsonRequest() {}

    public String getImageBase64() { return imageBase64; }
    public void setImageBase64(String imageBase64) { this.imageBase64 = imageBase64; }

    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }
}
