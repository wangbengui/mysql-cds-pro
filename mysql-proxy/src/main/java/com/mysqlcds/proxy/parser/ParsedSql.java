package com.mysqlcds.proxy.parser;

import com.mysqlcds.proxy.planner.SqlType;

import java.util.Collections;
import java.util.List;

public final class ParsedSql {
    private final String rawSql;
    private final SqlType sqlType;
    private final List<TableRef> tables;
    private final List<Predicate> predicates;
    private final List<InsertRow> insertRows;
    private final List<SetColumn> setColumns;

    public ParsedSql(String rawSql,
                     SqlType sqlType,
                     List<TableRef> tables,
                     List<Predicate> predicates,
                     List<InsertRow> insertRows,
                     List<SetColumn> setColumns) {
        this.rawSql = rawSql;
        this.sqlType = sqlType;
        this.tables = Collections.unmodifiableList(tables);
        this.predicates = Collections.unmodifiableList(predicates);
        this.insertRows = Collections.unmodifiableList(insertRows);
        this.setColumns = Collections.unmodifiableList(setColumns);
    }

    public String getRawSql() {
        return rawSql;
    }

    public SqlType getSqlType() {
        return sqlType;
    }

    public List<TableRef> getTables() {
        return tables;
    }

    public List<Predicate> getPredicates() {
        return predicates;
    }

    public List<InsertRow> getInsertRows() {
        return insertRows;
    }

    public List<SetColumn> getSetColumns() {
        return setColumns;
    }
}
