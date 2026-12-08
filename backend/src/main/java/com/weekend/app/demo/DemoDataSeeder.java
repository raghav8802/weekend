package com.weekend.app.demo;

import com.weekend.app.auth.Guest;
import com.weekend.app.auth.GuestRepository;
import com.weekend.app.availability.AvailabilityRepository;
import com.weekend.app.booking.Addon;
import com.weekend.app.booking.Addon.Unit;
import com.weekend.app.booking.AddonRepository;
import com.weekend.app.booking.Booking;
import com.weekend.app.booking.Booking.Slot;
import com.weekend.app.booking.BookingRepository;
import com.weekend.app.booking.BookingRepository.Line;
import com.weekend.app.common.Tokens;
import com.weekend.app.config.AppProperties;
import com.weekend.app.lead.Lead;
import com.weekend.app.lead.Lead.Channel;
import com.weekend.app.lead.Lead.LeadStatus;
import com.weekend.app.lead.Lead.SlotType;
import com.weekend.app.lead.LeadRepository;
import com.weekend.app.lead.LeadService;
import com.weekend.app.payment.Payment;
import com.weekend.app.payment.Payment.Purpose;
import com.weekend.app.payment.PaymentRepository;
import com.weekend.app.property.Plan;
import com.weekend.app.property.Property;
import com.weekend.app.property.PropertyRepository;
import com.weekend.app.property.PropertyStatus;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fills an empty demo with sample farmhouses, guests, enquiries, bookings and payments, so every page has
 * something to show. Runs once (when no sample farmhouse exists) and only while app.demo.seed is on.
 * Sample farmhouses are flagged is_demo: their contact buttons never open a real chat.
 */
