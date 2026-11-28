package ru.ef.finance.cli;

import ru.ef.finance.core.Report;
import ru.ef.finance.core.Wallet;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Formatter;
import java.util.List;
import java.util.Locale;

import static java.nio.file.StandardOpenOption.CREATE_NEW;

final class ReportCommand {
    private ReportCommand() {}

    static void run(Wallet wallet, List<String> args, PrintWriter out) throws IOException {
        var categories = new ArrayList<String>();
        LocalDate from = null;
        LocalDate to = null;
        Path file = null;
        for (int i = 0; i < args.size(); i++) {
            String token = args.get(i);
            switch (token) {
                case "--from" -> from = Arguments.date(value(args, ++i, token));
                case "--to" -> to = Arguments.date(value(args, ++i, token));
                case "--out" -> file = Path.of(value(args, ++i, token));
                default -> {
                    if (token.startsWith("--")) {
                        throw new IllegalArgumentException("Неизвестный параметр отчёта: " + token);
                    }
                    categories.add(token);
                }
            }
        }
        Report report = wallet.report(categories, from, to);
        var text = new Formatter(Locale.ROOT);
        text.format("Доходы: %.2f ₽%nРасходы: %.2f ₽%nБаланс кошелька: %.2f ₽%n",
                report.income(), report.expenses(), wallet.balance());
        if (report.count() == 0) {
            text.format("За выбранный период и категории операций нет.%n");
        }
        text.format("%-22s %12s %12s %12s %12s%n", "Категория", "Доход", "Расход", "Бюджет", "Остаток");
        report.rows().forEach((name, row) -> text.format("%-22s %12.2f %12.2f %12s %12s%n",
                name, row.income(), row.expenses(),
                row.budget() == null ? "—" : row.budget().toPlainString(),
                row.remaining() == null ? "—" : row.remaining().toPlainString()));
        if (file == null) {
            out.print(text);
        } else {
            Files.writeString(file, text.toString(), CREATE_NEW);
            out.println("Отчёт записан: " + file);
        }
    }

    private static String value(List<String> args, int index, String option) {
        if (index == args.size() || args.get(index).isBlank() || args.get(index).startsWith("--")) {
            throw new IllegalArgumentException("Укажите значение для " + option);
        }
        return args.get(index);
    }
}
