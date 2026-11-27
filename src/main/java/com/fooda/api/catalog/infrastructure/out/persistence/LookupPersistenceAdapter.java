package com.fooda.api.catalog.infrastructure.out.persistence;

import com.fooda.api.core.application.port.out.LookupRepository;
import com.fooda.api.core.domain.catalog.LookupItem;
import com.fooda.api.core.domain.catalog.LookupType;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/** Las 4 tablas de V9 tienen las mismas columnas: un adapter JDBC en lugar de 4 entidades iguales. */
@Repository
public class LookupPersistenceAdapter implements LookupRepository {

    private static final RowMapper<LookupItem> ROW = (rs, i) -> new LookupItem(rs.getString("code"),
            rs.getString("name"), rs.getInt("sort_order"), rs.getBoolean("active"), rs.getLong("version"));

    private final JdbcTemplate jdbc;

    public LookupPersistenceAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Fixed names from the enum, never from input: safe to concatenate. */
    private static String table(LookupType type) {
        return switch (type) {
            case STOCK_MOVEMENT_TYPES -> "stock_movement_type";
            case SALE_TYPES -> "sale_type";
            case PAYMENT_METHODS -> "payment_method";
            case UNITS -> "unit";
        };
    }

    @Override
    @Transactional(readOnly = true)
    public List<LookupItem> findAll(LookupType type) {
        return jdbc.query("SELECT * FROM " + table(type) + " ORDER BY sort_order, code", ROW);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LookupItem> find(LookupType type, String code) {
        return jdbc.query("SELECT * FROM " + table(type) + " WHERE code = ?", ROW, code).stream().findFirst();
    }

    @Override
    @Transactional
    public LookupItem update(LookupType type, LookupItem item) {
        int n = jdbc.update("UPDATE " + table(type) + " SET name = ?, sort_order = ?, active = ?, version = version + 1"
                + " WHERE code = ? AND version = ?", item.name(), item.sortOrder(), item.active(), item.code(),
                item.version());
        if (n == 0) {
            throw new OptimisticLockingFailureException(table(type) + " " + item.code() + " changed meanwhile");
        }
        return find(type, item.code()).orElseThrow();
    }
}
