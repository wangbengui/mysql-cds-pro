package com.mysqlcds.proxy.config;

public final class ProxyConfig {
    private final ProxySection proxy;
    private final MetadataSection metadata;
    private final BackendSection backend;
    private final SqlPolicy sqlPolicy;

    public ProxyConfig(ProxySection proxy,
                       MetadataSection metadata,
                       BackendSection backend,
                       SqlPolicy sqlPolicy) {
        this.proxy = proxy;
        this.metadata = metadata;
        this.backend = backend;
        this.sqlPolicy = sqlPolicy;
    }

    public ProxySection getProxy() {
        return proxy;
    }

    public MetadataSection getMetadata() {
        return metadata;
    }

    public BackendSection getBackend() {
        return backend;
    }

    public SqlPolicy getSqlPolicy() {
        return sqlPolicy;
    }
}
