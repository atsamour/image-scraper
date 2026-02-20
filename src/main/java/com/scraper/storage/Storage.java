package com.scraper.storage;

import java.io.IOException;

public interface Storage extends AutoCloseable {
    void save(String sourcePageUrl, String originalImageUrl, String localFilePath);
}
