package com.wangzan101.mika.core.cap.phone.game

data class GameTouchDeviceInfo(val path: String, val minX: Int, val maxX: Int, val minY: Int, val maxY: Int) {
    companion object {
        /** Require exactly one direct type-B touchscreen. Never guess among touchpads or multiple panels. */
        fun fromGetevent(text: String): GameTouchDeviceInfo? {
            require(text.length <= 131072) { "device_catalog_limit" }
            require(!text.contains("Permission denied", true)) { "recording_permission_denied" }
            return Regex("(?m)^add device ").split(text).drop(1).mapNotNull { block ->
                val path = Regex("/dev/input/event\\d+").find(block)?.value ?: return@mapNotNull null
                if (!block.contains("ABS_MT_SLOT") || !block.contains("ABS_MT_TRACKING_ID") || !block.contains("INPUT_PROP_DIRECT")) return@mapNotNull null
                fun axis(name: String): Pair<Int, Int>? = Regex("$name[^\\n]*?min\\s+(-?\\d+),\\s*max\\s+(-?\\d+)")
                    .find(block)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
                val x = axis("ABS_MT_POSITION_X") ?: return@mapNotNull null
                val y = axis("ABS_MT_POSITION_Y") ?: return@mapNotNull null
                if (x.first >= x.second || y.first >= y.second) null else GameTouchDeviceInfo(path, x.first, x.second, y.first, y.second)
            }.singleOrNull()
        }
    }
}
