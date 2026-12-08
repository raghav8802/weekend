package com.weekend.app.site;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.weekend.app.config.AppProperties;
import com.weekend.app.config.Integrations;
import com.weekend.app.lead.LeadService;
import com.weekend.app.property.Property;
import com.weekend.app.property.PropertyRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves the React app's index.html for every page address, with the right title, description and link-preview
 * tags (WhatsApp, Facebook, Google) already in the HTML, because those crawlers don't run JavaScript.
 * Also the sitemap and robots.txt.
 */
@RestController
public class SeoController {

    private static final String FALLBACK_HTML = "<!doctype html><html lang=\"en\"><head><meta charset=\"UTF-8\" />"
            + "<title>Weekend</title><meta name=\"description\" content=\"\" /></head>"
            + "<body><div id=\"root\"></div></body></html>";

    private final PropertyRepository properties;
    private final AppProperties props;
    private final Integrations integrations;
    private final ObjectMapper json;
    private final String template;

    public SeoController(PropertyRepository properties, AppProperties props, Integrations integrations,
                         ObjectMapper json) {
        this.properties = properties;
        this.props = props;
        this.integrations = integrations;
        this.json = json;
        this.template = loadTemplate();
    }

    record Meta(String title, String description, String path, String image, boolean index, String jsonLd) {
    }

    // ---------- Pages ----------

    @GetMapping({"/", "/how-it-works", "/list-your-farmhouse", "/help", "/terms", "/privacy", "/refund-policy",
            "/contact"})
    public ResponseEntity<String> page(HttpServletRequest request) {
        String path = request.getRequestURI();
        String brand = props.brandName();
        Meta meta = switch (path) {
            case "/how-it-works" -> new Meta("How booking works · " + brand,
                    "Book a verified farmhouse with a money-back guarantee, or contact the host directly. "
                            + "Cancellation policy and fees explained.", path, null, true, null);
            case "/list-your-farmhouse" -> new Meta("List your farmhouse · " + brand,
                    "Get guests for your farmhouse in Delhi NCR. Zero commission on rent; we verify and promote "
                            + "your listing.", path, null, true, null);
            case "/help" -> new Meta("Help and support · " + brand,
                    "Answers about bookings, payments, refunds and hosting, and how to reach our team.", path, null,
                    true, null);
            case "/terms" -> new Meta("Terms of use · " + brand, "The terms for using " + brand + ".", path, null,
                    true, null);
            case "/privacy" -> new Meta("Privacy policy · " + brand, "What we collect, why, and your rights.", path,
                    null, true, null);
            case "/refund-policy" -> new Meta("Cancellation and refund policy · " + brand,
                    "When you get your money back for a farmhouse booking.", path, null, true, null);
            case "/contact" -> new Meta("Contact us · " + brand, "Reach the " + brand + " team.", path, null, true,
                    null);
            default -> new Meta(brand + " · Farmhouses in Delhi NCR",
                    "Verified farmhouses in Delhi NCR for day-outs, parties and stays. Book safely with a guarantee "
                            + "or talk to the host directly. Zero commission on rent.", "/", null, true,
                    websiteJsonLd());
        };
        return html(HttpStatus.OK, meta);
    }

    /** Pages that are personal or for the team: never indexed. */
    @GetMapping({"/host", "/host/**", "/admin", "/admin/**", "/account", "/account/**", "/bookings/**",
            "/farmhouse/{slug}/book"})
    public ResponseEntity<String> privatePage(HttpServletRequest request) {
        return html(HttpStatus.OK, new Meta(props.brandName(), "", request.getRequestURI(), null, false, null));
    }

    @GetMapping("/farmhouse/{slug}")
    public ResponseEntity<String> farmhouse(@PathVariable String slug) {
        Optional<Property> found = properties.findBySlug(slug).filter(p -> p.isListed(today()));
        if (found.isEmpty()) {
            return html(HttpStatus.NOT_FOUND, new Meta("Farmhouse not found · " + props.brandName(), "",
                    "/farmhouse/" + slug, null, false, null));
        }
        Property p = found.get();
        String price = fromPrice(p).map(n -> " From ₹" + String.format(Locale.ENGLISH, "%,d", n) + ".").orElse("");
        String description = p.name() + " in " + p.area() + ": up to " + p.maxGuests() + " guests, "
                + p.bedrooms() + " bedrooms" + (p.hasPool() ? ", pool" : "") + "." + price + " "
                + firstSentence(p.description());
        return html(HttpStatus.OK, new Meta(p.name() + ", " + p.area() + " · " + props.brandName(),
                trim(description, 300), "/farmhouse/" + p.slug(),
                p.photoUrls().isEmpty() ? null : preview(p.photoUrls().get(0)), true, listingJsonLd(p)));
    }

