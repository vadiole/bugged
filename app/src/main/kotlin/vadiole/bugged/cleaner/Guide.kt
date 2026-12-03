package vadiole.bugged.cleaner

import android.os.Build
import vadiole.bugged.R

class Guide(val name: String?, private val page: String, vararg val steps: Int) {
    val url get() = "https://dontkillmyapp.com/$page"

    companion object {
        var forced: Guide? = null

        fun pick() = forced ?: pick(Build.MANUFACTURER, Build.BRAND, Build.VERSION.SDK_INT)

        fun pick(manufacturer: String, brandName: String, sdk: Int): Guide {
            val maker = manufacturer.lowercase()
            val brand = brandName.lowercase()
            val battery = battery(sdk)
            return when {
                "redmi" in brand -> xiaomi("Redmi")
                "poco" in brand -> xiaomi("POCO")
                "xiaomi" in maker -> xiaomi("Xiaomi")
                "samsung" in maker -> Guide(
                    "Samsung",
                    "samsung",
                    R.string.fix_samsung_battery,
                    if (sdk >= Build.VERSION_CODES.VANILLA_ICE_CREAM) R.string.fix_samsung_sleep_15 else R.string.fix_samsung_sleep,
                )
                "honor" in maker || "honor" in brand -> Guide("Honor", "huawei", R.string.fix_huawei_launch, R.string.fix_lock_swipe)
                "huawei" in maker -> Guide("Huawei", "huawei", R.string.fix_huawei_launch, R.string.fix_lock_swipe)
                "oneplus" in maker -> Guide("OnePlus", "oneplus", R.string.fix_oppo_battery, R.string.fix_lock_menu)
                "realme" in maker || "realme" in brand -> Guide("realme", "realme", R.string.fix_oppo_battery, R.string.fix_lock_menu)
                "oppo" in maker -> Guide("OPPO", "oppo", R.string.fix_oppo_battery, R.string.fix_lock_menu)
                "vivo" in maker || "iqoo" in maker -> Guide(
                    if ("iqoo" in brand || "iqoo" in maker) "iQOO" else "vivo",
                    "vivo",
                    R.string.fix_vivo_autostart,
                    R.string.fix_vivo_battery,
                    R.string.fix_lock_swipe,
                )
                "motorola" in maker -> if (sdk >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    Guide("Motorola", "motorola", battery, R.string.fix_motorola_background)
                } else {
                    Guide("Motorola", "motorola", battery)
                }
                "asus" in maker -> Guide("ASUS", "asus", R.string.fix_asus_autostart, battery)
                "tecno" in maker -> Guide("TECNO", "tecno", R.string.fix_tecno_autostart, R.string.fix_lock_arrow)
                "infinix" in maker -> Guide("Infinix", "tecno", R.string.fix_tecno_autostart, R.string.fix_lock_arrow)
                "blackview" in maker -> Guide("Blackview", "blackview", R.string.fix_blackview_autostart, battery)
                "ulefone" in maker -> Guide("Ulefone", "ulefone", R.string.fix_duraspeed, battery)
                "unihertz" in maker -> Guide("Unihertz", "unihertz", R.string.fix_unihertz_blocker, R.string.fix_duraspeed, battery)
                else -> Guide(null, page(maker), battery)
            }
        }

        private fun xiaomi(name: String) = Guide(name, "xiaomi", R.string.fix_xiaomi_autostart, R.string.fix_xiaomi_battery, R.string.fix_lock_hold)

        private fun battery(sdk: Int) = when {
            sdk >= Build.VERSION_CODES.VANILLA_ICE_CREAM -> R.string.fix_battery_15
            sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> R.string.fix_battery_14
            sdk >= Build.VERSION_CODES.S -> R.string.fix_battery_12
            else -> R.string.fix_battery_10
        }

        private fun page(maker: String) = when {
            "sony" in maker -> "sony"
            "google" in maker -> "google"
            "hmd" in maker || "nokia" in maker -> "nokia"
            "lenovo" in maker -> "lenovo"
            "htc" in maker -> "htc"
            "wiko" in maker -> "wiko"
            "meizu" in maker -> "meizu"
            "itel" in maker -> "tecno"
            else -> "general"
        }
    }
}
