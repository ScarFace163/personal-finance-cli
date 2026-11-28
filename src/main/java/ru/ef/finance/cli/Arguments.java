package ru.ef.finance.cli;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

final class Arguments {
    private static final Pattern TOKEN = Pattern.compile("\"([^\"]*)\"|([^\\s\"]+)");
    private static final Pattern MONEY = Pattern.compile("[+-]?\\d+(?:[.,]\\d{1,2})?");

    private Arguments() {}

    static List<String> split(String line) {
        List<String> words = new ArrayList<>();
        String input = line.strip();
        var matcher = TOKEN.matcher(input);
        int end = 0;
        while (matcher.find()) {
            String between = input.substring(end, matcher.start());
            if (!between.isBlank() || (end > 0 && between.isEmpty())) {
                throw new IllegalArgumentException("Разделяйте аргументы пробелами и закрывайте кавычки.");
            }
            words.add(matcher.group(1) == null ? matcher.group() : matcher.group(1));
            end = matcher.end();
        }
        if (!input.substring(end).isBlank()) {
            throw new IllegalArgumentException("Закройте двойные кавычки.");
        }
        return words;
    }

    static void size(List<String> words, int min, int max, String usage) {
        if (words.size() < min || words.size() > max) {
            throw new IllegalArgumentException("Формат: " + usage);
        }
    }

    static BigDecimal amount(String text) {
        if (!MONEY.matcher(text).matches()) {
            throw new IllegalArgumentException("Введите сумму в рублях, например 1500 или 49,90.");
        }
        return new BigDecimal(text.replace(',', '.'));
    }

    static LocalDate date(String text) {
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Введите дату в формате ГГГГ-ММ-ДД.");
        }
    }
}
