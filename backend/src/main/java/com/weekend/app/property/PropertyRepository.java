package com.weekend.app.property;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PropertyRepository {

    private static final RowMapper<Property> MAPPER = PropertyRepository::map;

    private final JdbcClient jdbc;

    public PropertyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Property> findById(UUID id) {
        return jdbc.sql("SELECT * FROM properties WHERE id = :id").param("id", id).query(MAPPER).optional();
    }

    public Optional<Property> findBySlug(String slug) {
        return jdbc.sql("SELECT * FROM properties WHERE slug = :slug").param("slug", slug).query(MAPPER).optional();
    }

    /** Live farmhouses whose plan's last day is this day. */
    public List<Property> planEndingOn(LocalDate day) {
        return jdbc.sql("SELECT * FROM properties WHERE status = 'LIVE' AND plan_until = :d")
                .param("d", day).query(MAPPER).list();
    }

    public List<Property> findAll() {
        return jdbc.sql("SELECT * FROM properties ORDER BY created_at DESC").query(MAPPER).list();
    }

    public boolean slugExists(String slug) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM properties WHERE slug = :slug)")
                .param("slug", slug).query(Boolean.class).single();
    }

    /** SQL for "guests can see it": verified and the plan has not run out. */
    private static final String LISTED = "p.status = 'LIVE' AND p.plan_until >= :today";

    /** How search results are ordered. Boosted listings always come first within "recommended". */
    public enum Sort { RECOMMENDED, PRICE_LOW, PRICE_HIGH, RATING }

    /** The quick filters on the search page. */
    public enum Filter { ALL, POOL, DAY_USE, OVERNIGHT, BIG, EVENTS }

    public record SearchPage(List<Property> items, int total) {
    }

    /** Lowest listed price: day use if offered, else a night. */
    private static final String FROM_PRICE = "coalesce(p.day_use_price_min, p.night_price_min)";

    /**
     * Listed farmhouses that fit the group and, when a date is given, are free for
     * every day in [date, date + nights). One page at a time, with the total count.
     */
    public SearchPage searchLive(String area, Integer guests, LocalDate date, int nights, LocalDate today,
                                 Filter filter, Sort sort, int offset, int limit) {
        StringBuilder sql = new StringBuilder("SELECT p.*, count(*) OVER () AS total FROM properties p WHERE "
                + LISTED);
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("today", today);
        if (area != null && !area.isBlank()) {
            sql.append(" AND lower(p.area) = lower(:area)");
            params.put("area", area.trim());
        }
        if (guests != null) {
            sql.append(" AND p.max_guests >= :guests");
            params.put("guests", guests);
        }
        sql.append(switch (filter) {
            case ALL -> "";
            case POOL -> " AND p.has_pool";
            case DAY_USE -> " AND p.day_use_price_min IS NOT NULL";
            case OVERNIGHT -> " AND p.night_price_min IS NOT NULL";
            case BIG -> " AND p.max_guests >= 50";
            case EVENTS -> " AND p.max_guests >= 100";
        });
        if (date != null) {
            sql.append(" AND NOT EXISTS (SELECT 1 FROM availability_blocks b WHERE b.property_id = p.id"
                    + " AND b.start_date < :endDate AND b.end_date > :startDate)");
            params.put("startDate", date);
            params.put("endDate", date.plusDays(nights));
        }
        sql.append(switch (sort) {
            case PRICE_LOW -> " ORDER BY " + FROM_PRICE + " ASC NULLS LAST, p.name";
            case PRICE_HIGH -> " ORDER BY " + FROM_PRICE + " DESC NULLS LAST, p.name";
            case RATING -> " ORDER BY (p.rating_sum::numeric / NULLIF(p.rating_count, 0)) DESC NULLS LAST,"
                    + " p.rating_count DESC, p.name";
            case RECOMMENDED -> " ORDER BY (p.boosted_until > now()) DESC NULLS LAST,"
                    + " (p.rating_count > 0) DESC, p.verified_at DESC NULLS LAST, p.name";
        });
        sql.append(", p.id LIMIT :limit OFFSET :offset");
        params.put("limit", limit);
        params.put("offset", offset);
        int[] total = {0};
        List<Property> items = jdbc.sql(sql.toString()).params(params).query((rs, i) -> {
            total[0] = rs.getInt("total");
            return map(rs, i);
        }).list();
        if (items.isEmpty() && offset > 0) {
            // Past the last page: still report how many there are.
            total[0] = searchLive(area, guests, date, nights, today, filter, sort, 0, 1).total();
        }
        return new SearchPage(items, total[0]);
    }

    public List<String> liveAreas(LocalDate today) {
        return jdbc.sql("SELECT DISTINCT p.area FROM properties p WHERE " + LISTED + " ORDER BY p.area")
                .param("today", today).query(String.class).list();
    }

    public List<Property> findByHostPhone(String phone) {
        return jdbc.sql("SELECT * FROM properties WHERE host_phone = :phone ORDER BY name")
                .param("phone", phone).query(MAPPER).list();
    }

    public int countFounding() {
        return jdbc.sql("SELECT count(*) FROM properties WHERE plan = 'FOUNDING'").query(Integer.class).single();
    }

    public boolean anyDemo() {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM properties WHERE is_demo)").query(Boolean.class).single();
    }

    public void updatePlan(UUID id, Plan plan, LocalDate until) {
        jdbc.sql("UPDATE properties SET plan = :plan, plan_until = :until, updated_at = now() WHERE id = :id")
                .param("plan", plan.name()).param("until", until).param("id", id).update();
    }

    public void updateBoost(UUID id, OffsetDateTime until) {
        jdbc.sql("UPDATE properties SET boosted_until = :until, updated_at = now() WHERE id = :id")
                .param("until", until).param("id", id).update();
    }

    public void insert(Property p) {
        jdbc.sql("""
                INSERT INTO properties (id, slug, name, area, address, latitude, longitude, description,
                    house_rules, max_guests, bedrooms, has_pool, amenities, photo_urls, day_use_price_min,
                    day_use_price_max, night_price_min, night_price_max, base_guests, extra_guest_price, instant_book,
                    security_deposit, host_name, host_phone, host_token, status, plan, plan_until, is_demo)
                VALUES (:id, :slug, :name, :area, :address, :latitude, :longitude, :description, :houseRules,
                    :maxGuests, :bedrooms, :hasPool, CAST(:amenities AS text[]), CAST(:photoUrls AS text[]),
                    :dayUsePriceMin, :dayUsePriceMax, :nightPriceMin, :nightPriceMax, :baseGuests, :extraGuestPrice,
                    :instantBook, :securityDeposit, :hostName, :hostPhone, :hostToken, :status, :plan, :planUntil, :demo)
                """)
                .params(detailParams(p))
                .param("id", p.id())
                .param("slug", p.slug())
                .param("hostToken", p.hostToken())
                .param("status", p.status().name())
                .param("plan", p.plan().name())
                .param("planUntil", p.planUntil())
                .param("demo", p.demo())
                .update();
    }

    public void updatePhotos(UUID id, List<String> urls) {
        jdbc.sql("UPDATE properties SET photo_urls = CAST(:urls AS text[]), updated_at = now() WHERE id = :id")
                .param("urls", urls.toArray(String[]::new)).param("id", id).update();
    }

    public void updateDetails(Property p) {
        jdbc.sql("""
                UPDATE properties SET name = :name, area = :area, address = :address, latitude = :latitude,
                    longitude = :longitude, description = :description, house_rules = :houseRules,
                    max_guests = :maxGuests, bedrooms = :bedrooms, has_pool = :hasPool,
                    amenities = CAST(:amenities AS text[]), photo_urls = CAST(:photoUrls AS text[]),
                    day_use_price_min = :dayUsePriceMin, day_use_price_max = :dayUsePriceMax,
                    night_price_min = :nightPriceMin, night_price_max = :nightPriceMax,
                    base_guests = :baseGuests, extra_guest_price = :extraGuestPrice, instant_book = :instantBook,
                    security_deposit = :securityDeposit,
                    host_name = :hostName, host_phone = :hostPhone, updated_at = now()
                WHERE id = :id
                """)
                .params(detailParams(p))
                .param("id", p.id())
                .update();
    }

    /** Going LIVE for the first time records when the team verified the farmhouse. */
    public void updateStatus(UUID id, PropertyStatus status) {
        jdbc.sql("""
                UPDATE properties SET status = :status, updated_at = now(),
                    verified_at = CASE WHEN :status = 'LIVE' THEN coalesce(verified_at, now()) ELSE verified_at END
                WHERE id = :id
                """)
                .param("status", status.name())
                .param("id", id)
                .update();
    }

    private static Map<String, Object> detailParams(Property p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", p.name());
        m.put("area", p.area());
        m.put("address", p.address());
        m.put("latitude", p.latitude());
        m.put("longitude", p.longitude());
        m.put("description", p.description());
        m.put("houseRules", p.houseRules());
        m.put("maxGuests", p.maxGuests());
        m.put("bedrooms", p.bedrooms());
        m.put("hasPool", p.hasPool());
        m.put("amenities", p.amenities().toArray(String[]::new));
        m.put("photoUrls", p.photoUrls().toArray(String[]::new));
        m.put("dayUsePriceMin", p.dayUsePriceMin());
        m.put("dayUsePriceMax", p.dayUsePriceMax());
        m.put("nightPriceMin", p.nightPriceMin());
        m.put("nightPriceMax", p.nightPriceMax());
        m.put("baseGuests", p.baseGuests());
        m.put("extraGuestPrice", p.extraGuestPrice());
        m.put("instantBook", p.instantBook());
        m.put("securityDeposit", p.securityDeposit());
        m.put("hostName", p.hostName());
        m.put("hostPhone", p.hostPhone());
        return m;
    }

    private static Property map(ResultSet rs, int row) throws SQLException {
        return new Property(
                rs.getObject("id", UUID.class),
                rs.getString("slug"),
                rs.getString("name"),
                rs.getString("area"),
                rs.getString("address"),
                (Double) rs.getObject("latitude"),
                (Double) rs.getObject("longitude"),
                rs.getString("description"),
                rs.getString("house_rules"),
                rs.getInt("max_guests"),
                rs.getInt("bedrooms"),
                rs.getBoolean("has_pool"),
                strings(rs.getArray("amenities")),
                strings(rs.getArray("photo_urls")),
                (Integer) rs.getObject("day_use_price_min"),
                (Integer) rs.getObject("day_use_price_max"),
                (Integer) rs.getObject("night_price_min"),
                (Integer) rs.getObject("night_price_max"),
                (Integer) rs.getObject("base_guests"),
                (Integer) rs.getObject("extra_guest_price"),
                rs.getBoolean("instant_book"),
                (Integer) rs.getObject("security_deposit"),
                rs.getString("host_name"),
                rs.getString("host_phone"),
                rs.getString("host_token"),
                PropertyStatus.valueOf(rs.getString("status")),
                rs.getObject("verified_at", OffsetDateTime.class),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class),
                Plan.valueOf(rs.getString("plan")),
                rs.getObject("plan_until", LocalDate.class),
                rs.getObject("boosted_until", OffsetDateTime.class),
                rs.getBoolean("is_demo"),
                rs.getInt("rating_count"),
                rs.getInt("rating_sum"));
    }

    private static List<String> strings(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        return new ArrayList<>(Arrays.asList((String[]) array.getArray()));
    }
}
