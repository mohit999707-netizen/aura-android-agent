package com.aura.agent

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class AuraOutcome {
    abstract val speech: String
    abstract val title: String

    data class PendingCall(
        override val title: String,
        override val speech: String,
        val contact: ResolvedContact,
        val execute: () -> Unit
    ) : AuraOutcome()

    data class PendingSms(
        override val title: String,
        override val speech: String,
        val contact: ResolvedContact,
        val message: String,
        val isWhatsApp: Boolean,
        val execute: () -> Unit
    ) : AuraOutcome()

    data class Info(
        override val title: String,
        override val speech: String
    ) : AuraOutcome()
}

object CommandProcessor {

    private val devanagariRe = Regex("[\\u0900-\\u097F]")
    private val hinglishRe = Regex(
        "\\b(kya|kab|kaise|batao|karo|hai|nahi|yaad|suryast|suryoday|bhejo|lagao|namaste|mein|ko|se|ki)\\b",
        RegexOption.IGNORE_CASE
    )

    fun isHindi(text: String, preferredLang: String): Boolean {
        return when (preferredLang) {
            "hi-IN" -> true
            "en-IN" -> false
            else -> devanagariRe.containsMatchIn(text)
        }
    }

    private fun isHinglish(text: String, preferredLang: String): Boolean {
        return preferredLang == "hinglish" || (preferredLang == "auto" && hinglishRe.containsMatchIn(text))
    }

    fun process(ctx: Context, rawText: String): AuraOutcome {
        val raw = rawText.trim()
        val pref = AuraPrefs.getLanguage(ctx)
        val hi = isHindi(raw, pref)
        val hgl = !hi && isHinglish(raw, pref)

        fun pick(hiTxt: String, hglTxt: String, enTxt: String) = when {
            hi -> hiTxt
            hgl -> hglTxt
            else -> enTxt
        }

        // 1. Call command
        if (Regex("(call|phone|dial|ring|कॉल|फोन लगा|फ़ोन लगा|फोन कर|फ़ोन कर|डायल)", RegexOption.IGNORE_CASE).containsMatchIn(raw)) {
            val contact = ContactResolver.resolveFromQuery(ctx, raw)
            if (contact != null) {
                val speech = pick(
                    "${contact.name} को कॉल लगा रहा हूँ।",
                    "${contact.name} ko call laga raha hoon.",
                    "Calling ${contact.name}."
                )
                return AuraOutcome.PendingCall(
                    title = pick("कॉल: ${contact.name}", "Call: ${contact.name}", "Call ${contact.name}"),
                    speech = speech,
                    contact = contact,
                    execute = { placeCall(ctx, contact.phone) }
                )
            }
            return AuraOutcome.Info(
                title = pick("संपर्क नहीं मिला", "Contact nahi mila", "Contact not found"),
                speech = pick(
                    "कॉल करने के लिए नाम या 10 अंकों का नंबर स्पष्ट बोलें, और Contacts अनुमति दें।",
                    "Call karne ke liye contact name ya 10-digit number bolein aur Contacts permission allow karein.",
                    "Please say a saved contact name or 10-digit number, and allow Contacts permission."
                )
            )
        }

        // 2. SMS / WhatsApp command
        if (Regex("(whatsapp|sms|message|msg|मैसेज|संदेश|व्हाट्सएप|व्हाट्सऐप)", RegexOption.IGNORE_CASE).containsMatchIn(raw)) {
            val isWa = Regex("(whatsapp|व्हाट्सएप|व्हाट्सऐप)", RegexOption.IGNORE_CASE).containsMatchIn(raw)
            val contact = ContactResolver.resolveFromQuery(ctx, raw)
            if (contact != null) {
                val msg = extractMessageBody(raw, contact.name)
                val speech = pick(
                    "${contact.name} को ${if (isWa) "व्हाट्सएप" else "मैसेज"} भेज रहा हूँ।",
                    "${contact.name} ko ${if (isWa) "WhatsApp" else "SMS"} bhej raha hoon.",
                    "Sending ${if (isWa) "WhatsApp" else "SMS"} to ${contact.name}."
                )
                return AuraOutcome.PendingSms(
                    title = "${if (isWa) "WhatsApp" else "SMS"}: ${contact.name}",
                    speech = speech,
                    contact = contact,
                    message = msg,
                    isWhatsApp = isWa,
                    execute = {
                        if (isWa) openWhatsApp(ctx, contact.phone, msg)
                        else sendSms(ctx, contact.phone, msg)
                    }
                )
            }
            return AuraOutcome.Info(
                title = pick("संपर्क नहीं मिला", "Contact nahi mila", "Contact not found"),
                speech = pick(
                    "मैसेज के लिए नाम या नंबर दोबारा बोलें।",
                    "Message ke liye contact name ya number bolein.",
                    "Please say a contact name or phone number to message."
                )
            )
        }

        // 3. Sunrise / Sunset
        if (Regex("(sunset|sunrise|suryast|suryoday|सूर्यास्त|सूर्योदय|सनसेट|सनराइज)", RegexOption.IGNORE_CASE).containsMatchIn(raw)) {
            val loc = getLastLocation(ctx)
            if (loc != null) {
                val solar = SolarCalculator.calculate(loc.first, loc.second)
                return AuraOutcome.Info(
                    title = "☀️ ${solar.sunriseText} · 🌇 ${solar.sunsetText}",
                    speech = pick(
                        "आपकी लोकेशन पर आज सूर्योदय ${solar.sunriseText} और सूर्यास्त ${solar.sunsetText} बजे है।",
                        "Aapki location par aaj sunrise ${solar.sunriseText} aur sunset ${solar.sunsetText} hai.",
                        "Today at your location, sunrise is ${solar.sunriseText} and sunset is ${solar.sunsetText}."
                    )
                )
            }
            return AuraOutcome.Info(
                title = pick("लोकेशन आवश्यक", "Location chahiye", "Location needed"),
                speech = pick(
                    "कृपया पहले लोकेशन अनुमति चालू करें।",
                    "Please pehle location permission allow karein.",
                    "Please allow location permission first to calculate sunrise and sunset."
                )
            )
        }

        // 4. Time query
        if (Regex("(time|samay|baje|समय|टाइम|कितने बजे)", RegexOption.IGNORE_CASE).containsMatchIn(raw)) {
            val now = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            return AuraOutcome.Info(
                title = now,
                speech = pick("अभी समय $now है।", "Abhi time $now hai.", "The time is $now.")
            )
        }

        // 5. Open full Aura web dashboard
        if (Regex("(dashboard|open web|full app|tasks|travel|डैशबोर्ड|ऐप खोलो)", RegexOption.IGNORE_CASE).containsMatchIn(raw)) {
            openWebDashboard(ctx)
            return AuraOutcome.Info(
                title = "Aura Dashboard",
                speech = pick("Aura डैशबोर्ड खोल रहा हूँ।", "Aura dashboard khol raha hoon.", "Opening Aura dashboard.")
            )
        }

        return AuraOutcome.Info(
            title = "Aura",
            speech = pick(
                "आप बोल सकते हैं: राहुल को कॉल करो, मम्मी को मैसेज भेजो कि मैं आ रहा हूँ, सूर्यास्त कब होगा, या अभी टाइम क्या है।",
                "Aap bol sakte hain: Rahul ko call karo, Mom ko message bhejo ki main aa raha hoon, sunset kab hoga, ya time kya hai.",
                "Try saying: Call Mom, SMS Rahul I am on my way, WhatsApp Dad reached, or When is sunset?"
            )
        )
    }

