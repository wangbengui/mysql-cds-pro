package com.mysqlcds.proxy.backend;

import com.mysqlcds.proxy.config.BackendPoolConfig;
import com.mysqlcds.proxy.config.BackendSection;
import com.mysqlcds.proxy.error.BackendUnavailableException;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

public final class HikariBackendDataSourceManager implements BackendDataSourceManager {
    private final Map<String, HikariDataSource> dataSources;

    public HikariBackendDataSourceManager(BackendSection backendSection) {
        this.dataSources = new HashMap<String, HikariDataSource>();
        for (BackendPoolConfig pool : backendSection.getPools()) {
            dataSources.put(pool.getName(), createDataSource(pool));
        }
    }

    public Connection getConnection(String nodeName) throws SQLException {
        HikariDataSource dataSource = dataSources.get(nodeName);
        if (dataSource == null) {
            throw new BackendUnavailableException("backend node not configured: " + nodeName);
        }
        return dataSource.getConnection();
    }

    public boolean ping(String nodeName) {
        try (Connection connection = getConnection(nodeName)) {
            return connection.isValid(2);
        } catch (SQLException e) {
            return false;
        }
    }

    public void close() {
        for (HikariDataSource dataSource : dataSources.values()) {
            dataSource.close();
        }
    }

    private static HikariDataSource createDataSource(BackendPoolConfig pool) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("mysql-cds-" + pool.getName());
        config.setJdbcUrl(pool.getJdbcUrl());
        config.setUsername(pool.getUsername());
        config.setPassword(pool.getPassword());
        config.setMaximumPoolSize(pool.getMaxPoolSize());
        config.setMinimumIdle(pool.getMinIdle());
        config.setAutoCommit(true);
        return new HikariDataSource(config);
    }
}
