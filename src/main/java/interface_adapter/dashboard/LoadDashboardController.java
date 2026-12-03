package interface_adapter.dashboard;

import use_case.dashboard.LoadDashboardInputBoundary;
import use_case.dashboard.LoadDashboardInputData;

/**
 * Asks the Portfolio Dashboard use case to show a user's current dashboard, for example right after
 * they log in.
 */
public class LoadDashboardController {
  private final LoadDashboardInputBoundary loadDashboardInteractor;

  /** Creates a new {@code LoadDashboardController}. */
  public LoadDashboardController(LoadDashboardInputBoundary loadDashboardInteractor) {
    this.loadDashboardInteractor = loadDashboardInteractor;
  }

  /**
   * Loads the dashboard for the given user.
   *
   * @param username the logged-in user's username
   */
  public void execute(String username) {
    loadDashboardInteractor.execute(new LoadDashboardInputData(username));
  }
}
