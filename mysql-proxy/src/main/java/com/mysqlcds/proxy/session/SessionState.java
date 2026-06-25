package com.mysqlcds.proxy.session;

public final class SessionState {
    private final long connectionId;
    private final String user;
    private String currentSchema;
    private boolean autocommit = true;
    private boolean inTransaction;
    private Integer transactionShardId;

    public SessionState(long connectionId, String user, String currentSchema) {
        this.connectionId = connectionId;
        this.user = user;
        this.currentSchema = currentSchema;
    }

    public long getConnectionId() {
        return connectionId;
    }

    public String getUser() {
        return user;
    }

    public String getCurrentSchema() {
        return currentSchema;
    }

    public void setCurrentSchema(String currentSchema) {
        this.currentSchema = currentSchema;
    }

    public boolean isAutocommit() {
        return autocommit;
    }

    public void setAutocommit(boolean autocommit) {
        this.autocommit = autocommit;
    }

    public boolean isInTransaction() {
        return inTransaction;
    }

    public void setInTransaction(boolean inTransaction) {
        this.inTransaction = inTransaction;
    }

    public Integer getTransactionShardId() {
        return transactionShardId;
    }

    public void setTransactionShardId(Integer transactionShardId) {
        this.transactionShardId = transactionShardId;
    }
}
