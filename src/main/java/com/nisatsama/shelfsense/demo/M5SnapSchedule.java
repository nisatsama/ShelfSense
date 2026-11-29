package com.nisatsama.shelfsense.demo;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Loads the canonical state-specific Walmart M5 SNAP issuance day-of-month schedules
 * shared between synthetic store demand generation and Python ML inference parity tests.
 */
public final class M5SnapSchedule {

    private static final String RESOURCE_PATH = "/m5_snap_schedules.json";
    private static final Map<String, Set<Integer>> SCHEDULES_BY_STATE = loadSchedules();

    private M5SnapSchedule() {
    }

    public static boolean isSnapActive(String locationCode, LocalDate date) {
        if (locationCode == null || date == null) {
            return false;
        }
        String normalized = locationCode.trim().toUpperCase(Locale.ROOT);
        int underscore = normalized.indexOf('_');
        String statePrefix = underscore > 0 ? normalized.substring(0, underscore) : normalized;
        Set<Integer> allowedDays = SCHEDULES_BY_STATE.get(statePrefix);
        return allowedDays != null && allowedDays.contains(date.getDayOfMonth());
    }

    public static Set<Integer> daysForState(String stateCode) {
        if (stateCode == null) {
            return Set.of();
        }
        return SCHEDULES_BY_STATE.getOrDefault(stateCode.trim().toUpperCase(Locale.ROOT), Set.of());
    }

    public static Map<String, Set<Integer>> allSchedules() {
        return SCHEDULES_BY_STATE;
    }

    private static Map<String, Set<Integer>> loadSchedules() {
        try (InputStream is = M5SnapSchedule.class.getResourceAsStream(RESOURCE_PATH)) {
            if (is == null) {
                throw new IllegalStateException("Missing SNAP schedule resource: " + RESOURCE_PATH);
            }
            Map<String, Set<Integer>> parsed = new ObjectMapper().readValue(
                    is,
                    new TypeReference<Map<String, Set<Integer>>>() {}
            );
            Map<String, Set<Integer>> frozen = new HashMap<>();
            for (Map.Entry<String, Set<Integer>> entry : parsed.entrySet()) {
                frozen.put(entry.getKey().trim().toUpperCase(Locale.ROOT), Set.copyOf(entry.getValue()));
            }
            return Collections.unmodifiableMap(frozen);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load canonical M5 SNAP schedules.", ex);
        }
    }
}
