package app;

import java.io.IOException;

/**
 * Main entry point for the integrated Portfolio Tracker &amp; Rebalancer application.
 */
public final class Main {
    private Main() {
    }

    /** Launches the integrated application across all five use cases. */
    public static void main(String[] args) throws IOException {
        AccountApp.main(args);
    }
}
