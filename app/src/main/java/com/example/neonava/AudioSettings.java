package com.example.neonava;

import androidx.annotation.Nullable;

import java.util.Arrays;

public class AudioSettings {

    // وضعیت روشن/خاموش بودن اکولایزر و افکت‌های اصلی
    private boolean equalizerEnabled;
    private int presetIndex;
    private short[] bandLevelsMb;

    private boolean bassBoostEnabled;
    private short bassBoostStrength;

    private boolean virtualizerEnabled;
    private short virtualizerStrength;

    private boolean visualizerEnabled;

    // سازنده پیش‌فرض برای حالت خاموش/خنثی
    public AudioSettings() {
        this(false, -1, new short[0], false, (short) 0, false, (short) 0, false);
    }

    public AudioSettings(
            boolean equalizerEnabled,
            int presetIndex,
            @Nullable short[] bandLevelsMb,
            boolean bassBoostEnabled,
            short bassBoostStrength,
            boolean virtualizerEnabled,
            short virtualizerStrength,
            boolean visualizerEnabled
    ) {
        this.equalizerEnabled = equalizerEnabled;
        this.presetIndex = Math.max(-1, presetIndex);
        // کپی دفاعی تا تغییر آرایه بیرون از کلاس، تنظیمات ذخیره شده را خراب نکند
        this.bandLevelsMb = (bandLevelsMb != null)
                ? Arrays.copyOf(bandLevelsMb, bandLevelsMb.length)
                : new short[0];
        this.bassBoostEnabled = bassBoostEnabled;
        this.bassBoostStrength = clampStrength(bassBoostStrength);
        this.virtualizerEnabled = virtualizerEnabled;
        this.virtualizerStrength = clampStrength(virtualizerStrength);
        this.visualizerEnabled = visualizerEnabled;
    }

    public boolean isEqualizerEnabled() {
        return equalizerEnabled;
    }

    public void setEqualizerEnabled(boolean equalizerEnabled) {
        this.equalizerEnabled = equalizerEnabled;
    }

    public int getPresetIndex() {
        return presetIndex;
    }

    public void setPresetIndex(int presetIndex) {
        this.presetIndex = Math.max(-1, presetIndex);
    }

    // برگرداندن کپیِ باندها برای حفظ یکپارچگی داده
    public short[] getBandLevelsMb() {
        return Arrays.copyOf(bandLevelsMb, bandLevelsMb.length);
    }

    public void setBandLevelsMb(@Nullable short[] bandLevelsMb) {

        this.bandLevelsMb = (bandLevelsMb != null)
                ? Arrays.copyOf(bandLevelsMb, bandLevelsMb.length)
                : new short[0];

        // تنظیم دستی یعنی دیگر Preset فعال نیست.
        this.presetIndex = -1;
    }

    public boolean isBassBoostEnabled() {
        return bassBoostEnabled;
    }

    public void setBassBoostEnabled(boolean bassBoostEnabled) {
        this.bassBoostEnabled = bassBoostEnabled;
    }

    public short getBassBoostStrength() {
        return bassBoostStrength;
    }

    public void setBassBoostStrength(short bassBoostStrength) {
        this.bassBoostStrength = clampStrength(bassBoostStrength);
    }

    public boolean isVirtualizerEnabled() {
        return virtualizerEnabled;
    }

    public void setVirtualizerEnabled(boolean virtualizerEnabled) {
        this.virtualizerEnabled = virtualizerEnabled;
    }

    public short getVirtualizerStrength() {
        return virtualizerStrength;
    }

    public void setVirtualizerStrength(short virtualizerStrength) {
        this.virtualizerStrength = clampStrength(virtualizerStrength);
    }

    public boolean isVisualizerEnabled() {
        return visualizerEnabled;
    }

    public void setVisualizerEnabled(boolean visualizerEnabled) {
        this.visualizerEnabled = visualizerEnabled;
    }

    // محدود کردن شدت افکت به بازه استاندارد 0 تا 1000 (مطابق APIهای صوتی اندروید)
    private static short clampStrength(short value) {
        if (value < 0) {
            return 0;
        }
        if (value > 1000) {
            return 1000;
        }
        return value;
    }
}
