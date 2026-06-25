package com.mysqlcds.proxy.parser;

import com.mysqlcds.proxy.planner.SqlType;
import org.apache.shardingsphere.sql.parser.engine.api.CacheOption;
import org.apache.shardingsphere.sql.parser.engine.api.SQLParserEngine;
import org.apache.shardingsphere.sql.parser.engine.api.SQLStatementVisitorEngine;
import org.apache.shardingsphere.sql.parser.statement.core.statement.SQLStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dal.ShowStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.DeleteStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.InsertStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.SelectStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.dml.UpdateStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.tcl.BeginTransactionStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.tcl.CommitStatement;
import org.apache.shardingsphere.sql.parser.statement.core.statement.type.tcl.RollbackStatement;

import java.util.Collections;

public final class ShardingSphereSqlParser implements SqlParser {
    private final SQLParserEngine parserEngine;
    private final SQLStatementVisitorEngine visitorEngine;

    public ShardingSphereSqlParser() {
        this.parserEngine = new SQLParserEngine("MySQL", new CacheOption(128, 1024L));
        this.visitorEngine = new SQLStatementVisitorEngine("MySQL");
    }

    public ParsedSql parse(String sql) {
        SQLStatement statement = visitorEngine.visit(parserEngine.parse(sql, false));
        return new ParsedSql(sql, classify(statement),
                Collections.<TableRef>emptyList(),
                Collections.<Predicate>emptyList(),
                Collections.<InsertRow>emptyList(),
                Collections.<SetColumn>emptyList());
    }

    private static SqlType classify(SQLStatement statement) {
        if (statement instanceof SelectStatement) {
            return SqlType.SELECT;
        }
        if (statement instanceof InsertStatement) {
            return SqlType.INSERT;
        }
        if (statement instanceof UpdateStatement) {
            return SqlType.UPDATE;
        }
        if (statement instanceof DeleteStatement) {
            return SqlType.DELETE;
        }
        if (statement instanceof BeginTransactionStatement) {
            return SqlType.BEGIN;
        }
        if (statement instanceof CommitStatement) {
            return SqlType.COMMIT;
        }
        if (statement instanceof RollbackStatement) {
            return SqlType.ROLLBACK;
        }
        if (statement instanceof ShowStatement) {
            return SqlType.SHOW;
        }
        return SqlType.UNKNOWN;
    }
}
