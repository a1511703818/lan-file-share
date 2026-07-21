package com.benyuan.fileshare.service;

import org.springframework.stereotype.Service;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Service
public class ZipDownloadService {
    private final SafePathService pathService;

    public ZipDownloadService(SafePathService pathService) {
        this.pathService = pathService;
    }

    public void writeSelection(List<String> relativePaths, OutputStream outputStream) throws IOException {
        List<Path> selected = compactSelection(relativePaths);
        Set<String> addedEntries = new HashSet<>();
        try (ZipOutputStream zip = new ZipOutputStream(outputStream)) {
            for (Path path : selected) {
                if (Files.isDirectory(path)) addDirectory(path, zip, addedEntries);
                else addFile(path, zip, addedEntries);
            }
            zip.finish();
        }
    }

    private List<Path> compactSelection(List<String> relativePaths) throws IOException {
        if (relativePaths == null || relativePaths.isEmpty()) throw new IllegalArgumentException("至少选择一个文件或目录");
        Set<Path> unique = new LinkedHashSet<>();
        for (String relativePath : relativePaths) unique.add(pathService.resolveExisting(relativePath));
        List<Path> sorted = new ArrayList<>(unique);
        sorted.sort(Comparator.comparingInt(Path::getNameCount));
        List<Path> result = new ArrayList<>();
        for (Path path : sorted) {
            boolean covered = result.stream().anyMatch(parent -> Files.isDirectory(parent) && path.startsWith(parent));
            if (!covered) result.add(path);
        }
        return result;
    }

    private void addDirectory(Path directory, ZipOutputStream zip, Set<String> addedEntries) throws IOException {
        Files.walkFileTree(directory, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (pathService.isUploadTempPath(dir)) return FileVisitResult.SKIP_SUBTREE;
                String entryName = entryName(dir, true);
                if (!entryName.isEmpty() && addedEntries.add(entryName)) {
                    ZipEntry entry = new ZipEntry(entryName);
                    entry.setLastModifiedTime(attrs.lastModifiedTime());
                    zip.putNextEntry(entry);
                    zip.closeEntry();
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (!Files.isSymbolicLink(file)) addFile(file, zip, addedEntries);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private void addFile(Path file, ZipOutputStream zip, Set<String> addedEntries) throws IOException {
        String entryName = entryName(file, false);
        if (!addedEntries.add(entryName)) return;
        ZipEntry entry = new ZipEntry(entryName);
        entry.setLastModifiedTime(Files.getLastModifiedTime(file));
        zip.putNextEntry(entry);
        try (BufferedInputStream input = new BufferedInputStream(Files.newInputStream(file))) {
            input.transferTo(zip);
        }
        zip.closeEntry();
    }

    private String entryName(Path path, boolean directory) {
        String value = pathService.toRelative(path);
        if (value.isEmpty()) return "";
        return directory ? value + "/" : value;
    }
}
