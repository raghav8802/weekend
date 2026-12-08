package com.weekend.app.review;

import com.weekend.app.auth.AuthService;
import com.weekend.app.common.ApiException;
import com.weekend.app.lead.LeadService;
import com.weekend.app.property.PropertyRepository;
import com.weekend.app.review.ReviewService.PublicReview;
import com.weekend.app.review.ReviewService.ReviewForm;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReviewController {

    private final ReviewService reviews;
    private final AuthService auth;
    private final PropertyRepository properties;

    public ReviewController(ReviewService reviews, AuthService auth, PropertyRepository properties) {
        this.reviews = reviews;
        this.auth = auth;
        this.properties = properties;
    }

    @GetMapping("/api/properties/{slug}/reviews")
    public List<PublicReview> list(@PathVariable String slug, @RequestParam(defaultValue = "0") int page) {
        var p = properties.findBySlug(slug).filter(x -> x.isListed(LocalDate.now(LeadService.INDIA)))
                .orElseThrow(() -> ApiException.notFound("Farmhouse"));
        return reviews.forListing(p.id(), 20, Math.max(0, Math.min(page, 50)) * 20);
    }

    @PostMapping("/api/bookings/{reference}/review")
    @ResponseStatus(HttpStatus.CREATED)
    public void write(@PathVariable String reference, @Valid @RequestBody ReviewForm form, HttpServletRequest http) {
        reviews.write(reference, auth.require(http), form);
    }
}
