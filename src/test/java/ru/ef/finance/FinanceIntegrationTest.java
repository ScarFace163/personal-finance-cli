package ru.ef.finance;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.ef.finance.cli.FinanceCli;
import ru.ef.finance.core.FinanceService;
import ru.ef.finance.infra.JsonStorage;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class FinanceIntegrationTest {
    @TempDir Path dir;

    private String run(String script) throws IOException {
        var output = new StringWriter();
        try (var store = new JsonStorage(dir)) {
            var reader = new BufferedReader(new StringReader(script));
            new FinanceCli(new FinanceService(store), reader, new PrintWriter(output, true), () -> {
                String password = reader.readLine();
                return password == null ? null : password.toCharArray();
            }).run();
        }
        return output.toString();
    }

    private static final String EVE = "register eve\nsecret-test\nlogin eve\nsecret-test\n";
    private static final String LOGIN = "login eve\nsecret-test\n";

    @Test
    void exitAndNextLoginRestoreMoneyCategoriesAndHistory() throws IOException {
        run(EVE + "income Оклад 1234,56 2026-11-01\ncategory Еда\nbudget Еда 55\nexit\n");
        var result = run(LOGIN + "history\nreport\nexit\n");
        assertTrue(result.contains("2026-11-01  +1234.56 ₽  Оклад"));
        assertTrue(result.contains("Баланс кошелька: 1234.56"));
        assertTrue(result.contains("55.00"));
    }

    @Test
    void rejectsWrongPasswordAndDuplicateLogin() throws IOException {
        run(EVE + "exit\n");
        var result = run("register eve\nother\nlogin eve\nother\nreport\nexit\n");
        assertTrue(result.contains("уже занят"));
        assertTrue(result.contains("Неверный логин или пароль"));
        assertTrue(result.contains("Сначала войдите"));
        assertFalse(Files.readString(dir.resolve("accounts.json")).contains("secret-test"));
    }

    @Test
    void receiverGetsCreditAndSenderGetsDebitAfterRestart() throws IOException {
        run("register bob\nb\n" + EVE + "income Оклад 100\ntransfer bob 40,01\nexit\n");
        var sender = run(LOGIN + "report\nhistory\nexit\n");
        var receiver = run("login bob\nb\nreport\nhistory\nexit\n");
        assertTrue(sender.contains("Баланс кошелька: 59.99"));
        assertTrue(sender.contains("-40.01 ₽  Переводы [bob]"));
        assertTrue(receiver.contains("Баланс кошелька: 40.01"));
        assertTrue(receiver.contains("+40.01 ₽  Переводы [eve]"));
        assertFalse(receiver.contains("Оклад"));
    }

    @Test
    void failedTransfersLeaveBothWalletsUnchanged() throws IOException {
        var result = run("register bob\nb\n" + EVE
                + "income Оклад 4\ntransfer eve 1\ntransfer nobody 1\ntransfer bob 5\ntransfer bob -1\nreport\n");
        assertTrue(result.contains("самому себе"));
        assertTrue(result.contains("Получатель не найден"));
        assertTrue(result.contains("Недостаточно средств"));
        assertTrue(result.contains("больше нуля"));
        assertTrue(result.contains("Баланс кошелька: 4.00"));
        assertTrue(run("login bob\nb\nhistory\n").contains("Операций пока нет"));
    }

    @Test
    void exportsAndImportsSameWalletWithoutCredentials() throws IOException {
        Path file = dir.resolve("backup.json");
        run(EVE + "expense Еда 12\nbudget Еда 30\nexport " + file + "\nexpense Еда 10\nimport " + file + "\n");
        String json = Files.readString(file);
        assertFalse(json.contains("credentials"));
        assertFalse(json.contains("secret-test"));
        assertTrue(run(LOGIN + "report\n").contains("Расходы: 12.00"));
        assertTrue(run(LOGIN + "report\n").contains("18.00"));
    }

    @Test
    void badImportKeepsOriginalWallet() throws IOException {
        Path bad = dir.resolve("bad.json");
        Files.writeString(bad, "{\"categories\": [], \"budgets\": {\"missing\": 1}, \"operations\": []}");
        var result = run(EVE + "income Оклад 25\nimport " + bad + "\nreport\n");
        assertTrue(result.contains("Неизвестная категория"));
        assertTrue(result.contains("Доходы: 25.00"));
    }

    @Test
    void writesFilteredReportAndKeepsExistingFiles() throws IOException {
        Path report = dir.resolve("report.txt");
        var result = run(EVE + "income Оклад 100\nexpense \"Еда дома\" 12.50 2026-11-02\n"
                + "report \"Еда дома\" --from 2026-11-02 --to 2026-11-02 --out " + report
                + "\nexport " + report + "\n");
        assertTrue(result.contains("Файл уже существует"));
        String text = Files.readString(report);
        assertTrue(text.contains("Доходы: 0.00"));
        assertTrue(text.contains("Расходы: 12.50"));
        assertFalse(text.contains("Оклад"));
    }

    @Test
    void invalidCommandsDoNotBreakTheLoop() throws IOException {
        var result = run(EVE + "expense Еда 1.999\nexpense Еда 2 2026-02-30\ncategory \"незакрытая\n"
                + "income Еда\nwrong\nreport неизвестна\nincome Подарок 10\nreport\n");
        assertTrue(result.contains("Введите сумму"));
        assertTrue(result.contains("Введите дату"));
        assertTrue(result.contains("Формат: income"));
        assertTrue(result.contains("Неизвестная команда"));
        assertTrue(result.contains("Неизвестная категория"));
        assertTrue(result.contains("Доходы: 10.00"));
    }

    @Test
    void eofAndLogoutSaveAndClearSession() throws IOException {
        run(EVE + "income Оклад 11\n");
        var result = run(LOGIN + "logout\nreport\n" + LOGIN + "report\n");
        assertTrue(result.contains("Сначала войдите"));
        assertTrue(result.contains("Доходы: 11.00"));
    }

    @Test
    void concurrentOpenIsRejectedAndLockReleasedOnClose() throws IOException {
        try (var store = new JsonStorage(dir)) {
            assertThrows(IOException.class, () -> new JsonStorage(dir));
        }
        try (var store = new JsonStorage(dir)) {
            assertTrue(store.load().isEmpty());
        }
    }

    @Test
    void corruptedAccountFileIsNotOverwrittenOnRegistration() throws IOException {
        Path accounts = dir.resolve("accounts.json");
        Files.writeString(accounts, "oops");
        assertTrue(run("register user\npw\n").contains("Ошибка"));
        assertEquals("oops", Files.readString(accounts));
    }
}
