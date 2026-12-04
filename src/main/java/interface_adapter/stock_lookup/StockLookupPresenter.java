package interface_adapter.stock_lookup;

import entity.PricePoint;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import use_case.stock_lookup.StockLookupOutputBoundary;
import use_case.stock_lookup.StockLookupOutputData;

/** Formats lookup output for the view and publishes the new state. */
public final class StockLookupPresenter implements StockLookupOutputBoundary {
  private final StockLookupViewModel viewModel;

  /** Creates a new {@code StockLookupPresenter}. */
  public StockLookupPresenter(StockLookupViewModel viewModel) {
    this.viewModel = viewModel;
  }

  /** Formats the quote for display and prepares closing prices for the chart. */
  @Override
  public void prepareSuccessView(StockLookupOutputData output) {
    PricePoint quote = output.getQuote();
    List<PricePoint> history = output.getHistory();
    List<Double> closes = history.stream().map(PricePoint::getClose).collect(Collectors.toList());
    String firstDate = history.isEmpty() ? "" : history.get(0).getDate().toString();
    String lastDate = history.isEmpty() ? "" : history.get(history.size() - 1).getDate().toString();

    update(
        new StockLookupState(
            output.getTicker(),
            quote.getSecurity().getName(),
            format(quote.getClose()),
            quote.getDate().toString(),
            quote.getClose(),
            closes,
            firstDate,
            lastDate,
            output.getDataNotice()));
  }

  /** Clears the lookup display and shows the error. */
  @Override
  public void prepareFailView(String errorMessage) {
    update(StockLookupState.empty(errorMessage));
  }

  /** Stores the new state and notifies the view. */
  private void update(StockLookupState state) {
    viewModel.setState(state);
    viewModel.firePropertyChanged();
  }

  private String format(double value) {
    return String.format(Locale.ROOT, "%,.2f", value);
  }
}
