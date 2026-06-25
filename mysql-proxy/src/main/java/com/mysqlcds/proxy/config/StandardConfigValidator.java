package com.mysqlcds.proxy.config;

import com.mysqlcds.proxy.error.ConfigurationException;

public final class StandardConfigValidator implements ConfigValidator {
    public void validate(ProxyConfig config) {
        if (config == null) {
            throw new ConfigurationException("config is null");
        }
        requireText(config.getProxy().getListen(), "proxy.listen");
        requireText(config.getProxy().getDefaultSchema(), "proxy.default_schema");
        requireText(config.getMetadata().getJdbcUrl(), "metadata.jdbc_url");
        requireText(config.getMetadata().getUsername(), "metadata.username");
        if (config.getMetadata().getRefreshIntervalSeconds() <= 0) {
            throw new ConfigurationException("metadata.refresh_interval_seconds must be positive");
        }
        if (config.getBackend().getPools().isEmpty()) {
            throw new ConfigurationException("backend.pools must not be empty");
        }
        for (BackendPoolConfig pool : config.getBackend().getPools()) {
            requireText(pool.getName(), "backend.pools.name");
            requireText(pool.getJdbcUrl(), "backend.pools.jdbc_url");
            requireText(pool.getUsername(), "backend.pools.username");
        }
    }

    private static void requireText(String value, String name) {
        if (value == null || value.trim().isEmpty()) {
            throw new ConfigurationException(name + " is required");
        }
    }
}
