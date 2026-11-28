package com.freshcart.common.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * PostgreSQL replacement for MySQL's "createDatabaseIfNotExist=true" JDBC flag.
 *
 * PostgreSQL's JDBC driver has no such flag, and "CREATE DATABASE IF NOT EXISTS" is not valid
 * PostgreSQL either. Without this, a fresh install fails at startup with:
 *   FATAL: database "freshcart_user" does not exist
 *
 * Call {@link #ensureDatabase(String)} from main() BEFORE SpringApplication.run(...).
 * Connection settings come from the same env vars the application.yml uses
 * (DB_HOST, DB_PORT, DB_USERNAME, DB_PASSWORD).
 */
public final class DatabaseBootstrap {

    private static final Logger LOG = Logger.getLogger(DatabaseBootstrap.class.getName());
    private static final Pattern SAFE_NAME = Pattern.compile("[A-Za-z0-9_]+");

    private DatabaseBootstrap() { }

    public static void ensureDatabase(String dbName) {
        ensureDatabase(dbName, env("DB_HOST", "localhost"), env("DB_PORT", "5432"),
                env("DB_USERNAME", "postgres"), env("DB_PASSWORD", "postgres"));
    }

    public static void ensureDatabase(String dbName, String host, String port, String user, String password) {
        if (dbName == null || !SAFE_NAME.matcher(dbName).matches()) {
            throw new IllegalArgumentException("Illegal database name: " + dbName);
        }
        String adminUrl = "jdbc:postgresql://" + host + ":" + port + "/postgres";
        try {
            // Needed when running as a fat jar: registers the driver via the application class loader.
            Class.forName("org.postgresql.Driver");
        } catch (ClassNotFoundException e) {
            LOG.warning("PostgreSQL JDBC driver not on the classpath - add org.postgresql:postgresql to the pom");
            return;
        }
        try (Connection c = DriverManager.getConnection(adminUrl, user, password)) {
            try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM pg_database WHERE datname = ?")) {
                ps.setString(1, dbName);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return; // already there
                    }
                }
            }
            try (Statement st = c.createStatement()) {
                st.executeUpdate("CREATE DATABASE \"" + dbName + "\"");
                LOG.info("Created PostgreSQL database " + dbName);
            }
        } catch (SQLException e) {
            if ("42P04".equals(e.getSQLState())) {
                return; // duplicate_database: another service/instance created it first
            }
            // Don't kill the JVM here - let Spring's datasource report the authoritative error,
            // but tell the developer the most common causes first.
            LOG.warning("Could not verify/create database '" + dbName + "' at " + host + ":" + port
                    + " as user '" + user + "': " + e.getMessage()
                    + " -> check PostgreSQL is running and set DB_USERNAME / DB_PASSWORD env vars.");
        }
    }

    private static String env(String key, String def) {
        String v = System.getenv(key);
        return (v == null || v.isBlank()) ? def : v;
    }
}
