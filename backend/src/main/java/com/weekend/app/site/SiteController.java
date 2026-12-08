package com.weekend.app.site;

import com.weekend.app.common.ApiException;
import com.weekend.app.common.Phones;
import com.weekend.app.config.AppProperties;
import com.weekend.app.lead.LeadRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Public settings the website needs (brand, prices, demo mode) and the "list your farmhouse" form. */
@RestController
public class SiteController {

    private final AppProperties props;
    private final JdbcClient jdbc;
    private final LeadRateLimiter limiter;
    private final com.weekend.app.config.Integrations integrations;

    public SiteController(AppProperties props, JdbcClient jdbc, LeadRateLimiter limiter,
                          com.weekend.app.config.Integrations integrations) {
        this.props = props;
        this.jdbc = jdbc;
        this.limiter = limiter;
        this.integrations = integrations;
    }

    /** Public keys and business details only. Never put a secret here. */
    public record PublicServices(String turnstileSiteKey, String razorpayKeyId, boolean photoUpload,
                                 String gaMeasurementId, String sentryDsn, String environment) {
    }

    public record Business(String companyName, String companyAddress, String supportPhone, String supportEmail,
                           String grievanceOfficer, String gstin, String siteUrl) {
    }

    public record SiteConfig(String brandName, AppProperties.Pricing pricing, AppProperties.Demo demo,
                             PublicServices services, Business business) {
    }

    public record HostApplicationForm(@NotBlank @Size(max = 120) String name, @NotBlank String phone,
                                      @NotBlank @Size(max = 150) String farmhouseName,
                                      @NotBlank @Size(max = 80) String area, @Min(1) @Max(5000) Integer maxGuests,
                                      @Size(max = 1000) String message) {
    }

    @GetMapping("/api/config")
    public SiteConfig config() {
        var i = integrations;
        var services = new PublicServices(
                i.turnstile().enabled() ? i.turnstile().siteKey() : null,
                i.razorpay().enabled() && !props.demo().payments() ? i.razorpay().keyId() : null,
                i.cloudinary().enabled(),
                blankToNull(i.analytics().gaMeasurementId()),
                blankToNull(i.sentry().dsn()),
                i.sentry().environment());
        var s = i.site();
        var business = new Business(blankToNull(s.companyName()), blankToNull(s.companyAddress()),
                blankToNull(s.supportPhone()), blankToNull(s.supportEmail()), blankToNull(s.grievanceOfficer()),
                blankToNull(s.gstin()), s.url());
        return new SiteConfig(props.brandName(), props.pricing(), props.demo(), services, business);
    }

    @PostMapping("/api/host-applications")
    @ResponseStatus(HttpStatus.CREATED)
    public void apply(@Valid @RequestBody HostApplicationForm form, HttpServletRequest http) {
        String phone = Phones.normalizeIndianMobile(form.phone())
                .orElseThrow(() -> ApiException.badRequest("Enter a valid 10-digit Indian mobile number"));
        if (!limiter.tryAcquire("apply:" + http.getRemoteAddr())) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many requests. Please try again later.");
        }
        jdbc.sql("""
                INSERT INTO host_applications (id, name, phone, farmhouse_name, area, max_guests, message)
                VALUES (:id, :name, :phone, :farm, :area, :guests, :message)
                """)
                .param("id", UUID.randomUUID()).param("name", form.name().trim()).param("phone", phone)
                .param("farm", form.farmhouseName().trim()).param("area", form.area().trim())
                .param("guests", form.maxGuests()).param("message", form.message())
                .update();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
