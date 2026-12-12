# Personal Expense Tracker (Java)

A menu-driven Java console application for recording, filtering, and summarizing personal expenses. Built with clean separation between domain model, persistence/business logic, and CLI presentation, plus a zero-dependency unit test suite.

## Features
- Add an expense with description, category, exact decimal amount (`BigDecimal`), and date (defaults to today when left blank).
- View saved expenses sorted newest-first with deterministic tie-breaking.
- Filter expenses by category (case-insensitive) or by month (`YYYY-MM`).
- View total spending alongside case-insensitive category totals and monthly totals.
- Delete an expense by list number or by full/unique-prefix ID.
- Persist records in standard RFC-4180 CSV (`data/expenses.csv`) with safe atomic-fallback writes and startup warnings for any malformed lines.
- Validate required fields, positive monetary amounts, and date/number input without crashing on invalid input or EOF.

## Technologies and Concepts
- Java 17+ (compiled and tested on Java 22)
- OOP & Immutability: immutable `Expense` model and `ExpenseTracker` service
- Exact Monetary Math: `BigDecimal` with `RoundingMode.HALF_UP`
- Collections & Streams: `List.copyOf`, `Collections.unmodifiableMap`, `TreeMap`, `LinkedHashMap`, and `Stream` pipelines
- File Handling: `java.nio.file` with RFC-4180 CSV escaping/parsing and UTF-8 encoding
- Date API: `LocalDate` and `YearMonth`
- Testing: pure-JDK unit tests covering validation, sorting, totals, filtering, CSV round-tripping, and malformed input handling

## Run the Application
From the `JavaExpenseTracker` project root (the folder containing `README.md` and `src/`):

```bash
javac -d out src/main/java/com/example/expensetracker/*.java
java -cp out com.example.expensetracker.Main
```

The program creates `data/expenses.csv` automatically when the first expense is saved.

## Run the Unit Tests
```bash
javac -d out src/main/java/com/example/expensetracker/*.java src/test/java/com/example/expensetracker/*.java
java -cp out com.example.expensetracker.ExpenseTrackerTest
```

## Project Structure

```text
JavaExpenseTracker/
├── .gitignore
├── README.md
├── data/                                  # Created at runtime (gitignored)
└── src/
    ├── main/java/com/example/expensetracker/
    │   ├── Expense.java                   # Immutable expense domain model
    │   ├── ExpenseTracker.java            # Business logic, queries, and CSV storage
    │   └── Main.java                      # Console menu UI
    └── test/java/com/example/expensetracker/
        └── ExpenseTrackerTest.java        # Unit test suite
```

## Example Workflow
1. Select `1` and add: Description `Lunch`, Category `Food`, Amount `180`, Date `2026-12-12`.
2. Select `2` to view saved expenses sorted newest-first.
3. Select `3` to filter by category (`Food`) or month (`2026-12`).
4. Select `4` to view total, category-wise, and monthly spending summaries.
5. Select `5` to delete an expense by row number (`1`) or ID/prefix.
6. Select `6` to exit. Restarting the app reloads all saved expenses from `data/expenses.csv`.
