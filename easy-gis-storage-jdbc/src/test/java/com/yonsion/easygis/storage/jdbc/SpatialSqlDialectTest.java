package com.yonsion.easygis.storage.jdbc;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PostGIS 与 MySQL 8 空间 SQL 方言生成校验测试（覆盖 ERROR / SKIP / OVERWRITE 与分页空间读 SQL）。
 */
class SpatialSqlDialectTest {

    private final SpatialTableSchema schema = new SpatialTableSchema(
            "land_parcel",
            "geom",
            4490,
            List.of("bsm", "dlmc", "tbmj"),
            List.of("bsm")
    );

    @Test
    void shouldGenerateExactPostgisSqlForAllUpsertStrategiesAndPaging() {
        PostgisSpatialSqlDialect postgis = new PostgisSpatialSqlDialect();
        assertThat(postgis.supports("PostgreSQL")).isTrue();
        assertThat(postgis.geometryReadExpression("geom")).isEqualTo("ST_AsBinary(geom)");

        assertThat(postgis.buildUpsertSql(schema, UpsertStrategy.ERROR))
                .isEqualTo("INSERT INTO land_parcel (bsm, dlmc, tbmj, geom) VALUES (?, ?, ?, ST_SetSRID(ST_GeomFromWKB(?), 4490))");

        assertThat(postgis.buildUpsertSql(schema, UpsertStrategy.SKIP))
                .isEqualTo("INSERT INTO land_parcel (bsm, dlmc, tbmj, geom) VALUES (?, ?, ?, ST_SetSRID(ST_GeomFromWKB(?), 4490)) ON CONFLICT (bsm) DO NOTHING");

        assertThat(postgis.buildUpsertSql(schema, UpsertStrategy.OVERWRITE))
                .isEqualTo("INSERT INTO land_parcel (bsm, dlmc, tbmj, geom) VALUES (?, ?, ?, ST_SetSRID(ST_GeomFromWKB(?), 4490)) ON CONFLICT (bsm) DO UPDATE SET dlmc = EXCLUDED.dlmc, tbmj = EXCLUDED.tbmj, geom = EXCLUDED.geom");

        assertThat(postgis.buildSelectPageSql("SELECT bsm FROM land_parcel", 200, 100))
                .isEqualTo("SELECT bsm FROM land_parcel LIMIT 100 OFFSET 200");
    }

    @Test
    void shouldGenerateExactMysql8SqlForAllUpsertStrategiesAndPaging() {
        Mysql8SpatialSqlDialect mysql8 = new Mysql8SpatialSqlDialect();
        assertThat(mysql8.supports("MySQL")).isTrue();
        assertThat(mysql8.geometryReadExpression("geom")).isEqualTo("ST_AsWKB(geom, 'axis-order=long-lat')");

        assertThat(mysql8.buildUpsertSql(schema, UpsertStrategy.ERROR))
                .isEqualTo("INSERT INTO land_parcel (bsm, dlmc, tbmj, geom) VALUES (?, ?, ?, ST_GeomFromWKB(?, 4490, 'axis-order=long-lat'))");

        assertThat(mysql8.buildUpsertSql(schema, UpsertStrategy.SKIP))
                .isEqualTo("INSERT IGNORE INTO land_parcel (bsm, dlmc, tbmj, geom) VALUES (?, ?, ?, ST_GeomFromWKB(?, 4490, 'axis-order=long-lat'))");

        assertThat(mysql8.buildUpsertSql(schema, UpsertStrategy.OVERWRITE))
                .isEqualTo("INSERT INTO land_parcel (bsm, dlmc, tbmj, geom) VALUES (?, ?, ?, ST_GeomFromWKB(?, 4490, 'axis-order=long-lat')) AS new_row ON DUPLICATE KEY UPDATE dlmc = new_row.dlmc, tbmj = new_row.tbmj, geom = new_row.geom");

        assertThat(mysql8.buildSelectPageSql("SELECT bsm FROM land_parcel", 200, 100))
                .isEqualTo("SELECT bsm FROM land_parcel LIMIT 200, 100");
    }
}
