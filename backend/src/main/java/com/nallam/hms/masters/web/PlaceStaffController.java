package com.nallam.hms.masters.web;

import com.nallam.hms.masters.application.PlaceStaff;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Settings → Stock Places → staff of each place (D-046). */
@RestController
@RequestMapping("/api/v1/masters/stock-locations")
class PlaceStaffController {

  record AddRequest(long userId) {}

  private final PlaceStaff staff;

  PlaceStaffController(PlaceStaff staff) {
    this.staff = staff;
  }

  @GetMapping("/staff-candidates")
  @PreAuthorize("hasAuthority('settings.manage')")
  List<PlaceStaff.Person> candidates() {
    return staff.candidates();
  }

  @GetMapping("/{id}/staff")
  @PreAuthorize("hasAuthority('settings.manage')")
  List<PlaceStaff.Person> members(@PathVariable long id) {
    return staff.members(id);
  }

  @PostMapping("/{id}/staff")
  @PreAuthorize("hasAuthority('settings.manage')")
  List<PlaceStaff.Person> add(@PathVariable long id, @RequestBody AddRequest body) {
    return staff.add(id, body.userId());
  }

  @DeleteMapping("/{id}/staff/{userId}")
  @PreAuthorize("hasAuthority('settings.manage')")
  List<PlaceStaff.Person> remove(@PathVariable long id, @PathVariable long userId) {
    return staff.remove(id, userId);
  }
}
