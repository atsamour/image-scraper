package com.scraper.crawler;

import com.scraper.util.UrlUtils;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

public class PageProcessor {

    private static final Pattern CSS_URL_PATTERN = Pattern.compile("url\\(['\"]?([^'\"]+)['\"]?\\)");
    // Regex to find "url":"https:\/\/..." pattern in JSON inside scripts
    private static final Pattern JSON_URL_PATTERN = Pattern.compile("\"url\"\\s*:\\s*\"(https?:\\\\?/\\\\?/[^\"]+\\.(?:jpg|jpeg|png|gif|webp|bmp|tiff))\"", Pattern.CASE_INSENSITIVE);

    /**
     * Extracts all unique image URLs from the document, including:
     * - img src
     * - source srcset
     * - link rel="icon"
     * - meta property="og:image"
     * - background-image styles
     * - a href (direct links to images)
     * - Script JSON data (e.g. Justified Image Grid)
     */
    public List<String> extractImageUrls(Document doc) {
        Set<String> imageUrls = new HashSet<>();

        // 1. Standard <img> tags
        for (Element img : doc.select("img[src]")) {
            addIfValid(imageUrls, img.absUrl("src"));
        }

        // 2. <source> tags inside <picture> (often used for responsive images)
        for (Element source : doc.select("source[srcset]")) {
            String srcset = source.attr("abs:srcset");
            // simple parse for the first URL in srcset (split by comma if multiple)
            if (!srcset.isEmpty()) {
                String firstUrl = srcset.split(",")[0].trim().split(" ")[0];
                addIfValid(imageUrls, firstUrl);
            }
        }

        // 3. Favicons
        for (Element link : doc.select("link[rel~=(?i)^(shortcut|icon|apple-touch-icon)$]")) {
            addIfValid(imageUrls, link.absUrl("href"));
        }

        // 4. Open Graph meta tags
        for (Element meta : doc.select("meta[property=og:image]")) {
            addIfValid(imageUrls, meta.attr("abs:content"));
        }

        // 5. Background images in style attributes
        Elements withStyle = doc.select("[style]");
        for (Element element : withStyle) {
            String style = element.attr("style");
            Matcher matcher = CSS_URL_PATTERN.matcher(style);
            if (matcher.find()) {
                String relativeUrl = matcher.group(1);
                // Resolve relative URL against document base
                try {
                    URI base = new URI(doc.baseUri());
                    String absoluteUrl = base.resolve(relativeUrl).toString();
                    addIfValid(imageUrls, absoluteUrl);
                } catch (URISyntaxException | IllegalArgumentException e) {
                    // Ignore invalid URLs in CSS
                }
            }
        }

        // 6. Anchor tags linking directly to images (e.g. <noscript> content or download links)
        for (Element a : doc.select("a[href]")) {
            String href = a.absUrl("href");
            // Check if the link target is an image file
            if (isImageFile(href)) {
                addIfValid(imageUrls, href);
            }
        }

        // 7. Extract from Scripts (JSON data)
        for (Element script : doc.select("script")) {
            String data = script.data();
            if (data.contains("\"url\"")) {
                Matcher matcher = JSON_URL_PATTERN.matcher(data);
                while (matcher.find()) {
                    String rawUrl = matcher.group(1);
                    // Unescape JSON slashes (e.g. \/ -> /)
                    String unescaped = rawUrl.replace("\\/", "/");
                    addIfValid(imageUrls, unescaped);
                }
            }
        }

        return new ArrayList<>(imageUrls);
    }

    private boolean isImageFile(String url) {
        if (url == null || url.isEmpty()) return false;
        String lower = url.toLowerCase();
        return lower.matches(".*\\.(jpg|jpeg|png|gif|webp|bmp|tiff|svg|ico)$");
    }

    private void addIfValid(Set<String> set, String url) {
        if (url != null && !url.isEmpty() && !url.startsWith("data:")) { 
            // Skip base64 data URIs. 
            // NOTE: We do NOT use !UrlUtils.isResource(url) here because we WANT to download images (jpg, png)
            // which are considered 'resources' by that method.
            set.add(url);
        }
    }

