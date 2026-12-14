package com.bykite.mortisespace.mortisecore

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.bykite.mortisespace.mortisecore.BlueprintImportErrorCode.*

enum class BlueprintImportErrorCode {
    EMPTY_INPUT, PAYLOAD_TOO_LARGE, INVALID_JSON, UNSUPPORTED_SCHEMA, INVALID_UNITS,
    UNKNOWN_JOINT_TYPE, MISSING_FIELD, INVALID_FIELD_TYPE, OUT_OF_RANGE,
}

data class ImportedBlueprint(
    val schema: String, val jointType: JointType, val params: JointParams,
    val displayNameZh: String, val warnings: List<String> = emptyList(),
)

sealed class BlueprintImportResult {
    data class Success(val blueprint: ImportedBlueprint) : BlueprintImportResult()
    data class Failure(val code: BlueprintImportErrorCode, val messageZh: String) : BlueprintImportResult()
}

object MortiseBlueprintImporter {
    const val MAX_JSON_BYTES = 262_144

    private class Invalid(val code: BlueprintImportErrorCode, val reason: String) : Exception()

    fun importJson(rawJson: String): BlueprintImportResult {
        if (rawJson.length > MAX_JSON_BYTES || rawJson.toByteArray().size > MAX_JSON_BYTES)
            return BlueprintImportResult.Failure(PAYLOAD_TOO_LARGE, "蓝图超过 256 KiB")
        if (rawJson.isBlank()) return BlueprintImportResult.Failure(EMPTY_INPUT, "蓝图为空")
        return try {
            // JsonParser in Gson 2.10 enables lenient mode; validate syntax before building its tree.
            JsonReader(rawJson.reader()).use {
                validateValue(it, 0)
                require(it.peek() == JsonToken.END_DOCUMENT)
            }
            val root = JsonParser.parseString(rawJson)
            if (!root.isJsonObject) throw Invalid(INVALID_FIELD_TYPE, "蓝图顶层必须是对象")
            val obj = root.asJsonObject
            val schema = obj.text("schema")
            if (schema != "mortise.v1") throw Invalid(UNSUPPORTED_SCHEMA, "不支持的蓝图版本")
            if (obj.has("units") && obj.text("units") != "mm") throw Invalid(INVALID_UNITS, "单位必须是 mm")
            val id = obj.text("jointType")
            val type = JointType.entries.find { it.id == id } ?: throw Invalid(UNKNOWN_JOINT_TYPE, "未知木构类型")
            val node = obj.required("params")
            if (!node.isJsonObject) throw Invalid(INVALID_FIELD_TYPE, "params 必须是对象")
            val params = with(node.asJsonObject) {
                JointParams(
                    number("beamWidthMm", JointParams.MIN_BEAM_WIDTH_MM, JointParams.MAX_BEAM_WIDTH_MM),
                    number("tenonLengthRatio", JointParams.MIN_TENON_RATIO, JointParams.MAX_TENON_RATIO),
                    number("dovetailAngleDeg", JointParams.MIN_DOVETAIL_DEG, JointParams.MAX_DOVETAIL_DEG),
                    number("toleranceMm", JointParams.MIN_TOLERANCE_MM, JointParams.MAX_TOLERANCE_MM),
                )
            }
            val name = if (obj.has("displayNameZh")) obj.text("displayNameZh") else type.displayNameZh
            BlueprintImportResult.Success(ImportedBlueprint(schema, type, params, name))
        } catch (e: Invalid) {
            BlueprintImportResult.Failure(e.code, e.reason)
        } catch (_: Exception) {
            BlueprintImportResult.Failure(INVALID_JSON, "蓝图 JSON 格式错误")
        }
    }

    private fun validateValue(reader: JsonReader, depth: Int) {
        require(depth <= 64)
        when (reader.peek()) {
            JsonToken.BEGIN_OBJECT -> {
                reader.beginObject()
                val names = hashSetOf<String>()
                while (reader.hasNext()) {
                    require(names.add(reader.nextName()))
                    validateValue(reader, depth + 1)
                }
                reader.endObject()
            }
            JsonToken.BEGIN_ARRAY -> {
                reader.beginArray()
                while (reader.hasNext()) validateValue(reader, depth + 1)
                reader.endArray()
            }
            else -> reader.skipValue()
        }
    }

    private fun JsonObject.required(key: String) = get(key) ?: throw Invalid(MISSING_FIELD, "缺少字段 $key")

    private fun JsonObject.text(key: String): String {
        val value = required(key)
        if (!value.isJsonPrimitive || !value.asJsonPrimitive.isString) throw Invalid(INVALID_FIELD_TYPE, "$key 必须为字符串")
        return value.asString
    }

    private fun JsonObject.number(key: String, min: Float, max: Float): Float {
        val value = required(key)
        if (!value.isJsonPrimitive || !value.asJsonPrimitive.isNumber) throw Invalid(INVALID_FIELD_TYPE, "$key 必须为数值")
        val n = value.asFloat
        if (!n.isFinite() || n < min - 1e-3f || n > max + 1e-3f)
            throw Invalid(OUT_OF_RANGE, "$key 超出允许范围 [$min, $max]")
        return n.coerceIn(min, max)
    }
}

data class BlueprintPreset(val id: String, val titleZh: String, val subtitleZh: String, val json: String)

object MortiseBlueprintPresets {
    private fun preset(type: JointType, title: String, subtitle: String, p: JointParams) = BlueprintPreset(
        type.id, title, subtitle,
        """{"schema":"mortise.v1","units":"mm","jointType":"${type.id}","displayNameZh":"$title",
            "params":{"beamWidthMm":${p.beamWidthMm},"tenonLengthRatio":${p.tenonLengthRatio},
            "dovetailAngleDeg":${p.dovetailAngleDeg},"toleranceMm":${p.toleranceMm}}}""",
    )

    val all = listOf(
        preset(JointType.ZONGJIAO_CORNER, "明式紧配粽角榫", "三向交接，间隙 0.05 mm", JointParams(42f, 0.9f, 14f, 0.05f)),
        preset(JointType.DOVETAIL, "FDM 打印半暗燕尾匣", "留出 0.35 mm 打印间隙", JointParams(32f, 0.8f, 12f, 0.35f)),
        preset(JointType.SONG_DOUGONG, "宋式微缩斗拱", "24 mm 截面，逐层拆解", JointParams(24f)),
        preset(JointType.LUBAN_LOCK_6, "教学六柱鲁班锁", "寻找第一根钥匙柱", JointParams()),
    )
}
