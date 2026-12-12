package com.example.expensetracker;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

/** Business logic and CSV-based persistence for expenses. */
public class ExpenseTracker {
    private static final String CSV_HEADER = "id,description,category,amount,date";
    private static final String LEGACY_PIPE_HEADER = "id|description|category|amount|date";
    private static final Comparator<Expense> DISPLAY_ORDER = Comparator
            .comparing(Expense::getDate).reversed()
            .thenComparing(Expense::getCategory, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Expense::getDescription, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Expense::getId);

    private final List<Expense> expenses = new ArrayList<>();
    private final List<String> loadWarnings = new ArrayList<>();
    private final Path storageFile;

    public ExpenseTracker(Path storageFile) throws IOException {
        this.storageFile = Objects.requireNonNull(storageFile, "Storage file path is required.");
        load();
    }

    public void addExpense(Expense expense) throws IOException {
        Objects.requireNonNull(expense, "Expense is required.");
        expenses.add(expense);
        save();
    }

    public boolean deleteExpense(String id) throws IOException {
        if (id == null || id.isBlank()) {
            return false;
        }
        String targetId = id.trim();
        boolean removed = expenses.removeIf(expense -> expense.getId().equals(targetId));
        if (removed) {
            save();
        }
        return removed;
    }

    /**
     * Deletes an expense by full ID or unique ID prefix.
     *
     * @throws IllegalArgumentException if more than one expense matches the given prefix
     */
    public Optional<Expense> deleteByIdOrPrefix(String idOrPrefix) throws IOException {
        if (idOrPrefix == null || idOrPrefix.isBlank()) {
            return Optional.empty();
        }
        String query = idOrPrefix.trim();
        for (int i = 0; i < expenses.size(); i++) {
            Expense candidate = expenses.get(i);
            if (candidate.getId().equals(query)) {
                expenses.remove(i);
                save();
                return Optional.of(candidate);
            }
        }

        List<Expense> prefixMatches = expenses.stream()
                .filter(expense -> expense.getId().startsWith(query))
                .toList();
        if (prefixMatches.isEmpty()) {
            return Optional.empty();
        }
        if (prefixMatches.size() > 1) {
            throw new IllegalArgumentException(
                    "Multiple expenses match ID prefix '" + query + "'. Enter more characters.");
        }
        Expense matched = prefixMatches.get(0);
        expenses.remove(matched);
        save();
        return Optional.of(matched);
    }

    public List<Expense> getExpenses() {
        return expenses.stream().sorted(DISPLAY_ORDER).toList();
    }

    public List<Expense> getExpensesByCategory(String category) {
        if (category == null || category.isBlank()) {
            return List.of();
        }
        String target = category.trim();
        return expenses.stream()
                .filter(expense -> expense.getCategory().equalsIgnoreCase(target))
                .sorted(DISPLAY_ORDER)
                .toList();
    }

    public List<Expense> getExpensesByMonth(YearMonth month) {
        if (month == null) {
            return List.of();
        }
        return expenses.stream()
                .filter(expense -> YearMonth.from(expense.getDate()).equals(month))
                .sorted(DISPLAY_ORDER)
                .toList();
    }

    public BigDecimal getTotal() {
        return expenses.stream()
                .map(Expense::getAmount)
                .reduce(zeroAmount(), BigDecimal::add);
    }

    /** Returns category totals merged case-insensitively and sorted alphabetically. */
    public Map<String, BigDecimal> getCategoryTotals() {
        Map<String, String> displayNames = new LinkedHashMap<>();
        Map<String, BigDecimal> grouped = new TreeMap<>();

        expenses.stream()
                .sorted(Comparator.comparing(Expense::getCategory, String.CASE_INSENSITIVE_ORDER))
                .forEach(expense -> {
                    String key = expense.getCategory().toLowerCase(Locale.ROOT);
                    displayNames.putIfAbsent(key, expense.getCategory());
                    grouped.merge(key, expense.getAmount(), BigDecimal::add);
                });

        Map<String, BigDecimal> totals = new LinkedHashMap<>();
        for (Map.Entry<String, BigDecimal> entry : grouped.entrySet()) {
            totals.put(displayNames.get(entry.getKey()), entry.getValue());
        }
        return Collections.unmodifiableMap(totals);
    }

