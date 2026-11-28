package ru.ef.finance.infra;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import ru.ef.finance.core.AccountRepository;
import ru.ef.finance.core.Wallet;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.CREATE_NEW;
import static java.nio.file.StandardOpenOption.WRITE;

public final class JsonStorage implements AccountRepository, AutoCloseable {
    private static final ObjectMapper JSON = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .enable(SerializationFeature.INDENT_OUTPUT)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private final Path file;
    private final FileChannel channel;

    public JsonStorage(Path directory) throws IOException {
        Files.createDirectories(directory);
        file = directory.resolve("accounts.json");
        channel = FileChannel.open(directory.resolve(".lock"), CREATE, WRITE);
        try {
            FileLock lock = channel.tryLock();
            if (lock == null) {
                throw new IOException("Эта папка данных уже открыта в другом процессе.");
            }
        } catch (OverlappingFileLockException e) {
            channel.close();
            throw new IOException("Эта папка данных уже открыта.", e);
        } catch (IOException e) {
            channel.close();
            throw e;
        }
    }

    @Override
    public Map<String, Account> load() throws IOException {
        if (Files.notExists(file)) {
            return Map.of();
        }
        Map<String, Account> accounts = JSON.readValue(file.toFile(), new TypeReference<>() {});
        if (accounts == null || accounts.values().stream().anyMatch(a -> a == null || a.credentials() == null
                || a.credentials().salt() == null || a.credentials().hash() == null || a.wallet() == null)) {
            throw new IOException("Некорректный файл пользователей.");
        }
        return accounts;
    }

    @Override
    public void save(Map<String, Account> accounts) throws IOException {
        Path temp = Files.createTempFile(file.getParent(), "accounts-", ".tmp");
        try {
            JSON.writeValue(temp.toFile(), accounts);
            Files.move(temp, file, ATOMIC_MOVE, REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public static void exportWallet(Path path, Wallet wallet) throws IOException {
        byte[] content = JSON.writeValueAsBytes(wallet.snapshot());
        Files.write(path, content, CREATE_NEW, WRITE);
    }

    public static Wallet.Snapshot importWallet(Path path) throws IOException {
        return JSON.readValue(path.toFile(), Wallet.Snapshot.class);
    }

    @Override
    public void close() throws IOException {
        channel.close();
    }
}
