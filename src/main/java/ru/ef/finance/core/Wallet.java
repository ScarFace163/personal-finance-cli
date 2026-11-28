package ru.ef.finance.core;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static ru.ef.finance.core.Operation.Type.EXPENSE;
import static ru.ef.finance.core.Operation.Type.INCOME;

public final class Wallet {
    private final Set<String> categories = new LinkedHashSet<>();
    private final Map<String, BigDecimal> budgets = new LinkedHashMap<>();
    private final List<Operation> operations = new ArrayList<>();

    public record Snapshot(List<String> categories, Map<String, BigDecimal> budgets, List<Operation> operations) {}

    public Snapshot snapshot() {
        return new Snapshot(List.copyOf(categories), Map.copyOf(budgets), List.copyOf(operations));
    }

    public static Wallet restore(Snapshot data) {
        if (data == null || data.categories() == null || data.budgets() == null || data.operations() == null) {
            throw new IllegalArgumentException("В снимке должны быть категории, бюджеты и операции.");
        }
        var wallet = new Wallet();
        data.categories().forEach(wallet::createCategory);
        data.budgets().forEach(wallet::setBudget);
        for (Operation op : data.operations()) {
            if (op == null) {
                throw new IllegalArgumentException("Пустая операция в снимке.");
            }
            wallet.requireCategory(op.category());
            wallet.operations.add(op);
        }
        return wallet;
    }

    public void createCategory(String rawName) {
        String name = Operation.categoryName(rawName);
        if (!categories.add(name)) {
            throw new IllegalArgumentException("Категория уже есть: " + name);
        }
    }

    public void requireCategory(String name) {
        if (!categories.contains(name)) {
            throw new IllegalArgumentException("Неизвестная категория: " + name);
        }
    }

    public void renameCategory(String oldName, String newName) {
        requireCategory(oldName);
        String name = Operation.categoryName(newName);
        createCategory(name);
        categories.remove(oldName);
        if (budgets.containsKey(oldName)) {
            budgets.put(name, budgets.remove(oldName));
        }
        operations.replaceAll(op -> op.category().equals(oldName) ? op.inCategory(name) : op);
    }

    public void setBudget(String category, BigDecimal limit) {
        requireCategory(category);
        BigDecimal amount = Operation.money(limit);
        if (amount.signum() < 0) {
            throw new IllegalArgumentException("Бюджет не может быть отрицательным.");
        }
        budgets.put(category, amount);
    }

    public void removeBudget(String category) {
        requireCategory(category);
        if (budgets.remove(category) == null) {
            throw new IllegalArgumentException("Для категории не установлен бюджет.");
        }
    }

    public void add(Operation operation) {
        categories.add(operation.category());
        operations.add(operation);
    }

    public BigDecimal balance() {
        BigDecimal total = BigDecimal.ZERO;
        for (Operation op : operations) {
            total = op.type() == INCOME ? total.add(op.amount()) : total.subtract(op.amount());
        }
        return total;
    }

    BigDecimal spent(String category) {
        return operations.stream()
                .filter(op -> op.type() == EXPENSE && op.category().equals(category))
                .map(Operation::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public List<String> alerts(String category) {
        List<String> messages = new ArrayList<>();
        BigDecimal limit = budgets.get(category);
        if (limit != null) {
            BigDecimal spent = spent(category);
            if (spent.compareTo(limit) > 0) {
                messages.add("Превышен бюджет «" + category + "» на " + spent.subtract(limit) + " ₽.");
            } else if (spent.signum() > 0 && spent.compareTo(limit) == 0) {
                messages.add("Бюджет «" + category + "» исчерпан.");
            } else if (spent.signum() > 0 && spent.compareTo(limit.multiply(new BigDecimal("0.80"))) >= 0) {
                messages.add("Использовано не менее 80% бюджета «" + category + "».");
            }
        }
        int sign = balance().signum();
        if (sign < 0) {
            messages.add("Расходы превысили доходы.");
        } else if (sign == 0 && !operations.isEmpty()) {
            messages.add("Баланс кошелька равен нулю.");
        }
        return messages;
    }

    public Report report(List<String> selected, LocalDate from, LocalDate to) {
        return Report.build(this, selected, from, to);
    }
}
