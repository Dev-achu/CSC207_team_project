package view.common;

import interface_adapter.account.LoggedInState;
import interface_adapter.account.LoggedInViewModel;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

/** Runs one view operation at a time and delivers its results only to the starting session. */
public final class SessionTask {
  private final LoggedInViewModel session;
  private boolean background;
  private volatile LoggedInState owner;
  private long activeRunId;

  /** Creates a new {@code SessionTask}. */
  public SessionTask(LoggedInViewModel session) {
    this.session = session;
  }

  /** Lets this task run while its view is not the one being shown. */
  public void enableBackground() {
    background = true;
  }

  public boolean isRunning() {
    return owner != null;
  }

  /** Dispatches a presenter event on Swing's event thread if its session still owns the view. */
  public void publishForOwner(Runnable update) {
    LoggedInState startedBy = owner;
    Runnable guarded =
        () -> {
          if (startedBy == null || startedBy == session.getState()) {
            update.run();
          }
        };
    if (SwingUtilities.isEventDispatchThread()) {
      guarded.run();
    } else {
      SwingUtilities.invokeLater(guarded);
    }
  }

  /** Runs an operation and restores the controls after it finishes. */
  public void run(Runnable operation, Consumer<Boolean> busy, Runnable failure) {
    if (!background) {
      operation.run();
      return;
    }
    if (owner != null) {
      return;
    }
    final LoggedInState startedBy = session.getState();
    final long runId = ++activeRunId;
    owner = startedBy;
    busy.accept(true);
    new SwingWorker<Void, Void>() {
      @Override
      protected Void doInBackground() {
        operation.run();
        return null;
      }

      @Override
      protected void done() {
        try {
          get();
        } catch (InterruptedException interrupted) {
          Thread.currentThread().interrupt();
          if (startedBy == session.getState()) {
            failure.run();
          }
        } catch (ExecutionException exception) {
          if (startedBy == session.getState()) {
            failure.run();
          }
        } finally {
          if (activeRunId == runId) {
            owner = null;
            busy.accept(false);
          }
        }
      }
    }.execute();
  }
}
