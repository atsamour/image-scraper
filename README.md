# Site Image Scraper

A high-performance, multi-threaded web crawler built with **Java 21** that traverses a website to discover and download all images.

## 🚀 Features

*   **Virtual Threads**: Leverages Java 21's Virtual Threads (`Project Loom`) for massive I/O concurrency without the overhead of traditional OS threads.
*   **Deep Crawling**: Recursively visits all internal links within the same domain.
*   **Smart Extraction**: Finds images in:
    *   Standard `<img>` tags
    *   Responsive `<picture>` and `<source>` tags (`srcset`)
    *   CSS `background-image` styles
    *   Favicons (`<link rel="icon">`)
    *   Open Graph meta tags (`og:image`)
*   **Deduplication**: Automatically handles duplicate image URLs across different pages using content hashing for filenames.
*   **Structured Reporting**: Generates a CSV report mapping source pages to the downloaded images.

## 📋 Prerequisites

*   **Java 21** or higher
*   **Maven 3.6+**

## 🛠️ Building the Project

To build the executable JAR file, run:

```bash
mvn clean package
```

This will create a shaded (fat) JAR in the `target/` directory: `site-image-scraper-1.0-SNAPSHOT.jar`.

## 💻 Usage

Run the scraper using the built JAR file.

### Basic Usage

```bash
java -jar target/site-image-scraper-1.0-SNAPSHOT.jar <URL>
```

Example:
```bash
java -jar target/site-image-scraper-1.0-SNAPSHOT.jar https://books.toscrape.com/
```

### Options

| Flag | Description | Default |
|------|-------------|---------|
| `<URL>` | The starting URL (seed) to crawl. | (Required) |
| `-o`, `--output` | Directory to save images and the CSV report. | `./output` |
| `-h`, `--help` | Show this help message. | |

### Custom Output Directory

```bash
java -jar target/site-image-scraper-1.0-SNAPSHOT.jar https://example.com --output my_images
```

### Saving Logs

To save the console output to a log file for debugging or analysis, use standard shell redirection:

```bash
# Redirect both output and errors to a file
java -jar target/site-image-scraper-1.0-SNAPSHOT.jar https://example.com > scraper.log 2>&1

# Or use tee to see output on screen AND save to file
java -jar target/site-image-scraper-1.0-SNAPSHOT.jar https://example.com | tee scraper.log
```

## 📂 Output Structure

After running the tool, the output directory will contain:

1.  **Images**: Files renamed with a hash of their URL (e.g., `img_a1b2c3d4.jpg`) to prevent filename collisions.
2.  **Report**: `image_report.csv` containing the crawling data.

**CSV Format:**
```csv
Source Page URL,Original Image URL,Local File Name
https://example.com/page1,https://example.com/logo.png,img_5112acb3.png
https://example.com/page2,https://example.com/banner.jpg,img_e145d8e6.jpg
```

## ⚙️ Architecture

*   **CrawlerService**: Orchestrates the crawling process using a work queue and a `VirtualThreadPerTaskExecutor`.
*   **PageProcessor**: Uses **Jsoup** to parse HTML and extract internal links and image references.
*   **ImageDownloader**: Handles HTTP requests to download image bytes efficiently.
*   **Storage**: Writes metadata to a CSV file using **Apache Commons CSV**.

## ⚠️ Disclaimer

This tool is for educational purposes. Please respect `robots.txt` files and terms of service of websites you crawl. The default concurrency limit is set to 50 concurrent requests to be polite to servers.
