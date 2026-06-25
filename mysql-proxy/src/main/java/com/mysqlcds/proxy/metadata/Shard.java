package com.mysqlcds.proxy.metadata;

public final class Shard {
    private final String logicalSchema;
    private final String logicalTable;
    private final int shardId;
    private final String nodeName;
    private final String physicalSchema;
    private final String physicalTable;
    private final String status;

    public Shard(String logicalSchema,
                 String logicalTable,
                 int shardId,
                 String nodeName,
                 String physicalSchema,
                 String physicalTable,
                 String status) {
        this.logicalSchema = logicalSchema;
        this.logicalTable = logicalTable;
        this.shardId = shardId;
        this.nodeName = nodeName;
        this.physicalSchema = physicalSchema;
        this.physicalTable = physicalTable;
        this.status = status;
    }

    public String getLogicalSchema() {
        return logicalSchema;
    }

    public String getLogicalTable() {
        return logicalTable;
    }

    public int getShardId() {
        return shardId;
    }

    public String getNodeName() {
        return nodeName;
    }

    public String getPhysicalSchema() {
        return physicalSchema;
    }

    public String getPhysicalTable() {
        return physicalTable;
    }

    public String getStatus() {
        return status;
    }
}
