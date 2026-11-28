package com.yash.jarvis.automation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.yash.jarvis.router.ActionResult

data class Contact(val name: String, val phone: String)

class Messaging(private val context: Context, private val apps: AppLauncher) {

    fun hasContactsPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun findContacts(name: String, limit: Int = 5): List<Contact> {
        if (!hasContactsPermission()) return emptyList()
        val out = mutableListOf<Contact>()
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val proj = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        val sel = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        context.contentResolver.query(uri, proj, sel, arrayOf("%${name.trim()}%"), null)?.use { c ->
            while (c.moveToNext() && out.size < limit * 3) {
                out += Contact(c.getString(0) ?: "", c.getString(1) ?: "")
            }
        }
        val q = name.lowercase().trim()
        return out.distinctBy { it.phone.filter(Char::isDigit).takeLast(10) }
            .sortedBy { if (it.name.lowercase() == q) 0 else if (it.name.lowercase().startsWith(q)) 1 else 2 }
            .take(limit)
    }

    fun findContactResult(name: String): ActionResult {
        if (!hasContactsPermission()) return ActionResult(false, "I need Contacts permission to find people. You can grant it in the Permissions screen.")
        val list = findContacts(name)
        if (list.isEmpty()) return ActionResult(false, "I couldn't find a contact named $name.")
        return ActionResult(
            true,
            "Found ${list.size} contact${if (list.size > 1) "s" else ""}: " + list.joinToString { it.name } + ".",
            mapOf("contacts" to list.map { mapOf("name" to it.name, "phone" to it.phone) })
        )
    }

    /** Resolves a contact for a WhatsApp draft. Does NOT send anything. */
    fun resolveForWhatsApp(name: String): Pair<Contact?, String?> {
        val digits = name.filter(Char::isDigit)
        if (digits.length >= 10) return Contact(name, digits) to null
        if (!hasContactsPermission()) return null to "I need Contacts permission to find $name."
        val list = findContacts(name)
        return when {
            list.isEmpty() -> null to "I couldn't find $name in your contacts."
            else -> list.first() to null
        }
    }

    /**
     * Opens WhatsApp with the message typed into the chat. The user presses Send themselves,
     * so nothing is ever sent without them seeing it.
     */
    fun openWhatsAppDraft(contact: Contact, message: String): ActionResult {
        val pkg = when {
            apps.isInstalled("com.whatsapp") -> "com.whatsapp"
            apps.isInstalled("com.whatsapp.w4b") -> "com.whatsapp.w4b"
            else -> return ActionResult(false, "WhatsApp isn't installed on this phone.")
        }
        var phone = contact.phone.filter(Char::isDigit)
        if (phone.length == 10) phone = "91$phone" // default to India country code
        if (phone.startsWith("0") && phone.length == 11) phone = "91" + phone.drop(1)
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=$phone&text=" + Uri.encode(message))
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ActionResult(true, "Message to ${contact.name} is ready in WhatsApp. Tap send when you're happy with it.")
        } catch (e: Exception) {
            ActionResult(false, "I couldn't open WhatsApp.")
        }
    }
}
