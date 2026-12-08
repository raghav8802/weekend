package com.weekend.app.lead;

import com.weekend.app.lead.Lead.Channel;
import com.weekend.app.lead.Lead.LeadStatus;
import com.weekend.app.lead.Lead.SlotType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class LeadRepository {

    private static final RowMapper<Lead> MAPPER = LeadRepository::map;

    private final JdbcClient jdbc;

    public LeadRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(Lead lead, UUID guestId, String charge) {
        jdbc.sql("""
                INSERT INTO leads (id, property_id, reference, guest_name, event_date, nights, guests,
                    slot_type, channel, status, guest_id, charge)
                VALUES (:id, :propertyId, :reference, :guestName, :eventDate, :nights, :guests,
                    :slotType, :channel, :status, :guestId, :charge)
                """)
                .param("guestId", guestId)
                .param("charge", charge)
                .param("id", lead.id())
                .param("propertyId", lead.propertyId())
                .param("reference", lead.reference())
                .param("guestName", lead.guestName())
                .param("eventDate", lead.eventDate())
                .param("nights", lead.nights())
                .param("guests", lead.guests())
                .param("slotType", lead.slotType().name())
                .param("channel", lead.channel().name())
                .param("status", lead.status().name())
                .update();
    }

    public Optional<Lead> findForProperty(UUID id, UUID propertyId) {
        return jdbc.sql("SELECT * FROM leads WHERE id = :id AND property_id = :propertyId")
                .param("id", id).param("propertyId", propertyId).query(MAPPER).optional();
    }

    public List<Lead> findByProperty(UUID propertyId, int limit) {
        return jdbc.sql("SELECT * FROM leads WHERE property_id = :propertyId ORDER BY created_at DESC LIMIT :limit")
                .param("propertyId", propertyId).param("limit", limit).query(MAPPER).list();
    }

    /** The team's lead list, newest first, optionally for one farmhouse or matching a reference or name. */
    public List<Lead> forTeam(UUID propertyId, String q, OffsetDateTime before, int limit) {
        return jdbc.sql("""
                SELECT * FROM leads
                WHERE (CAST(:p AS uuid) IS NULL OR property_id = :p)
                  AND (CAST(:before AS timestamptz) IS NULL OR created_at < :before)
                  AND (CAST(:q AS text) IS NULL OR reference ILIKE :q OR guest_name ILIKE :q)
                ORDER BY created_at DESC LIMIT :limit
                """)
                .param("p", propertyId).param("before", before)
                .param("q", q == null || q.isBlank() ? null : "%" + q.trim().replace("%", "") + "%")
                .param("limit", limit).query(MAPPER).list();
    }

    public List<Lead> findRecent(int limit) {
        return jdbc.sql("SELECT * FROM leads ORDER BY created_at DESC LIMIT :limit")
                .param("limit", limit).query(MAPPER).list();
    }

    /** Free contacts used in the last 30 days, and when the oldest of them stops counting. */
    public record FreeUsage(int used, OffsetDateTime oldest) {
    }

    public FreeUsage freeUsage(UUID guestId) {
        return jdbc.sql("""
                SELECT count(*) AS used, min(created_at) AS oldest FROM leads
                WHERE guest_id = :g AND charge = 'FREE' AND created_at > now() - INTERVAL '30 days'
                """)
                .param("g", guestId)
                .query((rs, i) -> new FreeUsage(rs.getInt("used"), rs.getObject("oldest", OffsetDateTime.class)))
                .single();
    }

    public boolean contactedRecently(UUID guestId, UUID propertyId) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM leads WHERE guest_id = :g AND property_id = :p
                    AND created_at > now() - INTERVAL '30 days')
                """)
                .param("g", guestId).param("p", propertyId).query(Boolean.class).single();
    }

    /** A guest's own enquiries, with the farmhouse and (for real listings) the host's number. */
    public record GuestContact(String reference, String propertyName, String propertySlug, String hostFirstName,
                               String hostPhone, boolean demo, LocalDate eventDate, int nights, int guests,
                               SlotType slotType, Channel channel, String charge, OffsetDateTime createdAt) {
    }

    public List<GuestContact> forGuest(UUID guestId, int limit) {
        return jdbc.sql("""
                SELECT l.*, p.name AS property_name, p.slug AS property_slug, p.host_name, p.host_phone, p.is_demo
                FROM leads l JOIN properties p ON p.id = l.property_id
                WHERE l.guest_id = :g ORDER BY l.created_at DESC LIMIT :limit
                """)
                .param("g", guestId).param("limit", limit)
                .query((rs, i) -> new GuestContact(rs.getString("reference"), rs.getString("property_name"),
                        rs.getString("property_slug"), rs.getString("host_name").trim().split("\\s+")[0],
                        rs.getBoolean("is_demo") ? null : rs.getString("host_phone"), rs.getBoolean("is_demo"),
                        rs.getObject("event_date", LocalDate.class), rs.getInt("nights"), rs.getInt("guests"),
                        SlotType.valueOf(rs.getString("slot_type")), Channel.valueOf(rs.getString("channel")),
                        rs.getString("charge"), rs.getObject("created_at", OffsetDateTime.class)))
                .list();
    }

    public void updateStatus(UUID id, LeadStatus status) {
        jdbc.sql("UPDATE leads SET status = :status, updated_at = now() WHERE id = :id")
                .param("status", status.name()).param("id", id).update();
    }

    private static Lead map(ResultSet rs, int row) throws SQLException {
        return new Lead(
                rs.getObject("id", UUID.class),
                rs.getObject("property_id", UUID.class),
                rs.getString("reference"),
                rs.getString("guest_name"),
                rs.getObject("event_date", LocalDate.class),
                rs.getInt("nights"),
                rs.getInt("guests"),
                SlotType.valueOf(rs.getString("slot_type")),
                Channel.valueOf(rs.getString("channel")),
                LeadStatus.valueOf(rs.getString("status")),
                rs.getObject("created_at", OffsetDateTime.class));
    }
}
