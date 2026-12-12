package com.example.expensetracker;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Scanner;

/** Console entry point for the Personal Expense Tracker. */
public class Main {
    private static final Path DEFAULT_DATA_FILE = Path.of("data", "expenses.csv");

    private final ExpenseTracker tracker;
    private final Scanner input;

    public Main(ExpenseTracker tracker, Scanner input) {
        this.tracker = tracker;
        this.input = input;
    }

    public static void main(String[] args) {
        try {
            ExpenseTracker tracker = new ExpenseTracker(DEFAULT_DATA_FILE);
            for (String warning : tracker.getLoadWarnings()) {
                System.err.println("Warning: " + warning);
            }
            new Main(tracker, new Scanner(System.in)).runMenu();
        } catch (IOException e) {
            System.err.println("Unable to access expense data: " + e.getMessage());
        }
    }

    private void runMenu() {
        while (true) {
            System.out.println("\n========== PERSONAL EXPENSE TRACKER ==========");
            System.out.println("1. Add expense");
            System.out.println("2. View all expenses");
            System.out.println("3. Filter expenses");
            System.out.println("4. View spending summary");
            System.out.println("5. Delete expense");
            System.out.println("6. Exit");
            Optional<String> choice = prompt("Choose an option: ");
            if (choice.isEmpty()) {
                System.out.println("\nInput closed. Goodbye!");
                return;
            }
            switch (choice.get().trim()) {
                case "1" -> addExpense();
                case "2" -> showExpenses(tracker.getExpenses());
                case "3" -> filterExpenses();
                case "4" -> showSummary();
                case "5" -> deleteExpense();
                case "6" -> {
                    System.out.println("Your expenses are saved. Goodbye!");
                    return;
                }
                default -> System.out.println("Please enter a number from 1 to 6.");
            }
        }
    }

    private void addExpense() {
        Optional<String> description = prompt("Description: ");
        Optional<String> category = prompt("Category (e.g. Food, Travel, Shopping): ");
        Optional<String> amountInput = prompt("Amount: ");
        Optional<String> dateInput = prompt("Date (YYYY-MM-DD, press Enter for today): ");

        if (description.isEmpty() || category.isEmpty() || amountInput.isEmpty() || dateInput.isEmpty()) {
            return;
        }

        try {
            BigDecimal amount = new BigDecimal(amountInput.get().trim());
            String rawDate = dateInput.get().trim();
            LocalDate date = rawDate.isEmpty() ? LocalDate.now() : LocalDate.parse(rawDate);
            tracker.addExpense(new Expense(description.get(), category.get(), amount, date));
            System.out.println("Expense added successfully.");
        } catch (NumberFormatException e) {
            System.out.println("Invalid input: Amount must be a valid number.");
        } catch (DateTimeParseException e) {
            System.out.println("Invalid input: Date must use YYYY-MM-DD format.");
        } catch (IllegalArgumentException e) {
            System.out.println("Invalid input: " + e.getMessage());
        } catch (IOException e) {
            System.out.println("Could not save expense: " + e.getMessage());
        }
    }

    private void filterExpenses() {
        System.out.println("Filter by: 1) Category  2) Month (YYYY-MM)");
        Optional<String> mode = prompt("Choose filter (1 or 2): ");
        if (mode.isEmpty()) {
            return;
        }
        switch (mode.get().trim()) {
            case "1" -> {
                Optional<String> category = prompt("Category: ");
                category.ifPresent(value -> showExpenses(tracker.getExpensesByCategory(value)));
            }
            case "2" -> {
                Optional<String> monthInput = prompt("Month (YYYY-MM): ");
                if (monthInput.isEmpty()) {
                    return;
                }
                try {
                    YearMonth month = YearMonth.parse(monthInput.get().trim());
                    showExpenses(tracker.getExpensesByMonth(month));
                } catch (DateTimeParseException e) {
                    System.out.println("Invalid month format. Please use YYYY-MM (e.g. 2026-12).");
                }
            }
            default -> System.out.println("Please choose 1 or 2.");
        }
    }

    private void showExpenses(List<Expense> expenses) {
        if (expenses.isEmpty()) {
            System.out.println("No matching expenses found.");
            return;
        }
        System.out.printf("%-4s %-12s %-18s %-20s %10s%n",
                "No.", "Date", "Category", "Description", "Amount");
        for (int i = 0; i < expenses.size(); i++) {
            Expense e = expenses.get(i);
            System.out.printf("%-4d %-12s %-18s %-20s %10s%n",
                    i + 1,
                    e.getDate(),
                    shorten(e.getCategory(), 17),
                    shorten(e.getDescription(), 19),
                    e.getAmount().toPlainString());
            System.out.println("     ID: " + e.getId());
        }
    }

    private void showSummary() {
        System.out.println("Total expenses: " + tracker.getTotal().toPlainString());
        Map<String, BigDecimal> categoryTotals = tracker.getCategoryTotals();
        if (categoryTotals.isEmpty()) {
            System.out.println("No spending data available.");
            return;
        }
        System.out.println("Spending by category:");
        for (Map.Entry<String, BigDecimal> entry : categoryTotals.entrySet()) {
            System.out.printf("- %-20s %10s%n", entry.getKey(), entry.getValue().toPlainString());
        }
        System.out.println("Spending by month:");
        for (Map.Entry<YearMonth, BigDecimal> entry : tracker.getMonthlyTotals().entrySet()) {
            System.out.printf("- %-20s %10s%n", entry.getKey(), entry.getValue().toPlainString());
        }
    }

    private void deleteExpense() {
        List<Expense> current = tracker.getExpenses();
        if (current.isEmpty()) {
            System.out.println("No expenses recorded yet.");
            return;
        }
        showExpenses(current);
        Optional<String> selection = prompt("Enter item number (1-" + current.size() + ") or expense ID: ");
        if (selection.isEmpty()) {
            return;
        }
        String query = selection.get().trim();
        if (query.isEmpty()) {
            System.out.println("Deletion cancelled.");
            return;
        }

        try {
            if (query.matches("\\d{1,6}")) {
                int index = Integer.parseInt(query);
                if (index < 1 || index > current.size()) {
                    System.out.println("Invalid item number. Choose between 1 and " + current.size() + ".");
                    return;
                }
                Expense target = current.get(index - 1);
                tracker.deleteExpense(target.getId());
                System.out.println("Deleted: " + target.getDescription() + " (" + target.getAmount().toPlainString() + ")");
                return;
            }

            Optional<Expense> deleted = tracker.deleteByIdOrPrefix(query);
            if (deleted.isPresent()) {
                Expense removed = deleted.get();
                System.out.println("Deleted: " + removed.getDescription() + " (" + removed.getAmount().toPlainString() + ")");
            } else {
                System.out.println("No expense found with that ID.");
            }
        } catch (IllegalArgumentException e) {
            System.out.println(e.getMessage());
        } catch (IOException e) {
            System.out.println("Could not update expense file: " + e.getMessage());
        }
    }

    private Optional<String> prompt(String label) {
        System.out.print(label);
        if (!input.hasNextLine()) {
            return Optional.empty();
        }
        return Optional.of(input.nextLine());
    }

    private static String shorten(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max - 3) + "...";
    }
}
