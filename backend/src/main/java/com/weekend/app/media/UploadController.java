package com.weekend.app.media;

import com.weekend.app.common.ApiException;
import com.weekend.app.media.PhotoUploads.Signature;
import com.weekend.app.property.Property;
import com.weekend.app.property.PropertyRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class UploadController {

    private final PhotoUploads uploads;
    private final PropertyRepository properties;

    public UploadController(PhotoUploads uploads, PropertyRepository properties) {
        this.uploads = uploads;
        this.properties = properties;
    }

    public record Photos(@NotNull @Size(max = PhotoUploads.MAX_PHOTOS) List<@NotNull @Size(max = 1000) String> photoUrls) {
    }

    /** The team uploads into a folder per farmhouse (or "new" before it is saved). */
    @PostMapping("/api/admin/uploads/sign")
    public Signature signForTeam(@RequestBody(required = false) java.util.Map<String, String> body) {
        String id = body == null ? null : body.get("propertyId");
        return uploads.sign(id == null || !id.matches("[0-9a-f-]{36}") ? "new" : id);
    }

    @PostMapping("/api/host/{token}/uploads/sign")
    public Signature signForHost(@PathVariable String token) {
        return uploads.sign(host(token).id().toString());
    }

    /** The host reorders, removes or adds photos. The first one is the cover. */
    @PutMapping("/api/host/{token}/photos")
    public List<String> savePhotos(@PathVariable String token, @Valid @RequestBody Photos body) {
        Property p = host(token);
        List<String> urls = body.photoUrls().stream().map(String::trim).distinct().toList();
        // Photos already on the listing (added by our team) may stay; new ones must be uploaded.
        List<String> added = urls.stream().filter(u -> !p.photoUrls().contains(u)).toList();
        uploads.requireOwnPhotos(added);
        if (urls.isEmpty()) {
            throw ApiException.badRequest("Keep at least one photo");
        }
        properties.updatePhotos(p.id(), urls);
        return urls;
    }

    private Property host(String token) {
        return properties.findByHostToken(token).orElseThrow(() -> ApiException.notFound("Host page"));
    }
}
