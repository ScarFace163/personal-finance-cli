package ru.ef.finance.core;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

public record Operation(Type type, String category, BigDecimal amount, LocalDate date, String counterparty) {
    public enum Type { INCOME, EXPENSE }

    public Operation {
        if (type == null || date == null) {
            throw new IllegalArgumentException("Для операции нужны тип и дата.");
        }
        category = categoryName(category);
        amount = money(amount);
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Сумма операции должна быть больше нуля.");
        }
    }

    static String categoryName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Название категории не может быть пустым.");
        }
        return name.strip();
    }

    static BigDecimal money(BigDecimal amount) {
        if (amount == null) {
            throw new IllegalArgumentException("Укажите сумму.");
        }
        try {
            return amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Сумма должна быть точной до копейки.");
        }
    }

    Operation inCategory(String name) {
        return new Operation(type, name, amount, date, counterparty);
    }
}
