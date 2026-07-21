package com.benyuan.fileshare.controller;

import com.benyuan.fileshare.domain.UploadInitRequest;
import com.benyuan.fileshare.domain.UploadStatusResponse;
import com.benyuan.fileshare.service.UploadService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

@RestController
@RequestMapping("/api/uploads")
public class UploadController {
    private final UploadService uploadService;

    public UploadController(UploadService uploadService) {
        this.uploadService = uploadService;
    }

    @PostMapping("/init")
    public UploadStatusResponse init(@Valid @RequestBody UploadInitRequest request) throws IOException {
        return uploadService.init(request);
    }

    @GetMapping("/{uploadId}")
    public UploadStatusResponse status(@PathVariable String uploadId) throws IOException {
        return uploadService.status(uploadId);
    }

    @PutMapping(value = "/{uploadId}/chunk", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public UploadStatusResponse uploadChunk(@PathVariable String uploadId, @RequestParam long offset, HttpServletRequest request) throws IOException {
        return uploadService.writeChunk(uploadId, offset, request.getInputStream());
    }
}
