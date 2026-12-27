package com.panamamatrix.api;

import com.panamamatrix.api.ApiModels.PricingRun;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/** JDBC repository for persistent run summaries in the separately managed H2 database. */
public final class DatabaseRepository {
    private final String jdbcUrl;
    private final String username;
    private final String password;
    private final Path schemaPath;

    public DatabaseRepository() {
        String configuredPath = System.getenv().getOrDefault("PANAMAMATRIX_DB_PATH", "database/panamamatrix");
        Path configuredSchema = Path.of(System.getenv().getOrDefault("PANAMAMATRIX_DB_SCHEMA", "database/schema.sql"));
        if (!Files.isRegularFile(configuredSchema) && Files.isRegularFile(Path.of("..").resolve(configuredSchema))) {
            configuredSchema = Path.of("..").resolve(configuredSchema).normalize();
        }
        this.jdbcUrl = makeJdbcUrl(configuredPath);
        this.username = System.getenv().getOrDefault("PANAMAMATRIX_DB_USER", "sa");
        this.password = System.getenv().getOrDefault("PANAMAMATRIX_DB_PASSWORD", "");
        this.schemaPath = configuredSchema;
        initializeSchema();
    }

    public DatabaseRepository(Path databaseFile, Path schemaPath) {
        this.jdbcUrl = makeJdbcUrl(databaseFile.toString());
        this.username = "sa";
        this.password = "";
        this.schemaPath = schemaPath;
        initializeSchema();
    }

    private static String makeJdbcUrl(String configuredPath) {
        if (configuredPath.startsWith("jdbc:h2:")) {
            return configuredPath;
        }
        Path databaseFile = Path.of(configuredPath).toAbsolutePath().normalize();
        try {
            Files.createDirectories(databaseFile.getParent());
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to create database directory", exception);
        }
        return "jdbc:h2:file:" + databaseFile.toString().replace('\\', '/');
    }

    public void initializeSchema() {
        if (!Files.isRegularFile(schemaPath)) {
            throw new IllegalStateException("Database schema not found: " + schemaPath.toAbsolutePath());
        }
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            String schema = Files.readString(schemaPath);
            for (String sql : schema.split(";")) {
                if (!sql.isBlank()) {
                    statement.execute(sql);
                }
            }
        } catch (IOException | SQLException exception) {
            throw new IllegalStateException("Unable to initialize database schema", exception);
        }
    }

    public void save(PricingRun run) {
        String sql = "INSERT INTO pricing_run "
                + "(id, created_at, option_count, elapsed_nanos, average_price, average_delta, average_gamma) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, run.id());
            statement.setObject(2, OffsetDateTime.parse(run.createdAt()));
            statement.setInt(3, run.optionCount());
            statement.setLong(4, run.elapsedNanos());
            statement.setDouble(5, run.averagePrice());
            statement.setDouble(6, run.averageDelta());
            statement.setDouble(7, run.averageGamma());
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException("Unable to persist pricing run", exception);
        }
    }

    public List<PricingRun> findRecent(int limit) {
        String sql = "SELECT id, created_at, option_count, elapsed_nanos, average_price, average_delta, average_gamma "
                + "FROM pricing_run ORDER BY created_at DESC LIMIT ?";
        try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, limit);
            try (ResultSet result = statement.executeQuery()) {
                List<PricingRun> runs = new ArrayList<>();
                while (result.next()) {
                    runs.add(new PricingRun(
                            result.getString("id"),
                            result.getObject("created_at", OffsetDateTime.class).toString(),
                            result.getInt("option_count"),
                            result.getLong("elapsed_nanos"),
                            result.getDouble("average_price"),
                            result.getDouble("average_delta"),
                            result.getDouble("average_gamma")));
                }
                return runs;
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Unable to read pricing history", exception);
        }
    }

    public boolean isAvailable() {
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.execute("SELECT 1");
            return true;
        } catch (SQLException exception) {
            return false;
        }
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }
}
