package com.benyuan.fileshare.domain;

import java.util.List;

public record DirectoryResponse(String title, String path, String parent, List<FileItem> items) {
}
