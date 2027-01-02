// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel

import android.graphics.Typeface
import android.text.InputFilter
import android.text.InputType
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import dev.idroid.panel.ui.ChoiceItem
import dev.idroid.panel.ui.Mark
import dev.idroid.panel.ui.Option
import dev.idroid.panel.ui.RowItem
import dev.idroid.panel.ui.Section
import dev.idroid.panel.ui.SwitchItem
import java.io.IOException

/** Which device iDroid is, and what belongs to the system on it. */
internal class DevicePage(a: SettingsActivity) : SettingsPage(a) {
    override val title = R.string.settings_device

    override fun sections(): List<Section> = buildList {
        val now = device
        val all = Device.listed(a)
        val here = now.installed(a)
        add(Section(all.map { d ->
            RowItem(
                d.title(),
                "${d.system} ${d.version} · " + if (d.installed(a)) text(R.string.welcome_installed)
                    else a.getString(R.string.welcome_download, Setup.bytes(d.downloadTotal())),
                icon = d.tile(), selected = d == now, keywords = "switch 切换",
            ) { if (d != now) a.switchTo(d) }
        }))
        if (now == Device.WATCH) add(Section(
            listOf(SwitchItem(
                text(R.string.settings_watch_charger), BatteryLink.watchOnCharger(a), "nightstand 充电 床头",
            ) { BatteryLink.setWatchOnCharger(a, it); a.changed() }),
            footer = text(R.string.settings_watch_charger_on),
        ))
        val packages = PackagesPage(a)
        if (packages.available) add(Section(listOf(
            RowItem(
                text(packages.title), icon = Pages.PACKAGES.icon, mark = Mark.NEXT, value = packages.summary(),
                keywords = PackagesPage.NAMES,
            ) { a.open(Pages.PACKAGES) },
        )))
        val counts = FirmwareConnections.CHOICES
        add(Section(
            listOfNotNull(
                RowItem(
                    text(R.string.settings_serial), mark = Mark.NEXT, value = Kernel.effectiveSerial(a),
                    onClick = ::editSerial,
                ),
                if (now.ios() && now.latest()) ChoiceItem(
                    text(R.string.settings_device_model), Kernel.effectiveDeviceModel(a),
                    { deviceModelOptions(now) }, deviceModelIndex(now),
                    note = text(R.string.settings_device_model_detail),
                    keywords = "device model spoof ipad pro promotion 120hz 机型 伪装 高刷 120帧 帧率",
                ) { pickDeviceModel(now, it) } else null,
                ChoiceItem(
                    text(R.string.settings_download_connections), "${FirmwareConnectionChooser.get(a)}",
                    { counts.map { Option(FirmwareConnectionChooser.label(a, it)) } },
                    counts.indexOf(FirmwareConnectionChooser.get(a)), note = text(R.string.firmware_connections_hint),
                    keywords = "parallel 并行",
                ) { panel.edit().putInt(FirmwareConnections.KEY, counts[it]).apply(); a.changed() },
            ),
            header = text(R.string.settings_advanced),
        ))
        if (now.iphone() && here)
            add(Section(listOf(action(R.string.safe_start, "crash boot 启动失败 崩溃", onClick = a::startSafely))))
        if (all.any { it.installed(a) }) add(Section(listOf(action(
            R.string.settings_delete_system, "remove uninstall storage 存储 空间", danger = true, onClick = a::deleteSystem,
        ))))
    }

