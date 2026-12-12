package com.example.expensetracker;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Standalone unit test suite for Expense and ExpenseTracker (no external dependencies). */
public class ExpenseTrackerTest {
    private static int passed = 0;

    public static void main(String[] args) throws IOException {
        run("Expense validates required fields and positive amount", ExpenseTrackerTest::testExpenseValidation);
        run("Expense normalizes amount scale and trims fields", ExpenseTrackerTest::testExpenseNormalization);
        run("Tracker sorts newest first and returns unmodifiable views", ExpenseTrackerTest::testSortingAndImmutability);
        run("Tracker calculates exact BigDecimal totals and merges categories case-insensitively", ExpenseTrackerTest::testTotalsAndCategories);
        run("Tracker filters by category and month", ExpenseTrackerTest::testFiltering);
        run("Tracker persists and reloads CSV with commas and quotes", ExpenseTrackerTest::testCsvRoundTripWithSpecialCharacters);
        run("Tracker deletes by exact ID and unique prefix", ExpenseTrackerTest::testDeleteByIdAndPrefix);
        run("Tracker records warnings for malformed CSV rows and loads valid rows", ExpenseTrackerTest::testMalformedCsvHandling);
        run("Tracker loads legacy pipe-delimited files", ExpenseTrackerTest::testLegacyPipeFormatCompatibility);

        System.out.println("All " + passed + " tests passed.");
    }

    private static void testExpenseValidation() {
        LocalDate today = LocalDate.of(2026, 12, 12);
        assertThrows(IllegalArgumentException.class, () -> new Expense("", "Food", new BigDecimal("10.00"), today));
        assertThrows(IllegalArgumentException.class, () -> new Expense("Lunch", "   ", new BigDecimal("10.00"), today));
        assertThrows(IllegalArgumentException.class, () -> new Expense("Lunch", "Food", BigDecimal.ZERO, today));
        assertThrows(IllegalArgumentException.class, () -> new Expense("Lunch", "Food", new BigDecimal("-5.00"), today));
        assertThrows(IllegalArgumentException.class, () -> new Expense("Lunch", "Food", new BigDecimal("0.001"), today));
        assertThrows(IllegalArgumentException.class, () -> new Expense("Lunch", "Food", new BigDecimal("10.00"), null));
        assertThrows(IllegalArgumentException.class, () -> new Expense("  ", "Lunch", "Food", new BigDecimal("10.00"), today));
    }

    private static void testExpenseNormalization() {
        Expense e = new Expense("  Coffee  ", "  Food ", new BigDecimal("4.5"), LocalDate.of(2026, 12, 12));
        assertEquals("Coffee", e.getDescription());
        assertEquals("Food", e.getCategory());
        assertEquals(new BigDecimal("4.50"), e.getAmount());
        assertTrue(!e.getId().isBlank(), "Generated ID should not be blank");
    }

