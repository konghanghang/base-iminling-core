package com.iminling.core.config.mybatis;

import com.baomidou.mybatisplus.core.injector.AbstractMethod;
import com.baomidou.mybatisplus.core.injector.DefaultSqlInjector;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.extension.injector.methods.AlwaysUpdateSomeColumnById;
import com.baomidou.mybatisplus.extension.injector.methods.InsertBatchSomeColumn;

import org.apache.ibatis.session.Configuration;

import java.util.List;

/** 在默认方法之外注入 {@link BatchMapper} 的批量写方法。 */
public class BatchSqlInjector extends DefaultSqlInjector {
    @Override
    public List<AbstractMethod> getMethodList(
            Configuration configuration, Class<?> mapperClass, TableInfo tableInfo) {
        List<AbstractMethod> methods = super.getMethodList(configuration, mapperClass, tableInfo);
        if (!BatchMapper.class.isAssignableFrom(mapperClass)) return methods;
        methods.add(new InsertBatchSomeColumn("insertBatch", field -> !field.isLogicDelete()));
        methods.add(new UpsertBatch());
        methods.add(new AlwaysUpdateSomeColumnById());
        return methods;
    }
}
