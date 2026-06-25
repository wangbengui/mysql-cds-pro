package com.mysqlcds.proxy.metadata;

public final class GlobalIndexDef {
    private final String indexName;
    private final String indexColumns;
    private final boolean unique;
    private final String status;

    public GlobalIndexDef(String indexName, String indexColumns, boolean unique, String status) {
        this.indexName = indexName;
        this.indexColumns = indexColumns;
        this.unique = unique;
        this.status = status;
    }

    public String getIndexName() {
        return indexName;
    }

    public String getIndexColumns() {
        return indexColumns;
    }

    public boolean isUnique() {
        return unique;
    }

    public String getStatus() {
        return status;
    }
}
