package com.yash.jarvis

import com.yash.jarvis.memory.SensitiveDataFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensitiveDataFilterTest {
    @Test fun password() = assertTrue(SensitiveDataFilter.isSensitive("my instagram password is tiger123"))
    @Test fun otp() = assertTrue(SensitiveDataFilter.isSensitive("OTP is 482913"))
    @Test fun upiPin() = assertTrue(SensitiveDataFilter.isSensitive("remember my UPI pin 4455"))
    @Test fun card() = assertTrue(SensitiveDataFilter.isSensitive("card 4111 1111 1111 1111"))
    @Test fun hindi() = assertTrue(SensitiveDataFilter.isSensitive("मेरा पासवर्ड याद रखो"))
    @Test fun normalPreference() = assertFalse(SensitiveDataFilter.isSensitive("I prefer Hinglish replies"))
    @Test fun normalNumber() = assertFalse(SensitiveDataFilter.isSensitive("my favourite number is 7"))
    @Test fun redactOtp() = assertEquals("your otp is [redacted]", SensitiveDataFilter.redact("your otp is 123456"))
    @Test fun noRedactNormal() = assertEquals("call me at 6 pm", SensitiveDataFilter.redact("call me at 6 pm"))
}
