package com.mysqlcds.proxy.error;

public class NoRouteException extends RuntimeException {
    public NoRouteException(String message) {
        super(message);
    }
}
