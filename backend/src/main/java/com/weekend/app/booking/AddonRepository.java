package com.weekend.app.booking;

import com.weekend.app.booking.Addon.Unit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AddonRepository {

    private static final RowMapper<Addon> MAPPER = (rs, i) -> new Addon(rs.getObject("id", UUID.class),
            rs.getObject("property_id", UUID.class), rs.getString("name"), rs.getString("description"),
            rs.getInt("price"), Unit.valueOf(rs.getString("unit")), rs.getBoolean("active"));

    private final JdbcClient jdbc;

    public AddonRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Addon> forProperty(UUID propertyId, boolean activeOnly) {
        return jdbc.sql("SELECT * FROM addons WHERE property_id = :p" + (activeOnly ? " AND active" : "")
                        + " ORDER BY price DESC, name")
                .param("p", propertyId).query(MAPPER).list();
    }

    public Optional<Addon> find(UUID id, UUID propertyId) {
        return jdbc.sql("SELECT * FROM addons WHERE id = :id AND property_id = :p")
                .param("id", id).param("p", propertyId).query(MAPPER).optional();
    }

    public Addon insert(UUID propertyId, String name, String description, int price, Unit unit) {
        return jdbc.sql("""
                INSERT INTO addons (id, property_id, name, description, price, unit)
                VALUES (:id, :p, :name, :description, :price, :unit) RETURNING *
                """)
                .param("id", UUID.randomUUID()).param("p", propertyId).param("name", name)
                .param("description", description).param("price", price).param("unit", unit.name())
                .query(MAPPER).single();
    }

    public int update(UUID id, UUID propertyId, String name, String description, int price, Unit unit,
                      boolean active) {
        return jdbc.sql("""
                UPDATE addons SET name = :name, description = :description, price = :price, unit = :unit,
                    active = :active
                WHERE id = :id AND property_id = :p
                """)
                .param("id", id).param("p", propertyId).param("name", name).param("description", description)
                .param("price", price).param("unit", unit.name()).param("active", active)
                .update();
    }

    public int delete(UUID id, UUID propertyId) {
        return jdbc.sql("DELETE FROM addons WHERE id = :id AND property_id = :p")
                .param("id", id).param("p", propertyId).update();
    }
}
