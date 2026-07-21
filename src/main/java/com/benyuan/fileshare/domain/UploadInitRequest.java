package com.benyuan.fileshare.domain;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record UploadInitRequest(@NotNull String directory, @NotBlank String fileName, @Min(0) long totalSize, @Min(0) long lastModified) {
}
