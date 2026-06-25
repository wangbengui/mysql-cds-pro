package com.mysqlcds.proxy.config;

public final class ProxySection {
    private final String listen;
    private final String defaultSchema;
    private final String logLevel;

    public ProxySection(String listen, String defaultSchema, String logLevel) {
        this.listen = listen;
        this.defaultSchema = defaultSchema;
        this.logLevel = logLevel;
    }

    public String getListen() {
        return listen;
    }

    public String getDefaultSchema() {
        return defaultSchema;
    }

    public String getLogLevel() {
        return logLevel;
    }
}
