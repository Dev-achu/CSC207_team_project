package interface_adapter.dashboard;

import org.junit.jupiter.api.Test;
import use_case.dashboard.LoadDashboardInputBoundary;
import use_case.dashboard.LoadDashboardInputData;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LoadDashboardControllerTest {

    @Test
    void controllerPassesUsernameToInteractor() {
        LoadDashboardInputData[] received = new LoadDashboardInputData[1];
        LoadDashboardInputBoundary fakeInteractor = inputData -> received[0] = inputData;

        new LoadDashboardController(fakeInteractor).execute("ryan");

        assertEquals("ryan", received[0].getUsername());
    }
}
