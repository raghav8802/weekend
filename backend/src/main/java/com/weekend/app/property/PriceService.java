package com.weekend.app.property;

import com.weekend.app.common.ApiException;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Works out what a farmhouse costs on a given date: a special-date price if one is set,
 * otherwise the weekend price on weekends, otherwise the weekday price.
 */
@Service
public class PriceService {

    public static final int MAX_CALENDAR_DAYS = 120;

    public record SpecialPriceForm(@NotNull LocalDate day, @Size(max = 60) String label,
                                   @Positive @Max(10_000_000) Integer dayUsePrice,
                                   @Positive @Max(10_000_000) Integer nightPrice) {
    }

    /** One day on the guest's calendar. A null price means that kind of booking isn't offered that day. */
    public record DayRate(LocalDate day, Integer dayUse, Integer night, String label) {
    }

    /** The price of one day or night of a stay. */
    public record Unit(LocalDate day, int price, String label) {
    }

    private final JdbcClient jdbc;

    public PriceService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Prices for each day or night of a stay, or empty if any of them isn't offered. */
    public List<Unit> units(Property p, boolean night, LocalDate start, int count) {
        Map<LocalDate, SpecialPrice> specials = specials(p.id(), start, start.plusDays(count));
        List<Unit> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            LocalDate day = start.plusDays(i);
            SpecialPrice sp = specials.get(day);
            Integer price = priceOn(p, night, day, sp);
            if (price == null) {
                return List.of();
            }
            out.add(new Unit(day, price, sp != null && (night ? sp.nightPrice() : sp.dayUsePrice()) != null
                    ? sp.label() : (Property.isWeekend(day, night) && weekend(p, night) != null ? "Weekend" : "")));
        }
        return out;
    }

    public List<DayRate> calendar(Property p, LocalDate from, LocalDate to) {
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > MAX_CALENDAR_DAYS) {
            throw ApiException.badRequest("Ask for at most " + MAX_CALENDAR_DAYS + " days");
        }
        Map<LocalDate, SpecialPrice> specials = specials(p.id(), from, to.plusDays(1));
        List<DayRate> out = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            SpecialPrice sp = specials.get(d);
            out.add(new DayRate(d, priceOn(p, false, d, sp), priceOn(p, true, d, sp), sp == null ? "" : sp.label()));
        }
        return out;
    }

    /** Extra charge for guests above the number the price includes. */
    public static int extraGuestCharge(Property p, int guests, int units) {
        if (p.baseGuests() == null || p.extraGuestPrice() == null || guests <= p.baseGuests()) {
            return 0;
        }
        return (guests - p.baseGuests()) * p.extraGuestPrice() * units;
    }

    // ---------- Special dates ----------

    public List<SpecialPrice> upcomingSpecials(UUID propertyId, LocalDate today) {
        return jdbc.sql("""
                SELECT day, label, day_use_price, night_price FROM special_prices
                WHERE property_id = :p AND day >= :today ORDER BY day LIMIT 400
                """)
                .param("p", propertyId).param("today", today)
                .query((rs, n) -> map(rs)).list();
    }

    @Transactional
    public void saveSpecial(Property p, SpecialPriceForm f, LocalDate today) {
        if (f.day().isBefore(today) || f.day().isAfter(today.plusDays(400))) {
            throw ApiException.badRequest("Choose a date between today and about a year from now");
        }
        Integer day = p.dayUsePriceMin() == null ? null : f.dayUsePrice();
        Integer night = p.nightPriceMin() == null ? null : f.nightPrice();
        if (day == null && night == null) {
            throw ApiException.badRequest("Give a day-use or night price for this date");
        }
        jdbc.sql("""
                INSERT INTO special_prices (property_id, day, label, day_use_price, night_price)
                VALUES (:p, :day, :label, :dayUse, :night)
                ON CONFLICT (property_id, day) DO UPDATE
                    SET label = :label, day_use_price = :dayUse, night_price = :night
                """)
                .param("p", p.id()).param("day", f.day())
                .param("label", f.label() == null ? "" : f.label().trim())
                .param("dayUse", day).param("night", night)
                .update();
    }

    public void deleteSpecial(UUID propertyId, LocalDate day) {
        jdbc.sql("DELETE FROM special_prices WHERE property_id = :p AND day = :day")
                .param("p", propertyId).param("day", day).update();
    }

    private Map<LocalDate, SpecialPrice> specials(UUID propertyId, LocalDate from, LocalDate toExclusive) {
        return jdbc.sql("""
                SELECT day, label, day_use_price, night_price FROM special_prices
                WHERE property_id = :p AND day >= :from AND day < :to
                """)
                .param("p", propertyId).param("from", from).param("to", toExclusive)
                .query((rs, n) -> map(rs)).list().stream()
                .collect(Collectors.toMap(SpecialPrice::day, Function.identity()));
    }

    private static Integer priceOn(Property p, boolean night, LocalDate day, SpecialPrice sp) {
        Integer weekday = night ? p.nightPriceMin() : p.dayUsePriceMin();
        if (weekday == null) {
            return null;
        }
        if (sp != null) {
            Integer special = night ? sp.nightPrice() : sp.dayUsePrice();
            if (special != null) {
                return special;
            }
        }
        Integer weekend = weekend(p, night);
        return Property.isWeekend(day, night) && weekend != null ? weekend : weekday;
    }

    private static Integer weekend(Property p, boolean night) {
        return night ? p.nightPriceMax() : p.dayUsePriceMax();
    }

    private static SpecialPrice map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new SpecialPrice(rs.getObject("day", LocalDate.class), rs.getString("label"),
                (Integer) rs.getObject("day_use_price"), (Integer) rs.getObject("night_price"));
    }
}
