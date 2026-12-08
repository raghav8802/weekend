package com.weekend.app.host;

import com.weekend.app.auth.AuthService;
import com.weekend.app.auth.Guest;
import com.weekend.app.common.ApiException;
import com.weekend.app.property.Property;
import com.weekend.app.property.PropertyRepository;
import com.weekend.app.staff.Staff.Role;
import com.weekend.app.staff.StaffService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Who may open a farmhouse's host page: the person logged in with the farmhouse's host number, or an owner or
 * manager on the team (to help a host over the phone). Anyone else gets "not found", so ids can't be probed.
 */
@Component
public class HostAccess {

    private final AuthService auth;
    private final PropertyRepository properties;
    private final StaffService staff;

    public HostAccess(AuthService auth, PropertyRepository properties, StaffService staff) {
        this.auth = auth;
        this.properties = properties;
        this.staff = staff;
    }

    /** The farmhouse, if the current request's login may manage it. */
    public Property property(UUID id) {
        HttpServletRequest request = ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes())
                .getRequest();
        Guest guest = auth.require(request);
        Property p = properties.findById(id).orElseThrow(() -> ApiException.notFound("Host page"));
        if (!mayManage(guest, p)) {
            throw ApiException.notFound("Host page");
        }
        return p;
    }

    public boolean isHost(Guest guest, Property p) {
        return guest.phone().equals(p.hostPhone());
    }

    private boolean mayManage(Guest guest, Property p) {
        return isHost(guest, p) || staff.active(guest.phone())
                .filter(s -> s.role() == Role.OWNER || s.role() == Role.MANAGER).isPresent();
    }
}
