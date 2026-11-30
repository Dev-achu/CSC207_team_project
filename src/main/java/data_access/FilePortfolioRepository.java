package data_access;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import entity.AssetClass;
import entity.Portfolio;
import entity.Security;
import entity.Transaction;
import entity.TransactionType;
import use_case.PortfolioDataAccessException;
import use_case.PortfolioRepository;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Saves portfolios to a JSON file so they are still there after the app
 * closes.
 *
 * <p>Only each portfolio's transactions are stored. Holdings are not saved:
 * when the file is loaded, the transactions are added back to a new
 * {@link Portfolio} in their original order, and the entity recalculates the
 * holdings itself. That way the file can never disagree with the entity's
 * rules (e.g. average cost, no overselling).</p>
 *
 * <p>Writes go to a temporary file first, which then replaces the real file,
 * so a crash in the middle of saving cannot leave a half-written file.</p>
 */
public class FilePortfolioRepository implements PortfolioRepository {
    private static final Type RECORD_LIST = new TypeToken<List<PortfolioRecord>>() { }.getType();

    private final Path file;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private Map<String, Portfolio> portfoliosByOwner;

    /**
     * Creates a repository backed by the given file. The file is created on
     * the first save if it does not exist yet.
     *
     * @param file where portfolios are stored, e.g. {@code portfolios.json}
     */
    public FilePortfolioRepository(Path file) {
        this.file = file;
    }

    @Override
    public Portfolio findByOwner(String username) {
        if (username == null) {
            return null;
        }
        return portfolios().get(username);
    }

    @Override
    public void save(Portfolio portfolio) {
        Map<String, Portfolio> portfolios = portfolios();
        portfolios.put(portfolio.getOwnerUsername(), portfolio);
        try {
            write(portfolios);
        } catch (PortfolioDataAccessException e) {
            // Forget unsaved changes so the next read matches what is on disk.
            portfoliosByOwner = null;
            throw e;
        }
    }

    /** Loads the file the first time it is needed, then reuses what was loaded. */
    private Map<String, Portfolio> portfolios() {
        if (portfoliosByOwner == null) {
            portfoliosByOwner = read();
        }
        return portfoliosByOwner;
    }

    private Map<String, Portfolio> read() {
        Map<String, Portfolio> portfolios = new LinkedHashMap<>();
        if (!Files.exists(file)) {
            return portfolios;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            List<PortfolioRecord> records = gson.fromJson(reader, RECORD_LIST);
            if (records != null) {
                for (PortfolioRecord record : records) {
                    Portfolio portfolio = record.toPortfolio();
                    portfolios.put(portfolio.getOwnerUsername(), portfolio);
                }
            }
            return portfolios;
        } catch (IOException | JsonParseException | IllegalArgumentException | DateTimeParseException e) {
            throw new PortfolioDataAccessException("Could not read portfolios from " + file, e);
        }
    }

    private void write(Map<String, Portfolio> portfolios) {
        List<PortfolioRecord> records = new ArrayList<>();
        for (Portfolio portfolio : portfolios.values()) {
            records.add(new PortfolioRecord(portfolio));
        }
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                gson.toJson(records, RECORD_LIST, writer);
            }
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new PortfolioDataAccessException("Could not save portfolios to " + file, e);
        }
    }

    /** How one portfolio is written in the JSON file. */
    private static class PortfolioRecord {
        private String id;
        private String ownerUsername;
        private String name;
        private List<TransactionRecord> transactions;

        private PortfolioRecord() {
            // Used by Gson when reading the file.
        }

        PortfolioRecord(Portfolio portfolio) {
            this.id = portfolio.getId();
            this.ownerUsername = portfolio.getOwnerUsername();
            this.name = portfolio.getName();
            this.transactions = new ArrayList<>();
            for (Transaction transaction : portfolio.getTransactions()) {
                transactions.add(new TransactionRecord(transaction));
            }
        }

        /** Rebuilds the portfolio by adding every transaction back in order. */
        Portfolio toPortfolio() {
            if (ownerUsername == null || ownerUsername.isBlank()) {
                throw new IllegalArgumentException("A saved portfolio has no owner.");
            }
            Portfolio portfolio = new Portfolio(id, ownerUsername, name);
            if (transactions != null) {
                for (TransactionRecord record : transactions) {
                    portfolio.addTransaction(record.toTransaction());
                }
            }
            return portfolio;
        }
    }

    /** How one transaction is written in the JSON file. */
    private static class TransactionRecord {
        private String id;
        private String ticker;
        private String securityName;
        private String assetClass;
        private String type;
        private double quantity;
        private double price;
        private String date;

        private TransactionRecord() {
            // Used by Gson when reading the file.
        }

        TransactionRecord(Transaction transaction) {
            Security security = transaction.getSecurity();
            this.id = transaction.getId();
            this.ticker = security.getTicker();
            this.securityName = security.getName();
            this.assetClass = security.getAssetClass().name();
            this.type = transaction.getType().name();
            this.quantity = transaction.getQuantity();
            this.price = transaction.getPrice();
            this.date = transaction.getDate().toString();
        }

        /** Rebuilds the transaction; missing fields or invalid values are rejected. */
        Transaction toTransaction() {
            if (assetClass == null || type == null || date == null) {
                throw new IllegalArgumentException("A saved transaction is missing its asset class, type or date.");
            }
            Security security = new Security(ticker, securityName, AssetClass.valueOf(assetClass));
            return new Transaction(id, security, TransactionType.valueOf(type),
                    quantity, price, LocalDate.parse(date));
        }
    }
}
