package com.scraper.storage;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CsvStorage implements Storage {

    private static final Logger logger = LoggerFactory.getLogger(CsvStorage.class);
    private final CSVPrinter csvPrinter;
    private final BufferedWriter writer;

    public CsvStorage(Path outputFile) throws IOException {
        boolean fileExists = Files.exists(outputFile);
        
        // Open file in append mode, create if not exists
        this.writer = Files.newBufferedWriter(outputFile,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);

        CSVFormat.Builder builder = CSVFormat.Builder.create(CSVFormat.DEFAULT);
        // We only want to set the header if the file is new, 
        // otherwise we might duplicate headers or have issues with skipping.
        // Actually, if we setHeader(), the printer might try to print it.
        // The robust way: 
        if (!fileExists) {
            builder.setHeader("Source Page URL", "Original Image URL", "Local File Name");
        }
        
        CSVFormat format = builder.build();

        this.csvPrinter = new CSVPrinter(writer, format);
    }

    @Override
    public synchronized void save(String sourcePageUrl, String originalImageUrl, String localFileName) {
        try {
            csvPrinter.printRecord(sourcePageUrl, originalImageUrl, localFileName);
            csvPrinter.flush(); // Ensure data is written immediately (optional, but safer for crashes)
        } catch (IOException e) {
            logger.error("Failed to write record to CSV: {}", e.getMessage());
        }
    }

    @Override
    public synchronized void close() throws IOException {
        csvPrinter.close();
        writer.close();
    }
}
