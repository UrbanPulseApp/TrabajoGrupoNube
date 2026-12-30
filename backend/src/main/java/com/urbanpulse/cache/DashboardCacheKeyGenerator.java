package com.urbanpulse.cache;

import com.urbanpulse.service.IncidentFilter;
import org.springframework.cache.interceptor.KeyGenerator;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Key with all the normalized filters. "Assigned to me" is the UUID of the user, never a flag, and the
 * summary of a technician also carries the UUID of who asks, because it includes their own assignments.
 */
@Component("dashboardCacheKeyGenerator")
public class DashboardCacheKeyGenerator implements KeyGenerator {

    @Override
    public Object generate(Object target, Method method, Object... params) {
        return key((IncidentFilter) params[0], (UUID) params[1]);
    }

    static String key(IncidentFilter filter, UUID viewerId) {
        return "status=" + join(filter.getStatuses())
                + "&category=" + join(filter.getCategories())
                + "&district=" + encode(filter.getDistrict())
                + "&q=" + encode(filter.getText())
                + "&from=" + encode(filter.getFrom())
                + "&to=" + encode(filter.getTo())
                + "&assignedTo=" + encode(filter.getTechnicianId())
                + "&minReports=" + encode(filter.getMinReports())
                + "&viewer=" + encode(viewerId);
    }

    private static String join(Collection<?> values) {
        return values.stream().map(DashboardCacheKeyGenerator::encode).collect(Collectors.joining(","));
    }

    // Encoded, so that a text with "&" or "," cannot produce the key of other filters.
    private static String encode(Object value) {
        return URLEncoder.encode(Objects.toString(value, ""), StandardCharsets.UTF_8);
    }
}
