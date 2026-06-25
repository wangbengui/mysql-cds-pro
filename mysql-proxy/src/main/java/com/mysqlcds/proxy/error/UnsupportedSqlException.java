package com.mysqlcds.proxy.error;

public class UnsupportedSqlException extends RuntimeException {
    public UnsupportedSqlException(String message) {
        super(message);
    }
}
