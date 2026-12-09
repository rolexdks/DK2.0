package com.dk.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri

/** [CreatorContact] की प्रोफ़ाइल खोलना: पहले इंस्टाग्राम ऐप में, ऐप न हो तो ब्राउज़र में (वही instagram.com लिंक) */
object CreatorOpen {
    private const val IG_PKG = "com.instagram.android"

    fun open(ctx: Context): Boolean {
        val app = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/_u/${CreatorContact.IG_USER}/"))
            .setPackage(IG_PKG).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (app.resolveActivity(ctx.packageManager) != null) {
                ctx.startActivity(app)
                return true
            }
        } catch (e: Exception) {
            Quiet.note(e)
        }
        return !AppLauncher.openUrl(ctx, CreatorContact.PROFILE_URL).startsWith("ERROR")
    }
}
