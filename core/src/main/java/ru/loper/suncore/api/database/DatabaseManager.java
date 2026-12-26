package ru.loper.suncore.api.database;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.Plugin;

@Getter
@AllArgsConstructor
@RequiredArgsConstructor
public class DatabaseManager {

    private final Plugin plugin;

    private final String host;
    private final int port;

    private final String username;
    private final String password;
    private final String table;

    private final DatabaseType dataType;
    private final ConnectType connectType;

    private String url;

    private volatile Connection persistentConnection;

    /**
     * Один JDBC Connection нельзя безопасно использовать несколькими async-задачами одновременно.
     * Для PERSISTENT lock удерживается на весь try-with-resources lease и отпускается в close().
     */
    private final ReentrantLock persistentLock = new ReentrantLock(true);

    public static DatabaseManager fromSection(ConfigurationSection section, Plugin plugin) {
        return fromSection(section, plugin, false);
    }

    public static DatabaseManager fromSection(ConfigurationSection section, Plugin plugin, boolean replaced) {
        return fromSection(section, plugin, DatabaseServices.defaultDatabase(), replaced);
    }

    public static DatabaseManager fromSection(
            ConfigurationSection section, Plugin plugin, DatabaseManager defaultManager, boolean replaced) {
        if (section == null) {
            return copyDefault(defaultManager, plugin);
        }

        if (DatabaseServices.replaceAllDatabases() && replaced) {
            return copyDefault(DatabaseServices.defaultDatabase(), plugin);
        }

        String host = section.getString("host", "");
        int port = section.getInt("port", 3306);

        String username = section.getString("username", "");
        String password = section.getString("password", "");
        String table = section.getString("name", "");

        DatabaseType databaseType =
                DatabaseType.getByName(section.getString("data_type", "MYSQL"), DatabaseType.SQLITE);
        ConnectType connectType =
                ConnectType.getByName(section.getString("connect_type", "PER_OPERATION"), ConnectType.PER_OPERATION);

        String url = databaseType == DatabaseType.SQLITE
                ? databaseType.generateUrl(
                        host, port, new File(plugin.getDataFolder(), table + ".db").getAbsolutePath())
                : databaseType.generateUrl(host, port, table);

        DatabaseManager manager =
                new DatabaseManager(plugin, host, port, username, password, table, databaseType, connectType);
        manager.url = url;
        return manager;
    }

    private static DatabaseManager copyDefault(DatabaseManager source, Plugin plugin) {
        if (source == null) {
            throw new IllegalStateException("Default database is not configured");
        }

        DatabaseManager copy = new DatabaseManager(
                plugin,
                source.host,
                source.port,
                source.username,
                source.password,
                source.table,
                source.dataType,
                source.connectType);
        copy.url = source.url;
        return copy;
    }

    /**
     * Возвращает connection lease. Для PER_OPERATION close() закрывает физическое соединение.
     * Для PERSISTENT close() только освобождает lease, а физический connection живёт до close().
     * Поэтому любой вызов этого метода должен находиться в try-with-resources.
     */
    public Connection getConnection() throws SQLException {
        ensureUrl();

        if (!connectType.isPersistent()) {
            return openNewConnection();
        }

        persistentLock.lock();
        try {
            Connection current = persistentConnection;
            if (!isAlive(current)) {
                closeQuietly(current);
                persistentConnection = openNewConnection();
                current = persistentConnection;
            }
            return lease(current);
        } catch (SQLException | RuntimeException exception) {
            persistentLock.unlock();
            throw exception;
        }
    }

    public void close() {
        boolean locked = false;
        try {
            locked = persistentLock.tryLock(5, TimeUnit.SECONDS);
            Connection current = persistentConnection;
            persistentConnection = null;
            if (!locked && current != null && plugin != null) {
                plugin.getLogger()
                        .warning(
                                "БД не освободила persistent lease за 5 секунд; соединение закрывается принудительно.");
            }
            closeQuietly(current);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            Connection current = persistentConnection;
            persistentConnection = null;
            closeQuietly(current);
        } finally {
            if (locked) {
                persistentLock.unlock();
            }
        }
    }

    public String getSqlByDataType(String mysql, String sqlite) {
        return dataType == DatabaseType.MYSQL ? mysql : sqlite;
    }

    private void ensureUrl() {
        if (url != null && !url.isBlank()) {
            return;
        }

        if (dataType == DatabaseType.SQLITE) {
            url = dataType.generateUrl(host, port, new File(plugin.getDataFolder(), table + ".db").getAbsolutePath());
            return;
        }

        url = dataType.generateUrl(host, port, table);
    }

    private Connection openNewConnection() throws SQLException {
        return switch (dataType) {
            case MYSQL -> DriverManager.getConnection(url, username, password);
            case SQLITE -> DriverManager.getConnection(url);
        };
    }

    private boolean isAlive(Connection connection) {
        if (connection == null) {
            return false;
        }

        try {
            return dataType == DatabaseType.MYSQL ? connection.isValid(2) : !connection.isClosed();
        } catch (SQLException ignored) {
            return false;
        }
    }

    private Connection lease(Connection delegate) {
        AtomicBoolean closed = new AtomicBoolean(false);
        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(), new Class<?>[] {Connection.class}, (proxy, method, args) -> {
                    String name = method.getName();

                    if (name.equals("close") && method.getParameterCount() == 0) {
                        if (closed.compareAndSet(false, true)) {
                            persistentLock.unlock();
                        }
                        return null;
                    }

                    if (name.equals("isClosed") && method.getParameterCount() == 0 && closed.get()) {
                        return true;
                    }

                    if (name.equals("toString") && method.getParameterCount() == 0) {
                        return "PersistentConnectionLease[" + delegate + "]";
                    }

                    if (closed.get()) {
                        throw new SQLException("Database connection lease is already closed");
                    }

                    try {
                        return method.invoke(delegate, args);
                    } catch (InvocationTargetException exception) {
                        throw exception.getCause();
                    }
                });
    }

    private void closeQuietly(Connection connection) {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
        } catch (SQLException exception) {
            if (plugin != null) {
                plugin.getLogger().warning("Не удалось закрыть соединение с БД: " + exception.getMessage());
            }
        }
    }
}