    /** The serial number the system says it has (Settings, General, About). */
    private fun editSerial() {
        val system = device.system
        val own = Kernel.serial(a)
        val unset = Kernel.defaultSerial(a)
        val gap = (10 * a.resources.displayMetrics.density).toInt()
        val field = Dialogs.field(a).apply {
            isSingleLine = true
            typeface = Typeface.MONOSPACE
            letterSpacing = .06f
            hint = unset
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            filters = arrayOf(InputFilter.LengthFilter(Kernel.MAX_SERIAL_LENGTH))
            setText(own)
            setSelection(length())
        }
        val random = Dialogs.button(a, R.string.settings_serial_random) {
            field.error = null
            field.setText(Kernel.randomSerial())
            field.setSelection(field.length())
        }
        // Below the field where its words would leave that too little room.
        random.measure(0, 0)
        val beside = random.measuredWidth <= 11 * gap
        val row = LinearLayout(a).apply {
            orientation = if (beside) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            addView(field, LinearLayout.LayoutParams(if (beside) 0 else MATCH_PARENT, WRAP_CONTENT, if (beside) 1f else 0f))
            addView(random, LinearLayout.LayoutParams(if (beside) WRAP_CONTENT else MATCH_PARENT, WRAP_CONTENT).apply {
                if (beside) marginStart = gap else topMargin = gap
            })
        }
        val dialog = Dialogs.builder(a).setTitle(R.string.settings_serial)
            .setMessage(a.getString(R.string.settings_serial_detail, system, unset)).setView(row)
            .setNegativeButton(android.R.string.cancel, null).setPositiveButton(android.R.string.ok, null).show()
        // Not the dialog's own answer: it stays open for a number that is none.
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)?.setOnClickListener {
            val wanted = field.text.toString().trim()
            if (wanted.isNotEmpty() && !Kernel.isValidSerial(wanted)) {
                field.error = a.getString(R.string.settings_serial_invalid)
                return@setOnClickListener
            }
            try {
                Kernel.setSerial(a, wanted)
            } catch (e: IOException) {
                return@setOnClickListener a.say(a.getString(R.string.settings_serial_failed, e.message))
            }
            dialog.dismiss()
            a.changed()
        }
    }

    private fun deviceModelValues(d: Device): List<String?> =
        if (d == Device.PAD) listOf("", "iPad14,3", "iPad14,5", "iPad16,3", "iPad16,5", "iPad13,4", null)
        else listOf("", "iPhone15,2", "iPhone16,1", "iPhone17,1", null)

    private fun deviceModelLabel(d: Device, model: String?): String = when (model) {
        null -> text(R.string.settings_device_model_custom)
        "" -> a.getString(R.string.settings_device_model_default, d.model)
        "iPad14,3" -> "iPad Pro 11\" (M2 · 120 Hz) · iPad14,3"
        "iPad14,5" -> "iPad Pro 12.9\" (M2 · 120 Hz) · iPad14,5"
        "iPad16,3" -> "iPad Pro 11\" (M4 · 120 Hz) · iPad16,3"
        "iPad16,5" -> "iPad Pro 13\" (M4 · 120 Hz) · iPad16,5"
        "iPad13,4" -> "iPad Pro 11\" (M1 · 120 Hz) · iPad13,4"
        "iPhone15,2" -> "iPhone 14 Pro (120 Hz) · iPhone15,2"
        "iPhone16,1" -> "iPhone 15 Pro (120 Hz) · iPhone16,1"
        "iPhone17,1" -> "iPhone 16 Pro (120 Hz) · iPhone17,1"
        else -> model
    }

    private fun deviceModelOptions(d: Device): List<Option> =
        deviceModelValues(d).map { Option(deviceModelLabel(d, it)) }

    private fun deviceModelIndex(d: Device): Int {
        val saved = Kernel.deviceModel(a)
        val values = deviceModelValues(d)
        val key = saved ?: ""
        val idx = values.indexOf(key)
        return if (idx >= 0) idx else values.lastIndex
    }

    private fun pickDeviceModel(d: Device, index: Int) {
        val value = deviceModelValues(d).getOrNull(index)
        if (value == null) editCustomDeviceModel(d) else applyDeviceModel(d, value)
    }

    private fun editCustomDeviceModel(d: Device) {
        val example = if (d == Device.PAD) "iPad14,3" else "iPhone16,1"
        val field = Dialogs.field(a).apply {
            isSingleLine = true
            typeface = Typeface.MONOSPACE
            hint = example
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setText(Kernel.deviceModel(a) ?: "")
            setSelection(length())
        }
        val dialog = Dialogs.builder(a).setTitle(R.string.settings_device_model)
            .setMessage(a.getString(R.string.settings_device_model_custom_hint, example)).setView(field)
            .setNegativeButton(android.R.string.cancel, null).setPositiveButton(android.R.string.ok, null).show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)?.setOnClickListener {
            val raw = field.text.toString().trim()
            if (raw.isNotEmpty() && !Kernel.isValidDeviceModel(raw)) {
                field.error = a.getString(R.string.settings_device_model_invalid)
                return@setOnClickListener
            }
            dialog.dismiss()
            applyDeviceModel(d, raw)
        }
    }

    private fun applyDeviceModel(d: Device, raw: String) {
        val before = Kernel.effectiveDeviceModel(a)
        try {
            Kernel.setDeviceModel(a, raw)
        } catch (e: Exception) {
            return a.say(a.getString(R.string.settings_device_model_failed, e.message))
        }
        val after = Kernel.effectiveDeviceModel(a)
        a.changed()
        if (before != after && !Kernel.running(a)) {
            a.say(a.getString(R.string.settings_device_model_saved, d.system))
        }
    }
}
