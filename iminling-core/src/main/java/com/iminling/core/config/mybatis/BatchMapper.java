package com.iminling.core.config.mybatis;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;

import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 批量写扩展，方法由 {@link BatchSqlInjector} 注入；list 不能为空，调用方需先判断。
 *
 * <p>{@link #upsertBatch} 生成 MySQL 的 ON DUPLICATE KEY UPDATE，仅适用于 MySQL 兼容数据库。
 */
public interface BatchMapper<T> extends BaseMapper<T> {
    /** 单条 INSERT 多行 VALUES 写入全部字段，自增主键会回填。 */
    int insertBatch(@Param("list") List<T> list);

    /** 主键或唯一键冲突时更新非主键字段，插入填充（FieldFill.INSERT）的字段不更新。 */
    int upsertBatch(@Param("list") List<T> list);

    /** 按主键更新全部字段，包括 null 值。 */
    int alwaysUpdateSomeColumnById(@Param("et") T entity);
}
