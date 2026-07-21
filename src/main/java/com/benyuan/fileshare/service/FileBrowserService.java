package com.benyuan.fileshare.service;

import com.benyuan.fileshare.config.FileShareProperties;
import com.benyuan.fileshare.domain.DirectoryResponse;
import com.benyuan.fileshare.domain.FileItem;
import com.benyuan.fileshare.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Service
public class FileBrowserService {
    private final SafePathService pathService;
    private final FileShareProperties properties;

    public FileBrowserService(SafePathService pathService, FileShareProperties properties) {
        this.pathService = pathService;
        this.properties = properties;
    }

    public DirectoryResponse list(String relativePath) throws IOException {
        Path directory = pathService.resolveExisting(relativePath);
        if (!Files.isDirectory(directory)) throw new ApiException(HttpStatus.BAD_REQUEST, "指定路径不是目录");
        try (var stream = Files.list(directory)) {
            List<FileItem> items = stream.filter(path -> !pathService.isUploadTempPath(path)).map(this::toItem).filter(Objects::nonNull).sorted(Comparator.comparing(FileItem::directory).reversed().thenComparing(FileItem::name, String.CASE_INSENSITIVE_ORDER)).toList();
            String current = pathService.toRelative(directory);
            String parent = directory.equals(pathService.getRoot()) ? null : pathService.toRelative(directory.getParent());
            return new DirectoryResponse(properties.getTitle(), current, parent, items);
        }
    }

    private FileItem toItem(Path path) {
        try {
            BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
            return new FileItem(path.getFileName().toString(), pathService.toRelative(path), attributes.isDirectory(), attributes.isDirectory() ? 0 : attributes.size(), attributes.lastModifiedTime().toInstant());
        } catch (IOException e) {
            return null;
        }
    }
}
