package view;

import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import org.junit.jupiter.api.Test;
import view.common.SessionTask;

import javax.swing.SwingUtilities;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks that background market operations cannot update a different account's screen. */
class SessionTaskTest {
    @Test
    void workRunsOffTheEventThreadAndDiscardsAnOldSessionsResult() throws Exception {
        LoggedInViewModel session = new LoggedInViewModel();
        SessionTask task = new SessionTask(session);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(1);
        AtomicBoolean ranOnEdt = new AtomicBoolean(true);
        AtomicBoolean published = new AtomicBoolean();
        AtomicBoolean failed = new AtomicBoolean();
        SwingUtilities.invokeAndWait(() -> {
            session.getState().setUsername("alice");
            task.enableBackground();
            task.run(() -> {
                ranOnEdt.set(SwingUtilities.isEventDispatchThread());
                started.countDown();
                try {
                    if (!release.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Test did not release the operation.");
                    }
                    task.publishForOwner(() -> published.set(true));
                } catch (InterruptedException interruption) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(interruption);
                }
            }, busy -> {
                if (!busy) {
                    finished.countDown();
                }
            }, () -> failed.set(true));
        });
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS));
            SwingUtilities.invokeAndWait(() -> session.setState(new LoggedInState()));
        } finally {
            release.countDown();
        }
        assertTrue(finished.await(5, TimeUnit.SECONDS));
        assertFalse(ranOnEdt.get());
        assertFalse(published.get());
        assertFalse(failed.get());
    }
}
