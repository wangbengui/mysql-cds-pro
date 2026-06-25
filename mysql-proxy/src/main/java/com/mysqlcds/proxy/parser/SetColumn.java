package com.mysqlcds.proxy.parser;

public final class SetColumn {
    private final String column;
    private final String value;

    public SetColumn(String column, String value) {
        this.column = column;
        this.value = value;
    }

    public String getColumn() {
        return column;
    }

    public String getValue() {
        return value;
    }
}
