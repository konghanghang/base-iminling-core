package com.iminling.core.config.mybatis;

import static org.junit.jupiter.api.Assertions.*;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;

import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.List;

class BatchMapperTest {
    @TableName("item")
    public static class Item {
        @TableId(type = IdType.AUTO)
        private Long id;

        private String name;
        private Integer qty;

        @TableField(fill = FieldFill.INSERT)
        private String createdBy;

        public Item() {}

        Item(String name, Integer qty, String createdBy) {
            this.name = name;
            this.qty = qty;
            this.createdBy = createdBy;
        }

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public Integer getQty() {
            return qty;
        }

        public void setQty(Integer qty) {
            this.qty = qty;
        }

        public String getCreatedBy() {
            return createdBy;
        }

        public void setCreatedBy(String createdBy) {
            this.createdBy = createdBy;
        }
    }

    public interface ItemMapper extends BatchMapper<Item> {}

    public interface PlainMapper extends BaseMapper<Item> {}

    private SqlSessionFactory factory;

    @BeforeEach
    void setUp() throws Exception {
        var dataSource =
                new DriverManagerDataSource(
                        "jdbc:h2:mem:batch" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1",
                        "sa",
                        "");
        try (var connection = dataSource.getConnection();
                var statement = connection.createStatement()) {
            statement.execute(
                    "create table item(id bigint auto_increment primary key,"
                            + " name varchar(32) unique, qty int, created_by varchar(32))");
        }
        var configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        GlobalConfigUtils.getGlobalConfig(configuration).setSqlInjector(new BatchSqlInjector());
        configuration.setEnvironment(
                new Environment("test", new JdbcTransactionFactory(), dataSource));
        configuration.addMapper(ItemMapper.class);
        configuration.addMapper(PlainMapper.class);
        factory = new MybatisSqlSessionFactoryBuilder().build(configuration);
    }

    @Test
    void insertsUpsertsAndUpdatesNullColumns() {
        try (var session = factory.openSession(true)) {
            var mapper = session.getMapper(ItemMapper.class);
            var a = new Item("a", 1, "creator");
            var b = new Item("b", 2, "creator");
            assertEquals(2, mapper.insertBatch(List.of(a, b)));
            assertNotNull(a.getId());
            assertNotNull(b.getId());

            mapper.upsertBatch(List.of(new Item("a", 10, "other"), new Item("c", 3, "other")));
            var updated = mapper.selectById(a.getId());
            assertEquals(10, updated.getQty());
            assertEquals("creator", updated.getCreatedBy());
            assertEquals(3, mapper.selectCount(null));

            updated.setQty(null);
            mapper.alwaysUpdateSomeColumnById(updated);
            assertNull(mapper.selectById(a.getId()).getQty());
        }
    }

    @Test
    void injectsBatchMethodsOnlyForBatchMappers() {
        var configuration = factory.getConfiguration();
        assertTrue(configuration.hasStatement(ItemMapper.class.getName() + ".upsertBatch"));
        assertFalse(configuration.hasStatement(PlainMapper.class.getName() + ".upsertBatch"));
        assertTrue(configuration.hasStatement(PlainMapper.class.getName() + ".selectById"));
    }
}
