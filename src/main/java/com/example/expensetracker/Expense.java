package com.example.expensetracker;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** Represents an immutable personal expense record. */
public final class Expense {
    private final String id;
    private final String description;
    private final String category;
    private final BigDecimal amount;
    private final LocalDate date;

    public Expense(String description, String category, BigDecimal amount, LocalDate date) {
        this(UUID.randomUUID().toString(), description, category, amount, date);
    }

    public Expense(String id, String description, String category, BigDecimal amount, LocalDate date) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Expense ID is required.");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("Description is required.");
        }
        if (category == null || category.isBlank()) {
            throw new IllegalArgumentException("Category is required.");
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero.");
        }
        BigDecimal normalizedAmount = amount.setScale(2, RoundingMode.HALF_UP);
        if (normalizedAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Amount must be at least 0.01.");
        }
        if (date == null) {
            throw new IllegalArgumentException("Date is required.");
        }
        this.id = id.trim();
        this.description = description.trim();
        this.category = category.trim();
        this.amount = normalizedAmount;
        this.date = date;
    }

    public String getId() {
        return id;
    }

    public String getDescription() {
        return description;
    }

    public String getCategory() {
        return category;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDate getDate() {
        return date;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Expense that)) {
            return false;
        }
        return id.equals(that.id)
                && description.equals(that.description)
                && category.equals(that.category)
                && amount.compareTo(that.amount) == 0
                && date.equals(that.date);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, description, category, amount.stripTrailingZeros(), date);
    }

    @Override
    public String toString() {
        return "Expense{id='%s', date=%s, category='%s', description='%s', amount=%s}"
                .formatted(id, date, category, description, amount.toPlainString());
    }
}
