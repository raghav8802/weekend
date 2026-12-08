package com.weekend.app.staff;

import com.weekend.app.staff.Staff.Role;
import com.weekend.app.staff.StaffRepository.AuditEntry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The team list and the audit log (owners only, see SecurityConfig), and "who am I" for every team member. */
@RestController
public class StaffController {

    private final StaffService service;
    private final StaffRepository repo;

    public StaffController(StaffService service, StaffRepository repo) {
        this.service = service;
        this.repo = repo;
    }

    public record Me(String phone, String name, Role role) {
    }

    public record StaffForm(@NotBlank String phone, @NotBlank @Size(max = 100) String name, @NotNull Role role,
                            Boolean active) {
    }

    @GetMapping("/api/admin/me")
    public Me me(HttpServletRequest http) {
        Staff s = current(http);
        return new Me(s.phone(), s.name(), s.role());
    }

    @GetMapping("/api/admin/staff")
    public List<Staff> list() {
        return service.all();
    }

    @PostMapping("/api/admin/staff")
    public Staff save(@Valid @RequestBody StaffForm form, HttpServletRequest http) {
        return service.save(form.phone(), form.name(), form.role(), form.active() == null || form.active(),
                current(http));
    }

    @GetMapping("/api/admin/audit")
    public List<AuditEntry> audit(@RequestParam(required = false) String q,
                                  @RequestParam(required = false) Long before) {
        return repo.auditLog(q, before, 100);
    }

    static Staff current(HttpServletRequest http) {
        return (Staff) http.getAttribute(StaffAuthFilter.ATTRIBUTE);
    }
}
