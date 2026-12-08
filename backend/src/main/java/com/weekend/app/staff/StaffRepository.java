package com.weekend.app.staff;

import com.weekend.app.staff.Staff.Role;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class StaffRepository {

    private static final RowMapper<Staff> MAPPER = (rs, i) -> new Staff(rs.getString("phone"), rs.getString("name"),
            Role.valueOf(rs.getString("role")), rs.getBoolean("active"),
            rs.getObject("created_at", OffsetDateTime.class), rs.getString("created_by"));

    private final JdbcClient jdbc;

    public StaffRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Staff> find(String phone) {
        return jdbc.sql("SELECT * FROM staff WHERE phone = :p").param("p", phone).query(MAPPER).optional();
    }

    public List<Staff> all() {
        return jdbc.sql("SELECT * FROM staff ORDER BY active DESC, role, name").query(MAPPER).list();
    }

    public void save(String phone, String name, Role role, boolean active, String by) {
        jdbc.sql("""
                INSERT INTO staff (phone, name, role, active, created_by) VALUES (:p, :n, :r, :a, :by)
                ON CONFLICT (phone) DO UPDATE SET name = :n, role = :r, active = :a
                """)
                .param("p", phone).param("n", name).param("r", role.name()).param("a", active).param("by", by)
                .update();
    }

    public record AuditEntry(long id, OffsetDateTime at, String staffPhone, String staffName, String action,
                             int status, String detail, String ip) {
    }

    public void audit(String phone, String name, String action, int status, String detail, String ip) {
        jdbc.sql("""
                INSERT INTO audit_log (staff_phone, staff_name, action, status, detail, ip)
                VALUES (:p, :n, :a, :s, :d, :ip)
                """)
                .param("p", phone).param("n", name).param("a", action).param("s", status).param("d", detail)
                .param("ip", ip).update();
    }

    /** Newest first; before = the id of the last entry already shown, for "load more". */
    public List<AuditEntry> auditLog(String search, Long before, int limit) {
        return jdbc.sql("""
                SELECT * FROM audit_log
                WHERE (CAST(:before AS bigint) IS NULL OR id < :before)
                  AND (CAST(:q AS text) IS NULL OR action ILIKE :q OR staff_name ILIKE :q OR detail ILIKE :q)
                ORDER BY id DESC LIMIT :limit
                """)
                .param("before", before)
                .param("q", search == null || search.isBlank() ? null : "%" + search.trim() + "%")
                .param("limit", limit)
                .query((rs, i) -> new AuditEntry(rs.getLong("id"), rs.getObject("at", OffsetDateTime.class),
                        rs.getString("staff_phone"), rs.getString("staff_name"), rs.getString("action"),
                        rs.getInt("status"), rs.getString("detail"), rs.getString("ip")))
                .list();
    }
}
