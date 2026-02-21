package com.scraper.crawler;

import com.scraper.downloader.ImageDownloader;
import com.scraper.storage.Storage;
import com.scraper.util.UrlUtils;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CrawlerService implements AutoCloseable {

    private static final Logger logger = LoggerFactory.getLogger(CrawlerService.class);
    private static final int MAX_CONCURRENT_REQUESTS = 5; // Reduced from 50 to 5 to avoid rate limiting
    
    private final ExecutorService executorService;
    private final Semaphore semaphore;
    private final PageProcessor pageProcessor;
    private final ImageDownloader imageDownloader;
    private final Storage storage;
    private final Path outputDir;
    
    private final Set<String> visitedUrls = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<String, Path> imageCache = new ConcurrentHashMap<>();
    private final BlockingQueue<String> queue = new LinkedBlockingQueue<>();
    private final AtomicInteger activeTasks = new AtomicInteger(0);

    public CrawlerService(Storage storage, Path outputDir) {
        this.executorService = Executors.newVirtualThreadPerTaskExecutor();
        this.semaphore = new Semaphore(MAX_CONCURRENT_REQUESTS);
        this.pageProcessor = new PageProcessor();
        this.imageDownloader = new ImageDownloader();
        this.storage = storage;
        this.outputDir = outputDir;
    }

    public void start(String seedUrl) {
        // Validate seed
        if (!seedUrl.startsWith("http")) {
            seedUrl = "https://" + seedUrl;
        }
        
        // Add to queue
        queue.offer(seedUrl);
        
        // Start the loop
        logger.info("Starting crawl from: {}", seedUrl);
        // Extract domain properly from seedUrl, handling www. or protocol
        String domain = getDomain(seedUrl);
        
        try {
            while (true) {
                String url = queue.poll(1, TimeUnit.SECONDS);
                
                if (url != null) {
                    // Only process if not visited (atomic check-then-act for Set)
                    if (visitedUrls.add(url)) {
                        activeTasks.incrementAndGet();
                        executorService.submit(() -> processPage(url, domain));
                    }
                } else {
                    // Queue is empty. Check if any tasks are running.
                    if (activeTasks.get() == 0) {
                        logger.info("Queue empty and no active tasks. Crawl complete.");
                        break;
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.warn("Crawler interrupted");
        }
    }

    private static final int MAX_RETRIES = 5;
    private static final long INITIAL_BACKOFF_MS = 5000;

    private void processPage(String url, String baseDomain) {
        try {
            semaphore.acquire(); // Limit concurrency

            Document doc = null;
            int attempt = 0;
            
            while (true) {
                try {
                    logger.info("Processing: {}", url);
                    doc = Jsoup.connect(url)
                            .userAgent("Mozilla/5.0 (compatible; ImageScraper/1.0)")
                            .timeout(30 * 1000) // Increased to 30s
                            .get();
                    break; // Success
                } catch (org.jsoup.UnsupportedMimeTypeException e) {
                    logger.warn("Skipping {} - Unsupported MIME type: {}", url, e.getMessage());
                    return; // Don't retry for wrong content types (e.g. PDF/Image)
                } catch (IOException e) {
                    attempt++;
                    if (attempt > MAX_RETRIES) {
                        logger.error("Failed to fetch {} after {} attempts: {}", url, MAX_RETRIES, e.getMessage());
                        return; // Give up on this page
                    }
                    
                    long backoff = INITIAL_BACKOFF_MS * (long) Math.pow(2, attempt - 1);
                    logger.warn("Error fetching {} (Attempt {}/{}). Retrying in {}ms... Error: {}", 
                            url, attempt, MAX_RETRIES, backoff, e.getMessage());
                    
                    Thread.sleep(backoff);
                }
            }
            
            // 1. Extract and Download Images
            List<String> imageUrls = pageProcessor.extractImageUrls(doc);
            // DEBUG: Log all images found
            // logger.info("Found {} images on page {}", imageUrls.size(), url);
            for (String imgUrl : imageUrls) {
                // Use computeIfAbsent to ensure we only download AND report once per URL.
                // The computation runs atomically (mostly), so only the first thread to process this URL 
                // will trigger the download and the subsequent save.
                imageCache.computeIfAbsent(imgUrl, k -> {
                    // Pass the current page URL as the referrer
                    Optional<Path> localPath = imageDownloader.downloadImage(k, url, outputDir);
                    if (localPath.isPresent()) {
                        // We only save to the report if WE downloaded it (first time discovery).
                        // 'url' here is the source page from the outer scope.
                        storage.save(url, k, localPath.get().getFileName().toString());
                        return localPath.get();
                    }
                    return null; // Don't cache if download failed
                });
            }

            // 2. Extract and Queue Links
            List<String> links = pageProcessor.extractInternalLinks(doc, baseDomain);
            for (String link : links) {
                if (!visitedUrls.contains(link)) {
                    queue.offer(link);
                }
            }

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            logger.error("Unexpected error processing {}: {}", url, e.getMessage());
        } finally {
            semaphore.release();
            activeTasks.decrementAndGet();
        }
    }

    private String getDomain(String url) {
        try {
            URI uri = new URI(url);
            String host = uri.getHost();
            return host.startsWith("www.") ? host.substring(4) : host;
        } catch (Exception e) {
            return url;
        }
    }

    @Override
    public void close() {
        executorService.shutdownNow();
    }
}
