package com.aura.agent

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

data class ResolvedContact(val name: String, val phone: String)

object ContactResolver {

    private val hindiAliases: Map<String, List<String>> = mapOf(
        "मम्मी" to listOf("mom", "mummy", "maa", "mother", "amma", "mata", "मम्मी", "माँ", "मां"),
        "माँ" to listOf("mom", "mummy", "maa", "mother", "amma", "मम्मी", "माँ"),
        "mom" to listOf("mom", "mummy", "maa", "mother", "amma", "मम्मी", "माँ"),
        "mummy" to listOf("mom", "mummy", "maa", "mother", "मम्मी"),
        "पापा" to listOf("dad", "papa", "father", "baba", "pitaji", "पापा", "पिताजी"),
        "papa" to listOf("dad", "papa", "father", "पापा"),
        "dad" to listOf("dad", "papa", "father", "पापा"),
        "भाई" to listOf("bhai", "brother", "bhaiya", "bro", "भाई", "भैया"),
        "भैया" to listOf("bhaiya", "bhai", "brother", "भाई", "भैया"),
        "दीदी" to listOf("didi", "sister", "sis", "दीदी", "बहन"),
        "दोस्त" to listOf("friend", "dost", "दोस्त")
    )

    fun extractPhoneNumber(raw: String): String? {
        val compact = raw.replace(Regex("[^+0-9]"), "")
        val match = Regex("(\\+?\\d{10,13})").find(compact)
        return match?.value
    }

    fun resolveFromQuery(ctx: Context, rawQuery: String): ResolvedContact? {
        val lowered = rawQuery.lowercase().trim()
        val hasPerm = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

        if (hasPerm) {
            val all = loadDeviceContacts(ctx)
            // 1. Direct name substring match
            for (c in all) {
                val n = c.name.lowercase()
                if (n.length >= 2 && lowered.contains(n)) return c
            }
            // 2. First-name match
            for (c in all) {
                val first = c.name.lowercase().split(" ").firstOrNull() ?: continue
                if (first.length >= 3 && lowered.contains(first)) return c
            }
            // 3. Hindi / English family alias match
            for ((trigger, targets) in hindiAliases) {
                if (lowered.contains(trigger)) {
                    for (c in all) {
                        val n = c.name.lowercase()
                        if (targets.any { t -> n.contains(t) }) return c
                    }
                }
            }
        }

        // 4. Fallback: spoken digits in command
        val digits = extractPhoneNumber(rawQuery)
        if (digits != null) return ResolvedContact(digits, digits)
        return null
    }

    private fun loadDeviceContacts(ctx: Context): List<ResolvedContact> {
        val out = mutableListOf<ResolvedContact>()
        val cursor = ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            null,
            null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
        ) ?: return out

        cursor.use {
            val nameIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (it.moveToNext() && out.size < 400) {
                val name = if (nameIdx >= 0) it.getString(nameIdx)?.trim() ?: "" else ""
                val num = if (numIdx >= 0) it.getString(numIdx)?.replace(Regex("[^+0-9]"), "") ?: "" else ""
                if (name.isNotEmpty() && num.length >= 5) {
                    out.add(ResolvedContact(name, num))
                }
            }
        }
        return out
    }
}
