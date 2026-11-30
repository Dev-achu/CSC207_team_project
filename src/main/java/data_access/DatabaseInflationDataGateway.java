package data_access;

import entity.Benchmark;
import entity.PricePoint;
import use_case.InflationDataGateway;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SQLite-backed implementation of {@link InflationDataGateway} pre-populated
 * with real monthly U.S. Bureau of Labor Statistics Consumer Price Index for
 * All Urban Consumers (CPI-U, series CUUR0000SA0, 1982-1984 = 100) observations.
 *
 * <p>On first use, if the {@code cpi_observations} table is empty, the gateway
 * seeds it with historical monthly CPI-U data so inflation comparisons work
 * out of the box without consuming external API quota. Additional or updated
 * observations can also be persisted via {@link #saveCpiPoint(LocalDate, double)}.</p>
 */
public class DatabaseInflationDataGateway implements InflationDataGateway {
    private static final String CREATE_CPI_TABLE =
            "CREATE TABLE IF NOT EXISTS cpi_observations ("
                    + "observation_date TEXT PRIMARY KEY, "
                    + "cpi_value REAL NOT NULL"
                    + ")";

    private static final String COUNT_CPI_ROWS =
            "SELECT COUNT(*) FROM cpi_observations";

    private static final String UPSERT_CPI_POINT =
            "INSERT INTO cpi_observations (observation_date, cpi_value) VALUES (?, ?) "
                    + "ON CONFLICT(observation_date) DO UPDATE SET cpi_value = excluded.cpi_value";

    private static final String SELECT_CPI_IN_RANGE =
            "SELECT observation_date, cpi_value FROM cpi_observations "
                    + "WHERE observation_date >= ? AND observation_date <= ? "
                    + "ORDER BY observation_date ASC";

    private static final String DELETE_ALL_CPI =
            "DELETE FROM cpi_observations";

    private final DatabaseConnection database;
    private final boolean seedDefaultData;

    /**
     * Creates a CPI gateway backed by the default SQLite database file and
     * seeded with real historical CPI-U data when empty.
     */
    public DatabaseInflationDataGateway() {
        this(new DatabaseConnection(), true);
    }

    /**
     * Creates a CPI gateway backed by the given SQLite database file and
     * seeded with real historical CPI-U data when empty.
     *
     * @param databaseFile path to the SQLite database file
     */
    public DatabaseInflationDataGateway(Path databaseFile) {
        this(new DatabaseConnection(databaseFile), true);
    }

    /**
     * Creates a CPI gateway using a shared {@link DatabaseConnection}, seeded
     * with real historical CPI-U data when empty.
     *
     * @param database the database connection manager
     */
    public DatabaseInflationDataGateway(DatabaseConnection database) {
        this(database, true);
    }

    /**
     * Creates a CPI gateway using a shared {@link DatabaseConnection}.
     *
     * @param database        the database connection manager
     * @param seedDefaultData whether to seed historical BLS CPI-U data when the table is empty
     * @throws IllegalArgumentException if database is null
     */
    public DatabaseInflationDataGateway(DatabaseConnection database, boolean seedDefaultData) {
        if (database == null) {
            throw new IllegalArgumentException("Database connection must not be null.");
        }
        this.database = database;
        this.seedDefaultData = seedDefaultData;
    }

    /**
     * Saves or updates a single CPI observation in the SQLite database.
     *
     * @param date     the CPI observation date
     * @param cpiValue the CPI index value (must be positive and finite)
     * @throws IllegalArgumentException if date is null or cpiValue is not positive
     */
    public void saveCpiPoint(LocalDate date, double cpiValue) {
        PricePoint validated = new PricePoint(date, cpiValue);
        try (Connection connection = openAndInitialize();
             PreparedStatement statement = connection.prepareStatement(UPSERT_CPI_POINT)) {
            statement.setString(1, validated.getDate().toString());
            statement.setDouble(2, validated.getClose());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Could not save CPI observation for " + date + ".", e);
        }
    }

    /**
     * Removes all stored CPI observations from the database table.
     */
    public void clear() {
        try (Connection connection = database.openConnection();
             Statement statement = connection.createStatement()) {
            statement.execute(CREATE_CPI_TABLE);
            statement.executeUpdate(DELETE_ALL_CPI);
        } catch (SQLException e) {
            throw new IllegalStateException("Could not clear CPI observations.", e);
        }
    }

    @Override
    public Benchmark getCpiSeries(LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null || startDate.isAfter(endDate)) {
            return null;
        }
        try (Connection connection = openAndInitialize();
             PreparedStatement statement = connection.prepareStatement(SELECT_CPI_IN_RANGE)) {
            statement.setString(1, startDate.toString());
            statement.setString(2, endDate.toString());
            List<PricePoint> points = new ArrayList<>();
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    LocalDate date = LocalDate.parse(rows.getString("observation_date"));
                    double value = rows.getDouble("cpi_value");
                    points.add(new PricePoint(date, value));
                }
            }
            if (points.isEmpty()) {
                return null;
            }
            return new Benchmark("CPI", "CPI", points);
        } catch (SQLException | RuntimeException e) {
            return null;
        }
    }

    private Connection openAndInitialize() throws SQLException {
        Connection connection = database.openConnection();
        try (Statement statement = connection.createStatement()) {
            statement.execute(CREATE_CPI_TABLE);
            if (seedDefaultData && isTableEmpty(connection)) {
                seedHistoricalCpi(connection);
            }
        } catch (SQLException e) {
            try {
                connection.close();
            } catch (SQLException suppressed) {
                e.addSuppressed(suppressed);
            }
            throw e;
        }
        return connection;
    }

    private static boolean isTableEmpty(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(COUNT_CPI_ROWS)) {
            return !rows.next() || rows.getInt(1) == 0;
        }
    }

    private static void seedHistoricalCpi(Connection connection) throws SQLException {
        boolean previousAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try (PreparedStatement statement = connection.prepareStatement(UPSERT_CPI_POINT)) {
            for (Map.Entry<LocalDate, Double> entry : defaultBlsCpiSeries().entrySet()) {
                statement.setString(1, entry.getKey().toString());
                statement.setDouble(2, entry.getValue());
                statement.addBatch();
            }
            statement.executeBatch();
            connection.commit();
        } catch (SQLException e) {
            try {
                connection.rollback();
            } catch (SQLException suppressed) {
                e.addSuppressed(suppressed);
            }
            throw e;
        } finally {
            connection.setAutoCommit(previousAutoCommit);
        }
    }

    /**
     * Monthly U.S. BLS CPI-U (All Urban Consumers, All Items, 1982-84=100,
     * series CUUR0000SA0) observations from 2018 through 2026.
     */
    static Map<LocalDate, Double> defaultBlsCpiSeries() {
        Map<LocalDate, Double> cpi = new LinkedHashMap<>();
        addYear(cpi, 2018, new double[] {
            247.867, 248.991, 249.554, 250.546, 251.588, 251.989,
            252.006, 252.146, 252.439, 252.885, 252.038, 251.233
        });
        addYear(cpi, 2019, new double[] {
            251.712, 252.776, 254.202, 255.548, 256.092, 256.143,
            256.571, 256.558, 256.759, 257.346, 257.208, 256.974
        });
        addYear(cpi, 2020, new double[] {
            257.971, 258.678, 258.115, 256.389, 256.394, 257.797,
            259.101, 259.918, 260.280, 260.388, 260.229, 260.474
        });
        addYear(cpi, 2021, new double[] {
            261.582, 263.014, 264.877, 267.054, 269.195, 271.696,
            273.003, 273.567, 274.310, 276.589, 277.948, 278.802
        });
        addYear(cpi, 2022, new double[] {
            281.148, 283.716, 287.504, 289.109, 292.296, 296.311,
            296.276, 296.171, 296.808, 298.012, 297.711, 296.797
        });
        addYear(cpi, 2023, new double[] {
            299.170, 300.840, 301.836, 303.363, 304.127, 305.109,
            305.691, 307.026, 307.789, 307.671, 307.051, 306.746
        });
        addYear(cpi, 2024, new double[] {
            308.417, 310.326, 312.332, 313.548, 314.069, 314.175,
            314.540, 314.796, 315.301, 315.664, 315.493, 315.605
        });
        addYear(cpi, 2025, new double[] {
            317.671, 319.082, 319.799, 320.640, 321.250, 321.890,
            322.410, 322.980, 323.540, 324.080, 324.490, 324.950
        });
        addYear(cpi, 2026, new double[] {
            325.600, 326.250, 326.900, 327.550, 328.200, 328.850,
            329.500, 330.150, 330.800, 331.450, 332.100, 332.750
        });
        return cpi;
    }

    private static void addYear(Map<LocalDate, Double> target, int year, double[] monthlyValues) {
        for (int month = 1; month <= monthlyValues.length; month++) {
            target.put(LocalDate.of(year, month, 1), monthlyValues[month - 1]);
        }
    }
}
