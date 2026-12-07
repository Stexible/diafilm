package ru.diafilm.app.viewer

enum class DisplayMode {
    /** Preserve complete 4:3 frame; letterbox/pillarbox as needed. */
    FIT_4_3,
    /** Preserve aspect ratio and fill available height; crop horizontal edges. */
    FILL_HEIGHT,
    /** Stretch width and height independently. */
    STRETCH
}
