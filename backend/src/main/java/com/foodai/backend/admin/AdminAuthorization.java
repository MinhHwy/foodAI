package com.foodai.backend.admin;

import com.foodai.backend.auth.CurrentUser;

/** CurrentUser comes only from the existing DB-refreshed JWT filter, never a request body. */
public final class AdminAuthorization {
    private AdminAuthorization() {}
    public static void require(CurrentUser principal) {
        if (principal == null || principal.userId() == null)
            throw new AdminFailure(401, "UNAUTHORIZED");
        if (!"ADMIN".equals(principal.role()))
            throw new AdminFailure(403, "ADMIN_REQUIRED");
    }
}
