package com.benyuan.fileshare.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

import java.nio.file.Path;
import java.time.Duration;

@ConfigurationProperties(prefix = "file-share")
public class FileShareProperties {
    private Path root = Path.of("./share");
    private String title = "局域网文件共享";
    private DataSize chunkSize = DataSize.ofMegabytes(8);
    private String uploadTempDirectory = ".file-share-upload";
    private Duration uploadRetention = Duration.ofDays(7);

    public Path getRoot() {
        return root;
    }

    public void setRoot(Path root) {
        this.root = root;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public DataSize getChunkSize() {
        return chunkSize;
    }

    public void setChunkSize(DataSize chunkSize) {
        this.chunkSize = chunkSize;
    }

    public String getUploadTempDirectory() {
        return uploadTempDirectory;
    }

    public void setUploadTempDirectory(String uploadTempDirectory) {
        this.uploadTempDirectory = uploadTempDirectory;
    }

    public Duration getUploadRetention() {
        return uploadRetention;
    }

    public void setUploadRetention(Duration uploadRetention) {
        this.uploadRetention = uploadRetention;
    }
}
