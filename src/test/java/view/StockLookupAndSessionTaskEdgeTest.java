package view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.StockLookupApp;
import data_access.DemoStockDataAccess;
import data_access.InMemoryPortfolioRepository;
import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import view.common.AppStyle;
import view.common.CardPanel;
import view.common.SessionTask;
import view.common.StyledButton;

/** Tests for {@link SessionTask}, {@link StockLookupView} purchase validation, and common UI. */
class StockLookupAndSessionTaskEdgeTest {

  @Test
  void sessionTaskHandlesSyncModeSameSessionPublishFailureAndOverlapGuard() throws Exception {
    LoggedInViewModel session = new LoggedInViewModel();
    SessionTask syncTask = new SessionTask(session);
    AtomicBoolean ranSync = new AtomicBoolean();
    syncTask.run(() -> ranSync.set(true), busy -> {}, () -> {});
    assertTrue(ranSync.get());
    assertFalse(syncTask.isRunning());

    // Background mode: publishes for same session, ignores overlapping run, reports exception.
    SessionTask bgTask = new SessionTask(session);
    bgTask.enableBackground();
    CountDownLatch started = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    CountDownLatch done = new CountDownLatch(1);
    AtomicInteger runs = new AtomicInteger();
    AtomicBoolean published = new AtomicBoolean();

    onEdt(
        () -> {
          LoggedInState state = new LoggedInState();
          state.setUsername("alice");
          session.setState(state);
          bgTask.run(
              () -> {
                runs.incrementAndGet();
                started.countDown();
                try {
                  release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                  Thread.currentThread().interrupt();
                }
                bgTask.publishForOwner(() -> published.set(true));
              },
              busy -> {
                if (!busy) {
                  done.countDown();
                }
              },
              () -> {});
          // Second overlapping run must be ignored while first is active.
          bgTask.run(runs::incrementAndGet, busy -> {}, () -> {});
          return null;
        });

    assertTrue(started.await(5, TimeUnit.SECONDS));
    release.countDown();
    assertTrue(done.await(5, TimeUnit.SECONDS));
    onEdt(() -> null);
    assertEquals(1, runs.get());
    assertTrue(published.get());

    // Exception path invokes failure callback for active session.
    CountDownLatch failureReported = new CountDownLatch(1);
    onEdt(
        () -> {
          bgTask.run(
              () -> {
                throw new IllegalStateException("boom");
              },
              busy -> {},
              failureReported::countDown);
          return null;
        });
    assertTrue(failureReported.await(5, TimeUnit.SECONDS));
  }

  @Test
  void stockLookupViewValidatesTradeDateAndCancelButtonClosesPurchaseForm() throws Exception {
    DemoStockDataAccess demo = new DemoStockDataAccess(LocalDate.of(2026, 11, 20));
    LoggedInViewModel session = new LoggedInViewModel();
    onEdt(
        () -> {
          LoggedInState state = new LoggedInState();
          state.setUsername("alice");
          session.setState(state);
          return null;
        });

    StockLookupView view =
        onEdt(
            () ->
                StockLookupApp.createView(
                    demo, demo, new InMemoryPortfolioRepository(), session, null));

    CountDownLatch ready = new CountDownLatch(1);
    onEdt(
        () -> {
          JButton add = (JButton) find(view, "lookupAddButton");
          add.addPropertyChangeListener(
              "enabled",
              evt -> {
                if (Boolean.TRUE.equals(evt.getNewValue())) {
                  ready.countDown();
                }
              });
          ((JTextField) find(view, "lookupTicker")).setText("AAPL");
          ((AbstractButton) find(view, "lookupSearchButton")).doClick();
          return null;
        });
    assertTrue(ready.await(5, TimeUnit.SECONDS));

    // Open purchase form, enter invalid date, verify validation error.
    onEdt(
        () -> {
          ((AbstractButton) find(view, "lookupAddButton")).doClick();
          ((JTextField) find(view, "lookupPurchaseShares")).setText("2");
          ((JTextField) find(view, "lookupPurchasePrice")).setText("190");
          ((JTextField) find(view, "lookupPurchaseDate")).setText("11/20/2026");
          ((AbstractButton) find(view, "lookupRecordPurchase")).doClick();
          return null;
        });
    assertEquals(
        "Enter the trade date in YYYY-MM-DD format.",
        onEdt(() -> ((JLabel) find(view, "lookupPortfolioStatus")).getText()));

    // Click Cancel to close the purchase form and reset portfolio status.
    onEdt(
        () -> {
          AbstractButton cancel = findButtonByText(view, "Cancel");
          assertNotNull(cancel);
          cancel.doClick();
          return null;
        });
    assertEquals(" ", onEdt(() -> ((JLabel) find(view, "lookupPortfolioStatus")).getText()));
    assertFalse(onEdt(() -> find(view, "lookupPurchaseShares").getParent().isVisible()));
  }

  @Test
  void commonUiComponentsRenderAndMapAssetClassColours() throws Exception {
    assertNotNull(AppStyle.colourFor("STOCK"));
    assertNotNull(AppStyle.colourFor("BOND"));
    assertNotNull(AppStyle.colourFor("COMMODITY"));
    assertNotNull(AppStyle.colourFor("CASH"));
    assertNotNull(AppStyle.colourFor("OTHER"));

    onEdt(
        () -> {
          CardPanel card = new CardPanel(new BorderLayout());
          card.setSize(200, 100);
          StyledButton primary = new StyledButton("Save", true);
          primary.setSize(120, 36);
          StyledButton secondary = new StyledButton("Cancel", false);
          secondary.setSize(120, 36);
          JTextField field = new JTextField("test");
          AppStyle.styleField(field);
          JComboBox<String> combo = new JComboBox<>(new String[] {"BUY", "SELL"});
          AppStyle.styleField(combo);
          card.add(primary, BorderLayout.NORTH);
          card.add(secondary, BorderLayout.SOUTH);

          BufferedImage image = new BufferedImage(220, 120, BufferedImage.TYPE_INT_ARGB);
          Graphics2D g2 = image.createGraphics();
          try {
            card.paint(g2);
            primary.paint(g2);
            secondary.paint(g2);
          } finally {
            g2.dispose();
          }
          return null;
        });
  }

  private static AbstractButton findButtonByText(Container parent, String text) {
    for (Component child : parent.getComponents()) {
      if (child instanceof AbstractButton && text.equals(((AbstractButton) child).getText())) {
        return (AbstractButton) child;
      }
      if (child instanceof Container) {
        AbstractButton found = findButtonByText((Container) child, text);
        if (found != null) {
          return found;
        }
      }
    }
    return null;
  }

  private static Component find(Container parent, String name) {
    Component found = search(parent, name);
    assertNotNull(found, "Missing component " + name);
    return found;
  }

  private static Component search(Container parent, String name) {
    for (Component child : parent.getComponents()) {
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

  private static <T> T onEdt(Supplier<T> work) throws Exception {
    AtomicReference<T> result = new AtomicReference<>();
    SwingUtilities.invokeAndWait(() -> result.set(work.get()));
    return result.get();
  }
}
