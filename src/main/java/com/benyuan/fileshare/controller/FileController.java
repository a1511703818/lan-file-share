package com.benyuan.fileshare.controller;

import com.benyuan.fileshare.config.FileShareProperties;
import com.benyuan.fileshare.domain.DirectoryResponse;
import com.benyuan.fileshare.domain.SystemInfoResponse;
import com.benyuan.fileshare.exception.ApiException;
import com.benyuan.fileshare.service.FileBrowserService;
import com.benyuan.fileshare.service.SafePathService;
import com.benyuan.fileshare.service.ZipDownloadService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@RestController
@RequestMapping("/api")
public class FileController {
    private final FileBrowserService browserService;
    private final SafePathService pathService;
    private final ZipDownloadService zipDownloadService;
    private final FileShareProperties properties;

    public FileController(FileBrowserService browserService, SafePathService pathService, ZipDownloadService zipDownloadService, FileShareProperties properties) {
        this.browserService = browserService;
        this.pathService = pathService;
        this.zipDownloadService = zipDownloadService;
        this.properties = properties;
    }

    @GetMapping("/system/info")
    public SystemInfoResponse systemInfo() {
        return new SystemInfoResponse(properties.getTitle(), properties.getChunkSize().toBytes());
    }

    @GetMapping("/files")
    public DirectoryResponse list(@RequestParam(defaultValue = "") String path) throws IOException {
        return browserService.list(path);
    }

    @GetMapping("/files/download")
    public ResponseEntity<Resource> downloadFile(@RequestParam String path) throws IOException {
        Path file = pathService.resolveExisting(path);
        if (!Files.isRegularFile(file)) throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "指定路径不是文件");
        Resource resource = new FileSystemResource(file);
        MediaType mediaType = MediaTypeFactory.getMediaType(resource).orElse(MediaType.APPLICATION_OCTET_STREAM);
        ContentDisposition disposition = ContentDisposition.attachment().filename(file.getFileName().toString(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().contentType(mediaType).contentLength(Files.size(file)).lastModified(Files.getLastModifiedTime(file).toMillis()).header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString()).header(HttpHeaders.ACCEPT_RANGES, "bytes").body(resource);
    }

    @GetMapping("/files/download-folder")
    public ResponseEntity<StreamingResponseBody> downloadFolder(@RequestParam String path) throws IOException {
        Path directory = pathService.resolveExisting(path);
        if (!Files.isDirectory(directory)) throw new ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "指定路径不是目录");
        String fileName = directory.getFileName() == null ? "share.zip" : directory.getFileName() + ".zip";
        return zipResponse(fileName, List.of(path));
    }

    @PostMapping(value = "/files/download-selection", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<StreamingResponseBody> downloadSelection(@RequestParam("paths") List<String> paths) {
        String fileName = "selected-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".zip";
        return zipResponse(fileName, paths);
    }

    private ResponseEntity<StreamingResponseBody> zipResponse(String fileName, List<String> paths) {
        ContentDisposition disposition = ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build();
        StreamingResponseBody body = outputStream -> zipDownloadService.writeSelection(paths, outputStream);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip")).header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString()).body(body);
    }
}
