package com.scraper.util;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Paths;
import java.util.Optional;

public class UrlUtils {

    /**
     * Resolves a potentially relative URL against a base URL.
     */
    public static String resolveUrl(String baseUrl, String relativeUrl) {
        if (relativeUrl == null || relativeUrl.isBlank()) {
            return null;
        }
        try {
            URI base = new URI(baseUrl);
            return base.resolve(relativeUrl).toString();
        } catch (IllegalArgumentException | URISyntaxException e) {
            // If the URL is malformed, we can't resolve it.
            return null;
        }
    }

    /**
     * Checks if the target URL belongs to the same domain as the base URL.
     * This implementation requires strict domain matching (e.g., specific subdomains matter).
     * If you want to allow subdomains (e.g., images.example.com and www.example.com), logic can be adjusted.
     */
    public static boolean isSameDomain(String baseUrl, String targetUrl) {
        try {
            URI base = new URI(baseUrl);
            URI target = new URI(targetUrl);
            String baseHost = base.getHost();
            String targetHost = target.getHost();

            if (baseHost == null || targetHost == null) {
                return false;
            }

            // Remove www. prefix for comparison
            baseHost = baseHost.startsWith("www.") ? baseHost.substring(4) : baseHost;
            targetHost = targetHost.startsWith("www.") ? targetHost.substring(4) : targetHost;

            return baseHost.equalsIgnoreCase(targetHost);
        } catch (URISyntaxException e) {
            return false;
        }
    }

    /**
     * Extracts a file extension from a URL path, or returns a default if none found.
     */
    public static String getExtension(String urlString) {
        try {
            URI uri = new URI(urlString);
            String path = uri.getPath();
            if (path == null || path.isEmpty()) {
                return ".jpg";
            }
            int lastDot = path.lastIndexOf('.');
            if (lastDot > 0 && lastDot < path.length() - 1) {
                String ext = path.substring(lastDot);
                // Basic validation to ensure it's not part of a path segment like /v1.2/api
                if (ext.length() <= 5 && ext.matches("\\.[a-zA-Z0-9]+")) {
                    return ext;
                }
            }
        } catch (URISyntaxException e) {
            // Ignore
        }
        return ".jpg"; // Default
    }

    public static String getFileNameFromUrl(String url) {
        // Create a hash of the URL to ensure uniqueness and valid characters
        int hash = url.hashCode();
        String extension = getExtension(url);
        // Ensure positive hash string
        String hashStr = Integer.toHexString(hash);
        return "img_" + hashStr + extension;
    }

    /**
     * Checks if the URL is likely a downloadable resource rather than a web page.
     */
    public static boolean isResource(String url) {
        if (url == null || url.isEmpty()) {
            return false;
        }
        String lower = url.toLowerCase();
        // Filter out:
        // 1. Documents (pdf, doc, xls, etc.)
        // 2. Archives (zip, rar, etc.)
        // 3. Media (mp3, mp4, avi, etc.)
        // 4. Images (jpg, png, gif, etc.) - We download them, we don't CRAWL them as pages.
        return lower.matches(".*\\.(pdf|zip|rar|exe|dmg|iso|tar|gz|7z|mp3|mp4|avi|mov|wmv|flv|jpg|jpeg|png|gif|bmp|webp|svg|ico|tiff|tif|doc|docx|xls|xlsx|ppt|pptx|txt|xml|json)$");
    }
}
