package com.springboot.repository;

import com.springboot.dto.response.StatementEntry;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class StatementRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public long countEntries(UUID accountId, Instant from, Instant to, String entryType) {
        MapSqlParameterSource params = new MapSqlParameterSource("accountId", accountId);
        StringBuilder sql = new StringBuilder("""
                select count(*)
                from journal_lines jl
                join journals j on j.id = jl.journal_id
                where jl.account_id = :accountId
                """);
        appendFilters(sql, params, "j.created_at", "jl.entry_type", from, to, entryType);
        Long total = jdbc.queryForObject(sql.toString(), params, Long.class);
        return total == null ? 0L : total;
    }

    public List<StatementEntry> findEntries(UUID accountId, Instant from, Instant to, String entryType,
                                            int limit, long offset) {
        MapSqlParameterSource params = new MapSqlParameterSource("accountId", accountId);
        StringBuilder sql = new StringBuilder("""
                select * from (
                    select j.id as journal_id,
                           jl.id as line_id,
                           j.created_at as posted_at,
                           j.reference as reference,
                           jl.entry_type as entry_type,
                           jl.amount as amount,
                           sum(case when jl.entry_type = 'CREDIT' then jl.amount else -jl.amount end)
                               over (order by j.created_at, jl.id
                                     rows between unbounded preceding and current row) as running_balance
                    from journal_lines jl
                    join journals j on j.id = jl.journal_id
                    where jl.account_id = :accountId
                ) s
                where 1 = 1
                """);
        appendFilters(sql, params, "posted_at", "entry_type", from, to, entryType);
        sql.append(" order by posted_at, line_id limit :limit offset :offset");
        params.addValue("limit", limit);
        params.addValue("offset", offset);
        return jdbc.query(sql.toString(), params, this::mapRow);
    }

    private void appendFilters(StringBuilder sql, MapSqlParameterSource params, String dateColumn,
                               String typeColumn, Instant from, Instant to, String entryType) {
        if (from != null) {
            sql.append(" and ").append(dateColumn).append(" >= :from");
            params.addValue("from", toUtc(from));
        }
        if (to != null) {
            sql.append(" and ").append(dateColumn).append(" <= :to");
            params.addValue("to", toUtc(to));
        }
        if (entryType != null) {
            sql.append(" and ").append(typeColumn).append(" = :entryType");
            params.addValue("entryType", entryType);
        }
    }

    private LocalDateTime toUtc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private StatementEntry mapRow(ResultSet rs, int rowNum) throws SQLException {
        LocalDateTime postedAt = rs.getObject("posted_at", LocalDateTime.class);
        return new StatementEntry(
                rs.getObject("journal_id", UUID.class),
                rs.getObject("line_id", UUID.class),
                postedAt == null ? null : postedAt.toInstant(ZoneOffset.UTC),
                rs.getString("reference"),
                rs.getString("entry_type"),
                rs.getBigDecimal("amount"),
                rs.getBigDecimal("running_balance"));
    }
}
