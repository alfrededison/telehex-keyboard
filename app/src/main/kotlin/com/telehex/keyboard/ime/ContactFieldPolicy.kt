package com.telehex.keyboard.ime

import android.text.InputType
import com.telehex.typing.ContactField

/** Loại ô nhập đối với việc nhớ và gợi ý số điện thoại, email. */
object ContactFieldPolicy {
    fun of(inputType: Int): ContactField {
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_PHONE -> ContactField.PHONE
            InputType.TYPE_CLASS_NUMBER ->
                if (variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) ContactField.NONE else ContactField.NUMBER
            InputType.TYPE_CLASS_TEXT -> when (variation) {
                InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_URI -> ContactField.NONE
                // Ô email hay tắt gợi ý từ điển, nhưng email đã nhớ vẫn đúng chỗ
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> ContactField.EMAIL
                else -> if (inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0) ContactField.NONE else ContactField.TEXT
            }
            else -> ContactField.NONE
        }
    }
}