    @GetMapping("/farmhouses-in/{areaSlug}")
    public ResponseEntity<String> area(@PathVariable String areaSlug) {
        Optional<String> area = properties.liveAreas(today()).stream().filter(a -> slug(a).equals(areaSlug))
                .findFirst();
        if (area.isEmpty()) {
            return html(HttpStatus.NOT_FOUND, new Meta("Area not found · " + props.brandName(), "",
                    "/farmhouses-in/" + areaSlug, null, false, null));
        }
        return html(HttpStatus.OK, new Meta("Farmhouses in " + area.get() + " · " + props.brandName(),
                "Verified farmhouses in " + area.get() + " for day-outs, birthdays, weddings and weekend stays. "
                        + "See prices, photos and free dates.", "/farmhouses-in/" + areaSlug, null, true, null));
    }

    // ---------- Sitemap and robots ----------

    @GetMapping(value = "/sitemap.xml", produces = "application/xml;charset=UTF-8")
    public ResponseEntity<String> sitemap() {
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");
        for (String path : List.of("/", "/how-it-works", "/list-your-farmhouse", "/help", "/refund-policy",
                "/terms", "/privacy", "/contact")) {
            url(xml, path, null);
        }
        for (String area : properties.liveAreas(today())) {
            url(xml, "/farmhouses-in/" + slug(area), null);
        }
        for (Property p : properties.findAll()) {
            if (p.isListed(today()) && !p.demo()) {
                url(xml, "/farmhouse/" + p.slug(), p.updatedAt() == null ? null : p.updatedAt().toLocalDate());
            }
        }
        xml.append("</urlset>\n");
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(java.time.Duration.ofHours(1)))
                .body(xml.toString());
    }

    @GetMapping(value = "/robots.txt", produces = "text/plain;charset=UTF-8")
    public String robots() {
        return """
                User-agent: *
                Disallow: /api/
                Disallow: /admin
                Disallow: /host
                Disallow: /account
                Disallow: /bookings/
                Allow: /

                Sitemap: %s/sitemap.xml
                """.formatted(siteUrl());
    }

    // ---------- Helpers ----------

    /** "Sohna Road" becomes "sohna-road". The website uses the same rule. */
    public static String slug(String area) {
        return area.toLowerCase(Locale.ENGLISH).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }

    private ResponseEntity<String> html(HttpStatus status, Meta m) {
        String url = siteUrl() + m.path();
        String image = m.image() != null ? m.image() : siteUrl() + "/icon-512.png";
        StringBuilder tags = new StringBuilder();
        tags.append("<link rel=\"canonical\" href=\"").append(esc(url)).append("\" />\n");
        if (!m.index()) {
            tags.append("<meta name=\"robots\" content=\"noindex, nofollow\" />\n");
        }
        tag(tags, "property", "og:site_name", props.brandName());
        tag(tags, "property", "og:type", m.jsonLd() != null && m.path().startsWith("/farmhouse/") ? "place" : "website");
        tag(tags, "property", "og:title", m.title());
        tag(tags, "property", "og:description", m.description());
        tag(tags, "property", "og:url", url);
        tag(tags, "property", "og:image", image);
        tag(tags, "property", "og:locale", "en_IN");
        tag(tags, "name", "twitter:card", m.image() != null ? "summary_large_image" : "summary");
        if (m.jsonLd() != null) {
            // "</" can't appear inside the JSON, so the script tag can't be closed early.
            tags.append("<script type=\"application/ld+json\">").append(m.jsonLd().replace("</", "<\\/"))
                    .append("</script>\n");
        }
        String page = template
                .replaceFirst("(?s)<title>.*?</title>", "<title>" + quote(esc(m.title())) + "</title>")
                .replaceFirst("<meta name=\"description\" content=\"[^\"]*\"\\s*/?>",
                        "<meta name=\"description\" content=\"" + quote(esc(m.description())) + "\" />")
                .replace("</head>", tags + "</head>");
        return ResponseEntity.status(status).contentType(new MediaType("text", "html", StandardCharsets.UTF_8))
                .cacheControl(CacheControl.noCache()).body(page);
    }

    private static String quote(String s) {
        return java.util.regex.Matcher.quoteReplacement(s);
    }

    private static void tag(StringBuilder b, String attr, String name, String content) {
        b.append("<meta ").append(attr).append("=\"").append(name).append("\" content=\"").append(esc(content))
                .append("\" />\n");
    }

    private String websiteJsonLd() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("@context", "https://schema.org");
        m.put("@type", "WebSite");
        m.put("name", props.brandName());
        m.put("url", siteUrl());
        return write(m);
    }

    private String listingJsonLd(Property p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("@context", "https://schema.org");
        m.put("@type", "LodgingBusiness");
        m.put("name", p.name());
        m.put("url", siteUrl() + "/farmhouse/" + p.slug());
        m.put("description", trim(p.description(), 500));
        List<String> images = new ArrayList<>(p.photoUrls().stream().limit(5).map(this::preview).toList());
        if (!images.isEmpty()) {
            m.put("image", images);
        }
        m.put("address", Map.of("@type", "PostalAddress", "addressLocality", p.area(), "addressRegion", "Delhi NCR",
                "addressCountry", "IN"));
        if (p.latitude() != null && p.longitude() != null) {
            m.put("geo", Map.of("@type", "GeoCoordinates", "latitude", p.latitude(), "longitude", p.longitude()));
        }
        fromPrice(p).ifPresent(n -> m.put("priceRange", "From ₹" + n));
        if (p.ratingCount() > 0 && p.rating() != null) {
            m.put("aggregateRating", Map.of("@type", "AggregateRating", "ratingValue", p.rating(),
                    "reviewCount", p.ratingCount(), "bestRating", 5));
        }
        if (!p.amenities().isEmpty()) {
            m.put("amenityFeature", p.amenities().stream()
                    .map(a -> Map.of("@type", "LocationFeatureSpecification", "name", a, "value", true)).toList());
        }
        return write(m);
    }

    private String write(Object o) {
        try {
            return json.writeValueAsString(o);
        } catch (IOException e) {
            return null;
        }
    }

    /** Link previews want a landscape image about 1200 px wide. */
    private String preview(String url) {
        String marker = "/image/upload/";
        int at = url.indexOf(marker);
        if (url.contains("res.cloudinary.com") && at > 0) {
            return url.substring(0, at + marker.length()) + "f_jpg,q_auto,c_fill,w_1200,h_630/"
                    + url.substring(at + marker.length());
        }
        return url;
    }

    private static Optional<Integer> fromPrice(Property p) {
        return Optional.ofNullable(p.dayUsePriceMin() != null ? p.dayUsePriceMin() : p.nightPriceMin());
    }

    private static String firstSentence(String s) {
        if (s == null) {
            return "";
        }
        int dot = s.indexOf(". ");
        return trim(dot > 0 ? s.substring(0, dot + 1) : s, 160);
    }

    private static String trim(String s, int max) {
        if (s == null) {
            return "";
        }
        String flat = s.replaceAll("\\s+", " ").trim();
        return flat.length() <= max ? flat : flat.substring(0, max - 1).trim() + "…";
    }

    private void url(StringBuilder xml, String path, LocalDate lastMod) {
        xml.append("  <url><loc>").append(esc(siteUrl() + path)).append("</loc>");
        if (lastMod != null) {
            xml.append("<lastmod>").append(lastMod).append("</lastmod>");
        }
        xml.append("</url>\n");
    }

    private String siteUrl() {
        String url = integrations.site().url();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static LocalDate today() {
        return LocalDate.now(LeadService.INDIA);
    }

    static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private static String loadTemplate() {
        var resource = new ClassPathResource("static/index.html");
        if (!resource.exists()) {
            return FALLBACK_HTML;
        }
        try (InputStream in = resource.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return FALLBACK_HTML;
        }
    }
}
