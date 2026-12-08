package com.weekend.app.staff;

import com.weekend.app.common.ApiException;
import com.weekend.app.common.Phones;
import com.weekend.app.config.AppProperties;
import com.weekend.app.staff.Staff.Role;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Who is on the team. The first owner(s) come from OWNER_PHONES so there is always a way in; everyone else is
 * added by an owner on the Team tab.
 */
@Service
public class StaffService {

    private final StaffRepository repo;
    private final Set<String> ownerPhones;

    public StaffService(StaffRepository repo, AppProperties props) {
        this.repo = repo;
        this.ownerPhones = props.ownerPhones() == null ? Set.of() : Arrays.stream(props.ownerPhones().split(","))
                .map(Phones::normalizeIndianMobile).flatMap(Optional::stream).collect(Collectors.toSet());
    }

    /** The active team member with this (normalised) number, if any. */
    public Optional<Staff> active(String phone) {
        if (phone == null) {
            return Optional.empty();
        }
        Optional<Staff> row = repo.find(phone);
        if (ownerPhones.contains(phone)) {
            return Optional.of(new Staff(phone, row.map(Staff::name).orElse("Owner"), Role.OWNER, true,
                    row.map(Staff::createdAt).orElse(null), null));
        }
        return row.filter(Staff::active);
    }

    public boolean isStaff(String phone) {
        return active(phone).isPresent();
    }

    public List<Staff> all() {
        return repo.all();
    }

    public Staff save(String rawPhone, String name, Role role, boolean active, Staff by) {
        String phone = Phones.normalizeIndianMobile(rawPhone)
                .orElseThrow(() -> ApiException.badRequest("Enter a valid 10-digit Indian mobile number"));
        if (phone.equals(by.phone()) && (!active || role != Role.OWNER)) {
            throw ApiException.badRequest("You can't remove your own owner access");
        }
        if (ownerPhones.contains(phone) && (!active || role != Role.OWNER)) {
            throw ApiException.badRequest("This number is an owner set in the server settings (OWNER_PHONES)");
        }
        repo.save(phone, name.trim(), role, active, by.phone());
        return repo.find(phone).orElseThrow();
    }
}
