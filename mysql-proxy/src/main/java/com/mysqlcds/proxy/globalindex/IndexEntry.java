package com.mysqlcds.proxy.globalindex;

public final class IndexEntry {
    private final String logicalSchema;
    private final String logicalTable;
    private final String indexName;
    private final byte[] indexValueHash;
    private final byte[] indexValue;
    private final int shardId;
    private final byte[] primaryKeyHash;
    private final byte[] primaryKeyValue;

    public IndexEntry(String logicalSchema,
                      String logicalTable,
                      String indexName,
                      byte[] indexValueHash,
                      byte[] indexValue,
                      int shardId,
                      byte[] primaryKeyHash,
                      byte[] primaryKeyValue) {
        this.logicalSchema = logicalSchema;
        this.logicalTable = logicalTable;
        this.indexName = indexName;
        this.indexValueHash = indexValueHash;
        this.indexValue = indexValue;
        this.shardId = shardId;
        this.primaryKeyHash = primaryKeyHash;
        this.primaryKeyValue = primaryKeyValue;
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

    public byte[] getIndexValueHash() {
        return indexValueHash;
    }

    public byte[] getIndexValue() {
        return indexValue;
    }

    public int getShardId() {
        return shardId;
    }

    public byte[] getPrimaryKeyHash() {
        return primaryKeyHash;
    }

    public byte[] getPrimaryKeyValue() {
        return primaryKeyValue;
    }
}
