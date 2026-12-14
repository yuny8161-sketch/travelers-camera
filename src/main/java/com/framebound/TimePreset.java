package com.framebound;

/**
 * Time-of-day dial presets for tuning atmosphere inside a memory painting.
 */
public enum TimePreset {
    DAWN("dawn", "framebound.time.dawn", 23200L),
    NOON("noon", "framebound.time.noon", 6000L),
    SUNSET("sunset", "framebound.time.sunset", 12600L),
    NIGHT("night", "framebound.time.night", 18000L);

    private final String id;
    private final String translationKey;
    private final long dayTime;

    TimePreset(String id, String translationKey, long dayTime) {
        this.id = id;
        this.translationKey = translationKey;
        this.dayTime = dayTime;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return translationKey;
    }

    public long dayTime() {
        return dayTime;
    }

    public TimePreset next() {
        TimePreset[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public TimePreset prev() {
        TimePreset[] all = values();
        return all[(ordinal() - 1 + all.length) % all.length];
    }

    public static TimePreset fromDayTime(long dayTime) {
        long tod = Math.floorMod(dayTime, 24000L);
        if (tod < 2000L || tod >= 22500L) {
            return DAWN;
        }
        if (tod < 11200L) {
            return NOON;
        }
        if (tod < 13800L) {
            return SUNSET;
        }
        return NIGHT;
    }
}
