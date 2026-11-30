package app;

import data_access.AlphaVantageStockDataAccess;
import data_access.DatabaseConnection;
import data_access.DatabaseInflationDataGateway;
import data_access.DatabaseMarketDataCache;
import data_access.DatabasePortfolioRepository;
import data_access.DatabaseUserRepository;
import data_access.DemoInflationDataGateway;
import data_access.DemoStockDataAccess;
import data_access.FallbackStockDataAccess;
import data_access.MarketHistoryImport;
import data_access.account.Pbkdf2PasswordHasher;
import entity.Transaction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import view.account.AccountViewManager;

import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end integration test driving all five use cases (Account &amp; Session,
 * Portfolio Dashboard, Stock Lookup &amp; Evaluator, Performance vs. Benchmark
 * &amp; Inflation, and Rebalancing Planner) through the unified GUI backed by
 * SQLite persistence.
 */
class AppIntegrationTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 20);
    private static final LocalDate YEAR_AGO = TODAY.minusYears(1);

    @TempDir
    Path tempDir;

    @Test
    void allFiveUseCasesWorkEndToEndAndPersistAcrossSessions() throws Exception {
        DatabaseConnection database = new DatabaseConnection(tempDir.resolve("integrated.db"));
        DatabaseUserRepository users = new DatabaseUserRepository(database);
        DatabasePortfolioRepository portfolios = new DatabasePortfolioRepository(database);
        DatabaseInflationDataGateway cpiGateway = new DatabaseInflationDataGateway(database);
        DemoStockDataAccess demoStock = new DemoStockDataAccess(TODAY);
        FallbackStockDataAccess marketData = new FallbackStockDataAccess(
                new AlphaVantageStockDataAccess(""), demoStock, cpiGateway, new DemoInflationDataGateway(TODAY));

        AccountViewManager screens = onEdt(() -> AccountApp.createScreens(
                users, new Pbkdf2PasswordHasher(), portfolios,
                marketData, marketData, marketData, marketData, marketData));

        // 1. UC1: Sign up a new user ("alice") -> lands on the Dashboard tab.
        click(screens, "toSignupButton");
        type(screens, "signupUsername", "alice");
        type(screens, "signupPassword", "secret123");
        click(screens, "signupButton");

        assertEquals("logged in", onEdt(screens::getCurrentScreen));
        assertEquals("Logged in as alice", text(screens, "greeting"));
        JTabbedPane tabs = onEdt(() -> (JTabbedPane) find(screens, "featureTabs"));
        assertEquals(0, onEdt(tabs::getSelectedIndex));
        assertEquals("$0.00", text(screens, "dashboardTotal"));

        // 2. UC2: Add STOCK (AAPL) and BOND (BND) transactions in the Portfolio Dashboard.
        recordDashboardBuy(screens, "AAPL", "20", "150", YEAR_AGO.toString());
        recordDashboardBuy(screens, "BND", "25", "70", YEAR_AGO.toString());

        // AAPL: 20 * $190 = $3,800; BND: 25 * $72 = $1,800; Total = $5,600.00
        assertEquals("$5,600.00", text(screens, "dashboardTotal"));
        assertEquals("2 holdings", text(screens, "dashboardHoldingsCount"));
        JTable holdingsTable = onEdt(() -> (JTable) find(screens, "dashboardHoldings"));
        assertEquals(2, onEdt(holdingsTable::getRowCount));

        // 3. UC3: Switch to Stock Lookup tab and look up GLD.
        onEdt(() -> {
            tabs.setSelectedIndex(1);
            return null;
        });
        CountDownLatch lookupFinished = new CountDownLatch(1);
        onEdt(() -> {
            JButton addBtn = (JButton) find(screens, "lookupAddButton");
            addBtn.addPropertyChangeListener("enabled", event -> {
                if (Boolean.TRUE.equals(event.getNewValue())) {
                    lookupFinished.countDown();
                }
            });
            ((JTextField) find(screens, "lookupTicker")).setText("GLD");
            ((JButton) find(screens, "lookupSearchButton")).doClick();
            return null;
        });
        assertTrue(lookupFinished.await(5, TimeUnit.SECONDS));
        assertEquals("GLD - SPDR Gold Shares", text(screens, "lookupSecurity"));
        assertTrue(text(screens, "lookupQuote").startsWith("Latest close: 240.00"));
        assertTrue(text(screens, "lookupStatus").contains("simulated demo prices"));
        click(screens, "lookupAddButton");
        type(screens, "lookupPurchaseShares", "NaN");
        click(screens, "lookupRecordPurchase");
        assertEquals("Enter a positive number of shares.", text(screens, "lookupPortfolioStatus"));
        type(screens, "lookupPurchaseShares", "2");
        type(screens, "lookupPurchasePrice", "-1");
        click(screens, "lookupRecordPurchase");
        assertEquals("Enter a positive price per share.", text(screens, "lookupPortfolioStatus"));
        assertEquals(2, portfolios.findByOwner("alice").getTransactions().size());
        type(screens, "lookupPurchasePrice", "200");
        type(screens, "lookupPurchaseDate", YEAR_AGO.toString());
        CountDownLatch purchaseFinished = new CountDownLatch(1);
        onEdt(() -> {
            JButton add = (JButton) find(screens, "lookupAddButton");
            add.addPropertyChangeListener("enabled", event -> {
                if (Boolean.TRUE.equals(event.getNewValue())) {
                    purchaseFinished.countDown();
                }
            });
            ((JButton) find(screens, "lookupRecordPurchase")).doClick();
            return null;
        });
        assertTrue(purchaseFinished.await(5, TimeUnit.SECONDS));
        Transaction purchase = portfolios.findByOwner("alice").getTransactions().get(2);
        assertEquals("GLD", purchase.getSecurity().getTicker());
        assertEquals(2.0, purchase.getQuantity());
        assertEquals(200.0, purchase.getPrice());
        assertEquals(YEAR_AGO, purchase.getDate());
        assertEquals("$6,080.00", text(screens, "dashboardTotal"));

        // 4. UC4: Switch to Performance tab and compare against S&P 500 and SQLite BLS CPI.
        onEdt(() -> {
            tabs.setSelectedIndex(2);
            ((JComboBox<?>) find(screens, "performanceBenchmark")).setSelectedIndex(0);
            ((JTextField) find(screens, "performanceStart")).setText(YEAR_AGO.toString());
            ((JTextField) find(screens, "performanceEnd")).setText(TODAY.toString());
            ((AbstractButton) find(screens, "performanceCompareButton")).doClick();
            return null;
        });
        assertEquals("S&P 500", text(screens, "performanceBenchmarkTitle"));
        double startValue = 20 * demoStock.priceOn("AAPL", YEAR_AGO) + 25 * demoStock.priceOn("BND", YEAR_AGO)
                + 2 * demoStock.priceOn("GLD", YEAR_AGO);
        assertEquals(String.format(Locale.CANADA, "%.2f%%", (6080 / startValue - 1) * 100),
                text(screens, "performancePortfolioReturn"));
        assertTrue(text(screens, "performanceInflation").endsWith("%"));
        assertTrue(text(screens, "performanceSummary").contains("My Portfolio returned"));

        // 5. UC5: Switch to Rebalance tab and compute a 60/30/0/10 rebalancing plan.
        onEdt(() -> {
            tabs.setSelectedIndex(3);
            ((JTextField) find(screens, "rebalanceTargetSTOCK")).setText("60");
            ((JTextField) find(screens, "rebalanceTargetBOND")).setText("30");
            ((JTextField) find(screens, "rebalanceTargetCOMMODITY")).setText("0");
            ((JTextField) find(screens, "rebalanceTargetCASH")).setText("10");
            ((JTextField) find(screens, "rebalanceThreshold")).setText("5");
            ((AbstractButton) find(screens, "rebalancePlanButton")).doClick();
            return null;
        });
        assertEquals("$6,080.00", text(screens, "rebalanceTotalValue"));
        assertEquals("Rebalancing needed", text(screens, "rebalanceVerdict"));
        JTable classTrades = onEdt(() -> (JTable) find(screens, "rebalanceClassTradeTable"));
        assertTrue(onEdt(classTrades::getRowCount) >= 2);

        // 6. UC1: Log out, then build a fresh screen tree against the same SQLite database
        //    to verify that account and portfolio data survive across application restarts.
        click(screens, "logoutButton");
        assertEquals("log in", onEdt(screens::getCurrentScreen));
        click(screens, "toSignupButton");
        type(screens, "signupUsername", "bob");
        type(screens, "signupPassword", "secret123");
        click(screens, "signupButton");
        assertEquals("$0.00", text(screens, "dashboardTotal"));
        assertEquals(" ", text(screens, "lookupPortfolioStatus"));

        AccountViewManager restartedScreens = onEdt(() -> AccountApp.createScreens(
                new DatabaseUserRepository(database), new Pbkdf2PasswordHasher(),
                new DatabasePortfolioRepository(database),
                marketData, marketData, marketData, marketData, marketData));

        type(restartedScreens, "loginUsername", "alice");
        type(restartedScreens, "loginPassword", "secret123");
        click(restartedScreens, "loginButton");

        assertEquals("logged in", onEdt(restartedScreens::getCurrentScreen));
        assertEquals("$6,080.00", text(restartedScreens, "dashboardTotal"));
        assertEquals("3 holdings", text(restartedScreens, "dashboardHoldingsCount"));
    }

    /** Runs the integrated app's background market operations using imported prices and no API key. */
    @Test
    void importedMarketDataSupportsAnOfflinePurchaseValuationAndComparison() throws Exception {
        Path databaseFile = tempDir.resolve("offline.db");
        Path input = tempDir.resolve("closes.tsv");
        LocalDate start = LocalDate.of(2025, 11, 7);
        LocalDate end = LocalDate.of(2026, 1, 9);
        String retrieved = end.plusDays(1) + "T00:00:00Z\n";
        StringBuilder fixture = new StringBuilder("ticker\ttrading_date\tclose\tretrieved_at\n");
        for (LocalDate tradingDay = start; tradingDay.isBefore(end); tradingDay = tradingDay.plusWeeks(1)) {
            fixture.append("AAPL\t").append(tradingDay).append("\t100\t").append(retrieved);
            fixture.append("SPY\t").append(tradingDay).append("\t500\t").append(retrieved);
        }
        fixture.append("AAPL\t").append(end).append("\t120\t").append(retrieved);
        fixture.append("SPY\t").append(end).append("\t550\t").append(retrieved);
        Files.writeString(input, fixture);
        MarketHistoryImport.main(new String[]{databaseFile.toString(), "Authorized fixture", input.toString()});
        DatabaseConnection database = new DatabaseConnection(databaseFile);
        DatabasePortfolioRepository portfolios = new DatabasePortfolioRepository(database);
        AlphaVantageStockDataAccess primary = new AlphaVantageStockDataAccess("", new DatabaseMarketDataCache(database));
        FallbackStockDataAccess market = new FallbackStockDataAccess(primary, null,
                new DatabaseInflationDataGateway(database), null);
        AccountViewManager screens = onEdt(() -> AccountApp.createScreens(new DatabaseUserRepository(database),
                new Pbkdf2PasswordHasher(), portfolios, market, market, market, market, market, true));
        click(screens, "toSignupButton");
        type(screens, "signupUsername", "offline-user");
        type(screens, "signupPassword", "secret123");
        click(screens, "signupButton");
        JTabbedPane tabs = onEdt(() -> (JTabbedPane) find(screens, "featureTabs"));
        onEdt(() -> {
            tabs.setSelectedIndex(1);
            return null;
        });
        type(screens, "lookupTicker", "AAPL");
        CountDownLatch quoted = expectText(screens, "lookupQuote", "Latest close: 120.00 (" + end + ")");
        click(screens, "lookupSearchButton");
        assertTrue(quoted.await(5, TimeUnit.SECONDS));
        assertTrue(text(screens, "lookupStatus").contains("Authorized fixture (saved closing prices)"));
        CountDownLatch purchaseReady = new CountDownLatch(1);
        onEdt(() -> {
            AbstractButton add = (AbstractButton) find(screens, "lookupAddButton");
            if (add.isEnabled()) {
                purchaseReady.countDown();
            }
            add.addPropertyChangeListener("enabled", event -> {
                if (Boolean.TRUE.equals(event.getNewValue())) {
                    purchaseReady.countDown();
                }
            });
            return null;
        });
        assertTrue(purchaseReady.await(5, TimeUnit.SECONDS));
        click(screens, "lookupAddButton");
        type(screens, "lookupPurchaseDate", start.toString());
        CountDownLatch valued = expectText(screens, "dashboardTotal", "$120.00");
        click(screens, "lookupRecordPurchase");
        assertTrue(valued.await(5, TimeUnit.SECONDS));
        assertTrue(text(screens, "dashboardMessage").contains("last known price"));
        assertEquals(1, portfolios.findByOwner("offline-user").getTransactions().size());

        onEdt(() -> {
            tabs.setSelectedIndex(2);
            return null;
        });
        type(screens, "performanceStart", start.toString());
        type(screens, "performanceEnd", end.toString());
        CountDownLatch compared = expectText(screens, "performancePortfolioReturn", "20.00%");
        click(screens, "performanceCompareButton");
        assertTrue(compared.await(5, TimeUnit.SECONDS), "Comparison did not return 20.00%");
        onEdt(() -> {
            tabs.setSelectedIndex(3);
            return null;
        });
        type(screens, "rebalanceTargetSTOCK", "50");
        type(screens, "rebalanceTargetBOND", "0");
        type(screens, "rebalanceTargetCOMMODITY", "0");
        type(screens, "rebalanceTargetCASH", "50");
        type(screens, "rebalanceThreshold", "5");
        CountDownLatch planned = expectText(screens, "rebalanceTotalValue", "$120.00");
        click(screens, "rebalancePlanButton");
        assertTrue(planned.await(5, TimeUnit.SECONDS));
        assertTrue(text(screens, "rebalanceWarning").contains("last known price"));
    }

    /** Signals when a label displays the expected worker result. */
    private static CountDownLatch expectText(Container root, String component, String expected) throws Exception {
        return onEdt(() -> {
            CountDownLatch ready = new CountDownLatch(1);
            JLabel label = (JLabel) find(root, component);
            if (expected.equals(label.getText())) {
                ready.countDown();
            }
            label.addPropertyChangeListener("text", event -> {
                if (expected.equals(event.getNewValue())) {
                    ready.countDown();
                }
            });
            return ready;
        });
    }

    /** Records a buy through the Dashboard form. */
    private static void recordDashboardBuy(Container root, String ticker,
                                       String quantity, String price, String date) throws Exception {
        onEdt(() -> {
            ((JTextField) find(root, "dashboardTicker")).setText(ticker);
            ((JComboBox<?>) find(root, "dashboardType")).setSelectedItem("BUY");
            ((JTextField) find(root, "dashboardQuantity")).setText(quantity);
            ((JTextField) find(root, "dashboardPrice")).setText(price);
            ((JTextField) find(root, "dashboardDate")).setText(date);
            ((AbstractButton) find(root, "dashboardAddButton")).doClick();
            return null;
        });
    }

    private static void click(Container root, String name) throws Exception {
        onEdt(() -> {
            ((AbstractButton) find(root, name)).doClick();
            return null;
        });
    }

    private static void type(Container root, String name, String value) throws Exception {
        onEdt(() -> {
            ((JTextComponent) find(root, name)).setText(value);
            return null;
        });
    }

    private static String text(Container root, String name) throws Exception {
        return onEdt(() -> {
            Component component = find(root, name);
            return component instanceof JLabel
                    ? ((JLabel) component).getText()
                    : ((JTextComponent) component).getText();
        });
    }

    private static Component find(Container root, String name) {
        Component found = search(root, name);
        assertNotNull(found, "No component named " + name);
        return found;
    }

    private static Component search(Container parent, String name) {
        for (Component child : parent.getComponents()) {
            if (name.equals(child.getName())) {
                return child;
            }
            if (child instanceof Container) {
                Component found = search((Container) child, name);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static <T> T onEdt(Supplier<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> result.set(work.get()));
        return result.get();
    }
}
