package use_case.dashboard;

/**
 * Input boundary for showing a user's current dashboard without changing
 * their portfolio, for example right after they log in.
 * Implemented by the interactor and called by the controller.
 */
public interface LoadDashboardInputBoundary {

    /**
     * Loads the user's portfolio and reports its total value and allocation
     * (or an error) through the output boundary.
     *
     * @param inputData whose dashboard to load
     */
    void execute(LoadDashboardInputData inputData);
}
