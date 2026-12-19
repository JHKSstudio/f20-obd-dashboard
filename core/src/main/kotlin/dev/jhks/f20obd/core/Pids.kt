package dev.jhks.f20obd.core

/** A standard SAE J1979 mode 01 parameter and how to turn its data bytes into a value. */
data class PidDef(
    val pid: Int,
    val key: String,
    val label: String,
    val unit: String,
    val bytes: Int,
    val decode: (IntArray) -> Double,
)

object Pids {
    val ENGINE_LOAD = PidDef(0x04, "load", "엔진 부하", "%", 1) { it[0] * 100.0 / 255 }
    val COOLANT = PidDef(0x05, "coolant", "냉각수", "°C", 1) { it[0] - 40.0 }
    val MAP = PidDef(0x0B, "map", "흡기 압력", "kPa", 1) { it[0].toDouble() }
    val RPM = PidDef(0x0C, "rpm", "RPM", "rpm", 2) { (it[0] * 256 + it[1]) / 4.0 }
    val SPEED = PidDef(0x0D, "speed", "속도", "km/h", 1) { it[0].toDouble() }
    val INTAKE_TEMP = PidDef(0x0F, "iat", "흡기온", "°C", 1) { it[0] - 40.0 }
    val MAF = PidDef(0x10, "maf", "공기량", "g/s", 2) { (it[0] * 256 + it[1]) / 100.0 }
    val FUEL_LEVEL = PidDef(0x2F, "fuel", "연료량", "%", 1) { it[0] * 100.0 / 255 }
    val BARO = PidDef(0x33, "baro", "대기압", "kPa", 1) { it[0].toDouble() }
    val VOLTAGE = PidDef(0x42, "voltage", "전압", "V", 2) { (it[0] * 256 + it[1]) / 1000.0 }
    val AMBIENT = PidDef(0x46, "ambient", "외기온", "°C", 1) { it[0] - 40.0 }
    val OIL_TEMP = PidDef(0x5C, "oil", "오일 온도", "°C", 1) { it[0] - 40.0 }
    val FUEL_RATE = PidDef(0x5E, "fuelRate", "연료 소모", "L/h", 2) { (it[0] * 256 + it[1]) / 20.0 }

    val ALL = listOf(
        ENGINE_LOAD, COOLANT, MAP, RPM, SPEED, INTAKE_TEMP, MAF,
        FUEL_LEVEL, BARO, VOLTAGE, AMBIENT, OIL_TEMP, FUEL_RATE,
    )
    private val byPid = ALL.associateBy { it.pid }

    fun of(pid: Int): PidDef? = byPid[pid]
}
