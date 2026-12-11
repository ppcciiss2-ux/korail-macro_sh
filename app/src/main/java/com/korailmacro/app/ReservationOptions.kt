package com.korailmacro.app

import com.korailmacro.app.korail.KorailApi
import com.korailmacro.app.korail.Train
import com.korailmacro.app.korail.TrainType
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Immutable input shared by the form, the read-only query and a single service run. */
data class ReservationOptions(
    val departure: String = "",
    val arrival: String = "",
    val date: String = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE),
    val start: String = "000000",
    val end: String = "",
    val adults: Int = 1,
    val seat: String = KorailApi.SEAT_GENERAL,
    val types: Set<TrainType> = TrainType.entries.toSet(),
    val stopAfterMinutes: Int = 0,
    val stopAt: String = "",
    val onlySelected: Boolean = false,
    val trainKeys: Set<String> = emptySet()
) {
    /** Clamp expired draft fields to the device's current minute, never an active run. */
    fun refreshed(now: LocalDateTime, running: Boolean = false): ReservationOptions {
        if (running) return this
        val day = runCatching { LocalDate.parse(date, DateTimeFormatter.BASIC_ISO_DATE) }.getOrNull() ?: return this
        if (day.isAfter(now.toLocalDate())) return this
        val current = now.toLocalTime().withSecond(0).withNano(0)
        val clock = current.format(DateTimeFormatter.ofPattern("HHmmss"))
        fun clamp(value: String) = if (parseTime(value)?.isBefore(current) == true) clock else value
        val updated = copy(date = now.toLocalDate().format(DateTimeFormatter.BASIC_ISO_DATE),
            start = clamp(start), end = clamp(end))
        return if (updated == this) this else updated.copy(onlySelected = false, trainKeys = emptySet())
    }

    /** Which part of the form a problem belongs to, so the screen can show it right there. */
    enum class Field { STATIONS, TIME, PASSENGERS, TYPES, SELECTION, STOP }
    data class Issue(val field: Field, val message: String)

    fun error(now: LocalDateTime = LocalDateTime.now(), checkSelection: Boolean = true, checkPast: Boolean = true): String? =
        issue(now, checkSelection, checkPast)?.message

    fun issue(now: LocalDateTime = LocalDateTime.now(), checkSelection: Boolean = true, checkPast: Boolean = true): Issue? {
        if (departure.isBlank() || arrival.isBlank()) return Issue(Field.STATIONS, "출발역과 도착역을 선택하세요.")
        if (departure == arrival) return Issue(Field.STATIONS, "출발역과 도착역을 다르게 선택하세요.")
        val day = runCatching { LocalDate.parse(date, DateTimeFormatter.BASIC_ISO_DATE) }.getOrNull()
            ?: return Issue(Field.TIME, "가는 날을 선택하세요.")
        val from = parseTime(start) ?: return Issue(Field.TIME, "열차 출발 시작시각을 선택하세요.")
        if (checkPast && day.atTime(from).isBefore(now.withSecond(0).withNano(0))) return Issue(Field.TIME, "이미 지난 출발시각입니다. 날짜와 시간을 다시 선택하세요.")
        if (end.isNotEmpty()) {
            val to = parseTime(end) ?: return Issue(Field.TIME, "올바른 종료시각을 선택하세요.")
            if (to < from) return Issue(Field.TIME, "열차 출발 종료시각은 시작시각 이후여야 합니다.")
        }
        if (adults !in 1..9) return Issue(Field.PASSENGERS, "성인 인원은 1~9명으로 선택하세요.")
        if (types.isEmpty()) return Issue(Field.TYPES, "열차 종류를 하나 이상 선택하세요.")
        if (checkSelection && onlySelected && trainKeys.isEmpty()) return Issue(Field.SELECTION, "좌석 현황에서 예약할 열차를 하나 이상 선택하세요.")
        // A clock time that has already passed today means tomorrow (see deadline), so it is not an error.
        if (stopAt.isNotEmpty() && parseTime(stopAt) == null) return Issue(Field.STOP, "자동 예약 종료 시각을 다시 선택하세요.")
        return null
    }

    /** One line for the start button: exactly what a run will book. */
    fun brief(): String = if (departure.isBlank() || arrival.isBlank()) "출발역과 도착역을 선택하세요." else
        "$departure → $arrival · ${displayDate(date)} ${displayTime(start)}~${if (end.isBlank()) "" else displayTime(end)} · " +
            "${seatLabel(seat)} ${adults}명 · ${if (onlySelected) "선택 열차 ${trainKeys.size}개" else "전체 열차"}"

    fun stopLabel(now: LocalDateTime = LocalDateTime.now()): String = when {
        stopAt.isNotBlank() -> "${if (deadline(now)?.toLocalDate() == now.toLocalDate()) "오늘" else "내일"} ${displayTime(stopAt)}"
        stopAfterMinutes > 0 -> "시작 ${stopAfterMinutes}분 후"
        else -> "직접 중지할 때까지"
    }

    fun summary(): String = "$departure → $arrival\n${displayDate(date)} · ${displayTime(start)}–${if (end.isBlank()) "이후 전체" else displayTime(end)}\n성인 ${adults}명 · ${seatLabel(seat)} · ${types.joinToString { it.label }}"

    private fun typeMatches(train: Train): Boolean = types.any { it.matches(train.trainTypeName) }
    private fun inWindow(train: Train): Boolean =
        train.depDate == date && train.depTime >= start && (end.isBlank() || train.depTime <= end)

    fun includes(train: Train): Boolean = typeMatches(train) && inWindow(train)

    fun targets(train: Train): Boolean = includes(train) && (!onlySelected || key(train) in trainKeys)

    /**
     * Why the server's unfiltered [rawTrains] leave nothing for these conditions, phrased as the
     * condition to change rather than as counts; null when at least one train fits. With
     * [checkSelection] a "selected trains only" run that lost all its trains also gets a reason.
     */
    fun emptyReason(rawTrains: List<Train>, checkSelection: Boolean = false): String? {
        if (rawTrains.isEmpty()) return "선택한 날짜·시각 이후 운행하는 열차가 없습니다."
        if (rawTrains.any(::includes)) {
            return if (checkSelection && rawTrains.none(::targets)) "선택한 열차가 조회 결과에 없습니다. 좌석 현황에서 열차를 다시 선택하세요." else null
        }
        val label = types.joinToString(", ") { it.label }
        val anyInWindow = rawTrains.any(::inWindow)
        val anyOfType = rawTrains.any(::typeMatches)
        return when {
            !anyInWindow && anyOfType -> "선택한 시간대에 운행하는 열차가 없습니다."
            anyInWindow && !anyOfType -> "선택한 열차 종류($label)에 해당하는 열차가 없습니다."
            else -> "선택한 열차 종류($label)·시간대에 운행하는 열차가 없습니다."
        }
    }

    /** True when [other] lists the same trains, so a selection made on that list is still valid. */
    fun sameTrainList(other: ReservationOptions): Boolean = departure == other.departure && arrival == other.arrival &&
        date == other.date && start == other.start && end == other.end && types == other.types

    /** Carry "selected trains only" over a form edit. It must never fall back to all trains silently. */
    fun carrySelection(previous: ReservationOptions): ReservationOptions = when {
        !previous.onlySelected -> copy(onlySelected = false, trainKeys = emptySet())
        sameTrainList(previous) -> copy(onlySelected = true, trainKeys = previous.trainKeys)
        else -> copy(onlySelected = true, trainKeys = emptySet())
    }

    /** Tapping a train selects it; with nothing selected every matching train is a target again. */
    fun toggleTrain(key: String): ReservationOptions = (if (key in trainKeys) trainKeys - key else trainKeys + key)
        .let { copy(trainKeys = it, onlySelected = it.isNotEmpty()) }

    fun deadline(now: LocalDateTime = LocalDateTime.now()): LocalDateTime? = when {
        // A clock time already behind us means that time tomorrow, so an overnight run can be set in the evening.
        stopAt.isNotBlank() -> parseTime(stopAt)?.let { time -> now.toLocalDate().atTime(time).let { if (it.isAfter(now)) it else it.plusDays(1) } }
        stopAfterMinutes > 0 -> now.plusMinutes(stopAfterMinutes.toLong())
        else -> null
    }

    fun json(): String = JSONObject().apply {
        put("departure", departure); put("arrival", arrival); put("date", date)
        put("start", start); put("end", end); put("adults", adults); put("seat", seat)
        put("types", JSONArray(types.map { it.name })); put("stopAfterMinutes", stopAfterMinutes)
        put("stopAt", stopAt); put("onlySelected", onlySelected); put("trainKeys", JSONArray(trainKeys.toList()))
    }.toString()

    companion object {
        val INTERVALS = listOf(1, 3, 5, 10, 15, 30, 60)
        fun parseTime(value: String): LocalTime? = runCatching {
            require(value.length == 6)
            LocalTime.parse(value, DateTimeFormatter.ofPattern("HHmmss").withResolverStyle(java.time.format.ResolverStyle.STRICT))
        }.getOrNull()
        fun displayTime(value: String): String = if (value.length >= 4) "${value.take(2)}:${value.substring(2, 4)}" else value
        fun displayDate(value: String): String = runCatching {
            LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE).format(DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN))
        }.getOrDefault("날짜 선택")
        fun seatLabel(value: String): String = when (value) {
            KorailApi.SEAT_SPECIAL -> "특실"
            KorailApi.SEAT_ANY -> "일반+특실"
            else -> "일반실"
        }
        fun key(train: Train): String = "${train.depDate}:${train.trainTypeCode}:${train.trainNo}:${train.depTime}"
        fun fromJson(value: String): ReservationOptions? = runCatching {
            val j = JSONObject(value)
            val typeArray = j.getJSONArray("types")
            val keys = j.optJSONArray("trainKeys") ?: JSONArray()
            ReservationOptions(j.getString("departure"), j.getString("arrival"), j.getString("date"),
                j.getString("start"), j.optString("end"), j.getInt("adults"), j.getString("seat"),
                (0 until typeArray.length()).map { TrainType.valueOf(typeArray.getString(it)) }.toSet(),
                j.optInt("stopAfterMinutes"), j.optString("stopAt"), j.optBoolean("onlySelected"),
                (0 until keys.length()).map { keys.getString(it) }.toSet())
        }.getOrNull()
    }
}
