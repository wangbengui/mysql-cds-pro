package com.mysqlcds.proxy.config;

public final class SqlPolicy {
    private final boolean allowBroadcastSelect;
    private final boolean allowCrossShardUpdate;
    private final boolean allowCrossShardDelete;
    private final boolean allowCrossShardTransaction;

    public SqlPolicy(boolean allowBroadcastSelect,
                     boolean allowCrossShardUpdate,
                     boolean allowCrossShardDelete,
                     boolean allowCrossShardTransaction) {
        this.allowBroadcastSelect = allowBroadcastSelect;
        this.allowCrossShardUpdate = allowCrossShardUpdate;
        this.allowCrossShardDelete = allowCrossShardDelete;
        this.allowCrossShardTransaction = allowCrossShardTransaction;
    }

    public boolean isAllowBroadcastSelect() {
        return allowBroadcastSelect;
    }

    public boolean isAllowCrossShardUpdate() {
        return allowCrossShardUpdate;
    }

    public boolean isAllowCrossShardDelete() {
        return allowCrossShardDelete;
    }

    public boolean isAllowCrossShardTransaction() {
        return allowCrossShardTransaction;
    }
}
