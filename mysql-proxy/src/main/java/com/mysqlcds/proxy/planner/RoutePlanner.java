package com.mysqlcds.proxy.planner;

import com.mysqlcds.proxy.parser.ParsedSql;

public interface RoutePlanner {
    RoutePlan plan(ParsedSql parsedSql, String currentSchema);
}
