package com.urbanpulse.context.external.opendata;

final class MalagaBounds {

    private static final double MIN_LATITUDE = 36.4;
    private static final double MAX_LATITUDE = 37.2;
    private static final double MIN_LONGITUDE = -5.0;
    private static final double MAX_LONGITUDE = -4.0;

    private MalagaBounds() {
    }

    static boolean contains(double latitude, double longitude) {
        return latitude >= MIN_LATITUDE && latitude <= MAX_LATITUDE
                && longitude >= MIN_LONGITUDE && longitude <= MAX_LONGITUDE;
    }
}
