package com.iminling.core.config.mybatis;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.core.injector.AbstractMethod;
import com.baomidou.mybatisplus.core.metadata.TableFieldInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.toolkit.sql.SqlScriptUtils;

import org.apache.ibatis.executor.keygen.NoKeyGenerator;
import org.apache.ibatis.mapping.MappedStatement;

import java.util.List;
import java.util.stream.Collectors;

/**
 * MySQL 批量 INSERT ... ON DUPLICATE KEY UPDATE。
 *
 * <p>逻辑删除列不写入，使用数据库默认值；冲突时只更新无自动填充的普通字段，逻辑删除、版本和填充字段保持原值；不回填主键。
 */
public class UpsertBatch extends AbstractMethod {
    public UpsertBatch() {
        super("upsertBatch");
    }

    @Override
    public MappedStatement injectMappedStatement(
            Class<?> mapperClass, Class<?> modelClass, TableInfo tableInfo) {
        List<TableFieldInfo> fields =
                tableInfo.getFieldList().stream().filter(field -> !field.isLogicDelete()).toList();
        String columns =
                tableInfo.getKeyInsertSqlColumn(true, null, false)
                        + filterTableFieldInfo(fields, null, TableFieldInfo::getInsertSqlColumn, EMPTY);
        String properties =
                tableInfo.getKeyInsertSqlProperty(true, ENTITY_DOT, false)
                        + filterTableFieldInfo(
                                fields, null, field -> field.getInsertSqlProperty(ENTITY_DOT), EMPTY);
        String values =
                SqlScriptUtils.convertForeach(
                        LEFT_BRACKET + trimComma(properties) + RIGHT_BRACKET,
                        "list",
                        null,
                        ENTITY,
                        COMMA);
        String updates =
                fields.stream()
                        .filter(field -> !field.isVersion() && field.getFieldFill() == FieldFill.DEFAULT)
                        .map(field -> field.getColumn() + "=VALUES(" + field.getColumn() + ")")
                        .collect(Collectors.joining(COMMA));
        String sql =
                "<script>INSERT INTO "
                        + tableInfo.getTableName()
                        + " "
                        + LEFT_BRACKET
                        + trimComma(columns)
                        + RIGHT_BRACKET
                        + " VALUES "
                        + values
                        + " ON DUPLICATE KEY UPDATE "
                        + (updates.isEmpty() ? keyNoop(tableInfo) : updates)
                        + "</script>";
        // 冲突行的影响行数为 2，驱动按 LAST_INSERT_ID 推算的自增主键会与实际行错位，因此不回填
        return addInsertMappedStatement(
                mapperClass,
                modelClass,
                methodName,
                languageDriver.createSqlSource(configuration, sql, modelClass),
                NoKeyGenerator.INSTANCE,
                null,
                null);
    }

    // 只有主键列时用主键自赋值，保证语句合法
    private static String keyNoop(TableInfo tableInfo) {
        return tableInfo.getKeyColumn() + "=" + tableInfo.getKeyColumn();
    }

    private static String trimComma(String text) {
        return text.endsWith(COMMA) ? text.substring(0, text.length() - 1) : text;
    }
}
