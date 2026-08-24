package com.you.fileshare.domain;

public record UploadStatusResponse(String uploadId, String targetPath, long totalSize, long nextOffset, long chunkSize, boolean completed) {
}
