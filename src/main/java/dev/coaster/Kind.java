package dev.coaster;

/** Every vehicle that can run on a track. */
enum Kind {
    COASTER("רכבת הרים", null, false, 1), LOOPING("רכבת הרים עם לולאות", null, false, 1),
    INVERTED("רכבת הרים תלויה", null, false, 1), SPINNING("רכבת הרים מסתובבת", null, false, 1),
    SUPERFAST("רכבת הרים סופר מהירה", null, false, 1.8), MOUNTAIN("רכבת הררית", "green_concrete", true, 0.4),
    ISRAEL("רכבת ישראל", "red_concrete", true, 1), LIGHT("רכבת קלה", "lime_concrete", true, 0.7),
    HIGHSPEED("רכבת מהירה", "white_concrete", true, 1.6), FREIGHT("רכבת משא", "brown_concrete", true, 0.6),
    SUBWAY("רכבת תחתית", "light_gray_concrete", true, 1), CABLE("רכבל", "yellow_concrete", true, 0.7), BUS("אוטובוס", "cyan_concrete", true, 0.8);

    final String title, color;
    final boolean transit; // drives itself between stations and takes Rav-Kav
    final double pace;

    Kind(String title, String color, boolean transit, double pace) {
        this.title = title;
        this.color = color;
        this.transit = transit;
        this.pace = pace;
    }

    double drop() {
        return this == CABLE ? 2.6 : this == INVERTED ? 1.8 : 0;
    }
}
