package com.mysqlcds.proxy.config;

import java.util.Collections;
import java.util.List;

public final class BackendSection {
    private final List<BackendPoolConfig> pools;

    public BackendSection(List<BackendPoolConfig> pools) {
        this.pools = Collections.unmodifiableList(pools);
    }

    public List<BackendPoolConfig> getPools() {
        return pools;
    }
}
