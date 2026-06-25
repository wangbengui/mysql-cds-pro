package com.mysqlcds.proxy.parser;

import java.util.Collections;
import java.util.Map;

public final class InsertRow {
    private final Map<String, String> values;

    public InsertRow(Map<String, String> values) {
        this.values = Collections.unmodifiableMap(values);
    }

    public Map<String, String> getValues() {
        return values;
    }
}
