package ru.ef.finance.core;

import java.io.IOException;
import java.util.Map;

public interface AccountRepository {
    record Account(Credentials credentials, Wallet.Snapshot wallet) {}

    Map<String, Account> load() throws IOException;
    void save(Map<String, Account> accounts) throws IOException;
}