@Component
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final AppProperties props;
    private final PropertyRepository properties;
    private final AddonRepository addons;
    private final GuestRepository guests;
    private final LeadRepository leads;
    private final BookingRepository bookings;
    private final PaymentRepository payments;
    private final AvailabilityRepository availability;
    private final JdbcClient jdbc;

    public DemoDataSeeder(AppProperties props, PropertyRepository properties, AddonRepository addons,
                          GuestRepository guests, LeadRepository leads, BookingRepository bookings,
                          PaymentRepository payments, AvailabilityRepository availability, JdbcClient jdbc) {
        this.props = props;
        this.properties = properties;
        this.addons = addons;
        this.guests = guests;
        this.leads = leads;
        this.bookings = bookings;
        this.payments = payments;
        this.availability = availability;
        this.jdbc = jdbc;
    }

    record Farm(String key, String name, String area, int guests, int rooms, boolean pool, Integer dayMin,
                Integer dayMax, Integer nightMin, Integer nightMax, String host, int photos, String description,
                List<String> amenities) {
    }

    private static final List<String> BASE = List.of("Lawn", "Parking", "Power backup", "Music system", "Kitchen");

    static final List<Farm> FARMS = List.of(
            new Farm("green-valley", "Green Valley Farms", "Chhattarpur", 80, 4, true, 18000, 28000, 25000, 35000,
                    "Ramesh Kumar", 5,
                    "A green two-storey farmhouse 15 minutes from Qutub Minar, with a private pool, a big front "
                            + "lawn and four air-conditioned rooms. Popular for birthdays and pool parties.",
                    List.of("Pool", "Lawn", "Parking for 25 cars", "Power backup", "Music system", "AC rooms",
                            "Bonfire", "Kitchen")),
            new Farm("sohna-hills", "Sohna Hills Retreat", "Sohna Road", 40, 3, true, 12000, 16000, 18000, 24000,
                    "Anita Sharma", 5,
                    "A quiet retreat facing the Aravali hills. Pool, sit-out deck and three cosy rooms, made for "
                            + "family weekends and small get-togethers.",
                    List.of("Pool", "Lawn", "Parking", "Wi-Fi", "AC rooms", "Barbecue", "Kitchen")),
            new Farm("lotus-lawns", "Lotus Lawns", "Chhattarpur", 300, 2, false, 45000, 80000, null, null,
                    "Vikram Singh", 4,
                    "One of the biggest lawns in South Delhi, with a covered stage, a bridal room and parking for "
                            + "80 cars. Built for weddings, sangeet and corporate events.",
                    List.of("Lawn", "Stage", "Parking for 80 cars", "Power backup", "Bridal room", "Catering kitchen")),
            new Farm("mango-orchard", "The Mango Orchard", "Bijwasan", 60, 5, true, 20000, 30000, 30000, 42000,
                    "Harpreet Kaur", 5,
                    "Five acres of mango trees around a sunny farmhouse near the airport. Pool, swings and a "
                            + "barbecue corner. Great for kitty parties and family reunions.",
                    List.of("Pool", "Lawn", "Orchard", "Parking", "Power backup", "Barbecue", "AC rooms", "Wi-Fi")),
            new Farm("aravali-stone", "Aravali Stone House", "Gwal Pahari", 25, 3, true, 14000, null, 22000, 28000,
                    "Meera Joshi", 5,
                    "A stone cottage on the Gurugram–Faridabad road, with a small infinity pool and views of the "
                            + "ridge. Best for couples' weekends and small groups.",
                    List.of("Pool", "Garden", "Parking", "Wi-Fi", "AC rooms", "Bonfire", "Kitchen")),
            new Farm("riverside", "Riverside Farm Stay", "Noida Sector 135", 50, 4, true, 16000, 22000, 24000, 30000,
                    "Sanjay Gupta", 5,
                    "A bright farmhouse near the Yamuna, 10 minutes from the expressway. Pool, cricket pitch on the "
                            + "lawn and four rooms.",
                    List.of("Pool", "Lawn", "Parking", "Power backup", "Music system", "AC rooms", "Wi-Fi")),
            new Farm("sunflower-fields", "Sunflower Fields", "Greater Noida", 120, 3, true, 25000, 40000, null, null,
                    "Pooja Verma", 5,
                    "Day-use farm with a large pool and lawns edged with sunflowers. Ideal for school groups, "
                            + "office outings and Holi parties.",
                    List.of("Pool", "Lawn", "Parking for 40 cars", "Power backup", "Music system", "Kitchen")),
            new Farm("banyan-tree", "Banyan Tree Farmhouse", "Rajokri", 100, 6, true, 35000, 50000, 50000, 70000,
                    "Arjun Malhotra", 5,
                    "A luxury farmhouse around a 100-year-old banyan tree. Six suites, a heated pool and a "
                            + "landscaped lawn for up to 100 guests.",
                    List.of("Heated pool", "Lawn", "Valet parking", "Power backup", "DJ console", "AC rooms", "Wi-Fi",
                            "Bonfire")),
            new Farm("surajkund-villa", "Surajkund Garden Villa", "Surajkund", 45, 3, true, 13000, 18000, 19000, 25000,
                    "Neha Bansal", 5,
                    "A pink-walled villa near Surajkund with rose gardens, a pool and a sit-out terrace. Lovely for "
                            + "baby showers and anniversaries.",
                    List.of("Pool", "Garden", "Parking", "Power backup", "AC rooms", "Kitchen")),
            new Farm("manesar-ranch", "Manesar Ranch", "Manesar", 150, 8, true, 30000, 45000, 45000, 60000,
                    "Karan Yadav", 5,
                    "A ranch-style farmhouse with eight rooms, a big pool, horse rides and space for 150 guests. "
                            + "Popular for corporate offsites.",
                    List.of("Pool", "Lawn", "Horse rides", "Parking for 50 cars", "Power backup", "AC rooms",
                            "Wi-Fi", "Conference room")),
            new Farm("little-pond", "Little Pond Cottage", "Sultanpur", 15, 2, false, 7000, null, 9000, 12000,
                    "Ritu Chauhan", 4,
                    "A small cottage by a lily pond near Sultanpur bird sanctuary. No pool, no loud music: just "
                            + "birdsong, a fireplace and two rooms.",
                    List.of("Garden", "Parking", "Fireplace", "Wi-Fi", "Kitchen")),
            new Farm("damdama-lake", "Damdama Lake Farm", "Damdama", 70, 4, true, 22000, 30000, 32000, 40000,
                    "Amit Rathi", 5,
                    "Lake-view farmhouse near Damdama with a pool, kayaking nearby and four rooms. Great for "
                            + "weekend stays with friends.",
                    List.of("Pool", "Lawn", "Lake view", "Parking", "Power backup", "AC rooms", "Barbecue")));

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!props.demo().seed() || properties.anyDemo()) {
            return;
        }
        LocalDate today = LocalDate.now(LeadService.INDIA);
        List<Property> farms = new ArrayList<>();
        for (int i = 0; i < FARMS.size(); i++) {
            farms.add(insertFarm(FARMS.get(i), i, today));
        }

        Guest priya = guest("919000000001", "Priya Mehta");
        Guest rahul = guest("919000000002", "Rahul Arora");
        Guest aisha = guest("919000000003", "Aisha Khan");
        Guest dev = guest("919000000004", "Dev Planners");

        // Enquiries (contacts) spread over the last weeks.
        lead(farms.get(0), priya, "Priya", today.plusDays(20), SlotType.NIGHT, 2, 30, Channel.WHATSAPP,
                LeadStatus.NEW, 3);
        lead(farms.get(3), priya, "Priya", today.plusDays(20), SlotType.NIGHT, 2, 30, Channel.CALL,
                LeadStatus.NOT_BOOKED, 3);
        lead(farms.get(1), rahul, "Rahul", today.plusDays(9), SlotType.DAY_USE, 1, 25, Channel.WHATSAPP,
                LeadStatus.NEW, 1);
        lead(farms.get(0), aisha, "Aisha", today.plusDays(33), SlotType.EVENT, 1, 70, Channel.WHATSAPP,
                LeadStatus.BOOKED, 6);
        lead(farms.get(7), dev, "Dev", today.plusDays(40), SlotType.EVENT, 1, 90, Channel.CALL, LeadStatus.NEW, 2);
        lead(farms.get(9), dev, "Dev", today.plusDays(52), SlotType.NIGHT, 1, 120, Channel.WHATSAPP,
                LeadStatus.NEW, 0);
        lead(farms.get(2), rahul, "Rahul", today.plusDays(60), SlotType.EVENT, 1, 250, Channel.WHATSAPP,
                LeadStatus.NEW, 0);
        lead(farms.get(5), aisha, "Aisha", today.plusDays(15), SlotType.DAY_USE, 1, 40, Channel.WHATSAPP,
                LeadStatus.NEW, 4);
        // A booked enquiry blocks the dates, as the host would do from their page.
        availability.insert(farms.get(0).id(), today.plusDays(33), today.plusDays(34),
                com.weekend.app.availability.AvailabilityBlock.BlockSource.DIRECT_CONFIRMED, null,
                "Booked via enquiry");
        availability.insert(farms.get(1).id(), today.plusDays(25), today.plusDays(27),
                com.weekend.app.availability.AvailabilityBlock.BlockSource.HOST_BLOCKED, null, "Family function");

        // Protected bookings in each state.
        booking(farms.get(0), priya, Slot.NIGHT, today.plusDays(12), 2, 30, List.of("DJ with sound", "Veg buffet"),
                "CONFIRMED", null);
        booking(farms.get(2), rahul, Slot.DAY_USE, today.plusDays(45), 1, 200, List.of("Veg buffet", "Decoration"),
                "CONFIRMED", null);
        booking(farms.get(1), aisha, Slot.NIGHT, today.minusDays(10), 1, 20, List.of(), "CONFIRMED", null);
        booking(farms.get(3), rahul, Slot.DAY_USE, today.minusDays(24), 1, 45, List.of("Bonfire and barbecue"),
                "PAID_OUT", null);
        booking(farms.get(5), priya, Slot.DAY_USE, today.plusDays(30), 1, 35, List.of(), "CANCELLED", "GUEST");

        // Purchases that make up the revenue page.
        paid(Purpose.CONTACT_PACK, props.pricing().contactPackPrice(), priya.id(), null, null);
        guests.addCredits(priya.id(), props.pricing().contactPackSize() - 3);
        paid(Purpose.PLANNER_PASS, props.pricing().plannerPassPrice(), dev.id(), null, null);
        guests.setUnlimitedUntil(dev.id(), OffsetDateTime.now().plusDays(18));
        for (Property p : farms) {
            if (p.plan() == Plan.MONTHLY || p.plan() == Plan.YEARLY) {
                int price = p.plan() == Plan.YEARLY ? props.pricing().planYearly() : props.pricing().planMonthly();
                paid(Purpose.SUBSCRIPTION, price, null, p.id(), p.plan().name());
            }
        }
        for (int i : new int[]{3, 7}) {
            paid(Purpose.BOOST, props.pricing().boostPerWeek() * 2, null, farms.get(i).id(), "2");
        }

        jdbc.sql("""
                INSERT INTO host_applications (id, name, phone, farmhouse_name, area, max_guests, message)
                VALUES (:id1, 'Sunil Bhatia', '919000000201', 'Bhatia Farms', 'Chhattarpur', 60,
                        'Pool and lawn, available on weekends.'),
                       (:id2, 'Kavita Rao', '919000000202', 'Rao Green Acres', 'Sohna Road', 100, NULL)
                """)
                .param("id1", UUID.randomUUID()).param("id2", UUID.randomUUID()).update();

        log.info("Added {} sample farmhouses and demo activity (DEMO_DATA=true)", farms.size());
    }

    private Property insertFarm(Farm f, int index, LocalDate today) {
        // Sample listings use paid plans, so they never take one of the 50 free founding places.
        Plan plan = index % 3 == 2 ? Plan.MONTHLY : Plan.YEARLY;
        LocalDate until = plan == Plan.YEARLY ? today.plusMonths(10) : today.plusDays(20);
        List<String> photos = IntStream.rangeClosed(1, f.photos()).mapToObj(n -> "/demo/" + f.key() + "-" + n + ".svg")
                .toList();
        String slug = Tokens.slugify(f.name() + " " + f.area());
        if (properties.slugExists(slug)) {
            slug = slug + "-sample";
        }
        Property p = new Property(UUID.randomUUID(), slug, f.name(), f.area(),
                "Sample address, " + f.area() + ", Delhi NCR", null, null, f.description(),
                "Music off by 10 PM outdoors.\nNo outside DJ without the host's permission.\n"
                        + "Pool closes at 8 PM.\nGuests are responsible for any damage.",
                f.guests(), f.rooms(), f.pool(), f.amenities(), photos, f.dayMin(), f.dayMax(), f.nightMin(),
                f.nightMax(), null, null, index % 4 != 1, f.guests() >= 100 ? 10000 : null, f.host(), String.format("9190000001%02d", index + 1), Tokens.hostToken(),
                PropertyStatus.LIVE, null, null, null, plan, until, null, true);
        properties.insert(p);
        properties.updateStatus(p.id(), PropertyStatus.LIVE);
        if (index == 3 || index == 7) {
            properties.updateBoost(p.id(), OffsetDateTime.now().plusDays(12));
        }

        addons.insert(p.id(), "DJ with sound", "4 hours, DJ, speakers and lights", f.guests() > 100 ? 15000 : 8000,
                Unit.FLAT);
        addons.insert(p.id(), "Veg buffet", "Starters, 2 mains, dal, rice, breads and dessert", 650, Unit.PER_GUEST);
        addons.insert(p.id(), "Decoration", "Balloon or floral theme of your choice", 6000, Unit.FLAT);
        if (index % 2 == 0) {
            addons.insert(p.id(), "Bonfire and barbecue", "Wood, grill and a helper for the evening", 2500,
                    Unit.FLAT);
        } else {
            addons.insert(p.id(), "Photographer", "3 hours with 100 edited photos", 9000, Unit.FLAT);
        }
        return properties.findById(p.id()).orElseThrow();
    }

    private Guest guest(String phone, String name) {
        Guest g = guests.findOrCreate(phone);
        guests.updateName(g.id(), name);
        return guests.findById(g.id()).orElseThrow();
    }

    private void lead(Property p, Guest g, String name, LocalDate date, SlotType slot, int nights, int people,
                      Channel channel, LeadStatus status, int daysAgo) {
        Lead l = new Lead(UUID.randomUUID(), p.id(), Tokens.leadReference(), name, date, nights, people, slot,
                channel, status, null);
        leads.insert(l, g.id(), "FREE");
        jdbc.sql("UPDATE leads SET created_at = now() - make_interval(days => :d, hours => :h) WHERE id = :id")
                .param("d", daysAgo).param("h", 2 + daysAgo % 5).param("id", l.id()).update();
    }

    private void booking(Property p, Guest g, Slot slot, LocalDate start, int nights, int people,
                         List<String> addonNames, String state, String cancelledBy) {
        int unit = slot == Slot.NIGHT ? p.nightPriceMin() : p.dayUsePriceMin();
        int units = slot == Slot.NIGHT ? nights : 1;
        int rent = unit * units;
        List<Line> lines = new ArrayList<>();
        for (Addon a : addons.forProperty(p.id(), true)) {
            if (addonNames.contains(a.name())) {
                int qty = a.unit() == Unit.PER_GUEST ? people : 1;
                lines.add(new Line(a.id(), a.name(), a.unit().name(), a.price(), qty, a.price() * qty));
            }
        }
        int addonsTotal = lines.stream().mapToInt(Line::amount).sum();
        var pr = props.pricing();
        int fee = Math.max(pr.protectionFeeMin(), Math.round(rent * pr.protectionFeePercent() / 100f));
        int feeGst = Math.round(fee * pr.gstPercent() / 100f);
        int commission = Math.round(addonsTotal * pr.addonCommissionPercent() / 100f);
        int total = rent + addonsTotal + fee + feeGst;
        Booking b = new Booking(UUID.randomUUID(), Tokens.bookingReference(), p.id(), g.id(), g.name(), g.phone(),
                slot, start, units, people, rent, addonsTotal, fee, feeGst, total, commission,
                Booking.Status.PENDING_PAYMENT, null, null, 0, 0, "NONE", null, null, null, null);
        bookings.insert(b, lines);
        Payment pay = record(Purpose.BOOKING, total, feeGst, null, g.id(), p.id(), b.id());
        bookings.confirm(b.id(), rent + addonsTotal - commission);
        if ("CANCELLED".equals(state)) {
            int refund = rent + addonsTotal;
            bookings.cancel(b.id(), cancelledBy, "Plans changed", refund, 0, 0);
            payments.refund(pay.id(), refund);
        } else {
            availability.insertForBooking(p.id(), start, b.endDate(), b.id(), "Protected booking " + b.reference());
            if ("PAID_OUT".equals(state)) {
                bookings.markPayoutPaid(b.id());
            }
        }
    }

    private Payment paid(Purpose purpose, int amount, UUID guestId, UUID propertyId, String detail) {
        int gst = amount - Math.round(amount * 100f / (100 + props.pricing().gstPercent()));
        return record(purpose, amount, gst, detail, guestId, propertyId, null);
    }

    private Payment record(Purpose purpose, int amount, int gst, String detail, UUID guestId, UUID propertyId,
                           UUID bookingId) {
        Payment p = payments.create(purpose, amount, gst, guestId, propertyId, bookingId, detail, "DEMO");
        payments.markPaid(p.id());
        return p;
    }
}
