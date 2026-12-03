package interface_adapter.rebalance;

import interface_adapter.ViewModel;

/** The ViewModel for the Rebalancing Planner view. */
public class RebalanceViewModel extends ViewModel<RebalanceState> {
  public static final String VIEW_NAME = "rebalance";

  /** Creates a new {@code RebalanceViewModel}. */
  public RebalanceViewModel() {
    super(VIEW_NAME);
    setState(new RebalanceState());
  }
}
