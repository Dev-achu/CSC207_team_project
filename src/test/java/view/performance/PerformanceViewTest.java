package view.performance;

import app.PerformanceApp;
import data_access.DemoInflationDataGateway;
import data_access.DemoStockDataAccess;
import data_access.InMemoryPortfolioRepository;
import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import java.awt.Component;
import java.awt.Container;
import java.lang.reflect.InvocationTargetException;
import java.time.LocalDate;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Drives the real performance screen, wired by {@link PerformanceApp}, the way
 * a user would. Uses demo data fixed to one "today", so results never change.
 */
class PerformanceViewTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 20);
    private static final LocalDate YEAR_AGO = TODAY.minusYears(1);

    private DemoStockDataAccess demoData;
    private LoggedInViewModel session;
    private PerformanceView view;

    @BeforeEach
    void setUp() {
        demoData = new DemoStockDataAccess(TODAY);
        InMemoryPortfolioRepository portfolios = new InMemoryPortfolioRepository();
        portfolios.save(PerformanceApp.demoPortfolio(demoData, TODAY));
        session = new LoggedInViewModel();
        view = onEdt(() -> PerformanceApp.createView(portfolios, demoData,
                new DemoInflationDataGateway(TODAY), session));
    }

    @Test
    void loggedOutScreenAsksUserToLogIn() {
        assertEquals("Log in to compare your portfolio's performance.", text("performanceEmpty"));
        assertEquals("Not signed in", text("performanceUser"));
    }

    @Test
    void loggingInShowsInstructions() {
        logIn("demo");

        assertEquals("Signed in as demo", text("performanceUser"));
        assertTrue(text("performanceEmpty").startsWith("Choose a benchmark"));
    }

    @Test
    void comparingWithSp500ShowsReturnsVerdictAndChart() {
        logIn("demo");

        compare(0, YEAR_AGO.toString(), TODAY.toString());

        // The benchmark's return comes straight from the demo price history.
        double expected = (demoData.priceOn("SPY", TODAY) - demoData.priceOn("SPY", YEAR_AGO))
                / demoData.priceOn("SPY", YEAR_AGO) * 100;
        assertEquals(String.format(Locale.CANADA, "%.2f%%", expected), text("performanceBenchmarkReturn"));
        assertEquals("S&P 500", text("performanceBenchmarkTitle"));
        assertTrue(text("performancePortfolioReturn").endsWith("%"));
        assertTrue(text("performancePortfolioReal").endsWith("after inflation"));
        String badge = text("performanceBenchmarkBadge");
        assertTrue(badge.equals("Beat S&P 500") || badge.equals("Trailed S&P 500"), badge);
        assertTrue(text("performanceSummary").contains("Demo Portfolio returned"));
        String chart = onEdt(() -> ((JComponent) find("performanceChart"))
                .getAccessibleContext().getAccessibleDescription());
        assertTrue(chart.startsWith("Cumulative return from " + YEAR_AGO), chart);
        assertFalse(onEdt(() -> find("performanceMessage").isVisible()));
    }

    @Test
    void choosingTsxComparesAgainstTsx() {
        logIn("demo");

        compare(1, YEAR_AGO.toString(), TODAY.toString());

        assertEquals("S&P/TSX 60", text("performanceBenchmarkTitle"));
        assertTrue(text("performanceBenchmarkBadge").endsWith("S&P/TSX 60"));
    }

    @Test
    void badDateShowsError() {
        logIn("demo");

        compare(0, "last year", TODAY.toString());

        assertTrue(text("performanceMessage").startsWith("Dates must look like"));
        assertTrue(onEdt(() -> find("performanceMessage").isVisible()));
    }

    @Test
    void startAfterEndShowsTheUseCaseError() {
        logIn("demo");

        compare(0, TODAY.toString(), YEAR_AGO.toString());

        assertEquals("Start date must be before end date.", text("performanceMessage"));
    }

    @Test
    void userWithoutPortfolioIsTold() {
        logIn("newuser");

        compare(0, YEAR_AGO.toString(), TODAY.toString());

        assertEquals("Portfolio has no history in the selected date range.", text("performanceMessage"));
    }

    @Test
    void loggingOutClearsResults() {
        logIn("demo");
        compare(0, YEAR_AGO.toString(), TODAY.toString());

        onEdt(() -> {
            session.setState(new LoggedInState());
            session.firePropertyChanged();
            return null;
        });

        assertEquals("Not signed in", text("performanceUser"));
        assertEquals("Log in to compare your portfolio's performance.", text("performanceEmpty"));
    }

    // ---- helpers ----

    private void logIn(String username) {
        onEdt(() -> {
            LoggedInState state = new LoggedInState();
            state.setUserId(username + "-id");
            state.setUsername(username);
            session.setState(state);
            session.firePropertyChanged();
            return null;
        });
    }

    private void compare(int benchmarkIndex, String start, String end) {
        onEdt(() -> {
            ((JComboBox<?>) find("performanceBenchmark")).setSelectedIndex(benchmarkIndex);
            ((JTextField) find("performanceStart")).setText(start);
            ((JTextField) find("performanceEnd")).setText(end);
            ((AbstractButton) find("performanceCompareButton")).doClick();
            return null;
        });
    }

    private String text(String name) {
        return onEdt(() -> {
            Component component = find(name);
            return component instanceof JLabel ? ((JLabel) component).getText()
                    : ((JTextComponent) component).getText();
        });
    }

    private Component find(String name) {
        Component found = search(view, name);
        assertNotNull(found, "No component named " + name);
        return found;
    }

    private static Component search(Container container, String name) {
        for (Component child : container.getComponents()) {
            if (name.equals(child.getName())) {
                return child;
            }
            if (child instanceof Container) {
                Component inside = search((Container) child, name);
                if (inside != null) {
                    return inside;
                }
            }
        }
        return null;
    }

    /** Runs on the Swing thread and waits, so every update has finished before checking. */
    private static <T> T onEdt(Supplier<T> action) {
        AtomicReference<T> result = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> result.set(action.get()));
        } catch (InterruptedException | InvocationTargetException e) {
            throw new IllegalStateException(e);
        }
        return result.get();
    }
}