    private static void testSortingAndImmutability() throws IOException {
        Path tempDir = Files.createTempDirectory("expense-test-");
        try {
            ExpenseTracker tracker = new ExpenseTracker(tempDir.resolve("expenses.csv"));
            tracker.addExpense(new Expense("Older", "Travel", new BigDecimal("25.00"), LocalDate.of(2026, 12, 1)));
            tracker.addExpense(new Expense("Newer", "Food", new BigDecimal("12.00"), LocalDate.of(2026, 12, 12)));

            List<Expense> list = tracker.getExpenses();
            assertEquals(2, list.size());
            assertEquals("Newer", list.get(0).getDescription());
            assertEquals("Older", list.get(1).getDescription());
            assertThrows(UnsupportedOperationException.class, () -> list.add(list.get(0)));
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private static void testTotalsAndCategories() throws IOException {
        Path tempDir = Files.createTempDirectory("expense-test-");
        try {
            ExpenseTracker tracker = new ExpenseTracker(tempDir.resolve("expenses.csv"));
            tracker.addExpense(new Expense("Tea", "Food", new BigDecimal("0.10"), LocalDate.of(2026, 11, 20)));
            tracker.addExpense(new Expense("Snack", "food", new BigDecimal("0.20"), LocalDate.of(2026, 12, 5)));
            tracker.addExpense(new Expense("Bus", "Travel", new BigDecimal("3.50"), LocalDate.of(2026, 12, 6)));

            assertEquals(new BigDecimal("3.80"), tracker.getTotal());

            Map<String, BigDecimal> byCategory = tracker.getCategoryTotals();
            assertEquals(2, byCategory.size());
            assertEquals(new BigDecimal("0.30"), byCategory.get("Food"));
            assertEquals(new BigDecimal("3.50"), byCategory.get("Travel"));

            Map<YearMonth, BigDecimal> byMonth = tracker.getMonthlyTotals();
            assertEquals(new BigDecimal("3.70"), byMonth.get(YearMonth.of(2026, 12)));
            assertEquals(new BigDecimal("0.10"), byMonth.get(YearMonth.of(2026, 11)));
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private static void testFiltering() throws IOException {
        Path tempDir = Files.createTempDirectory("expense-test-");
        try {
            ExpenseTracker tracker = new ExpenseTracker(tempDir.resolve("expenses.csv"));
            tracker.addExpense(new Expense("Lunch", "Food", new BigDecimal("15.00"), LocalDate.of(2026, 12, 10)));
            tracker.addExpense(new Expense("Train", "Travel", new BigDecimal("40.00"), LocalDate.of(2026, 11, 15)));

            List<Expense> food = tracker.getExpensesByCategory("food");
            assertEquals(1, food.size());
            assertEquals("Lunch", food.get(0).getDescription());

            List<Expense> dec = tracker.getExpensesByMonth(YearMonth.of(2026, 12));
            assertEquals(1, dec.size());
            assertEquals("Lunch", dec.get(0).getDescription());
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private static void testCsvRoundTripWithSpecialCharacters() throws IOException {
        Path tempDir = Files.createTempDirectory("expense-test-");
        try {
            Path file = tempDir.resolve("nested").resolve("expenses.csv");
            ExpenseTracker writer = new ExpenseTracker(file);
            Expense original = new Expense(
                    "Lunch, \"team\" pizza | soda",
                    "Food, Social",
                    new BigDecimal("42.75"),
                    LocalDate.of(2026, 12, 12));
            writer.addExpense(original);

            ExpenseTracker reader = new ExpenseTracker(file);
            assertEquals(List.of(original), reader.getExpenses());
            assertTrue(reader.getLoadWarnings().isEmpty(), "Valid CSV should produce no warnings");
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private static void testDeleteByIdAndPrefix() throws IOException {
        Path tempDir = Files.createTempDirectory("expense-test-");
        try {
            Path file = tempDir.resolve("expenses.csv");
            ExpenseTracker tracker = new ExpenseTracker(file);
            Expense e1 = new Expense("abc-1111", "Coffee", "Food", new BigDecimal("3.00"), LocalDate.of(2026, 12, 1));
            Expense e2 = new Expense("abc-2222", "Book", "Learning", new BigDecimal("20.00"), LocalDate.of(2026, 12, 2));
            Expense e3 = new Expense("xyz-9999", "Ticket", "Travel", new BigDecimal("15.00"), LocalDate.of(2026, 12, 3));
            tracker.addExpense(e1);
            tracker.addExpense(e2);
            tracker.addExpense(e3);

            assertThrows(IllegalArgumentException.class, () -> tracker.deleteByIdOrPrefix("abc-"));

            Optional<Expense> deletedPrefix = tracker.deleteByIdOrPrefix("xyz");
            assertTrue(deletedPrefix.isPresent(), "Unique prefix should delete matching expense");
            assertEquals("xyz-9999", deletedPrefix.get().getId());

            assertTrue(tracker.deleteExpense("abc-1111"), "Exact ID delete should succeed");
            assertTrue(!tracker.deleteExpense("missing-id"), "Missing ID delete should return false");

            ExpenseTracker reloaded = new ExpenseTracker(file);
            assertEquals(1, reloaded.getExpenses().size());
            assertEquals("abc-2222", reloaded.getExpenses().get(0).getId());
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private static void testMalformedCsvHandling() throws IOException {
        Path tempDir = Files.createTempDirectory("expense-test-");
        try {
            Path file = tempDir.resolve("expenses.csv");
            Files.write(file, List.of(
                    "id,description,category,amount,date",
                    "id-1,Valid Lunch,Food,12.50,2026-12-12",
                    "bad-row-without-enough-columns",
                    "id-2,Bad Amount,Food,-5.00,2026-12-12",
                    "id-3,\"Unclosed quote,Food,10.00,2026-12-12"
            ), StandardCharsets.UTF_8);

            ExpenseTracker tracker = new ExpenseTracker(file);
            assertEquals(1, tracker.getExpenses().size());
            assertEquals("Valid Lunch", tracker.getExpenses().get(0).getDescription());
            assertEquals(3, tracker.getLoadWarnings().size());
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private static void testLegacyPipeFormatCompatibility() throws IOException {
        Path tempDir = Files.createTempDirectory("expense-test-");
        try {
            Path file = tempDir.resolve("expenses.csv");
            Files.write(file, List.of(
                    "id|description|category|amount|date",
                    "legacy-1|Metro Pass|Travel|30.0|2026-12-01"
            ), StandardCharsets.UTF_8);

            ExpenseTracker tracker = new ExpenseTracker(file);
            assertEquals(1, tracker.getExpenses().size());
            assertEquals(new BigDecimal("30.00"), tracker.getExpenses().get(0).getAmount());
        } finally {
            deleteRecursively(tempDir);
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static void run(String name, ThrowingRunnable test) {
        try {
            test.run();
            passed++;
            System.out.println("[PASS] " + name);
        } catch (Exception e) {
            throw new AssertionError("[FAIL] " + name + ": " + e.getMessage(), e);
        }
    }

    private static void assertEquals(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("Expected <" + expected + "> but got <" + actual + ">");
        }
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void assertThrows(Class<? extends Throwable> expectedType, ThrowingRunnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            if (expectedType.isInstance(t)) {
                return;
            }
            throw new AssertionError("Expected " + expectedType.getSimpleName() + " but threw " + t.getClass().getSimpleName(), t);
        }
        throw new AssertionError("Expected " + expectedType.getSimpleName() + " to be thrown, but nothing was thrown.");
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (var stream = Files.walk(root)) {
            stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        }
    }
}
