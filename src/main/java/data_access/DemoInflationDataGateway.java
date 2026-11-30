package data_access;

import java.time.LocalDate;

/**
 * Made-up Consumer Price Index data for development and demos: CPI rising
 * steadily by about 2.5% a year, with a point every week. Not real data;
 * a real CPI source (e.g. FRED or Statistics Canada) can replace it in the
 * app's wiring without changing any interactor.
 */
public class DemoInflationDataGateway extends InMemoryInflationDataGateway {
    private static final double YEARLY_INFLATION = 0.025;
    private static final double CPI_AT_START = 100.0;

    /** Creates demo CPI data from five years ago up to today. */
    public DemoInflationDataGateway() {
        this(LocalDate.now());
    }

    /**
     * Creates demo CPI data from five years before {@code today} up to {@code today}.
     *
     * @param today the last date with CPI data
     */
    public DemoInflationDataGateway(LocalDate today) {
        LocalDate first = today.minusYears(5);
        LocalDate date = first;
        while (date.isBefore(today)) {
            addCpiPoint(date, cpiOn(first, date));
            date = date.plusDays(7);
        }
        addCpiPoint(today, cpiOn(first, today));
    }

    private static double cpiOn(LocalDate first, LocalDate date) {
        double years = (date.toEpochDay() - first.toEpochDay()) / 365.0;
        return CPI_AT_START * Math.pow(1 + YEARLY_INFLATION, years);
    }
}
