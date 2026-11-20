package com.mmrota.data.db

import androidx.room.TypeConverter
import com.mmrota.data.model.Platform
import java.time.LocalDate

class Converters {
    @TypeConverter
    fun fromPlatform(platform: Platform?): String? = platform?.id

    @TypeConverter
    fun toPlatform(value: String?): Platform? = value?.let { Platform.fromString(it) }

    @TypeConverter
    fun fromLocalDate(date: LocalDate?): String? = date?.toString()

    @TypeConverter
    fun toLocalDate(value: String?): LocalDate? = value?.let { LocalDate.parse(it) }
}
