package com.telehex.keyboard.ime

import android.text.InputType
import com.telehex.typing.ContactField
import org.junit.Assert.assertEquals
import org.junit.Test

class ContactFieldPolicyTest {
    private fun text(flags: Int) = ContactFieldPolicy.of(InputType.TYPE_CLASS_TEXT or flags)

    @Test fun declaredContactFieldsAreRecognised() {
        assertEquals(ContactField.PHONE, ContactFieldPolicy.of(InputType.TYPE_CLASS_PHONE))
        assertEquals(ContactField.NUMBER, ContactFieldPolicy.of(InputType.TYPE_CLASS_NUMBER))
        assertEquals(ContactField.EMAIL, text(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS))
        assertEquals(ContactField.EMAIL, text(InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS))
        assertEquals(ContactField.TEXT, text(InputType.TYPE_TEXT_FLAG_MULTI_LINE))
    }

    @Test fun secretAndOptedOutFieldsAreNeverUsed() {
        for (flags in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)) {
            assertEquals(ContactField.NONE, text(flags))
        }
        for (type in listOf(InputType.TYPE_NULL, InputType.TYPE_CLASS_DATETIME,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)) assertEquals(ContactField.NONE, ContactFieldPolicy.of(type))
    }
}
