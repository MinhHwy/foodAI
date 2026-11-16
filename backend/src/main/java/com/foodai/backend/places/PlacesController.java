package com.foodai.backend.places;

import com.foodai.backend.auth.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/places")
public class PlacesController {
    private final PlacesService service;
    public PlacesController(PlacesService service) { this.service = service; }

    public record Search(@NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
                         @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude,
                         @NotNull @Min(100) @Max(5000) Integer radiusMeters,
                         @NotNull @Pattern(regexp="grocery|restaurant") String mode,
                         @NotNull @Size(max=32) String category,
                         @NotNull @AssertTrue Boolean consent) {
        @Override public String toString() { return "PlacesSearch[private fields redacted]"; }
    }
    public record Place(String id, String name, String address, double latitude, double longitude,
                        List<String> categories, long distanceMeters) {
        @Override public String toString() { return "Place[private fields redacted]"; }
    }
    public record Result(List<Place> places, String provider, String distanceType, int limit) {
        @Override public String toString() { return "PlacesResult[private fields redacted]"; }
    }

    @PostMapping("/nearby")
    public ResponseEntity<Result> nearby(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody Search search) {
        if (user == null || user.userId() == null) throw new PlacesFailure(401,"UNAUTHORIZED","Hãy đăng nhập để tìm địa điểm.");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.search(user.userId(), search));
    }
}
