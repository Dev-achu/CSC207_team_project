package data_access;

import entity.PricePoint;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Arrays;
import java.util.Map;

/** Imports authorized daily closing prices into the application's SQLite cache. */
public final class MarketHistoryImport {
    private MarketHistoryImport() {
    }

    public static void main(String[] args) throws IOException, SQLException {
        boolean yahoo = args.length == 5 && "--yahoo-csv".equals(args[1]);
        if (!yahoo && args.length != 3) {
            throw new IllegalArgumentException("Expected: database-path source-name tsv-file, or "
                    + "database-path --yahoo-csv ticker csv-file retrieved-at");
        }
        DatabaseMarketDataCache cache = new DatabaseMarketDataCache(new DatabaseConnection(Path.of(args[0])));
        int count = yahoo
                ? importYahooCsv(cache, args[2], Path.of(args[3]), Instant.parse(args[4]))
                : importFile(cache, args[1], Path.of(args[2]));
        System.out.println("Processed " + count + " validated closing prices.");
    }

    /** Imports one Yahoo Finance Historical Data export using its Close column. */
    static int importYahooCsv(DatabaseMarketDataCache cache, String ticker, Path file, Instant retrieved)
            throws IOException, SQLException {
        String symbol = canonicalTicker(ticker);
        if ("BRK-A".equals(symbol) || "BRK-B".equals(symbol) || "BF-A".equals(symbol) || "BF-B".equals(symbol)) {
            symbol = symbol.replace('-', '.');
        }
        Map<LocalDate, PricePoint> points = new LinkedHashMap<>();
        try (BufferedReader input = Files.newBufferedReader(file)) {
            String header = input.readLine();
            if (header == null) {
                throw new IOException("The Yahoo Finance CSV is empty.");
            }
            List<String> columns = Arrays.asList(header.replace("\uFEFF", "").split(",", -1));
            int dateColumn = columns.indexOf("Date");
            int closeColumn = columns.indexOf("Close");
            if (dateColumn < 0 || closeColumn < 0 || columns.stream().filter("Close"::equals).count() != 1) {
                throw new IOException("Expected Yahoo Finance Historical Data CSV columns Date and Close.");
            }
            String line;
            int row = 1;
            while ((line = input.readLine()) != null) {
                row++;
                if (line.isBlank()) {
                    continue;
                }
                String[] fields = line.split(",", -1);
                try {
                    if (fields.length != columns.size()) {
                        throw new IllegalArgumentException("Unexpected column count.");
                    }
                    String close = fields[closeColumn].strip();
                    if (close.isEmpty() || "null".equalsIgnoreCase(close)) {
                        continue;
                    }
                    PricePoint price = observation(fields[dateColumn].strip(), close, retrieved);
                    PricePoint previous = points.putIfAbsent(price.getDate(), price);
                    if (previous != null && previous.getClose() != price.getClose()) {
                        throw new IllegalArgumentException("Conflicting closing prices for the same date.");
                    }
                } catch (IllegalArgumentException | java.time.DateTimeException failure) {
                    throw new IOException("Invalid Yahoo Finance observation at line " + row + ".", failure);
                }
            }
        }
        if (points.isEmpty()) {
            throw new IOException("The Yahoo Finance CSV has no usable closing prices.");
        }
        cache.savePrices(symbol, DatabaseMarketDataCache.DAILY, "Yahoo Finance", retrieved,
                new ArrayList<>(points.values()));
        return points.size();
    }

    /** Validates the complete input before saving upserts by ticker and retrieval time. */
    static int importFile(DatabaseMarketDataCache cache, String source, Path file) throws IOException, SQLException {
        String provider = source.strip();
        if (provider.isEmpty() || provider.equalsIgnoreCase(DatabaseMarketDataCache.ALPHA_VANTAGE)
                || provider.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Enter a distinct source name for the authorized import.");
        }
        Map<String, Map<Instant, List<PricePoint>>> batches = new LinkedHashMap<>();
        int count = 0;
        try (BufferedReader input = Files.newBufferedReader(file)) {
            if (!"ticker\ttrading_date\tclose\tretrieved_at".equals(input.readLine())) {
                throw new IOException("Expected TSV header: ticker, trading_date, close, retrieved_at.");
            }
            String line;
            int row = 1;
            while ((line = input.readLine()) != null) {
                row++;
                if (line.isBlank()) {
                    continue;
                }
                try {
                    String[] fields = line.split("\t", -1);
                    if (fields.length != 4) {
                        throw new IllegalArgumentException("Expected four columns.");
                    }
                    String ticker = canonicalTicker(fields[0]);
                    Instant retrieved = Instant.parse(fields[3]);
                    PricePoint point = observation(fields[1], fields[2], retrieved);
                    batches.computeIfAbsent(ticker, key -> new LinkedHashMap<>())
                            .computeIfAbsent(retrieved, key -> new ArrayList<>()).add(point);
                    count++;
                } catch (IllegalArgumentException | java.time.DateTimeException failure) {
                    throw new IOException("Invalid historical observation at line " + row + ".", failure);
                }
            }
        }
        for (Map.Entry<String, Map<Instant, List<PricePoint>>> ticker : batches.entrySet()) {
            for (Map.Entry<Instant, List<PricePoint>> batch : ticker.getValue().entrySet()) {
                cache.savePrices(ticker.getKey(), DatabaseMarketDataCache.DAILY, provider,
                        batch.getKey(), batch.getValue());
            }
        }
        return count;
    }

    /** Matches imported securities to the same symbols used by online lookups. */
    private static String canonicalTicker(String rawTicker) {
        String ticker = AlphaVantageStockDataAccess.canonical(rawTicker);
        if (!ticker.matches("[A-Z0-9][A-Z0-9.:-]{0,23}")) {
            throw new IllegalArgumentException("Invalid ticker.");
        }
        return ticker;
    }

    /** Validates an actual trading date and its positive, finite closing price. */
    private static PricePoint observation(String dateText, String close, Instant retrieved) {
        LocalDate date = LocalDate.parse(dateText);
        if (date.isAfter(retrieved.atOffset(ZoneOffset.UTC).toLocalDate())) {
            throw new IllegalArgumentException("Trading date must be on or before retrieval.");
        }
        return new PricePoint(date, Double.parseDouble(close));
    }
}
