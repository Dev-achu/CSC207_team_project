package interface_adapter.rebalance;

/**
 * One row of the rebalancing screen's drift table, with every cell already
 * formatted for display (e.g. "60.0%").
 */
public class DriftTableRow {
    private final String assetClass;
    private final String current;
    private final String target;
    private final String drift;
    private final String status;
    private final boolean outsideThreshold;

    /**
     * Creates a row.
     *
     * @param assetClass       the asset class name, e.g. "STOCK"
     * @param current          the current weight, e.g. "70.0%"
     * @param target           the target weight, e.g. "60.0%"
     * @param drift            current minus target, e.g. "+10.0%"
     * @param status           a word description, e.g. "Over target" or "Within range"
     * @param outsideThreshold whether this asset class drifted past the threshold
     */
    public DriftTableRow(String assetClass, String current, String target, String drift,
                         String status, boolean outsideThreshold) {
        this.assetClass = assetClass;
        this.current = current;
        this.target = target;
        this.drift = drift;
        this.status = status;
        this.outsideThreshold = outsideThreshold;
    }

    public String getAssetClass() {
        return assetClass;
    }

    public String getCurrent() {
        return current;
    }

    public String getTarget() {
        return target;
    }

    public String getDrift() {
        return drift;
    }

    public String getStatus() {
        return status;
    }

    public boolean isOutsideThreshold() {
        return outsideThreshold;
    }
}
