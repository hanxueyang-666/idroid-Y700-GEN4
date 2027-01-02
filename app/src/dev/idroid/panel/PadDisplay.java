// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

import android.content.Context;

/**
 * Display resolution presets for iPadOS (iPad14,1), fixed for one boot.
 *
 * <p>On 16:10 high-resolution Android tablets (such as the 1904x3040 Legion Y700 Gen 4),
 * {@link Mode#FIT_16_10} selects a 16:10 portrait panel (1520x2432@326, 760x1216 pt @2x)
 * that fills the screen without black bars while keeping 64-bpp render targets under the
 * 32 MiB GPU private pool unit. {@link Mode#NATIVE} renders 1:1 native tablet pixels
 * (1904x3040@408), and {@link Mode#STOCK} keeps the iPad mini 6 stock 1488x2266@326 panel.
 */
final class PadDisplay {
    static final String PREFS = "pad-display";
    static final String MODE = "mode";
    static final int STOCK_WIDTH = 1488;
    static final int STOCK_HEIGHT = 2266;
    static final int STOCK_PPI = 326;

    enum Mode {
        FIT_16_10(R.string.pad_display_fit, R.string.pad_display_fit_detail),
        NATIVE(R.string.pad_display_native, R.string.pad_display_native_detail),
        STOCK(R.string.pad_display_stock, R.string.pad_display_stock_detail);

        final int label;
        final int detail;

        Mode(int label, int detail) {
            this.label = label;
            this.detail = detail;
        }

        static Mode current(Context c) {
            String saved = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(MODE, null);
            if (saved == null) return Device.isTablet(c) ? FIT_16_10 : STOCK;
            try {
                return valueOf(saved);
            } catch (IllegalArgumentException e) {
                return Device.isTablet(c) ? FIT_16_10 : STOCK;
            }
        }

        void save(Context c) {
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(MODE, name()).apply();
        }
    }

    final Mode mode;
    final int width;
    final int height;
    final int ppi;

    PadDisplay(Mode mode, int width, int height, int ppi) {
        this.mode = mode;
        this.width = width;
        this.height = height;
        this.ppi = ppi;
    }

    /** Resolves portrait {width, height, ppi} for the given preset and physical host panel metrics. */
    static PadDisplay resolve(Mode mode, int displayW, int displayH, int displayDpi) {
        int shortSide = Math.min(displayW, displayH);
        int longSide = Math.max(displayW, displayH);
        if (mode == Mode.STOCK || shortSide < 1000 || longSide < 1400) {
            return new PadDisplay(mode == null ? Mode.STOCK : mode, STOCK_WIDTH, STOCK_HEIGHT, STOCK_PPI);
        }
        if (mode == Mode.NATIVE) {
            // Multiple of 4 keeps @2x point dimensions even for UIKit/SpringBoard layout.
            int w = Math.min(4096, shortSide) & ~3;
            int h = Math.min(4096, longSide) & ~3;
            int ppi = (displayDpi >= 160 && displayDpi <= 640) ? displayDpi : 408;
            return new PadDisplay(Mode.NATIVE, w, h, ppi);
        }
        // FIT_16_10: match host aspect ratio near ~1520 px short side so full-screen rendering
        // has zero letterboxing while staying comfortably inside the 32 MiB GPU pool unit.
        int targetShort = Math.min(1520, shortSide) & ~3;
        int targetLong = Math.min(4096, Math.round(targetShort * ((float) longSide / shortSide))) & ~3;
        if (targetShort < 768 || targetLong < 1024) {
            return new PadDisplay(Mode.FIT_16_10, STOCK_WIDTH, STOCK_HEIGHT, STOCK_PPI);
        }
        int baseDpi = (displayDpi >= 160 && displayDpi <= 640) ? displayDpi : 408;
        int scaledPpi = Math.max(220, Math.min(460, Math.round(baseDpi * ((float) targetShort / shortSide))));
        return new PadDisplay(Mode.FIT_16_10, targetShort, targetLong, scaledPpi);
    }

    boolean isStock() {
        return width == STOCK_WIDTH && height == STOCK_HEIGHT && ppi == STOCK_PPI;
    }

    String modeArg() {
        return width + "x" + height;
    }

    String panelSpec() {
        return width + "x" + height + "@" + ppi;
    }

    String summary() {
        return width + "\u00d7" + height + " (" + (width / 2) + "\u00d7" + (height / 2) + " pt @2x)";
    }

    float aspect() {
        return (float) width / height;
    }
}
