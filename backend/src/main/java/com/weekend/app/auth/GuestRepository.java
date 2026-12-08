package com.weekend.app.auth;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class GuestRepository {

    private static final RowMapper<Guest> MAPPER = GuestRepository::map;

    private final JdbcClient jdbc;

    public GuestRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Guest> findById(UUID id) {
        return jdbc.sql("SELECT * FROM guests WHERE id = :id").param("id", id).query(MAPPER).optional();
    }

    /** Locks the guest's row so two contact requests at once can't both use the last credit. */
    public Guest lock(UUID id) {
        return jdbc.sql("SELECT * FROM guests WHERE id = :id FOR UPDATE").param("id", id).query(MAPPER).single();
    }

    /** Creates the account on first login. */
    public Guest findOrCreate(String phone) {
        jdbc.sql("INSERT INTO guests (id, phone) VALUES (:id, :phone) ON CONFLICT (phone) DO NOTHING")
                .param("id", UUID.randomUUID()).param("phone", phone).update();
        return jdbc.sql("SELECT * FROM guests WHERE phone = :phone").param("phone", phone).query(MAPPER).single();
    }

    public void updateName(UUID id, String name) {
        jdbc.sql("UPDATE guests SET name = :name WHERE id = :id").param("name", name).param("id", id).update();
    }

    public void addCredits(UUID id, int credits) {
        jdbc.sql("UPDATE guests SET contact_credits = contact_credits + :n WHERE id = :id")
                .param("n", credits).param("id", id).update();
    }

    /** Returns false when the guest has no credit left. */
    public boolean useCredit(UUID id) {
        return jdbc.sql("UPDATE guests SET contact_credits = contact_credits - 1 WHERE id = :id AND contact_credits > 0")
                .param("id", id).update() == 1;
    }

    public void setUnlimitedUntil(UUID id, OffsetDateTime until) {
        jdbc.sql("UPDATE guests SET unlimited_until = :until WHERE id = :id")
                .param("until", until).param("id", id).update();
    }

    public record GuestSummary(UUID id, String phone, String name, int contactCredits, OffsetDateTime unlimitedUntil,
                               int contacts, int bookings, OffsetDateTime createdAt) {
    }

    /** Newest first; q matches name or number; before = createdAt of the last row already shown. */
    public List<GuestSummary> summaries(String q, OffsetDateTime before, int limit) {
        return jdbc.sql("""
                SELECT g.*, (SELECT count(*) FROM leads l WHERE l.guest_id = g.id) AS contacts,
                       (SELECT count(*) FROM bookings b WHERE b.guest_id = g.id AND b.status <> 'PENDING_PAYMENT')
                           AS bookings
                FROM guests g
                WHERE (CAST(:before AS timestamptz) IS NULL OR g.created_at < :before)
                  AND (CAST(:q AS text) IS NULL OR g.name ILIKE :q OR g.phone LIKE :q)
                ORDER BY g.created_at DESC LIMIT :limit
                """)
                .param("before", before)
                .param("q", q == null || q.isBlank() ? null : "%" + q.trim().replace("%", "") + "%")
                .param("limit", limit)
                .query((rs, i) -> new GuestSummary(rs.getObject("id", UUID.class), rs.getString("phone"),
                        rs.getString("name"), rs.getInt("contact_credits"),
                        rs.getObject("unlimited_until", OffsetDateTime.class), rs.getInt("contacts"),
                        rs.getInt("bookings"), rs.getObject("created_at", OffsetDateTime.class)))
                .list();
    }

    private static Guest map(ResultSet rs, int row) throws SQLException {
        return new Guest(rs.getObject("id", UUID.class), rs.getString("phone"), rs.getString("name"),
                rs.getInt("contact_credits"), rs.getObject("unlimited_until", OffsetDateTime.class),
                rs.getObject("created_at", OffsetDateTime.class));
    }
}
