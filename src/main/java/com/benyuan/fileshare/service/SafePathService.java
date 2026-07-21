package com.benyuan.fileshare.service;

import com.benyuan.fileshare.config.FileShareProperties;
import com.benyuan.fileshare.exception.ApiException;
import jakarta.annotation.PostConstruct;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Service
public class SafePathService {
    private final FileShareProperties properties;
    private Path root;
    private Path uploadTempRoot;

    public SafePathService(FileShareProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    public void init() throws IOException {
        root = properties.getRoot().toAbsolutePath().normalize();
        Files.createDirectories(root);
        root = root.toRealPath();
        uploadTempRoot = root.resolve(properties.getUploadTempDirectory()).normalize();
        if (!uploadTempRoot.startsWith(root)) throw new IllegalArgumentException("上传临时目录配置不正确");
        Files.createDirectories(uploadTempRoot);
    }

    public Path resolveExisting(String relativePath) throws IOException {
        Path candidate = resolveNormalized(relativePath);
        if (!Files.exists(candidate)) throw new java.nio.file.NoSuchFileException(candidate.toString());
        Path real = candidate.toRealPath();
        ensureInsideRoot(real);
        ensureNotInternal(real);
        return real;
    }

    public Path resolveUploadTarget(String directory, String fileName) throws IOException {
        validateFileName(fileName);
        Path realDirectory = resolveExisting(directory);
        if (!Files.isDirectory(realDirectory)) throw new ApiException(HttpStatus.BAD_REQUEST, "上传目标不是目录");
        Path target = realDirectory.resolve(fileName).normalize();
        ensureInsideRoot(target);
        ensureNotInternal(target);
        return target;
    }

    public String toRelative(Path path) {
        Path normalized = path.toAbsolutePath().normalize();
        ensureInsideRoot(normalized);
        return root.relativize(normalized).toString().replace('\\', '/');
    }

    public Path getRoot() {
        return root;
    }

    public Path getUploadTempRoot() {
        return uploadTempRoot;
    }

    public boolean isUploadTempPath(Path path) {
        return path.toAbsolutePath().normalize().startsWith(uploadTempRoot);
    }

    private Path resolveNormalized(String relativePath) {
        String value = relativePath == null ? "" : relativePath.trim();
        if (value.indexOf('\0') >= 0) throw new ApiException(HttpStatus.BAD_REQUEST, "路径不正确");
        Path relative = value.isEmpty() ? Path.of("") : Path.of(value);
        if (relative.isAbsolute()) throw new ApiException(HttpStatus.BAD_REQUEST, "不允许使用绝对路径");
        Path candidate = root.resolve(relative).normalize();
        ensureInsideRoot(candidate);
        return candidate;
    }

    private void validateFileName(String fileName) {
        if (!StringUtils.hasText(fileName) || fileName.indexOf('\0') >= 0) throw new ApiException(HttpStatus.BAD_REQUEST, "文件名不能为空");
        Path namePath = Path.of(fileName);
        if (namePath.isAbsolute() || namePath.getNameCount() != 1 || !namePath.getFileName().toString().equals(fileName) || ".".equals(fileName) || "..".equals(fileName)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "文件名不正确");
        }
    }

    private void ensureInsideRoot(Path path) {
        if (!path.toAbsolutePath().normalize().startsWith(root)) throw new ApiException(HttpStatus.FORBIDDEN, "禁止访问共享目录之外的路径");
    }

    private void ensureNotInternal(Path path) {
        if (path.toAbsolutePath().normalize().startsWith(uploadTempRoot)) throw new ApiException(HttpStatus.FORBIDDEN, "禁止访问上传临时目录");
    }
}
