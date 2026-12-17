package com.foodai.backend.places;

import java.time.*;
import java.util.HashMap;
import java.util.Map;

/** Bounded, per-process budget only. Stores counts/IDs, never coordinates or POIs. */
final class PlacesBudget {
    private final Clock clock;
    private final int dailyLimit;
    private LocalDate day;
    private long second = -1, minute = -1;
    private int dailyCount, secondCount;
    private final Map<Long,Integer> users = new HashMap<>();
    PlacesBudget(Clock clock, int dailyLimit) { this.clock=clock; this.dailyLimit=Math.clamp(dailyLimit,1,3000); }
    synchronized void acquire(Long user) {
        Instant now=clock.instant(); LocalDate today=now.atOffset(ZoneOffset.UTC).toLocalDate();
        if (!today.equals(day)) { day=today; dailyCount=0; }
        if (now.getEpochSecond()!=second) { second=now.getEpochSecond(); secondCount=0; }
        if (now.getEpochSecond()/60!=minute) { minute=now.getEpochSecond()/60; users.clear(); }
        if (dailyCount>=dailyLimit || secondCount>=4 || users.getOrDefault(user,0)>=10 ||
                (!users.containsKey(user) && users.size()>=1000))
            throw new PlacesFailure(429,"PLACES_BUDGET_LIMIT","Đã đạt giới hạn tìm địa điểm. Vui lòng thử lại sau.");
        dailyCount++; secondCount++; users.merge(user,1,Integer::sum);
    }
}
