package ru.ef.finance.core;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static ru.ef.finance.core.Operation.Type.EXPENSE;
import static ru.ef.finance.core.Operation.Type.INCOME;

class WalletTest {
    private final Wallet wallet = new Wallet();
    private static final LocalDate DATE = LocalDate.of(2026, 11, 1);

    private void add(Operation.Type type, String category, String amount) {
        wallet.add(new Operation(type, category, new BigDecimal(amount), DATE, null));
    }

    private void checkMoney(String expected, BigDecimal actual) {
        assertEquals(0, actual.compareTo(new BigDecimal(expected)), () -> expected + " != " + actual);
    }

    @Test
    void reproducesAssignmentExample() {
        add(INCOME, "Зарплата", "20000");
        add(INCOME, "Зарплата", "40000");
        add(INCOME, "Бонус", "3000");
        add(EXPENSE, "Еда", "300");
        add(EXPENSE, "Еда", "500");
        add(EXPENSE, "Развлечения", "3000");
        add(EXPENSE, "Коммунальные услуги", "3000");
        add(EXPENSE, "Такси", "1500");
        wallet.setBudget("Еда", new BigDecimal("4000"));
        wallet.setBudget("Развлечения", new BigDecimal("3000"));
        wallet.setBudget("Коммунальные услуги", new BigDecimal("2500"));

        Report report = wallet.report(List.of(), null, null);
        checkMoney("63000", report.income());
        checkMoney("8300", report.expenses());
        checkMoney("54700", wallet.balance());
        checkMoney("60000", report.rows().get("Зарплата").income());
        checkMoney("3200", report.rows().get("Еда").remaining());
        checkMoney("0", report.rows().get("Развлечения").remaining());
        checkMoney("-500", report.rows().get("Коммунальные услуги").remaining());
        assertNull(report.rows().get("Такси").budget());
    }

    @Test
    void amountsAreExactToTheKopeck() {
        add(INCOME, "Доход", "0.30");
        add(EXPENSE, "Еда", "0.10");
        add(EXPENSE, "Еда", "0.20");
        checkMoney("0", wallet.balance());
    }

    @Test
    void rejectsZeroNegativeAndFractionalKopecks() {
        for (String amount : List.of("0", "-0.01", "15.345")) {
            assertThrows(IllegalArgumentException.class, () -> add(INCOME, "Еда", amount));
        }
        assertTrue(wallet.snapshot().operations().isEmpty());
    }

    @Test
    void rejectsBlankAndDuplicateCategories() {
        wallet.createCategory(" Еда ");
        assertThrows(IllegalArgumentException.class, () -> wallet.createCategory("Еда"));
        assertThrows(IllegalArgumentException.class, () -> wallet.createCategory("  "));
    }

    @Test
    void renameMigratesBudgetAndHistory() {
        add(EXPENSE, "Кафе", "25");
        wallet.setBudget("Кафе", new BigDecimal("100"));
        wallet.renameCategory("Кафе", "Обеды");
        var record = wallet.snapshot();
        assertEquals(List.of("Обеды"), record.categories());
        assertEquals("Обеды", record.operations().getFirst().category());
        checkMoney("75", wallet.report(List.of("Обеды"), null, null).rows().get("Обеды").remaining());
    }

    @Test
    void rejectsRenameCollisionWithoutChangingWallet() {
        wallet.createCategory("A");
        wallet.createCategory("B");
        var initial = wallet.snapshot();
        assertThrows(IllegalArgumentException.class, () -> wallet.renameCategory("A", "B"));
        assertEquals(initial, wallet.snapshot());
    }

    @Test
    void updatesAndRemovesBudget() {
        wallet.createCategory("Такси");
        wallet.setBudget("Такси", BigDecimal.TEN);
        wallet.setBudget("Такси", BigDecimal.ZERO);
        checkMoney("0", wallet.snapshot().budgets().get("Такси"));
        wallet.removeBudget("Такси");
        assertTrue(wallet.snapshot().budgets().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> wallet.removeBudget("Такси"));
    }

    @Test
    void rejectsNegativeBudgetOrUnknownCategory() {
        wallet.createCategory("Еда");
        assertThrows(IllegalArgumentException.class, () -> wallet.setBudget("Еда", new BigDecimal("-1")));
        assertThrows(IllegalArgumentException.class, () -> wallet.setBudget("Такси", BigDecimal.ONE));
    }

    @Test
    void warnsAtEightyAndOneHundredPercentAndOnOverdraft() {
        add(INCOME, "Оклад", "100");
        wallet.createCategory("Еда");
        wallet.setBudget("Еда", new BigDecimal("100"));
        add(EXPENSE, "Еда", "79.99");
        assertTrue(wallet.alerts("Еда").isEmpty());
        add(EXPENSE, "Еда", "0.01");
        assertTrue(wallet.alerts("Еда").getFirst().contains("80%"));
        add(EXPENSE, "Еда", "20");
        assertTrue(wallet.alerts("Еда").contains("Баланс кошелька равен нулю."));
        assertTrue(wallet.alerts("Еда").getFirst().contains("исчерпан"));
        add(EXPENSE, "Еда", "0.01");
        assertTrue(wallet.alerts("Еда").getFirst().contains("0.01"));
        assertTrue(wallet.alerts("Еда").contains("Расходы превысили доходы."));
    }

    @Test
    void filtersBySeveralCategoriesAndInclusiveDates() {
        for (int day = 0; day < 3; day++) {
            wallet.add(new Operation(EXPENSE, "Еда", BigDecimal.TEN, DATE.plusDays(day), null));
        }
        add(EXPENSE, "Кафе", "5");
        add(EXPENSE, "Такси", "100");
        wallet.setBudget("Еда", new BigDecimal("70"));
        var report = wallet.report(List.of("Еда", "Кафе", "Еда"), DATE, DATE.plusDays(1));
        checkMoney("25", report.expenses());
        checkMoney("40", report.rows().get("Еда").remaining());
        assertEquals(3, report.count());
    }

    @Test
    void reportsEmptySelectionAndInvalidFilters() {
        add(INCOME, "Зарплата", "1000");
        assertEquals(0, wallet.report(List.of(), DATE.plusDays(1), null).count());
        assertThrows(IllegalArgumentException.class, () -> wallet.report(List.of("Опечатка"), null, null));
        assertThrows(IllegalArgumentException.class, () -> wallet.report(List.of(), DATE, DATE.minusDays(1)));
    }

    @Test
    void rejectsOrphanedOperationInSnapshot() {
        var bad = new Wallet.Snapshot(List.of(), Map.of(),
                List.of(new Operation(EXPENSE, "Нет категории", BigDecimal.ONE, DATE, null)));
        assertThrows(IllegalArgumentException.class, () -> Wallet.restore(bad));
    }
}
