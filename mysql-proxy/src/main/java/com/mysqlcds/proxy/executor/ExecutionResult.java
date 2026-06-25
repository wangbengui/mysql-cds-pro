package com.mysqlcds.proxy.executor;

public final class ExecutionResult {
    private final boolean success;
    private final int affectedRows;
    private final String message;

    public ExecutionResult(boolean success, int affectedRows, String message) {
        this.success = success;
        this.affectedRows = affectedRows;
        this.message = message;
    }

    public boolean isSuccess() {
        return success;
    }

    public int getAffectedRows() {
        return affectedRows;
    }

    public String getMessage() {
        return message;
    }
}
