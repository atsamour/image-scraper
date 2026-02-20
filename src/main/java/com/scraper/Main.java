package com.scraper;

import com.scraper.crawler.CrawlerService;
import com.scraper.storage.CsvStorage;
import com.scraper.storage.Storage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

@Command(name = "scraper", mixinStandardHelpOptions = true, version = "1.0",
        description = "Crawls a website and downloads all images.")
public class Main implements Callable<Integer> {

    @Parameters(index = "0", description = "The starting URL to crawl.")
    private String url;

    @Option(names = {"-o", "--output"}, description = "Output directory for images and report.", defaultValue = "output")
    private String outputDir;

    public static void main(String[] args) {
        int exitCode = new CommandLine(new Main()).execute(args);
        System.exit(exitCode);
    }

    @Override
    public Integer call() throws Exception {
        Path output = Paths.get(outputDir);
        if (!Files.exists(output)) {
            Files.createDirectories(output);
        }

        Path csvFile = output.resolve("image_report.csv");
        
        System.out.println("Starting scraper...");
        System.out.println("Target: " + url);
        System.out.println("Output: " + output.toAbsolutePath());

        try (Storage storage = new CsvStorage(csvFile);
             CrawlerService crawler = new CrawlerService(storage, output)) {
            
            long startTime = System.currentTimeMillis();
            crawler.start(url);
            long duration = System.currentTimeMillis() - startTime;
            
            System.out.println("Crawling completed in " + duration / 1000 + " seconds.");
            System.out.println("Report saved to: " + csvFile);
        } catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            e.printStackTrace();
            return 1;
        }

        return 0;
    }
}
