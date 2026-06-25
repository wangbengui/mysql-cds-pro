package com.mysqlcds.proxy.parser;

public interface SqlParser {
    ParsedSql parse(String sql);
}
