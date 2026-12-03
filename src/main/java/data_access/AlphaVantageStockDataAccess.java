package data_access;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import entity.AssetClass;
import entity.Benchmark;
import entity.PricePoint;
import entity.Security;
import entity.StockMetrics;
import entity.StockSnapshot;
import use_case.InflationDataGateway;
import use_case.dashboard.DashboardStockDataAccessInterface;
import use_case.dashboard.PriceUnavailableException;
import use_case.performance.PerformanceStockDataAccessInterface;
import use_case.rebalance.RebalanceStockDataAccessInterface;
import use_case.stock_lookup.StockDataException;
import use_case.stock_lookup.StockLookupDataAccessInterface;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Fetches and caches Alpha Vantage market data for stock lookup, the portfolio dashboard, performance and rebalancing. */
public final class AlphaVantageStockDataAccess
        implements StockLookupDataAccessInterface, DashboardStockDataAccessInterface,
        RebalanceStockDataAccessInterface, InflationDataGateway, PerformanceStockDataAccessInterface {
    private static final Duration CACHE_DURATION = Duration.ofHours(1);
    private static final Duration CLOSE_REFRESH = Duration.ofHours(18);
    private static final Duration OVERVIEW_REFRESH = Duration.ofDays(7);
    private static final int COMPACT_DAILY_SESSIONS = 100;
    private static final int DAILY_LOOKBACK_DAYS = 140;
    private static final String RATE_LIMIT = "Alpha Vantage's request limit was reached. Try again later.";
    private static final String INVALID_DATA = "Alpha Vantage returned an invalid response.";
    private static final String ACCESS_DENIED = "Alpha Vantage denied the request. Check your API key and plan.";
    private static final String FUNDAMENTALS_UNAVAILABLE = "Fundamentals are unavailable.";

    private static final Set<String> BOND_TICKERS = Set.of(
            "BND", "BNDX", "TLT", "AGG", "IEF", "SHY", "LQD", "HYG", "TIP",
            "VGIT", "VGLT", "VGSH", "VCIT", "VCSH", "GOVT", "MUB", "EMB", "ZAG", "ZAG.TO", "XBB", "XBB.TO");
    private static final Set<String> COMMODITY_TICKERS = Set.of(
            "GLD", "GLDM", "IAU", "SLV", "GSG", "DBC", "PDBC", "USO", "UNG",
            "DBA", "CPER", "PPLT", "BNO", "CORN", "WEAT", "SOYB");
    private static final Set<String> CASH_TICKERS = Set.of(
            "CASH", "BIL", "SGOV", "SHV", "USFR", "SPAXX", "TFLO", "GBIL", "USD", "CAD", "PSA.TO", "CSAV.TO");

    private final String apiKey;
    private final Clock clock;
    private final ResponseSource source;
    private final DatabaseMarketDataCache database;
    private Instant retryAfter = Instant.MIN;
    private String retryMessage = RATE_LIMIT;
    private final Map<String, Cached<PricePoint>> quotes = new HashMap<>();
    private final Map<String, Cached<Result>> lookups = new HashMap<>();
    private Cached<List<PricePoint>> cpiSeries;
    private final Map<String, Cached<List<PricePoint>>> dailyHistories = new HashMap<>();
    private final Map<String, Cached<List<PricePoint>>> weeklyHistories = new HashMap<>();

    public AlphaVantageStockDataAccess(String apiKey) {
        this(apiKey, Clock.systemUTC(), new HttpResponseSource());
    }

    AlphaVantageStockDataAccess(String apiKey, Clock clock, ResponseSource source) {
        this(apiKey, clock, source, null);
    }

    /** Enables SQLite market data for both online and offline sessions. */
    public AlphaVantageStockDataAccess(String apiKey, DatabaseMarketDataCache database) {
        this(apiKey, Clock.systemUTC(), new HttpResponseSource(), database);
    }

    AlphaVantageStockDataAccess(String apiKey, Clock clock, ResponseSource source, DatabaseMarketDataCache database) {
        this.apiKey = apiKey == null ? "" : apiKey.strip();
        this.clock = clock;
        this.source = source;
        this.database = database;
    }

    /** Returns a quote and daily history even when the fundamentals request fails. */
    @Override
    public synchronized Result lookup(String ticker) throws StockDataException {
        if (database != null) {
            return lookupWithStorage(canonical(ticker));
        }
        Cached<Result> previous = lookups.get(ticker);
        if (isFresh(previous)) {
            return previous.value;
        }

        try {
            PricePoint latest = fetchQuote(ticker);
            List<PricePoint> daily = fetchHistory(ticker, false);

            // An empty overview lets the metric parser mark each missing value as unavailable.
            JsonObject overview = new JsonObject();
            String fundamentalsWarning = "";
            try {
                overview = request("OVERVIEW", ticker);
                if (overview.isEmpty()) {
                    fundamentalsWarning = FUNDAMENTALS_UNAVAILABLE;
                }
            } catch (StockDataException failure) {
                fundamentalsWarning = FUNDAMENTALS_UNAVAILABLE + " " + failure.getMessage();
            }
            String name = field(overview, "Name");
            String resolvedName = name.isBlank() ? ticker : name;
            Security security = new Security(ticker, resolvedName, inferAssetClass(ticker, resolvedName));
            // Use the company name for display while keeping the cached prices reusable.
            List<PricePoint> history = new ArrayList<>();
            for (PricePoint point : daily) {
                history.add(new PricePoint(security, point.getDate(), point.getClose()));
            }
            StockMetrics metrics = new StockMetrics(number(overview, "PERatio"),
                    number(overview, "52WeekLow"), number(overview, "52WeekHigh"));
            if (fundamentalsWarning.isEmpty() && metrics.getPriceToEarnings().isEmpty()
                    && metrics.getWeek52Low().isEmpty() && metrics.getWeek52High().isEmpty()) {
                fundamentalsWarning = FUNDAMENTALS_UNAVAILABLE;
            }
            PricePoint quote = new PricePoint(security, latest.getDate(), latest.getClose());
            StockSnapshot snapshot = new StockSnapshot(quote, history, metrics);
            Result result = new Result(snapshot, "", fundamentalsWarning);
            lookups.put(ticker, new Cached<>(result, clock.instant()));
            return result;
        } catch (StockDataException failure) {
            if (previous == null) {
                throw failure;
            }
            return new Result(previous.value.getSnapshot(), failure.getMessage(),
                    previous.value.getFundamentalsWarning());
        }
    }

    /** Builds a lookup from a single real daily series and independently refreshed fundamentals. */
    private Result lookupWithStorage(String ticker) throws StockDataException {
        String provider = DatabaseMarketDataCache.ALPHA_VANTAGE;
        String daily = DatabaseMarketDataCache.DAILY;
        LocalDate today = LocalDate.now(clock);
        List<PricePoint> history = savedPrices(ticker, daily, provider, today.minusMonths(5), today);
        boolean saved = !history.isEmpty() && freshPrice(ticker, daily);
        String reason = "";
        if (!saved) {
            try {
                history = fetchHistory(ticker, false);
                history = inRange(history, today.minusMonths(5), today);
            } catch (StockDataException failure) {
                if (Thread.currentThread().isInterrupted()) {
                    throw failure;
                }
                reason = failure.getMessage();
                if (history.isEmpty() && dailyHistories.containsKey(ticker)) {
                    history = dailyHistories.get(ticker).value;
                }
                if (history.isEmpty()) {
                    history = savedPrices(ticker, daily, provider, LocalDate.of(1900, 1, 1), today);
                }
                String importedProvider = importSource(ticker);
                List<PricePoint> imported = savedPrices(ticker, daily, importedProvider,
                        LocalDate.of(1900, 1, 1), today);
                if (isNewer(lastPoint(imported), lastPoint(history))) {
                    provider = importedProvider;
                    history = imported;
                }
                saved = true;
            }
        }
        PricePoint lastClose = lastPoint(history);
        if (provider.equals(DatabaseMarketDataCache.ALPHA_VANTAGE)) {
            List<PricePoint> priorQuotes = savedPrices(ticker, DatabaseMarketDataCache.QUOTE,
                    provider, today.minusYears(1), today);
            PricePoint priorQuote = lastPoint(priorQuotes);
            if (isNewer(priorQuote, lastClose)) {
                lastClose = priorQuote;
                saved = true;
            }
        }
        if (lastClose == null) {
            throw new StockDataException((reason + " No saved prices are available for " + ticker + ".").strip());
        }
        DatabaseMarketDataCache.Overview previous = savedOverview(ticker);
        JsonObject overview = previous == null ? new JsonObject() : JsonParser.parseString(previous.payload).getAsJsonObject();
        String fundamentalsNotice = previous == null ? "" : "Fundamentals saved on " + previous.retrieved + ".";
        if (provider.equals(DatabaseMarketDataCache.ALPHA_VANTAGE)
                && (previous == null || !clock.instant().isBefore(previous.retrieved.plus(OVERVIEW_REFRESH)))
                && reason.isEmpty()) {
            try {
                JsonObject response = request("OVERVIEW", ticker);
                if (!response.isEmpty()) {
                    overview = response;
                    saveOverview(ticker, overview);
                    fundamentalsNotice = "";
                }
            } catch (StockDataException failure) {
                if (Thread.currentThread().isInterrupted()) {
                    throw failure;
                }
                fundamentalsNotice = fundamentalsNotice.isEmpty() ? failure.getMessage() : fundamentalsNotice;
            }
        }
        String name = field(overview, "Name");
        Security security = new Security(ticker, name.isBlank() ? ticker : name, inferAssetClass(ticker, name));
        List<PricePoint> points = new ArrayList<>();
        for (PricePoint point : history.subList(Math.max(0, history.size() - 100), history.size())) {
            points.add(new PricePoint(security, point.getDate(), point.getClose()));
        }
        StockMetrics metrics = new StockMetrics(number(overview, "PERatio"),
                number(overview, "52WeekLow"), number(overview, "52WeekHigh"));
        if (metrics.getPriceToEarnings().isEmpty() && metrics.getWeek52Low().isEmpty()
                && metrics.getWeek52High().isEmpty()) {
            fundamentalsNotice = (FUNDAMENTALS_UNAVAILABLE + " " + fundamentalsNotice).strip();
        }
        String sourceNotice = "Source: " + provider + (saved ? " (saved closing prices)." : " (end-of-day closes).");
        if (!reason.isEmpty()) {
            sourceNotice += " " + reason;
        }
        PricePoint quote = new PricePoint(security, lastClose.getDate(), lastClose.getClose());
        return new Result(new StockSnapshot(quote, points, metrics),
                "", fundamentalsNotice, false, sourceNotice);
    }

    /** Maps Toronto aliases to the symbol used by both the provider and SQLite. */
    static String canonical(String ticker) {
        String symbol = ticker == null ? "" : ticker.strip().toUpperCase(Locale.ROOT);
        if ("XIU".equals(symbol)) {
            return "XIU.TRT";
        }
        return symbol.endsWith(".TO") ? symbol.substring(0, symbol.length() - 3) + ".TRT" : symbol;
    }

    @Override
    public synchronized Security findSecurity(String ticker) {
        if (database != null) {
            String symbol = canonical(ticker);
            try {
                getMarketPrice(symbol);
                DatabaseMarketDataCache.Overview overview = savedOverview(symbol);
                String name = overview == null ? symbol
                        : field(JsonParser.parseString(overview.payload).getAsJsonObject(), "Name");
                return new Security(ticker, name.isBlank() ? ticker : name, inferAssetClass(symbol, name));
            } catch (PriceUnavailableException failure) {
                return null;
            }
        }
        Cached<Result> known = lookups.get(ticker);
        if (known != null) {
            return known.value.getSnapshot().getQuote().getSecurity();
        }

        try {
            return fetchQuote(ticker).getSecurity();
        } catch (StockDataException failure) {
            Cached<PricePoint> previous = quotes.get(ticker);
            return previous == null ? null : previous.value.getSecurity();
        }
    }

    @Override
    public synchronized double getCurrentPrice(String ticker) throws PriceUnavailableException {
        return getMarketPrice(ticker).close;
    }

    /** Resolves a fresh or saved closing price without presenting stale data as current. */
    @Override
    public synchronized Price getMarketPrice(String ticker) throws PriceUnavailableException {
        if (database != null) {
            String symbol = canonical(ticker);
            String provider = DatabaseMarketDataCache.ALPHA_VANTAGE;
            LocalDate today = LocalDate.now(clock);
            LocalDate start = LocalDate.of(1900, 1, 1);
            List<PricePoint> daily = savedPrices(symbol, DatabaseMarketDataCache.DAILY, provider, start, today);
            List<PricePoint> quote = savedPrices(symbol, DatabaseMarketDataCache.QUOTE, provider, start, today);
            PricePoint best = latest(daily, quote);
            boolean freshDaily = !daily.isEmpty() && freshPrice(symbol, DatabaseMarketDataCache.DAILY);
            boolean freshQuote = !quote.isEmpty() && freshPrice(symbol, DatabaseMarketDataCache.QUOTE);
            if (best != null && (freshDaily || freshQuote)) {
                return new Price(best.getClose(), true);
            }
            try {
                PricePoint online = fetchQuote(symbol);
                return new Price(online.getClose(), !online.getDate().isAfter(today.minusDays(4)));
            } catch (StockDataException failure) {
                if (!Thread.currentThread().isInterrupted()) {
                    if (best == null) {
                        best = latest(savedPrices(symbol, DatabaseMarketDataCache.DAILY, importSource(symbol),
                                start, today), List.of());
                    }
                    if (best != null) {
                        return new Price(best.getClose(), true);
                    }
                }
                throw new PriceUnavailableException(failure.getMessage());
            }
        }
        try {
            return new Price(fetchQuote(ticker).getClose(), false);
        } catch (StockDataException failure) {
            throw new PriceUnavailableException(failure.getMessage());
        }
    }

    private PricePoint latest(List<PricePoint> first, List<PricePoint> second) {
        PricePoint left = lastPoint(first);
        PricePoint right = lastPoint(second);
        return isNewer(right, left) ? right : left;
    }

    private PricePoint lastPoint(List<PricePoint> prices) {
        return prices.isEmpty() ? null : prices.get(prices.size() - 1);
    }

    private boolean isNewer(PricePoint candidate, PricePoint current) {
        return candidate != null && (current == null || candidate.getDate().isAfter(current.getDate()));
    }

    /** Uses traded ETF closes as proxies for the supported market indexes. */
    @Override
    public Benchmark getBenchmarkSeries(String benchmarkSymbol, LocalDate startDate, LocalDate endDate) {
        if (benchmarkSymbol == null || benchmarkSymbol.isBlank()) {
            return null;
        }
        String name = benchmarkSymbol.strip();
        String ticker = name.toUpperCase(Locale.ROOT);
        switch (ticker) {
            case "S&P 500":
            case "SPY":
                ticker = "SPY";
                name = "S&P 500 (SPY)";
                break;
            case "TSX":
            case "XIU":
            case "XIU.TO":
            case "XIU.TRT":
                ticker = "XIU.TRT";
                name = "S&P/TSX 60 (XIU)";
                break;
            default:
                break;
        }
        List<PricePoint> history = getPriceHistory(ticker, startDate, endDate);
        return history.isEmpty() ? null : new Benchmark(name, ticker, history);
    }

    /** Returns in-range closes, reusing cached history when a refresh fails. */
    @Override
    public synchronized List<PricePoint> getPriceHistory(String ticker, LocalDate startDate, LocalDate endDate) {
        if (ticker == null || ticker.isBlank() || startDate == null || endDate == null
                || startDate.isAfter(endDate)) {
            return List.of();
        }
        String symbol = ticker.strip().toUpperCase(Locale.ROOT);
        if (database != null) {
            return storedHistory(canonical(symbol), startDate, endDate);
        }
        if ("XIU".equals(symbol) || "XIU.TO".equals(symbol)) {
            symbol = "XIU.TRT";
        }
        // A compact series covers about 20 weeks. Use weekly data directly for older ranges.
        boolean weekly = startDate.isBefore(LocalDate.now(clock).minusDays(DAILY_LOOKBACK_DAYS));
        List<PricePoint> history = historyForPerformance(symbol, weekly);
        if (!weekly && history.size() >= COMPACT_DAILY_SESSIONS
                && startDate.isBefore(history.get(0).getDate()) && !Thread.currentThread().isInterrupted()) {
            List<PricePoint> weeklyPoints = inRange(historyForPerformance(symbol, true), startDate, endDate);
            if (!weeklyPoints.isEmpty()) {
                return weeklyPoints;
            }
        }
        return inRange(history, startDate, endDate);
    }

    @Override
    public boolean requiresCoverageCheck() {
        return database != null;
    }

    /** Reuses local observations for the requested range before attempting another download. */
    private List<PricePoint> storedHistory(String symbol, LocalDate start, LocalDate end) {
        String sourceName = DatabaseMarketDataCache.ALPHA_VANTAGE;
        String daily = DatabaseMarketDataCache.DAILY;
        String weekly = DatabaseMarketDataCache.WEEKLY;
        LocalDate today = LocalDate.now(clock);
        List<PricePoint> dailyPoints = savedPrices(symbol, daily, sourceName, start, end);
        if (coversRange(dailyPoints, start, end)
                && (end.isBefore(today.minusDays(4)) || freshPrice(symbol, daily))) {
            return dailyPoints;
        }
        boolean longRange = start.isBefore(today.minusDays(DAILY_LOOKBACK_DAYS));
        String interval = longRange ? weekly : daily;
        List<PricePoint> saved = longRange ? savedPrices(symbol, weekly, sourceName, start, end) : dailyPoints;
        List<PricePoint> imported = savedPrices(symbol, daily, importSource(symbol), start, end);
        if (saved.isEmpty() || !freshPrice(symbol, interval)) {
            try {
                List<PricePoint> updated = inRange(fetchHistory(symbol, longRange), start, end);
                if (!updated.isEmpty()) {
                    saved = updated;
                }
            } catch (StockDataException failure) {
                if (Thread.currentThread().isInterrupted()) {
                    return List.of();
                }
            }
        }
        if (coversRange(imported, start, end) && !coversRange(saved, start, end)) {
            return imported;
        }
        return saved.isEmpty() ? (dailyPoints.isEmpty() ? imported : dailyPoints) : saved;
    }

    private boolean coversRange(List<PricePoint> points, LocalDate start, LocalDate end) {
        return !points.isEmpty() && !points.get(0).getDate().isAfter(start.plusDays(7))
                && !points.get(points.size() - 1).getDate().isBefore(end.minusDays(7));
    }

    /** Falls back to the last successful series for the requested interval. */
    private List<PricePoint> historyForPerformance(String symbol, boolean weekly) {
        try {
            return fetchHistory(symbol, weekly);
        } catch (StockDataException failure) {
            Cached<List<PricePoint>> previous = (weekly ? weeklyHistories : dailyHistories).get(symbol);
            return previous == null ? List.of() : previous.value;
        }
    }

    /** Keeps closes on or between the two requested dates. */
    private List<PricePoint> inRange(List<PricePoint> history, LocalDate startDate, LocalDate endDate) {
        List<PricePoint> points = new ArrayList<>();
        for (PricePoint point : history) {
            if (!point.getDate().isBefore(startDate) && !point.getDate().isAfter(endDate)) {
                points.add(point);
            }
        }
        return List.copyOf(points);
    }

    /** Reuses cached closes or fetches and stores the full daily or weekly response for this ticker. */
    private List<PricePoint> fetchHistory(String ticker, boolean weekly) throws StockDataException {
        Map<String, Cached<List<PricePoint>>> histories = weekly ? weeklyHistories : dailyHistories;
        Cached<List<PricePoint>> cached = histories.get(ticker);
        if (isFresh(cached)) {
            return cached.value;
        }
        String function = weekly ? "TIME_SERIES_WEEKLY" : "TIME_SERIES_DAILY";
        String series = weekly ? "Weekly Time Series" : "Time Series (Daily)";
        JsonObject data = child(request(function, ticker), series);
        if (data.isEmpty()) {
            throw new StockDataException("Price history is unavailable for " + ticker + ".");
        }
        List<PricePoint> history = parseHistory(data, new Security(ticker, ticker, inferAssetClass(ticker, ticker)));
        savePrices(ticker, weekly ? DatabaseMarketDataCache.WEEKLY : DatabaseMarketDataCache.DAILY, history);
        histories.put(ticker, new Cached<>(history, clock.instant()));
        return history;
    }

    @Override
    public synchronized Benchmark getCpiSeries(LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null || startDate.isAfter(endDate)) {
            return null;
        }
        List<PricePoint> allPoints;
        try {
            allPoints = fetchCpiPoints();
        } catch (StockDataException failure) {
            if (cpiSeries == null) {
                return null;
            }
            allPoints = cpiSeries.value;
        }
        List<PricePoint> inRange = new ArrayList<>();
        for (PricePoint point : allPoints) {
            if (!point.getDate().isBefore(startDate) && !point.getDate().isAfter(endDate)) {
                inRange.add(point);
            }
        }
        if (inRange.isEmpty()) {
            return null;
        }
        return new Benchmark("CPI", "CPI", inRange);
    }

    private List<PricePoint> fetchCpiPoints() throws StockDataException {
        if (isFresh(cpiSeries)) {
            return cpiSeries.value;
        }
        if (apiKey.isBlank()) {
            throw new StockDataException("Set ALPHAVANTAGE_API_KEY to look up CPI data.");
        }
        checkRetryWindow();
        URI uri = URI.create("https://www.alphavantage.co/query?function=CPI&interval=monthly&apikey="
                + encode(apiKey));
        try {
            JsonElement payload = JsonParser.parseString(source.fetch(uri));
            if (!payload.isJsonObject()) {
                throw new StockDataException(INVALID_DATA);
            }
            JsonObject data = payload.getAsJsonObject();
            checkProviderMessage(data, "CPI", "CPI");
            JsonElement dataArray = data.get("data");
            if (dataArray == null || !dataArray.isJsonArray()) {
                throw new StockDataException(INVALID_DATA);
            }
            List<PricePoint> points = parseCpiPoints(dataArray.getAsJsonArray());
            if (points.isEmpty()) {
                throw new StockDataException(INVALID_DATA);
            }
            cpiSeries = new Cached<>(points, clock.instant());
            return points;
        } catch (RateLimitException failure) {
            pauseRequests(failure);
            throw failure;
        } catch (IOException failure) {
            throw new StockDataException("Could not reach Alpha Vantage. Check your connection and try again.");
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new StockDataException("The CPI data request was interrupted.");
        } catch (JsonParseException failure) {
            throw new StockDataException(INVALID_DATA);
        }
    }

    private static List<PricePoint> parseCpiPoints(JsonArray rows) throws StockDataException {
        List<PricePoint> points = new ArrayList<>();
        try {
            for (JsonElement element : rows) {
                if (!element.isJsonObject()) {
                    throw new StockDataException(INVALID_DATA);
                }
                JsonObject row = element.getAsJsonObject();
                String dateText = field(row, "date");
                Double value = number(row, "value");
                if (!dateText.isEmpty() && value != null && value > 0) {
                    points.add(new PricePoint(LocalDate.parse(dateText), value));
                }
            }
        } catch (DateTimeParseException | IllegalArgumentException failure) {
            throw new StockDataException(INVALID_DATA);
        }
        points.sort(Comparator.comparing(PricePoint::getDate));
        return points;
    }

    /** Reuses a fresh quote or fetches the latest close and trading date. */
    private PricePoint fetchQuote(String ticker) throws StockDataException {
        Cached<PricePoint> previous = quotes.get(ticker);
        if (isFresh(previous)) {
            return previous.value;
        }

        JsonObject response = request("GLOBAL_QUOTE", ticker);
        JsonObject data = child(response, "Global Quote");
        if (data.isEmpty()) {
            throw new StockDataException("Ticker not found: " + ticker + ".");
        }

        try {
            Security security = new Security(ticker, ticker, inferAssetClass(ticker, ticker));
            LocalDate date = LocalDate.parse(field(data, "07. latest trading day"));
            PricePoint quote = new PricePoint(security, date, price(data, "05. price"));
            savePrices(ticker, DatabaseMarketDataCache.QUOTE, List.of(quote));
            quotes.put(ticker, new Cached<>(quote, clock.instant()));
            return quote;
        } catch (DateTimeParseException | IllegalArgumentException failure) {
            throw new StockDataException(INVALID_DATA);
        }
    }

    static AssetClass inferAssetClass(String ticker, String name) {
        String upperTicker = ticker == null ? "" : ticker.strip().toUpperCase(Locale.ROOT);
        if (upperTicker.endsWith(".TRT")) {
            upperTicker = upperTicker.substring(0, upperTicker.length() - 4) + ".TO";
        }
        if (BOND_TICKERS.contains(upperTicker)) {
            return AssetClass.BOND;
        }
        if (COMMODITY_TICKERS.contains(upperTicker)) {
            return AssetClass.COMMODITY;
        }
        if (CASH_TICKERS.contains(upperTicker)) {
            return AssetClass.CASH;
        }
        String lowerName = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (lowerName.contains("bond") || lowerName.contains("treasury") || lowerName.contains("fixed income")) {
            return AssetClass.BOND;
        }
        if (lowerName.contains("gold") || lowerName.contains("silver") || lowerName.contains("commodity")) {
            return AssetClass.COMMODITY;
        }
        if (lowerName.contains("money market") || lowerName.contains("cash")) {
            return AssetClass.CASH;
        }
        return AssetClass.STOCK;
    }

    /** Validates daily closes and sorts them oldest first for the chart. */
    private List<PricePoint> parseHistory(JsonObject daily, Security security) throws StockDataException {
        List<PricePoint> history = new ArrayList<>();
        try {
            for (Map.Entry<String, JsonElement> entry : daily.entrySet()) {
                LocalDate date = LocalDate.parse(entry.getKey());
                JsonObject row = child(daily, entry.getKey());
                history.add(new PricePoint(security, date, price(row, "4. close")));
            }
        } catch (DateTimeParseException | IllegalArgumentException failure) {
            throw new StockDataException(INVALID_DATA);
        }
        history.sort(Comparator.comparing(PricePoint::getDate));
        return history;
    }

    /** Sends a provider request and translates failures into user-facing messages. */
    private JsonObject request(String function, String ticker) throws StockDataException {
        if (apiKey.isBlank()) {
            throw new StockDataException("Set ALPHAVANTAGE_API_KEY to look up stocks.");
        }
        checkRetryWindow();

        URI uri = URI.create("https://www.alphavantage.co/query?function=" + function
                + "&symbol=" + encode(ticker) + "&apikey=" + encode(apiKey));
        try {
            JsonElement payload = JsonParser.parseString(source.fetch(uri));
            if (!payload.isJsonObject()) {
                throw new StockDataException(INVALID_DATA);
            }
            JsonObject data = payload.getAsJsonObject();
            checkProviderMessage(data, function, ticker);
            return data;
        } catch (RateLimitException failure) {
            pauseRequests(failure);
            throw failure;
        } catch (IOException failure) {
            throw new StockDataException("Could not reach Alpha Vantage. Check your connection and try again.");
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new StockDataException("The stock data request was interrupted.");
        } catch (JsonParseException failure) {
            throw new StockDataException(INVALID_DATA);
        }
    }

    private void checkProviderMessage(JsonObject data, String function, String ticker)
            throws StockDataException {
        String information = (field(data, "Information") + " " + field(data, "Note")).toLowerCase(Locale.ROOT);
        if (information.contains("per day") || information.contains("daily limit")
                || information.contains("daily quota")) {
            throw new RateLimitException(Duration.ofHours(24),
                    "Alpha Vantage's daily request limit was reached.");
        }
        if (data.has("Note") || information.contains("rate limit")
                || information.contains("requests per") || information.contains("call frequency")) {
            throw new RateLimitException(Duration.ofMinutes(1), RATE_LIMIT);
        }
        if (data.has("Information")) {
            throw new StockDataException(ACCESS_DENIED);
        }
        if (data.has("Error Message")) {
            if ("GLOBAL_QUOTE".equals(function)) {
                throw new StockDataException("Ticker not found: " + ticker + ".");
            }
            throw new StockDataException("Alpha Vantage rejected " + function + " for " + ticker + ".");
        }
    }

    private void checkRetryWindow() throws StockDataException {
        if (Thread.currentThread().isInterrupted()) {
            throw new StockDataException("The market data request was interrupted.");
        }
        if (clock.instant().isBefore(retryAfter)) {
            throw new StockDataException(retryMessage);
        }
    }

    private void pauseRequests(RateLimitException failure) {
        retryAfter = clock.instant().plus(failure.wait);
        retryMessage = failure.getMessage();
    }

    private List<PricePoint> savedPrices(String ticker, String interval, String provider, LocalDate start, LocalDate end) {
        if (provider.isEmpty()) {
            return List.of();
        }
        try {
            Security security = new Security(ticker, ticker, inferAssetClass(ticker, ticker));
            List<PricePoint> points = new ArrayList<>();
            for (PricePoint point : database.prices(ticker, interval, provider, start, end)) {
                points.add(new PricePoint(security, point.getDate(), point.getClose()));
            }
            return points;
        } catch (SQLException | IllegalArgumentException | DateTimeParseException failure) {
            return List.of();
        }
    }

    private boolean freshPrice(String ticker, String interval) {
        try {
            return clock.instant().isBefore(database.lastPriceRetrieval(ticker, interval).plus(CLOSE_REFRESH));
        } catch (SQLException failure) {
            return false;
        }
    }

    private String importSource(String ticker) {
        try {
            return database.importSource(ticker);
        } catch (SQLException failure) {
            return "";
        }
    }

    private DatabaseMarketDataCache.Overview savedOverview(String ticker) {
        try {
            return database.overview(ticker);
        } catch (SQLException failure) {
            return null;
        }
    }

    private void saveOverview(String ticker, JsonObject overview) {
        try {
            database.saveOverview(ticker, clock.instant(), overview.toString());
        } catch (SQLException failure) {
            // A valid online response remains usable while SQLite is unavailable.
        }
    }

    private void savePrices(String ticker, String interval, List<PricePoint> points) {
        if (database != null) {
            try {
                database.savePrices(ticker, interval, DatabaseMarketDataCache.ALPHA_VANTAGE, clock.instant(), points);
            } catch (SQLException failure) {
                // The in-memory cache still serves this session if the local database is unavailable.
            }
        }
    }

    private boolean isFresh(Cached<?> cached) {
        return cached != null && clock.instant().isBefore(cached.fetchedAt.plus(CACHE_DURATION));
    }

    private static JsonObject child(JsonObject parent, String key) {
        JsonElement value = parent.get(key);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : new JsonObject();
    }

    private static String field(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString().strip() : "";
    }

    private static Double number(JsonObject object, String key) {
        try {
            double parsed = Double.parseDouble(field(object, key));
            return Double.isFinite(parsed) ? parsed : null;
        } catch (NumberFormatException failure) {
            return null;
        }
    }

    private static double price(JsonObject object, String key) {
        Double value = number(object, key);
        if (value == null || value <= 0) {
            throw new IllegalArgumentException("Invalid price.");
        }
        return value;
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    /** Reuses a client across requests for the lifetime of the application. */
    private static final class HttpResponseSource implements ResponseSource {
        private static final HttpClient CLIENT = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(8))
                .build();

        @Override
        public String fetch(URI uri) throws IOException, InterruptedException, StockDataException {
            HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(12)).GET().build();
            HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 429) {
                Duration wait = Duration.ofSeconds(retrySeconds(response));
                throw new RateLimitException(wait, RATE_LIMIT);
            }
            if (response.statusCode() == 401 || response.statusCode() == 403) {
                throw new StockDataException(ACCESS_DENIED);
            }
            if (response.statusCode() != 200) {
                throw new StockDataException("Alpha Vantage is unavailable (HTTP " + response.statusCode() + ").");
            }
            return response.body();
        }

        private long retrySeconds(HttpResponse<String> response) {
            try {
                return Math.max(1, response.headers().firstValueAsLong("Retry-After").orElse(60));
            } catch (NumberFormatException failure) {
                return 60;
            }
        }
    }

    private static final class RateLimitException extends StockDataException {
        private final Duration wait;

        RateLimitException(Duration wait, String message) {
            super(message);
            this.wait = wait;
        }
    }

    /** Lets tests supply API responses without a network call. */
    @FunctionalInterface
    interface ResponseSource {
        String fetch(URI uri) throws IOException, InterruptedException, StockDataException;
    }

    private static final class Cached<T> {
        private final T value;
        private final Instant fetchedAt;

        Cached(T value, Instant fetchedAt) {
            this.value = value;
            this.fetchedAt = fetchedAt;
        }
    }
}