    private static final Pattern CALENDAR_START_PATTERN = Pattern.compile("start=(\\d{4})\\d{4}");

    /**
     * Extracts all unique internal links from the document.
     */
    public List<String> extractInternalLinks(Document doc, String baseDomain) {
        Set<String> internalLinks = new HashSet<>();
        Elements links = doc.select("a[href]");

        // System.out.println("DEBUG: Found " + links.size() + " links on page.");

        for (Element link : links) {
            String absUrl = link.absUrl("href");
            if (absUrl != null && !absUrl.isEmpty()) {
                // Normalize URL (strip session ID)
                absUrl = stripSessionId(absUrl);

                // Check if the link belongs to the same domain AND is not a downloadable resource (like PDF)
                if (isSameDomain(baseDomain, absUrl) && !UrlUtils.isResource(absUrl)) {
                    // Smart Calendar Filtering
                    if (isCalendarLink(absUrl) && !isValidCalendarDate(absUrl)) {
                        continue; // Skip out-of-bounds calendar dates
                    }

                    // Remove fragments (#anchor) to avoid duplicate crawling of same page
                    int hashIndex = absUrl.indexOf('#');
                    if (hashIndex > 0) {
                        absUrl = absUrl.substring(0, hashIndex);
                    }
                    internalLinks.add(absUrl);
                } else {
                    // System.out.println("DEBUG: Skipping external/different domain: " + absUrl + " vs " + baseDomain);
                }
            }
        }
        // System.out.println("DEBUG: Extracted " + internalLinks.size() + " internal links.");
        return new ArrayList<>(internalLinks);
    }

    private String stripSessionId(String url) {
        // Removes ;jsessionid=... from the URL
        int sessionIndex = url.indexOf(";jsessionid=");
        if (sessionIndex > 0) {
            int queryIndex = url.indexOf('?', sessionIndex);
            if (queryIndex > 0) {
                // Keep the query parameters after the session ID
                return url.substring(0, sessionIndex) + url.substring(queryIndex);
            } else {
                // No query parameters, just strip the session ID
                return url.substring(0, sessionIndex);
            }
        }
        return url;
    }

    private boolean isCalendarLink(String url) {
        return url.contains("portletaction") || url.contains("start=") || url.contains("showMonth=");
    }

    private boolean isValidCalendarDate(String url) {
        Matcher matcher = CALENDAR_START_PATTERN.matcher(url);
        if (matcher.find()) {
            try {
                int year = Integer.parseInt(matcher.group(1));
                int currentYear = java.time.Year.now().getValue();
                // Allow browsing from 2020 up to next year
                return year >= 2020 && year <= (currentYear + 1);
            } catch (NumberFormatException e) {
                return false;
            }
        }
        // If no date found but it looks like a calendar link, be conservative or allow?
        // Let's allow if no explicit date to parse, to avoid blocking navigation structure.
        return true;
    }

    // Helper method duplicated from UrlUtils to keep logic self-contained or import it.
    // Importing is better.
    private boolean isSameDomain(String baseDomain, String targetUrl) {
        try {
            // baseDomain is already a host string (e.g. "example.com")
            // targetUrl is a full URL (e.g. "https://example.com/foo")
            
            URI target = new URI(targetUrl);
            String targetHost = target.getHost();

            if (baseDomain == null || targetHost == null) {
                return false;
            }

            // Simple check: target host ends with base host (handles subdomains)
            // Or exact match depending on requirement.
            String normalizedBase = baseDomain.startsWith("www.") ? baseDomain.substring(4) : baseDomain;
            String normalizedTarget = targetHost.startsWith("www.") ? targetHost.substring(4) : targetHost;
            
            return normalizedBase.equalsIgnoreCase(normalizedTarget);

        } catch (URISyntaxException e) {
            return false;
        }
    }
}
