package org.unialarm.app.data.schedule

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

private val scheduleJson = Json { ignoreUnknownKeys = true }

internal interface DstuApi {
    @GET("api/Rasp/ListYears")
    suspend fun years(): Envelope<YearsDto>

    @GET("api/raspGrouplist")
    suspend fun groups(@Query("year") year: String): Envelope<List<GroupDto>>

    @GET("api/Rasp")
    suspend fun schedule(
        @Query("idGroup") id: Long,
        @Query("sdate") monday: String,
        @Query("year") year: String,
    ): Envelope<WeekDto>

    @GET("api/GetRaspDates")
    suspend fun dates(@Query("idGroup") id: Long, @Query("year") year: String): Envelope<DatesDto>
}

internal fun dstuApi(
    baseUrl: String = "https://lk.donstu.ru/",
    client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .build(),
): DstuApi = Retrofit.Builder()
    .baseUrl(baseUrl)
    .client(client)
    .addConverterFactory(scheduleJson.asConverterFactory("application/json".toMediaType()))
    .build()
    .create(DstuApi::class.java)

@Serializable
internal data class Envelope<T>(val state: Int, val data: T? = null)

@Serializable
internal data class YearsDto(val years: List<String>)

@Serializable
internal data class GroupDto(
    val id: Long,
    val name: String,
    val yearName: String,
    val facul: String? = null,
    val kurs: Int? = null,
)

@Serializable
internal data class WeekDto(
    val info: WeekInfoDto,
    val rasp: List<LessonDto>,
    val isCyclicalSchedule: Boolean = false,
)

@Serializable
internal data class WeekInfoDto(
    val group: GroupInfoDto,
    val date: String? = null,
    val lastDate: String? = null,
    val dateUploadingRasp: String? = null,
    val fixedInCache: Boolean = false,
)

@Serializable
internal data class GroupInfoDto(val groupID: Long, val name: String? = null, val year: String)

@Serializable
internal data class DatesDto(val dates: List<String>, val minDate: String, val maxDate: String)

@Serializable
internal data class LessonDto(
    @SerialName("код") val id: Long,
    @SerialName("кодГруппы") val groupId: Long? = null,
    @SerialName("группа") val groupName: String? = null,
    @SerialName("учебныйГод") val year: String? = null,
    @SerialName("дата") val day: String? = null,
    @SerialName("датаНачала") val start: String? = null,
    @SerialName("датаОкончания") val end: String? = null,
    @SerialName("начало") val startTime: String? = null,
    @SerialName("конец") val endTime: String? = null,
    @SerialName("номерЗанятия") val number: Int? = null,
    @SerialName("номерПодгруппы") val subgroup: Int? = null,
    @SerialName("дисциплина") val subject: String? = null,
    @SerialName("преподаватель") val teacher: String? = null,
    @SerialName("аудитория") val room: String? = null,
    @SerialName("замена") val replacement: Boolean? = null,
    @SerialName("элементГрафика") val graphEntry: Boolean? = null,
    @SerialName("элементЦиклРасписания") val cycleEntry: Boolean? = null,
    @SerialName("типНедели") val weekType: Int? = null,
)
