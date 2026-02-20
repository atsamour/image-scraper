package com.scraper.downloader;

import com.scraper.util.UrlUtils;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ImageDownloader {

    private static final Logger logger = LoggerFactory.getLogger(ImageDownloader.class);
    private final HttpClient httpClient;

    public ImageDownloader() {
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_2)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    private static final int MAX_RETRIES = 3;
    private static final long INITIAL_BACKOFF_MS = 2000;

    public Optional<Path> downloadImage(String imageUrl, Path outputDirectory) {
        int attempt = 0;
        
        while (attempt <= MAX_RETRIES) {
            try {
                // Generate a safe filename
                String fileName = UrlUtils.getFileNameFromUrl(imageUrl);
                Path targetPath = outputDirectory.resolve(fileName);

                // If file already exists, we skip downloading but return the path (idempotency)
                if (Files.exists(targetPath)) {
                    return Optional.of(targetPath);
                }

                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(imageUrl))
                        .timeout(Duration.ofSeconds(30))
                        .GET()
                        .build();

                HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
                
                int statusCode = response.statusCode();

                if (statusCode == 200) {
                    try (InputStream inputStream = response.body()) {
                        Files.copy(inputStream, targetPath, StandardCopyOption.REPLACE_EXISTING);
                        logger.info("Downloaded: {} -> {}", imageUrl, fileName);
                        return Optional.of(targetPath);
                    }
                } else if (statusCode == 429 || (statusCode >= 500 && statusCode < 600)) {
                    // Force a retry logic by throwing exception to be caught below
                    throw new IOException("Server returned " + statusCode);
                } else {
                    logger.warn("Failed to download image: {} (Status: {})", imageUrl, statusCode);
                    return Optional.empty();
                }

            } catch (IOException | IllegalArgumentException e) {
                attempt++;
                if (attempt > MAX_RETRIES) {
                    logger.error("Error downloading image: {} after {} attempts - {}", imageUrl, MAX_RETRIES, e.getMessage());
                    return Optional.empty();
                }
                
                long backoff = INITIAL_BACKOFF_MS * (long) Math.pow(2, attempt - 1);
                // Only log warn on first few failures to avoid spam
                logger.warn("Retry {}/{} for image {}. waiting {}ms. Error: {}", attempt, MAX_RETRIES, imageUrl, backoff, e.getMessage());
                
                try {
                    Thread.sleep(backoff);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return Optional.empty();
                }
            } catch (InterruptedException e) {
                 Thread.currentThread().interrupt();
                 return Optional.empty();
            }
        }
        return Optional.empty();
    }
}
