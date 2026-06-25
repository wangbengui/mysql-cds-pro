package com.mysqlcds.proxy.rewriter;

import com.mysqlcds.proxy.parser.ParsedSql;
import com.mysqlcds.proxy.planner.RoutePlan;

import java.util.List;

public interface SqlRewriter {
    List<String> rewrite(ParsedSql parsedSql, RoutePlan routePlan);
}
