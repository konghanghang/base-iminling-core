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
    /** 单条 INSERT 多行 VALUES 写入除逻辑删除列外的全部字段，自增主键会回填。 */
    int insertBatch(@Param("list") List<T> list);

    /** 唯一键或显式主键冲突时更新普通字段；逻辑删除、版本和自动填充字段不更新，不回填自增主键。 */
    int upsertBatch(@Param("list") List<T> list);

    /** 按主键更新全部字段，包括 null 值。 */
    int alwaysUpdateSomeColumnById(@Param("et") T entity);
}
