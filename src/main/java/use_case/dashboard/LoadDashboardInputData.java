package use_case.dashboard;

/**
 * The input for loading the dashboard: whose portfolio to show.
 */
public class LoadDashboardInputData {
    private final String username;

    public LoadDashboardInputData(String username) {
        this.username = username;
    }

    public String getUsername() {
        return username;
    }
}
