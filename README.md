# Portfolio Tracker & Rebalancer

A portfolio tracking app for beginner and intermediate retail investors who hold a mix of stocks, bonds, and commodities. Users record their holdings, look up securities, see how their portfolio performs against market indexes and inflation, and get a concrete plan for rebalancing back to their target allocation. The app never places trades; it only informs and plans.

## Team

| Member | GitHub | Lead use case | Supports |
|--------|--------|---------------|----------|
| Haroun | @harounaiaydeh-dev| UC1: Account & Session | UC2 |
| Ryan | @ryanssaleh | UC2: Portfolio Dashboard | UC1 |
| Diego | @diegoAisa10 | UC3: Stock Lookup & Evaluator | UC4 |
| Achu | @dev-Achu | UC4: Performance vs. Benchmark & Inflation | UC3 |
| Sean | @seanb12345 | UC5: Rebalancing Planner | UC2 |

Every member leads exactly one use case.

## MVP Scope

The MVP is the minimal set below. Anything else is a stretch goal and is only started once all five use cases work end to end.

### UC1: Account & Session (Lead: Haroun)
- **User story:** As an investor, I want my own account so that my portfolio is private and is still there the next time I open the app.
- **Main flow:** The user signs up with a username and password, or logs in to an existing account, and lands on their dashboard. Logging out returns them to the login screen, and the next person who logs in sees only their own portfolio.
- **Error cases:** An empty username; the username is already taken (capitalization doesn't matter); a password that is too short or is missing a letter or a number (all problems are listed at once); a wrong password; or an account that doesn't exist.

### UC2: Portfolio Dashboard (Lead: Ryan)
- **User story:** As an investor, I want to record my trades and cash, and see what my portfolio is worth, how it is split across stocks, bonds, commodities and cash, and how much I have gained or lost.
- **Main flow:** The user records a buy or sell (ticker, number of shares, price and date) or a cash deposit or withdrawal. The dashboard shows the total value, the split by asset class, each holding with its average cost and gain or loss, and the full trade history. A trade entered by mistake can be deleted from the history.
- **Error cases:** Unknown ticker; a trade dated in the future; selling shares, or withdrawing cash, that the user did not have on that date; a quantity or price that is not a positive number; deleting a purchase that later sales depend on; current prices unavailable (the last known price is used and the user is told).

### UC3: Stock Lookup (Lead: Diego)
- **User story:** As an investor, I want to look up a stock or fund and see how its price has moved before I decide to buy it.
- **Main flow:** The user enters a ticker, sees the latest closing price and a price chart over a range they choose, and can record a purchase straight into their portfolio.
- **Error cases:** The ticker doesn't exist, market data is temporarily unavailable (the reason is shown, and recently saved prices are used when possible), or the purchase details are invalid.

### UC4: Performance vs. Benchmark & Inflation (Lead: Achu)
- **User story:** As an investor, I want to compare my portfolio's return with a market index and with inflation, to know whether I am actually beating them.
- **Main flow:** The user picks a date range and a benchmark (S&P 500 or S&P/TSX 60) and sees their portfolio's return, the benchmark's return and inflation over the same period, both before and after inflation, side by side on a chart with a plain-language summary.
- **Error cases:** The portfolio had no holdings in the range, the start date is after the end date, or benchmark or inflation data is unavailable for the range.
- **Note:** The MVP uses simple total return. Time-weighted return and XIRR are stretch goals.

### UC5: Rebalancing Planner (Lead: Sean)
- **User story:** As an investor, I want to set the mix of stocks, bonds, commodities and cash I aim for, and see exactly what to buy or sell to get back to it.
- **Main flow:** The user enters target percentages and how far off target they are willing to drift. The app shows how far each asset class is from its target and, when it is past the limit, how much to buy or sell for each asset class and each holding.
- **Error cases:** The targets don't add up to 100%, a target is negative, the portfolio is empty, or no rebalancing is needed (which is said clearly).

### Stretch goals (in priority order)
1. Simple and compound interest profit calculator (small, standalone interactor)
2. Brokerage CSV import
3. Realized gains (average cost and unrealized gain/loss are already shown)
4. Time-weighted return and XIRR
5. Risk analytics (volatility, max drawdown, Sharpe)

## Core Entities

Entities have no dependency on APIs, databases, or UI.

| Entity | Fields | Notes |
|--------|--------|-------|
| `User` | id, username, passwordHash | |
| `Security` | ticker, name, assetClass | assetClass: STOCK, BOND, COMMODITY, CASH |
| `Transaction` | id, security, type, quantity, price, date | type: BUY or SELL (cash deposits and withdrawals use the CASH security) |
| `Holding` | security, quantity, averageCost | derived from transactions |
| `Portfolio` | id, owner, name, transactions, holdings | computes totals and allocation |
| `PricePoint` | security, date, close | |
| `Benchmark` | name, symbol, series of PricePoint | also used for CPI |
| `TargetAllocation` | map of assetClass → weight | validates sum = 100% |
| `RebalanceAction` | security or assetClass, side, amount | |
| `RebalancePlan` | list of RebalanceAction, driftSummary | |
| `StockSnapshot` | quote, price history, metrics | one lookup result (UC3) |
| `StockMetrics` | P/E, 52-week low/high | currently always empty: these values need Alpha Vantage's premium plan |

## Architecture

We use Clean Architecture. Dependencies point inward only.

```
UI / View  →  Controller  →  Input Boundary  →  Interactor  →  Entities
                                                    │
                          Output Boundary ← Presenter ← ViewModel ← View
                                                    │
                                          DataAccess interface
                                                    ↑
                              API / DB implementation (outermost layer)
```

Every use case has: `Controller`, `InputBoundary`, `Interactor`, `OutputBoundary`, `Presenter`, `ViewModel`, `View`, `InputData`, `OutputData`, and the DataAccess interfaces it needs.

### Package layout

```
src/main/java/
  entity/              Portfolio, Holding, Transaction,
                       Security, User, Benchmark, ...
  use_case/            interfaces: PortfolioRepository,
                       UserRepository, InflationDataGateway
    account/  dashboard/  stock_lookup/
    performance/  rebalance/
  interface_adapter/   ViewModel (shared)
    account/  dashboard/  stock_lookup/
    performance/  rebalance/
  data_access/         AlphaVantageStockDataAccess,
                       FallbackStockDataAccess,
                       DatabaseConnection, Database*,
                       FilePortfolioRepository,
                       InMemory*, Demo* (offline data)
    account/           FileUserRepository,
                       Pbkdf2PasswordHasher
  view/                StockLookupView, StockPriceChart,
                       TickerSuggestions
    common/            AppStyle, CardPanel, StyledButton
    account/  dashboard/  performance/  rebalance/
  app/                 Main (entry point), wiring
src/test/java/         mirrors the packages above
```

### Shared DataAccess interfaces
- `StockLookupDataAccessInterface`: quote, price history, key metrics. **Owner: Diego.**
- `InflationDataGateway`: CPI series. **Owner: Achu.**
- `PortfolioRepository`: portfolio persistence. **Owner: Ryan.**
- `UserRepository`: account persistence. **Owner: Haroun.**
- SQLite implementations of all persistence interfaces (`DatabaseUserRepository`, `DatabasePortfolioRepository`, `DatabaseInflationDataGateway`): **Achu.**

Interactors depend only on these interfaces so tests can use in-memory stubs.

## Tech & APIs

- **Language / UI:** Java 11+, Swing GUI
- **Market data (UC2–UC5):** [Alpha Vantage](https://www.alphavantage.co/documentation/) supplies end-of-day prices (daily and weekly closes) for securities and the SPY/XIU benchmarks. The integrated app stores validated market observations in SQLite for offline use, spaces live requests about a second apart, and pauses briefly when the provider reports throttling.
- **Inflation data (UC4):** Pre-seeded U.S. BLS Consumer Price Index (CPI-U) monthly observations in SQLite (`DatabaseInflationDataGateway`), with Alpha Vantage CPI as a secondary source.
- **Persistence:** SQLite (`portfolio_tracker.db` via `sqlite-jdbc`) for accounts (`DatabaseUserRepository`), portfolios (`DatabasePortfolioRepository`), and CPI observations (`DatabaseInflationDataGateway`), plus JSON file repository implementations (`FileUserRepository`, `FilePortfolioRepository`).
- **Testing:** JUnit 5 (`junit-jupiter`), with stubbed/in-memory and temporary SQLite data access.
- **API keys:** stored in a local `.env` file, never committed. See Setup.

## Setup & Running

1. Clone the repo.
2. Copy `.env.example` to `.env` and set `ALPHAVANTAGE_API_KEY` for online access, or leave it blank to use locally saved data.
3. Build and run the integrated application:
   ```bash
   mvn compile exec:java
   ```
   *(Or explicitly: `mvn compile exec:java "-Dexec.mainClass=app.Main"` / `mvn compile exec:java "-Dexec.mainClass=app.AccountApp"`)*
4. Run tests:
   ```bash
   mvn test
   ```

### Run the integrated application

1. Use Java 11 or newer and Maven. Configure the API key or import authorized observations as described below.
2. Run `mvn compile exec:java`.
3. Sign up or log in, then navigate across all four feature tabs in the signed-in workspace:
   - **Dashboard (UC2):** Add buy/sell transactions and cash deposits/withdrawals, view total value, asset-class allocation, average cost and gain/loss, and delete mistaken trades from the History tab.
   - **Stock Lookup (UC3):** Search a ticker such as `AAPL`, `MSFT`, `BND`, or `GLD`, view its price chart, and click **Add to portfolio** to record a buy in your signed-in account's portfolio.
   - **Performance (UC4):** Compare your portfolio's nominal and inflation-adjusted returns against the S&P 500 (`SPY`), S&P/TSX 60 (`XIU`), and CPI inflation.
   - **Rebalance (UC5):** Enter target asset-class percentages and a drift threshold to compute exact buy/sell rebalancing trades by asset class and by holding.
4. All user accounts and portfolio transactions are persisted automatically to `portfolio_tracker.db`.
5. Run `mvn test` to verify all five use cases, interface adapters, views, and data access implementations.

### Market data and offline operation

Stock Lookup derives the last close from the daily series. SQLite observations are shared across features and survive restarts. The app reuses recently retrieved daily prices for up to 18 hours and weekly closes for up to five days. Longer comparisons can use weekly closes. When a refresh fails, the app uses suitable saved observations and identifies saved reference prices. Offline coverage depends on what you previously fetched or imported. Look up a supported ticker with your key to populate its cache, then leave the key blank to use saved data.

The standard allowance and educational access options are described on [Alpha Vantage's support page](https://www.alphavantage.co/support/). The app pauses provider requests for a minute after temporary throttling, uses the HTTP retry interval when supplied in seconds, and waits up to 24 hours after an explicit daily quota message. These are retry intervals, independent of the provider's quota reset schedule.

The app keeps price series separate by source. Returns use the provider's Close series and omit dividends. Yahoo Finance's Close can reflect splits, so avoid using an imported Yahoo series to value trades spanning a split unless your recorded trade quantities and prices are on the same split basis. Toronto aliases such as `XIU.TO` are normalized to `XIU.TRT`. Portfolio calculations block mixed quote markets and do not convert currencies. Benchmark returns are in each benchmark's native currency, and the default CPI is U.S. CPI. A comparison is unavailable when the saved series has insufficient endpoint coverage or a gap of more than ten days. Exchange holidays and weekly observations may leave short gaps.

#### Import authorized historical observations

Create a UTF-8 tab-separated file with the header `ticker<TAB>trading_date<TAB>close<TAB>retrieved_at`. Supply the actual trading date in ISO date format and the retrieval time in UTC ISO instant format. Use positive, finite unadjusted local-currency closes from a single authorized source per file. Each row represents an actual trading observation. The importer validates the file before writing and upserts observations without changing user accounts or portfolios. Reimport new rows to refresh the saved dataset.

```powershell
mvn compile exec:java "-Dexec.mainClass=data_access.MarketHistoryImport" "-Dexec.args=portfolio_tracker.db AuthorizedProvider market-data/prices.tsv"
mvn compile exec:java
mvn clean test
```

Only import or retain observations your license permits. Check the [Alpha Vantage terms](https://www.alphavantage.co/terms_of_service/) for local use and sharing rights. Keep downloaded data, private databases, and API keys out of Git.

#### Import a Yahoo Finance CSV

Open an eligible security in Yahoo Finance, select **Historical Data**, choose **Historical Prices** and **Daily** frequency, and download the CSV. Yahoo documents CSV downloads for eligible instruments with Gold access. Import each file with its ticker and the UTC instant you downloaded it. The import uses Yahoo's `Close` column and leaves missing prices blank in the historical series. [Yahoo Finance download instructions](https://help.yahoo.com/kb/SLN2311.html)

```powershell
$retrievedAt = (Get-Date).ToUniversalTime().ToString("o")
mvn compile exec:java "-Dexec.mainClass=data_access.MarketHistoryImport" "-Dexec.args=portfolio_tracker.db --yahoo-csv XIU.TO market-data/XIU.TO.csv $retrievedAt"
mvn compile exec:java
```

Run the timestamp command when you download the CSV, or substitute its actual UTC retrieval timestamp when importing an older file.

#### Explicit simulated demo

```powershell
mvn compile exec:java "-Dexec.args=--demo"
```

Demo mode uses a separate `portfolio_tracker_demo.db` and a labeled window. Built-in demo tickers include `AAPL`, `MSFT`, `GOOGL`, `SPY`, `BND`, `TLT`, `GLD`, `CASH`, `BIL`, and `XIU`.

## Code Quality

- **Style:** [Checkstyle](https://checkstyle.org/) 10.26.1 with the Google Java Style rules (`checkstyle/google_checks.xml`, the same file the course uses). It runs in Maven's `validate` phase, so every `mvn compile` and `mvn test` checks style, and a violation fails the build. `src/main/java` has 0 violations. The only suppressed rule is `PackageName`, because our Clean Architecture packages use underscores (`use_case`, `data_access`); the reason is documented in `checkstyle/checkstyle-suppressions.xml`.
- **Formatting:** `mvn spotless:apply` reformats all code with google-java-format; run it before pushing.
- **Tests:** JUnit 5 tests mirror every package (entities, interactors, presenters, data access and views). Use cases are tested with in-memory and stub data access, so tests never call the real API. Run `mvn test`.
- **Review process:** `main` is protected. Every change goes through a pull request with a description of what changed and why. At least one other member reviews it, and it is merged only once the tests pass. Reviewers request changes when needed (for example, when a merge dropped methods another use case depended on).

```bash
mvn validate        # Checkstyle only
mvn spotless:apply  # auto-format
mvn test            # Checkstyle + all tests
```

## Milestones

| Phase | Goal | Done when |
|-------|------|-----------|
| 1 | Repo, README, entities, package skeleton | Entities have unit tests; all leads have a branch |
| 2 | Interactors and stub UIs per use case | Each interactor passes tests with stub data access implementations |
| 3 | Real data and persistence wired in | Log in → add holding → see value works end to end |
| 4 | Remaining UCs integrated, polish | All five use cases demoable |
| 5 | Stretch goals, bug fixes, final demo | Demo script rehearsed |

## Team Workflow

- `main` is protected; all changes go through pull requests.
- Branch naming: `uc<number>-<short-description>`.
- Each PR needs at least one review from another member.
- Keep entities stable; changes to entities need a heads-up in the team chat.
- Weekly sync meetings; the progress checklist below is updated after each one.

## Progress Checklist

- [x] Repo created and shared with all members
- [x] README blueprint finalized
- [x] Use cases assigned
- [x] Entities implemented and tested
- [x] UC1 Account & Session
- [x] UC2 Portfolio Dashboard
- [x] UC3 Stock Lookup & Evaluator
- [x] UC4 Performance vs. Benchmark & Inflation
- [x] UC5 Rebalancing Planner

## Risks & Mitigations

| Risk | Mitigation |
|------|------------|
| API rate limits | Cache responses; use stubs in tests; keep a small set of demo tickers |
| API outage during demo | Fall back to cached data |
| Scope creep | Stretch goals start only after all five UCs work |
| Merge conflicts in shared entities | Lock entities early; small, frequent PRs |
| Uneven workload | Review progress weekly; supporting members help the lead who is behind |
