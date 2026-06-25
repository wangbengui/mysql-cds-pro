package com.mysqlcds.proxy.globalindex;

public final class LookupKey {
    private final String logicalSchema;
    private final String logicalTable;
    private final String indexName;
    private final String indexValue;

    public LookupKey(String logicalSchema, String logicalTable, String indexName, String indexValue) {
        this.logicalSchema = logicalSchema;
        this.logicalTable = logicalTable;
        this.indexName = indexName;
        this.indexValue = indexValue;
    }

    public String getLogicalSchema() {
        return logicalSchema;
    }

    public String getLogicalTable() {
        return logicalTable;
    }

    public String getIndexName() {
        return indexName;
    }

    public String getIndexValue() {
        return indexValue;
    }
}
