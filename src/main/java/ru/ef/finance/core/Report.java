package ru.ef.finance.core;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static java.math.BigDecimal.ZERO;

public record Report(Map<String, Row> rows, BigDecimal income, BigDecimal expenses, int count) {
    public record Row(BigDecimal income, BigDecimal expenses, BigDecimal budget, BigDecimal remaining) {
        Row add(Operation op) {
            return op.type() == Operation.Type.INCOME
                    ? new Row(income.add(op.amount()), expenses, budget, remaining)
                    : new Row(income, expenses.add(op.amount()), budget, remaining);
        }
    }

    static Report build(Wallet wallet, List<String> selected, LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("Начало периода позже конца.");
        }
        Wallet.Snapshot data = wallet.snapshot();
        Map<String, BigDecimal> spent = new LinkedHashMap<>();
        for (Operation op : data.operations()) {
            if (op.type() == Operation.Type.EXPENSE) {
                spent.merge(op.category(), op.amount(), BigDecimal::add);
            }
        }
        Map<String, Row> rows = new LinkedHashMap<>();
        for (String name : selected.isEmpty() ? data.categories() : selected) {
            wallet.requireCategory(name);
            BigDecimal limit = data.budgets().get(name);
            BigDecimal remaining = limit == null ? null : limit.subtract(spent.getOrDefault(name, ZERO));
            rows.put(name, new Row(ZERO, ZERO, limit, remaining));
        }
        BigDecimal income = ZERO;
        BigDecimal expenses = ZERO;
        int count = 0;
        for (Operation op : data.operations()) {
            if (!rows.containsKey(op.category()) || (from != null && op.date().isBefore(from))
                    || (to != null && op.date().isAfter(to))) {
                continue;
            }
            rows.put(op.category(), rows.get(op.category()).add(op));
            if (op.type() == Operation.Type.INCOME) {
                income = income.add(op.amount());
            } else {
                expenses = expenses.add(op.amount());
            }
            count++;
        }
        return new Report(rows, income, expenses, count);
    }
}
