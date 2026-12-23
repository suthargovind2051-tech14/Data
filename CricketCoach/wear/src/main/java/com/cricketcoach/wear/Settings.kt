package com.cricketcoach.wear

import android.content.Context
import com.cricketcoach.core.BallEvent
import com.cricketcoach.core.Config
import com.cricketcoach.core.Json

/** Player profile and calibration, synced from the phone app. */
object Settings {
    private const val P = "cc_settings"

    /** goes up whenever anything here changes, so open screens and a running session pick it up */
    val changes = kotlinx.coroutines.flow.MutableStateFlow(0)
    private fun changed(ctx: Context) { changes.value++; SessionService.refresh(ctx) }

    fun config(ctx: Context): Config {
        val p = ctx.getSharedPreferences(P, Context.MODE_PRIVATE)
        return Config().apply {
            watchOnLeftWrist = p.getBoolean("leftWrist", true)
            rightHandedBatter = p.getBoolean("rightHanded", true)
            rightArmBowler = p.getBoolean("rightArm", true)
            heightM = p.getFloat("heightM", 1.75f).toDouble()
            batLeverM = p.getFloat("batLeverM", 1.18f).toDouble()
            armLengthM = p.getFloat("armLengthM", 0f).toDouble()
            paceFactor = p.getFloat("paceFactor", 1.42f).toDouble()
            batSpeedFactor = p.getFloat("batSpeedFactor", 1.0f).toDouble()
            countMisses = p.getBoolean("countMisses", true)
            shotModel = com.cricketcoach.core.ShotModel.load(p.getString("shotModel", null))
        }
    }

    /** the player corrected a shot on the phone: move that shot's centre toward this swing */
    fun learnShot(ctx: Context, json: String) {
        val o = Json.parse(json)
        val shot = try { BallEvent.Shot.valueOf(o.str("shot", "")) } catch (e: IllegalArgumentException) { return }
        learn(ctx, shot, o.num("plane", 0.0), o.num("speed", 20.0))
    }
    fun learn(ctx: Context, shot: BallEvent.Shot, plane: Double, speed: Double) { val m = config(ctx).shotModel; m.learn(shot, plane, speed); saveModel(ctx, m) }
    fun saveModel(ctx: Context, m: com.cricketcoach.core.ShotModel) { ctx.getSharedPreferences(P, Context.MODE_PRIVATE).edit().putString("shotModel", m.save()).apply(); changed(ctx); tellModel(ctx) }
    fun resetShots(ctx: Context) { ctx.getSharedPreferences(P, Context.MODE_PRIVATE).edit().remove("shotModel").apply(); changed(ctx); tellModel(ctx) }

    // ---- what the watch has learned; the phone keeps a copy for its backup ----
    fun stride(ctx: Context) = ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getFloat("stride", 1f).toDouble()
    fun saveStride(ctx: Context, v: Double) { if (Math.abs(v - stride(ctx)) < 1e-3) return; ctx.getSharedPreferences(P, Context.MODE_PRIVATE).edit().putFloat("stride", v.toFloat()).apply(); tellModel(ctx) }
    fun tellModel(ctx: Context) = PhoneLink.post(ctx, "/cc/model", "{\"shots\":\"${ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getString("shotModel", "") ?: ""}\",\"stride\":${stride(ctx)}}")
    /** from a backup on the phone. What this watch has already learned by itself is newer, so it wins */
    fun restoreModel(ctx: Context, json: String) {
        val o = Json.parse(json); val p = ctx.getSharedPreferences(P, Context.MODE_PRIVATE)
        val m = com.cricketcoach.core.ShotModel.load(o.str("shots", ""))
        if (config(ctx).shotModel.learnedShots() == 0 && m.learnedShots() > 0) p.edit().putString("shotModel", m.save()).apply()
        val k = o.num("stride", 1.0); if (stride(ctx) == 1.0 && k in 0.7..1.4) p.edit().putFloat("stride", k.toFloat()).apply()
        changed(ctx); tellModel(ctx)
    }
    fun gps(ctx: Context) = ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getBoolean("gps", true)

    fun setupDone(ctx: Context) = ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getBoolean("setupDone", false)
    fun leftWrist(ctx: Context) = ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getBoolean("leftWrist", true)
    fun countMisses(ctx: Context) = ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getBoolean("countMisses", true)

    /** answers from the on-watch setup; also sent to the phone so both apps agree */
    fun saveProfile(ctx: Context, leftWrist: Boolean, rightHanded: Boolean, rightArm: Boolean) {
        ctx.getSharedPreferences(P, Context.MODE_PRIVATE).edit()
            .putBoolean("leftWrist", leftWrist).putBoolean("rightHanded", rightHanded).putBoolean("rightArm", rightArm)
            .putBoolean("setupDone", true).apply()
        changed(ctx); PhoneLink.post(ctx, "/cc/profile", profileJson(ctx))
    }
    fun setCountMisses(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(P, Context.MODE_PRIVATE).edit().putBoolean("countMisses", on).apply()
        changed(ctx); PhoneLink.post(ctx, "/cc/profile", profileJson(ctx)) // otherwise the phone's next sync would switch it back
    }
    fun profileJson(ctx: Context): String {
        val c = config(ctx)
        return "{\"leftWrist\":${c.watchOnLeftWrist},\"rightHanded\":${c.rightHandedBatter},\"rightArm\":${c.rightArmBowler},\"countMisses\":${c.countMisses}}"
    }

    fun lightTheme(ctx: Context) = ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getBoolean("light", false)
    fun record(ctx: Context) = ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getBoolean("record", true)
    fun haptics(ctx: Context) = ctx.getSharedPreferences(P, Context.MODE_PRIVATE).getBoolean("haptics", true)

    /** apply a settings message from the phone: flat JSON */
    fun apply(ctx: Context, json: String) {
        val o = Json.parse(json)
        ctx.getSharedPreferences(P, Context.MODE_PRIVATE).edit().apply {
            putBoolean("leftWrist", o.bool("leftWrist", true))
            putBoolean("rightHanded", o.bool("rightHanded", true))
            putBoolean("rightArm", o.bool("rightArm", true))
            putFloat("heightM", o.num("heightM", 1.75).toFloat())
            putFloat("batLeverM", o.num("batLeverM", 1.18).toFloat())
            putFloat("armLengthM", o.num("armLengthM", 0.0).toFloat())
            putFloat("paceFactor", o.num("paceFactor", 1.42).toFloat())
            putFloat("batSpeedFactor", o.num("batSpeedFactor", 1.0).toFloat())
            putBoolean("light", o.bool("light", false))
            putBoolean("haptics", o.bool("haptics", true))
            putBoolean("countMisses", o.bool("countMisses", true))
            putBoolean("record", o.bool("record", true))
            putBoolean("gps", o.bool("gps", true))
            putBoolean("setupDone", true)
        }.apply()
        changed(ctx)
    }
}
