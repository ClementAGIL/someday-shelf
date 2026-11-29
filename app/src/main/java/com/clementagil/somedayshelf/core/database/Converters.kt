package com.clementagil.somedayshelf.core.database

import androidx.room.TypeConverter
import kotlinx.serialization.json.Json

/** Room type converters. Enums are stored by name natively by Room and need none. */
class Converters {
    @TypeConverter
    fun stringListToJson(value: List<String>): String = Json.encodeToString(value)

    @TypeConverter
    fun jsonToStringList(value: String): List<String> =
        runCatching { Json.decodeFromString<List<String>>(value) }.getOrDefault(emptyList())
}
