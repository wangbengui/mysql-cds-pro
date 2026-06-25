package com.mysqlcds.proxy.error;

public class CrossShardWriteException extends RuntimeException {
    public CrossShardWriteException(String message) {
        super(message);
    }
}
