package com.kabildja.unplugged

/**
 * Charging switches taken from ACC (Advanced Charging Controller) by VR-25,
 * https://github.com/VR-25/acc , file install/ctrl-files.sh, commit 908a5a4
 * (June 2025). ACC is licensed under GPL-3.0. See NOTICE.
 *
 * Each row is: path (may contain * ? globs; relative paths are under
 * /sys/class/power_supply/), value that lets the battery charge, value that
 * stops charging. Only ACC's single-file switches are used here. Its
 * multi-file combinations and its experimental, troublesome and deprecated
 * lists are not included (7 combination rows skipped).
 */
object AccSwitches {
    val ROWS: List<Triple<String, String, String>> = listOf(
        Triple("*/*charging_enable*", "1", "0"),
        Triple("*/*disable_charg*", "0", "1"),
        Triple("*/charge_disable", "0", "1"),
        Triple("*/charge_enabled", "1", "0"),
        Triple("*/charger_control", "1", "0"),
        Triple("*/charging_state", "enabled", "disabled"),
        Triple("*/enable_charg*", "1", "0"),
        Triple("*/input_suspend", "0", "1"),
        Triple("battery/batt_slate_mode", "0", "1"),
        Triple("battery/battery_input_suspend", "0", "1"),
        Triple("battery/bd_trickle_cnt", "0", "1"),
        Triple("battery/device/*stop_charging", "0", "1"),
        Triple("battery/device/Charging_Enable", "1", "0"),
        Triple("battery/op_disable_charge", "0", "1"),
        Triple("battery/test_mode", "2", "1"),
        Triple("battery_ext/smart_charging_interruption", "0", "1"),
        Triple("idt/pin_enabled", "1", "0"),
        Triple("battery/siop_level", "100", "0"),
        Triple("/proc/*disable_chrg", "0", "1"),
        Triple("/sys/class/asuslib/charger_limit_en", "0", "1"),
        Triple("/sys/class/asuslib/charging_suspend_en", "0", "1"),
        Triple("/sys/class/battchg_ext/*charge_disable", "0", "1"),
        Triple("/sys/class/battchg_ext/*input_suspend", "0", "1"),
        Triple("/sys/class/hw_power/charger/charge_data/enable_charger", "1", "0"),
        Triple("/sys/class/qcom-battery/charging_enabled", "1", "0"),
        Triple("/sys/class/qcom-battery/input_suspend", "0", "1"),
        Triple("/sys/devices/*/*/*/charging_state", "enabled", "disabled"),
        Triple("/sys/devices/platform/*/*/*/charging_state", "enabled", "disabled"),
        Triple("/sys/devices/platform/charger/bypass_charger", "0", "1"),
        Triple("/sys/devices/platform/huawei_charger/enable_charger", "1", "0"),
        Triple("/sys/devices/platform/lge-unified-nodes/charging_completed", "0", "1"),
        Triple("/sys/devices/platform/lge-unified-nodes/charging_enable", "1", "0"),
        Triple("/sys/devices/platform/mt-battery/disable_charger", "0", "1"),
        Triple("/sys/devices/platform/omap/omap_i2c.?/i2c-?/?-00??/charge_enable", "1", "0"),
        Triple("/sys/devices/platform/soc/soc:google,charger/charge_disable", "0", "1"),
        Triple("/sys/devices/platform/soc/soc:oplus,chg_intf/oplus_chg/battery/*charging_enable", "1", "0"),
        Triple("/sys/devices/platform/soc/soc:qcom,pmic_glink/soc:qcom,pmic_glink:qcom,battery_charger/force_charger_suspend", "0", "1"),
        Triple("/sys/devices/soc/soc:lge,*/lge_power/lge_*/charging_enabled", "1", "0"),
        Triple("/sys/devices/virtual/oplus_chg/battery/*charging_enable", "1", "0"),
        Triple("/sys/kernel/debug/google_charger/chg_suspend", "0", "1"),
        Triple("/sys/kernel/debug/google_charger/input_suspend", "0", "1"),
        Triple("/sys/kernel/nubia_charge/charger_bypass", "off", "on"),
        Triple("/sys/module/pm*_charger/parameters/disabled", "0", "1"),
        Triple("/proc/mtk_battery_cmd/current_cmd", "0::0", "0::1"),
        Triple("/sys/class/qcom-battery/batt_protect_en", "0", "1"),
        Triple("/sys/class/qcom-battery/night_charging", "0", "1"),
    )
}
