package ru.ef.finance.core;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import ru.ef.finance.core.AccountRepository.Account;

public final class FinanceService {
    private final AccountRepository repository;
    private Map<String, Account> accounts;
    private String user;
    private Wallet wallet;

    public FinanceService(AccountRepository repository) {
        this.repository = repository;
    }

    public void register(String login, char[] password) throws IOException {
        requireGuest();
        if (!login.matches("[\\p{L}0-9_-]{1,40}")) {
            throw new IllegalArgumentException("Логин: от 1 до 40 букв, цифр, дефисов или подчёркиваний.");
        }
        if (password.length == 0 || java.nio.CharBuffer.wrap(password).chars().allMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException("Пароль не может быть пустым.");
        }
        var all = new HashMap<>(repository.load());
        if (all.containsKey(login)) {
            throw new IllegalArgumentException("Этот логин уже занят.");
        }
        all.put(login, new Account(Credentials.create(password), new Wallet().snapshot()));
        repository.save(all);
    }

    public void login(String login, char[] password) throws IOException {
        requireGuest();
        var all = new HashMap<>(repository.load());
        Account account = all.get(login);
        if (account == null || !account.credentials().matches(password)) {
            throw new IllegalArgumentException("Неверный логин или пароль.");
        }
        wallet = Wallet.restore(account.wallet());
        accounts = all;
        user = login;
    }

    private void requireGuest() {
        if (user != null) {
            throw new IllegalArgumentException("Сначала выйдите из текущего кошелька командой logout.");
        }
    }

    public String currentUser() {
        return user;
    }

    public Wallet wallet() {
        if (user == null) {
            throw new IllegalArgumentException("Сначала войдите командой login.");
        }
        return wallet;
    }

    public void replaceWallet(Wallet.Snapshot snapshot) {
        wallet();
        wallet = Wallet.restore(snapshot);
    }

    public void logout() throws IOException {
        wallet();
        accounts.put(user, new Account(accounts.get(user).credentials(), wallet.snapshot()));
        repository.save(accounts);
        user = null;
        wallet = null;
        accounts = null;
    }

    public void transfer(String recipient, BigDecimal amount, LocalDate date) {
        Wallet sender = wallet();
        if (user.equals(recipient)) {
            throw new IllegalArgumentException("Нельзя перевести деньги самому себе.");
        }
        Account target = accounts.get(recipient);
        if (target == null) {
            throw new IllegalArgumentException("Получатель не найден: " + recipient);
        }
        var debit = new Operation(Operation.Type.EXPENSE, "Переводы", amount, date, recipient);
        if (sender.balance().compareTo(debit.amount()) < 0) {
            throw new IllegalArgumentException("Недостаточно средств для перевода.");
        }
        Wallet receiver = Wallet.restore(target.wallet());
        receiver.add(new Operation(Operation.Type.INCOME, "Переводы", debit.amount(), date, user));
        accounts.put(recipient, new Account(target.credentials(), receiver.snapshot()));
        sender.add(debit);
    }
}
