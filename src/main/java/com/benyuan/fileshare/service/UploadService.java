package com.benyuan.fileshare.service;

import com.benyuan.fileshare.config.FileShareProperties;
import com.benyuan.fileshare.domain.UploadInitRequest;
import com.benyuan.fileshare.domain.UploadStatusResponse;
import com.benyuan.fileshare.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class UploadService {
    private static final String META_FILE = "upload.properties";
    private static final String PART_FILE = "data.part";
    private final SafePathService pathService;
    private final FileShareProperties properties;
    private final ConcurrentHashMap<String, Object> uploadLocks = new ConcurrentHashMap<>();

    public UploadService(SafePathService pathService, FileShareProperties properties) {
        this.pathService = pathService;
        this.properties = properties;
    }

    public UploadStatusResponse init(UploadInitRequest request) throws IOException {
        Path target = pathService.resolveUploadTarget(request.directory(), request.fileName());
        String targetPath = pathService.toRelative(target);
        String uploadId = sha256(targetPath + "|" + request.totalSize() + "|" + request.lastModified());
        synchronized (lock(uploadId)) {
            UploadMeta expected = new UploadMeta(targetPath, request.totalSize(), request.lastModified());
            if (isAlreadyCompleted(target, expected)) {
                uploadLocks.remove(uploadId);
                return status(uploadId, expected, expected.totalSize(), true);
            }
            Path uploadDirectory = uploadDirectory(uploadId);
            Files.createDirectories(uploadDirectory);
            Path metaFile = uploadDirectory.resolve(META_FILE);
            if (Files.exists(metaFile)) {
                UploadMeta current = readMeta(metaFile);
                if (!current.equals(expected)) clearUploadDirectory(uploadDirectory);
            }
            Files.createDirectories(uploadDirectory);
            writeMeta(metaFile, expected);
            Path partFile = uploadDirectory.resolve(PART_FILE);
            if (!Files.exists(partFile)) Files.createFile(partFile);
            long currentSize = Files.size(partFile);
            if (currentSize > request.totalSize()) {
                try (FileChannel channel = FileChannel.open(partFile, StandardOpenOption.WRITE)) {
                    channel.truncate(0);
                }
                currentSize = 0;
            }
            if (currentSize == request.totalSize()) return complete(uploadId, expected, partFile);
            return status(uploadId, expected, currentSize, false);
        }
    }

    public UploadStatusResponse status(String uploadId) throws IOException {
        validateUploadId(uploadId);
        synchronized (lock(uploadId)) {
            Path uploadDirectory = uploadDirectory(uploadId);
            Path metaFile = uploadDirectory.resolve(META_FILE);
            Path partFile = uploadDirectory.resolve(PART_FILE);
            if (!Files.exists(metaFile) || !Files.exists(partFile)) throw new ApiException(HttpStatus.NOT_FOUND, "上传任务不存在或已完成");
            UploadMeta meta = readMeta(metaFile);
            long currentSize = Files.size(partFile);
            if (currentSize == meta.totalSize()) return complete(uploadId, meta, partFile);
            return status(uploadId, meta, currentSize, false);
        }
    }

    public UploadStatusResponse writeChunk(String uploadId, long offset, InputStream inputStream) throws IOException {
        validateUploadId(uploadId);
        if (offset < 0) throw new ApiException(HttpStatus.BAD_REQUEST, "上传偏移量不正确");
        synchronized (lock(uploadId)) {
            Path uploadDirectory = uploadDirectory(uploadId);
            Path metaFile = uploadDirectory.resolve(META_FILE);
            Path partFile = uploadDirectory.resolve(PART_FILE);
            if (!Files.exists(metaFile) || !Files.exists(partFile)) throw new ApiException(HttpStatus.NOT_FOUND, "上传任务不存在或已完成");
            UploadMeta meta = readMeta(metaFile);
            long currentSize = Files.size(partFile);
            if (offset != currentSize) return status(uploadId, meta, currentSize, false);
            long written = appendChunk(partFile, currentSize, meta.totalSize(), inputStream);
            long nextOffset = currentSize + written;
            if (nextOffset == meta.totalSize()) return complete(uploadId, meta, partFile);
            return status(uploadId, meta, nextOffset, false);
        }
    }

    @Scheduled(cron = "0 0 */6 * * *")
    public void cleanExpiredUploads() {
        Instant expireBefore = Instant.now().minus(properties.getUploadRetention());
        Path tempRoot = pathService.getUploadTempRoot();
        try (var stream = Files.list(tempRoot)) {
            stream.filter(Files::isDirectory).forEach(directory -> {
                try {
                    Path partFile = directory.resolve(PART_FILE);
                    Path target = Files.exists(partFile) ? partFile : directory;
                    if (Files.getLastModifiedTime(target).toInstant().isBefore(expireBefore)) {
                        clearUploadDirectory(directory);
                        uploadLocks.remove(directory.getFileName().toString());
                    }
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    private long appendChunk(Path partFile, long currentSize, long totalSize, InputStream inputStream) throws IOException {
        long maxChunkSize = properties.getChunkSize().toBytes();
        long remaining = totalSize - currentSize;
        long allowed = Math.min(maxChunkSize, remaining);
        long written = 0;
        byte[] buffer = new byte[64 * 1024];
        try (FileChannel channel = FileChannel.open(partFile, StandardOpenOption.WRITE)) {
            channel.position(currentSize);
            while (true) {
                int read = inputStream.read(buffer);
                if (read < 0) break;
                if (written + read > allowed) {
                    channel.truncate(currentSize);
                    throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "单个上传分块不能超过 " + maxChunkSize + " 字节");
                }
                ByteBuffer byteBuffer = ByteBuffer.wrap(buffer, 0, read);
                while (byteBuffer.hasRemaining()) channel.write(byteBuffer);
                written += read;
            }
            channel.force(false);
        } catch (IOException | RuntimeException e) {
            try (FileChannel channel = FileChannel.open(partFile, StandardOpenOption.WRITE)) {
                channel.truncate(currentSize);
            }
            throw e;
        }
        if (written == 0 && remaining > 0) throw new ApiException(HttpStatus.BAD_REQUEST, "上传分块不能为空");
        return written;
    }

    private UploadStatusResponse complete(String uploadId, UploadMeta meta, Path partFile) throws IOException {
        Path target = pathService.resolveUploadTarget(parent(meta.targetPath()), Path.of(meta.targetPath()).getFileName().toString());
        Files.createDirectories(target.getParent());
        try {
            Files.move(partFile, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(partFile, target, StandardCopyOption.REPLACE_EXISTING);
        }
        if (meta.lastModified() > 0) Files.setLastModifiedTime(target, FileTime.fromMillis(meta.lastModified()));
        clearUploadDirectory(uploadDirectory(uploadId));
        uploadLocks.remove(uploadId);
        return status(uploadId, meta, meta.totalSize(), true);
    }

    private boolean isAlreadyCompleted(Path target, UploadMeta meta) throws IOException {
        if (!Files.isRegularFile(target) || Files.size(target) != meta.totalSize()) return false;
        if (meta.lastModified() == 0) return meta.totalSize() == 0;
        return Math.abs(Files.getLastModifiedTime(target).toMillis() - meta.lastModified()) <= 2000;
    }

    private UploadStatusResponse status(String uploadId, UploadMeta meta, long nextOffset, boolean completed) {
        return new UploadStatusResponse(uploadId, meta.targetPath(), meta.totalSize(), nextOffset, properties.getChunkSize().toBytes(), completed);
    }

    private Path uploadDirectory(String uploadId) {
        return pathService.getUploadTempRoot().resolve(uploadId);
    }

    private Object lock(String uploadId) {
        return uploadLocks.computeIfAbsent(uploadId, key -> new Object());
    }

    private void writeMeta(Path metaFile, UploadMeta meta) throws IOException {
        Properties values = new Properties();
        values.setProperty("targetPath", meta.targetPath());
        values.setProperty("totalSize", Long.toString(meta.totalSize()));
        values.setProperty("lastModified", Long.toString(meta.lastModified()));
        try (var output = Files.newOutputStream(metaFile, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
            values.store(output, null);
        }
    }

    private UploadMeta readMeta(Path metaFile) throws IOException {
        Properties values = new Properties();
        try (var input = Files.newInputStream(metaFile)) {
            values.load(input);
        }
        return new UploadMeta(values.getProperty("targetPath"), Long.parseLong(values.getProperty("totalSize")), Long.parseLong(values.getProperty("lastModified")));
    }

    private void clearUploadDirectory(Path directory) throws IOException {
        if (!Files.exists(directory)) return;
        try (var stream = Files.walk(directory)) {
            stream.sorted((left, right) -> right.getNameCount() - left.getNameCount()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        }
    }

    private String parent(String relativePath) {
        Path path = Path.of(relativePath);
        Path parent = path.getParent();
        return parent == null ? "" : parent.toString().replace('\\', '/');
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private void validateUploadId(String uploadId) {
        if (uploadId == null || !uploadId.matches("[0-9a-f]{64}")) throw new ApiException(HttpStatus.BAD_REQUEST, "上传任务编号不正确");
    }

    private record UploadMeta(String targetPath, long totalSize, long lastModified) {
    }
}
