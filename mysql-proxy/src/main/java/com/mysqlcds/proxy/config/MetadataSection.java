package com.mysqlcds.proxy.config;

public final class MetadataSection {
    private final String jdbcUrl;
    private final String username;
    private final String password;
    private final int refreshIntervalSeconds;

    public MetadataSection(String jdbcUrl, String username, String password, int refreshIntervalSeconds) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
        this.refreshIntervalSeconds = refreshIntervalSeconds;
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    public int getRefreshIntervalSeconds() {
        return refreshIntervalSeconds;
    }
}
