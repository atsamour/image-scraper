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
import java.nio.file.DirectoryStream;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
    private static final Pattern MIME_TYPE_PATTERN = Pattern.compile("^([^/;]+/[^;]+)(?:;.*)?$");

    public Optional<Path> downloadImage(String imageUrl, String referrer, Path outputDirectory) {
        int attempt = 0;
        
        while (attempt <= MAX_RETRIES) {
            try {
                // Generate a safe hash-based prefix
                String hashStr = UrlUtils.getHash(imageUrl);
                String prefix = "img_" + hashStr;

                // Check if any file with this hash already exists (ignore extension)
                try (DirectoryStream<Path> stream = Files.newDirectoryStream(outputDirectory, prefix + ".*")) {
                    for (Path existing : stream) {
                        return Optional.of(existing);
                    }
                }
                
                HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                        .uri(URI.create(imageUrl))
                        .timeout(Duration.ofSeconds(30))
                        .header("User-Agent", "Mozilla/5.0 (compatible; ImageScraper/1.0)")
                        .GET();

                if (referrer != null && !referrer.isEmpty()) {
                    requestBuilder.header("Referer", referrer);
                }

                HttpRequest request = requestBuilder.build();

                HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
                
                int statusCode = response.statusCode();

                if (statusCode == 200) {
                    // Determine extension from Content-Type
                    String contentType = response.headers().firstValue("Content-Type").orElse("");
                    String extension = getExtensionFromMimeType(contentType);
                    
                    // Fallback to URL extension if MIME type is unknown/generic
                    if (extension == null || extension.isEmpty()) {
                        extension = UrlUtils.getExtension(imageUrl);
                    }

                    String fileName = prefix + extension;
                    Path targetPath = outputDirectory.resolve(fileName);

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

    private String getExtensionFromMimeType(String mimeType) {
        if (mimeType == null || mimeType.isEmpty()) return null;
        
        Matcher matcher = MIME_TYPE_PATTERN.matcher(mimeType);
        if (matcher.matches()) {
            mimeType = matcher.group(1).trim().toLowerCase();
        } else {
            mimeType = mimeType.split(";")[0].trim().toLowerCase();
        }

        return switch (mimeType) {
            case "image/jpeg", "image/jpg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/gif" -> ".gif";
            case "image/webp" -> ".webp";
            case "image/svg+xml" -> ".svg";
            case "image/bmp", "image/x-ms-bmp" -> ".bmp";
            case "image/tiff" -> ".tiff";
            case "image/x-icon", "image/vnd.microsoft.icon" -> ".ico";
            // Add more as needed
            default -> null;
        };
    }
}
