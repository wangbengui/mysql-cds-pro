package com.mysqlcds.proxy.metadata;

import java.util.Collections;
import java.util.List;

public final class LogicalTable {
    private final String logicalSchema;
    private final String logicalTable;
    private final String routeType;
    private final String routeColumn;
    private final int shardCount;
    private final String status;
    private final List<GlobalIndexDef> indexes;

    public LogicalTable(String logicalSchema,
                        String logicalTable,
                        String routeType,
                        String routeColumn,
                        int shardCount,
                        String status,
                        List<GlobalIndexDef> indexes) {
        this.logicalSchema = logicalSchema;
        this.logicalTable = logicalTable;
        this.routeType = routeType;
        this.routeColumn = routeColumn;
        this.shardCount = shardCount;
        this.status = status;
        this.indexes = Collections.unmodifiableList(indexes);
    }

    public String getLogicalSchema() {
        return logicalSchema;
    }

    public String getLogicalTable() {
        return logicalTable;
    }

    public String getRouteType() {
        return routeType;
    }

    public String getRouteColumn() {
        return routeColumn;
    }

    public int getShardCount() {
        return shardCount;
    }

    public String getStatus() {
        return status;
    }

    public List<GlobalIndexDef> getIndexes() {
        return indexes;
    }
}
