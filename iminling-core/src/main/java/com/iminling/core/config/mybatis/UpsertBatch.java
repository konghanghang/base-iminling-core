package com.iminling.core.config.mybatis;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.core.injector.AbstractMethod;
import com.baomidou.mybatisplus.core.metadata.TableFieldInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.toolkit.sql.SqlScriptUtils;

import org.apache.ibatis.executor.keygen.Jdbc3KeyGenerator;
import org.apache.ibatis.executor.keygen.KeyGenerator;
import org.apache.ibatis.executor.keygen.NoKeyGenerator;
import org.apache.ibatis.mapping.MappedStatement;

import java.util.List;
import java.util.stream.Collectors;

/** MySQL 批量 INSERT ... ON DUPLICATE KEY UPDATE。 */
public class UpsertBatch extends AbstractMethod {
    public UpsertBatch() {
        super("upsertBatch");
    }

    @Override
    public MappedStatement injectMappedStatement(
            Class<?> mapperClass, Class<?> modelClass, TableInfo tableInfo) {
        List<TableFieldInfo> fields = tableInfo.getFieldList();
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
                        .filter(field -> field.getFieldFill() != FieldFill.INSERT)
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
        KeyGenerator keyGenerator = NoKeyGenerator.INSTANCE;
        String keyProperty = null;
        String keyColumn = null;
        if (tableInfo.havePK() && tableInfo.getIdType() == IdType.AUTO) {
            keyGenerator = Jdbc3KeyGenerator.INSTANCE;
            keyProperty = tableInfo.getKeyProperty();
            keyColumn = tableInfo.getKeyColumn();
        }
        return addInsertMappedStatement(
                mapperClass,
                modelClass,
                methodName,
                languageDriver.createSqlSource(configuration, sql, modelClass),
                keyGenerator,
                keyProperty,
                keyColumn);
    }

    // 只有主键列时用主键自赋值，保证语句合法
    private static String keyNoop(TableInfo tableInfo) {
        return tableInfo.getKeyColumn() + "=" + tableInfo.getKeyColumn();
    }

    private static String trimComma(String text) {
        return text.endsWith(COMMA) ? text.substring(0, text.length() - 1) : text;
    }
}
