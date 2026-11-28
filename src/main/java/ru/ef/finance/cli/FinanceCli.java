package ru.ef.finance.cli;

import ru.ef.finance.core.FinanceService;
import ru.ef.finance.core.Operation;
import ru.ef.finance.core.Wallet;
import ru.ef.finance.infra.JsonStorage;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

public final class FinanceCli {
    public static final String HELP = """
            register ЛОГИН / login ЛОГИН          регистрация / вход (пароль отдельной строкой)
            category ИМЯ / rename ИМЯ НОВОЕ       создать / переименовать категорию
            income КАТЕГОРИЯ СУММА [ДАТА]         добавить доход
            expense КАТЕГОРИЯ СУММА [ДАТА]        добавить расход
            budget КАТЕГОРИЯ ЛИМИТ                установить или изменить бюджет
            unbudget КАТЕГОРИЯ                    снять ограничение
            transfer ЛОГИН СУММА                  перевести деньги другому пользователю
            report [КАТЕГОРИИ...] [--from ДАТА] [--to ДАТА] [--out ФАЙЛ]
            history                               показать операции и участников переводов
            export ФАЙЛ / import ФАЙЛ             сохранить / восстановить снимок своего кошелька
            help / logout / exit                  справка / сменить пользователя / выйти
            Примеры: expense "Коммунальные услуги" 3000 | report Еда Такси --from 2026-11-01
            """;

    @FunctionalInterface
    public interface PasswordReader {
        char[] read() throws IOException;
    }

    private final FinanceService service;
    private final BufferedReader input;
    private final PrintWriter out;
    private final PasswordReader passwords;

    public FinanceCli(FinanceService service, BufferedReader input, PrintWriter out, PasswordReader passwords) {
        this.service = service;
        this.input = input;
        this.out = out;
        this.passwords = passwords;
    }

    public void run() throws IOException {
        out.println("Личные финансы. Команды: register, login, help, exit.");
        while (true) {
            out.print((service.currentUser() == null ? "гость" : service.currentUser()) + "> ");
            out.flush();
            String line = input.readLine();
            if (line == null) {
                finish();
                return;
            }
            try {
                var words = Arguments.split(line);
                if (words.isEmpty()) {
                    continue;
                }
                String command = words.getFirst();
                List<String> args = words.subList(1, words.size());
                if (command.equals("exit")) {
                    Arguments.size(args, 0, 0, "exit");
                    finish();
                    return;
                }
                execute(command, args);
            } catch (FileAlreadyExistsException e) {
                out.println("Файл уже существует. Укажите другое имя.");
            } catch (NoSuchFileException e) {
                out.println("Файл или каталог не найден: " + e.getFile());
            } catch (IOException | IllegalArgumentException e) {
                out.println("Ошибка: " + e.getMessage());
            }
        }
    }

    private void finish() throws IOException {
        if (service.currentUser() != null) {
            service.logout();
        }
        out.println("До встречи!");
    }

    private void execute(String command, List<String> args) throws IOException {
        switch (command) {
            case "help" -> {
                Arguments.size(args, 0, 0, "help");
                out.print(HELP);
            }
            case "register", "login" -> auth(command, args);
            case "logout" -> {
                Arguments.size(args, 0, 0, "logout");
                service.logout();
                out.println("Кошелёк сохранён.");
            }
            case "income", "expense" -> addOperation(command, args);
            case "category" -> {
                Arguments.size(args, 1, 1, "category ИМЯ");
                service.wallet().createCategory(args.getFirst());
                out.println("Категория создана.");
            }
            case "rename" -> {
                Arguments.size(args, 2, 2, "rename ИМЯ НОВОЕ");
                service.wallet().renameCategory(args.get(0), args.get(1));
                out.println("Категория переименована.");
            }
            case "budget" -> {
                Arguments.size(args, 2, 2, "budget КАТЕГОРИЯ ЛИМИТ");
                Wallet wallet = service.wallet();
                wallet.setBudget(args.get(0), Arguments.amount(args.get(1)));
                out.println("Бюджет установлен.");
                alerts(args.get(0));
            }
            case "unbudget" -> {
                Arguments.size(args, 1, 1, "unbudget КАТЕГОРИЯ");
                service.wallet().removeBudget(args.getFirst());
                out.println("Бюджет снят.");
            }
            case "transfer" -> {
                Arguments.size(args, 2, 2, "transfer ЛОГИН СУММА");
                service.transfer(args.get(0), Arguments.amount(args.get(1)), LocalDate.now());
                out.println("Перевод выполнен.");
                alerts("Переводы");
            }
            case "report" -> ReportCommand.run(service.wallet(), args, out);
            case "history" -> {
                Arguments.size(args, 0, 0, "history");
                var operations = service.wallet().snapshot().operations();
                if (operations.isEmpty()) {
                    out.println("Операций пока нет.");
                }
                for (var op : operations) {
                    String sign = op.type() == Operation.Type.INCOME ? "+" : "-";
                    String peer = op.counterparty() == null ? "" : " [" + op.counterparty() + "]";
                    out.println(op.date() + "  " + sign + op.amount() + " ₽  " + op.category() + peer);
                }
            }
            case "export", "import" -> exchange(command, args);
            default -> throw new IllegalArgumentException("Неизвестная команда. Введите help.");
        }
    }

    private void auth(String command, List<String> args) throws IOException {
        Arguments.size(args, 1, 1, command + " ЛОГИН");
        out.print("Пароль: ");
        out.flush();
        char[] password = passwords.read();
        if (password == null) {
            throw new IllegalArgumentException("Пароль не введён.");
        }
        try {
            if (command.equals("register")) {
                service.register(args.getFirst(), password);
                out.println("Пользователь создан. Войдите командой login.");
            } else {
                service.login(args.getFirst(), password);
                out.println("Кошелёк открыт.");
            }
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private void addOperation(String command, List<String> args) {
        Arguments.size(args, 2, 3, command + " КАТЕГОРИЯ СУММА [ДАТА]");
        Wallet wallet = service.wallet();
        var type = command.equals("income") ? Operation.Type.INCOME : Operation.Type.EXPENSE;
        var date = args.size() == 3 ? Arguments.date(args.get(2)) : LocalDate.now();
        var op = new Operation(type, args.get(0), Arguments.amount(args.get(1)), date, null);
        wallet.add(op);
        out.println("Операция добавлена.");
        alerts(op.category());
    }

    private void alerts(String category) {
        service.wallet().alerts(category).forEach(message -> out.println("Внимание! " + message));
    }

    private void exchange(String command, List<String> args) throws IOException {
        Arguments.size(args, 1, 1, command + " ФАЙЛ");
        Wallet wallet = service.wallet();
        Path path = Path.of(args.getFirst());
        if (command.equals("export")) {
            JsonStorage.exportWallet(path, wallet);
            out.println("Снимок сохранён.");
        } else {
            service.replaceWallet(JsonStorage.importWallet(path));
            out.println("Кошелёк восстановлен из снимка.");
        }
    }
}
