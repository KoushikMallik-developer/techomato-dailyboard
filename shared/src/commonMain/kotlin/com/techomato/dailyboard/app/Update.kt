package com.techomato.dailyboard.app

import com.techomato.dailyboard.data.AppJson
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The newest Android build, as `download/latest.json` on the web site names it. */
data class Update(val code: Int, val name: String)

/** The build the version file names, when it is newer than [have]. Throws when the text is not a version file. */
fun newerBuild(manifest: String, have: Int): Update? {
    val j = AppJson.parseToJsonElement(manifest).jsonObject
    val code = j.getValue("versionCode").jsonPrimitive.content.toInt()
    return if (code > have) Update(code, j.getValue("versionName").jsonPrimitive.content) else null
}
