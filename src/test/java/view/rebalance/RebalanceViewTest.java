package view.rebalance;

import app.RebalanceApp;
import data_access.InMemoryPortfolioRepository;
import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import java.awt.Component;
import java.awt.Container;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Drives the real rebalancing screen, wired by {@link RebalanceApp}, the way a
 * user would. Uses the demo portfolio and fixed demo prices: AAPL 30 x $200,
 * MSFT 10 x $400 and BND 20 x $75, for a total of $11,500.
 */
class RebalanceViewTest {
    private LoggedInViewModel session;
    private RebalanceView view;

    @BeforeEach
    void setUp() {
        InMemoryPortfolioRepository portfolios = new InMemoryPortfolioRepository();
        portfolios.save(RebalanceApp.demoPortfolio());
        session = new LoggedInViewModel();
        view = onEdt(() -> RebalanceApp.createView(portfolios, RebalanceApp.demoPrices(), session));
    }

    @Test
    void loggedOutScreenAsksUserToLogIn() {
        assertEquals("Log in to plan a rebalance of your portfolio.", text("rebalanceEmpty"));
        assertEquals("Not signed in", text("rebalanceUser"));
    }

    @Test
    void loggingInShowsInstructionsAndDefaultTargets() {
        logIn("demo");

        assertEquals("Signed in as demo", text("rebalanceUser"));
        assertTrue(text("rebalanceEmpty").startsWith("Enter your target mix"));
        assertEquals("60", text("rebalanceTargetSTOCK"));
        assertEquals("5", text("rebalanceThreshold"));
        assertEquals("Total: 100% (ready)", text("rebalanceTargetTotal"));
    }

    @Test
    void totalUpdatesAsTheUserTypes() {
        logIn("demo");

        setField("rebalanceTargetCASH", "0");

        assertEquals("Total: 90% (must be 100%)", text("rebalanceTargetTotal"));
    }

    @Test
    void planningShowsValueDriftAndTrades() {
        logIn("demo");

        plan("60", "30", "0", "10", "5");

        assertEquals("$11,500.00", text("rebalanceTotalValue"));
        assertEquals("±5.0%", text("rebalanceThresholdValue"));
        assertEquals("Rebalancing needed", text("rebalanceVerdict"));
        assertTrue(text("rebalanceSummary").startsWith("Rebalancing needed"));
        assertFalse(onEdt(() -> find("rebalanceMessage").isVisible()));

        JTable drift = table("rebalanceDriftTable");
        assertEquals("STOCK", cell(drift, 0, 0));
        assertEquals("87.0%", cell(drift, 0, 1));
        assertEquals("60.0%", cell(drift, 0, 2));
        assertEquals("Over target", cell(drift, 0, 4));

        // Stocks: sell $3,100; bonds: buy $1,950; cash: buy $1,150.
        JTable classTrades = table("rebalanceClassTradeTable");
        assertEquals(3, onEdt(classTrades::getRowCount));
        assertEquals("SELL", cell(classTrades, 0, 0));
        assertEquals("$3,100.00", cell(classTrades, 0, 2));

        // The stock sale is split by value: AAPL is 60% of the stocks.
        JTable holdingTrades = table("rebalanceHoldingTradeTable");
        assertEquals("AAPL", cell(holdingTrades, 0, 1));
        assertEquals("9.3000", cell(holdingTrades, 0, 3));
        assertEquals("$1,860.00", cell(holdingTrades, 0, 4));

        // There is no cash holding to trade, so the screen explains why.
        assertTrue(onEdt(() -> find("rebalanceUnheldNote").isVisible()));
        assertTrue(text("rebalanceUnheldNote").startsWith("You have no CASH holdings yet"));
    }

    @Test
    void portfolioCloseToTargetNeedsNoTrades() {
        logIn("demo");

        plan("85", "15", "", "", "5");

        assertEquals("On target", text("rebalanceVerdict"));
        assertTrue(onEdt(() -> find("rebalanceNoTrades").isVisible()));
        assertEquals("No trades needed. Every asset class is within 5.0% of its target.",
                text("rebalanceNoTrades"));
    }

    @Test
    void targetsNotAddingUpTo100ShowTheUseCaseError() {
        logIn("demo");

        plan("60", "30", "0", "0", "5");

        assertEquals("Targets must add up to 100% (they add up to 90.00%).", text("rebalanceMessage"));
        assertTrue(onEdt(() -> find("rebalanceMessage").isVisible()));
    }

    @Test
    void textInATargetFieldShowsError() {
        logIn("demo");

        plan("sixty", "30", "0", "10", "5");

        assertEquals("The target for Stocks must be a number, like 60 or 12.5.", text("rebalanceMessage"));
    }

    @Test
    void userWithoutPortfolioIsTold() {
        logIn("newuser");

        plan("60", "30", "0", "10", "5");

        assertEquals("Your portfolio is empty. Add holdings before planning a rebalance.",
                text("rebalanceMessage"));
    }

    @Test
    void loggingOutClearsResults() {
        logIn("demo");
        plan("60", "30", "0", "10", "5");

        onEdt(() -> {
            session.setState(new LoggedInState());
            session.firePropertyChanged();
            return null;
        });

        assertEquals("Not signed in", text("rebalanceUser"));
        assertEquals("Log in to plan a rebalance of your portfolio.", text("rebalanceEmpty"));
        // The "empty" card (the label's parent) is the one shown again.
        assertTrue(onEdt(() -> find("rebalanceEmpty").getParent().isVisible()));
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

    private void plan(String stock, String bond, String commodity, String cash, String threshold) {
        setField("rebalanceTargetSTOCK", stock);
        setField("rebalanceTargetBOND", bond);
        setField("rebalanceTargetCOMMODITY", commodity);
        setField("rebalanceTargetCASH", cash);
        setField("rebalanceThreshold", threshold);
        onEdt(() -> {
            ((AbstractButton) find("rebalancePlanButton")).doClick();
            return null;
        });
    }

    private void setField(String name, String value) {
        onEdt(() -> {
            ((JTextField) find(name)).setText(value);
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

    private JTable table(String name) {
        return onEdt(() -> (JTable) find(name));
    }

    private static String cell(JTable table, int row, int column) {
        return onEdt(() -> String.valueOf(table.getValueAt(row, column)));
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
