package com.weekend.app.media;

import com.weekend.app.common.ApiException;
import com.weekend.app.media.PhotoUploads.Signature;
import com.weekend.app.property.Property;
import com.weekend.app.property.PropertyRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class UploadController {

    private final PhotoUploads uploads;
    private final PropertyRepository properties;
    private final com.weekend.app.host.HostAccess hostAccess;

    public UploadController(PhotoUploads uploads, PropertyRepository properties,
                            com.weekend.app.host.HostAccess hostAccess) {
        this.hostAccess = hostAccess;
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

    @PostMapping("/api/host/{propertyId}/uploads/sign")
    public Signature signForHost(@PathVariable UUID propertyId) {
        return uploads.sign(host(propertyId).id().toString());
    }

    /** The host reorders, removes or adds photos. The first one is the cover. */
    @PutMapping("/api/host/{propertyId}/photos")
    public List<String> savePhotos(@PathVariable UUID propertyId, @Valid @RequestBody Photos body) {
        Property p = host(propertyId);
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

    private Property host(UUID propertyId) {
        return hostAccess.property(propertyId);
    }
}
