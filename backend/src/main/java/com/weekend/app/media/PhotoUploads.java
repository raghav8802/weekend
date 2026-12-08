package com.weekend.app.media;

import com.weekend.app.common.ApiException;
import com.weekend.app.config.Integrations;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Photo uploads go straight from the browser to Cloudinary (our server never handles the file). We sign each
 * upload so only our pages can upload, only images, and only into our folder.
 */
@Service
public class PhotoUploads {

    public static final String ALLOWED_FORMATS = "jpg,jpeg,png,webp,heic";
    public static final int MAX_PHOTOS = 30;

    private final Integrations.Cloudinary config;

    public PhotoUploads(Integrations integrations) {
        this.config = integrations.cloudinary();
    }

    /** Everything the browser sends to Cloudinary with the file. The secret itself never leaves the server. */
    public record Signature(String uploadUrl, String apiKey, long timestamp, String folder, String allowedFormats,
                            String signature) {
    }

    public Signature sign(String subfolder) {
        if (!config.enabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Photo upload isn't set up yet. Paste photo links instead.");
        }
        long timestamp = System.currentTimeMillis() / 1000;
        String folder = (config.folder() == null || config.folder().isBlank() ? "weekend" : config.folder())
                + "/" + subfolder;
        // Parameters in alphabetical order, joined with &, then the secret: Cloudinary's signing rule.
        String toSign = "allowed_formats=" + ALLOWED_FORMATS + "&folder=" + folder + "&timestamp=" + timestamp;
        return new Signature("https://api.cloudinary.com/v1_1/" + config.cloudName() + "/image/upload",
                config.apiKey(), timestamp, folder, ALLOWED_FORMATS, sha1(toSign + config.apiSecret()));
    }

    /** Hosts may only use photos uploaded to our own Cloudinary account. */
    public void requireOwnPhotos(List<String> urls) {
        if (urls.size() > MAX_PHOTOS) {
            throw ApiException.badRequest("Use at most " + MAX_PHOTOS + " photos");
        }
        String prefix = "https://res.cloudinary.com/" + config.cloudName() + "/image/upload/";
        for (String u : urls) {
            if (!config.enabled() || u == null || !u.startsWith(prefix)) {
                throw ApiException.badRequest("Upload photos with the Add photos button");
            }
        }
    }

    static String sha1(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