    private fun extractMessageBody(raw: String, contactName: String): String {
        val explicit = Regex(
            "(?:saying|that|message\\s+bhej(?:o|na)?\\s+ki|msg\\s+bhej(?:o|na)?\\s+ki|bhej(?:o|na)?\\s+ki|कि|लिखो|बोलो)[:\\s]+(.+)$",
            RegexOption.IGNORE_CASE
        ).find(raw)
        if (explicit != null) return explicit.groupValues[1].trim()

        val cleaned = raw
            .replace(Regex(Regex.escape(contactName), RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\b(whatsapp|sms|text|message|msg|send|to|ko|bhejo|bhej|bhejna|please|karo)\\b", RegexOption.IGNORE_CASE), "")
            .replace(Regex("(मैसेज|संदेश|व्हाट्सएप|व्हाट्सऐप|भेजो|करो|को)"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (cleaned.isNotEmpty()) cleaned else "Hello from Aura"
    }

    fun placeCall(ctx: Context, phone: String) {
        val clean = phone.replace(Regex("[^+0-9]"), "")
        val canDirect = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
        val intent = Intent(if (canDirect) Intent.ACTION_CALL else Intent.ACTION_DIAL).apply {
            data = Uri.parse("tel:$clean")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        ctx.startActivity(intent)
    }

    fun sendSms(ctx: Context, phone: String, message: String) {
        val clean = phone.replace(Regex("[^+0-9]"), "")
        val canDirect = ContextCompat.checkSelfPermission(ctx, Manifest.permission.SEND_SMS) ==
            PackageManager.PERMISSION_GRANTED
        if (canDirect) {
            try {
                @Suppress("DEPRECATION")
                val sms = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    ctx.getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()
                } else {
                    SmsManager.getDefault()
                }
                sms.sendTextMessage(clean, null, message, null, null)
                return
            } catch (_: Exception) {
                // fallback to composer below
            }
        }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$clean")).apply {
            putExtra("sms_body", message)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        ctx.startActivity(intent)
    }

    fun openWhatsApp(ctx: Context, phone: String, message: String) {
        val digits = phone.replace(Regex("[^0-9]"), "")
        val url = "https://wa.me/$digits?text=${Uri.encode(message)}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        ctx.startActivity(intent)
    }

    fun openWebDashboard(ctx: Context) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(AuraPrefs.getWebUrl(ctx))).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        ctx.startActivity(intent)
    }

    @SuppressLint("MissingPermission")
    fun getLastLocation(ctx: Context): Pair<Double, Double>? {
        val hasFine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return null

        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        for (p in providers) {
            val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull()
            if (loc != null) return Pair(loc.latitude, loc.longitude)
        }
        return null
    }
}
