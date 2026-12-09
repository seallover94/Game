package com.sbvision.navigation;

public record NavigationTarget(
        String locationId,
        String locationName,
        String reason,
        double priority
) {
    public static NavigationTarget to(String id, String name, String reason) {
        return new NavigationTarget(id, name, reason, 1.0);
    }
}
