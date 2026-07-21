package com.benyuan.fileshare.domain;

import java.time.Instant;

public record FileItem(String name, String path, boolean directory, long size, Instant lastModified) {
}