    /** Returns monthly totals ordered from most recent month to oldest. */
    public Map<YearMonth, BigDecimal> getMonthlyTotals() {
        Map<YearMonth, BigDecimal> totals = new TreeMap<>(Comparator.reverseOrder());
        for (Expense expense : expenses) {
            totals.merge(YearMonth.from(expense.getDate()), expense.getAmount(), BigDecimal::add);
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(totals));
    }

    public List<String> getLoadWarnings() {
        return List.copyOf(loadWarnings);
    }

    private BigDecimal zeroAmount() {
        return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    }

    private void load() throws IOException {
        if (!Files.exists(storageFile)) {
            return;
        }
        List<String> lines = Files.readAllLines(storageFile, StandardCharsets.UTF_8);
        for (int i = 0; i < lines.size(); i++) {
            int lineNumber = i + 1;
            String line = lines.get(i);
            if (line.isBlank() || line.equals(CSV_HEADER) || line.equals(LEGACY_PIPE_HEADER)) {
                continue;
            }
            List<String> fields = parseRecordLine(line);
            if (fields == null || fields.size() != 5) {
                loadWarnings.add("Skipped malformed record at line " + lineNumber + ".");
                continue;
            }
            try {
                expenses.add(new Expense(
                        fields.get(0),
                        fields.get(1),
                        fields.get(2),
                        new BigDecimal(fields.get(3).trim()),
                        LocalDate.parse(fields.get(4).trim())));
            } catch (RuntimeException e) {
                loadWarnings.add("Skipped invalid record at line " + lineNumber + ": " + e.getMessage());
            }
        }
    }

    private void save() throws IOException {
        Path absoluteStorage = storageFile.toAbsolutePath();
        Path parent = absoluteStorage.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        List<String> lines = new ArrayList<>(expenses.size() + 1);
        lines.add(CSV_HEADER);
        for (Expense expense : expenses) {
            lines.add(String.join(",",
                    escapeCsv(expense.getId()),
                    escapeCsv(expense.getDescription()),
                    escapeCsv(expense.getCategory()),
                    expense.getAmount().toPlainString(),
                    expense.getDate().toString()));
        }

        Path tempDir = parent != null ? parent : Path.of(".");
        Path tempFile = Files.createTempFile(tempDir, "expenses-", ".tmp");
        try {
            Files.write(tempFile, lines, StandardCharsets.UTF_8);
            try {
                Files.move(tempFile, absoluteStorage,
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException | AccessDeniedException ignored) {
                try {
                    Files.move(tempFile, absoluteStorage, StandardCopyOption.REPLACE_EXISTING);
                } catch (AccessDeniedException fallbackIgnored) {
                    // On Windows, security scanners can briefly lock newly created temp files during replace.
                    Files.write(absoluteStorage, lines, StandardCharsets.UTF_8);
                }
            }
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }

    private List<String> parseRecordLine(String line) {
        List<String> csvFields = parseCsvLine(line);
        if (csvFields != null && csvFields.size() == 5) {
            return csvFields;
        }
        // Backward compatibility for files written with the earlier pipe-delimited format.
        if (line.contains("|")) {
            String[] pipeFields = line.split("\\|", -1);
            if (pipeFields.length == 5) {
                return List.of(pipeFields);
            }
        }
        return csvFields;
    }

    private static List<String> parseCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(ch);
                }
            } else {
                if (ch == '"') {
                    inQuotes = true;
                } else if (ch == ',') {
                    fields.add(current.toString());
                    current.setLength(0);
                } else {
                    current.append(ch);
                }
            }
        }

        if (inQuotes) {
            return null;
        }
        fields.add(current.toString());
        return fields;
    }

    private static String escapeCsv(String value) {
        String sanitized = value.replace("\r", " ").replace("\n", " ");
        if (sanitized.contains(",") || sanitized.contains("\"")) {
            return "\"" + sanitized.replace("\"", "\"\"") + "\"";
        }
        return sanitized;
    }
}
