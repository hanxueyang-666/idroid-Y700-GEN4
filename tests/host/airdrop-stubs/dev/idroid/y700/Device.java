// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.y700;

import android.content.Context;
import java.io.File;

enum Device {
    PHONE;
    File home(Context c) { return c.getCacheDir(); }
}
