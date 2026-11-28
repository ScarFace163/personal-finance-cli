package ru.ef.finance;

import ru.ef.finance.cli.FinanceCli;
import ru.ef.finance.core.FinanceService;
import ru.ef.finance.infra.JsonStorage;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

public final class Main {
    private Main() {}

    public static void main(String[] args) {
        if (args.length != 0 && (args.length != 2 || !args[0].equals("--data-dir"))) {
            System.err.println("Запуск: java -jar personal-finance-cli.jar [--data-dir КАТАЛОГ]");
            System.exit(2);
        }
        try (var store = new JsonStorage(Path.of(args.length == 0 ? "data" : args[1]))) {
            var console = System.console();
            var input = new BufferedReader(console == null
                    ? new InputStreamReader(System.in, StandardCharsets.UTF_8) : console.reader());
            var out = console == null ? new PrintWriter(System.out, true, StandardCharsets.UTF_8) : console.writer();
            FinanceCli.PasswordReader passwords = console != null ? console::readPassword : () -> {
                String line = input.readLine();
                return line == null ? null : line.toCharArray();
            };
            new FinanceCli(new FinanceService(store), input, out, passwords).run();
            out.flush();
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Ошибка: " + e.getMessage());
            System.exit(1);
        }
    }
}
