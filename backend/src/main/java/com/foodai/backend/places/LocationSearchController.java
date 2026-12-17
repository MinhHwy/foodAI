package com.foodai.backend.places;

import com.foodai.backend.auth.CurrentUser;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authoritative REST controller for Unified Location Search across Discovery, Nearby,
 * Personalized Eat Out, and Cook-at-Home Grocery Shopping.
 */
@RestController
@RequestMapping("/api/v1/locations")
public class LocationSearchController {

    private final UnifiedLocationService locationService;

    public LocationSearchController(UnifiedLocationService locationService) {
        this.locationService = locationService;
    }

    @PostMapping("/search")
    public ResponseEntity<UnifiedLocationService.SearchResponse> search(
            @AuthenticationPrincipal CurrentUser user,
            @RequestBody(required = false) UnifiedLocationService.SearchRequest request) {
        if (user == null || user.userId() == null) {
            throw new PlacesFailure(401, "UNAUTHORIZED", "Vui lòng đăng nhập để tìm kiếm địa điểm.");
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(locationService.search(user.userId(), request));
    }

    @GetMapping("/providers")
    public ResponseEntity<UnifiedLocationService.ProviderStatus> providers(
            @AuthenticationPrincipal CurrentUser user) {
        if (user == null || user.userId() == null) {
            throw new PlacesFailure(401, "UNAUTHORIZED", "Vui lòng đăng nhập để kiểm tra trạng thái dịch vụ địa điểm.");
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(locationService.providerStatus());
    }
}
