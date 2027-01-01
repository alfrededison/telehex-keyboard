package com.telehex.typing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipEntitiesTest {
    private fun found(text: String, field: ClipField = ClipField.TEXT) = ClipEntities.offers(ClipEntities.find(text), field)

    private fun check(text: String, vararg expected: String) = assertEquals(text, expected.toList(), found(text))

    @Test
    fun findsEmailsAndNumbersInOrder() {
        check("Chị Lan: lan.nguyen+work@cong-ty.com.vn, sđt 0912 345 678.", "lan.nguyen+work@cong-ty.com.vn", "0912 345 678")
        check("SĐT:0912345678\nmail:<a_b@x.io>", "0912345678", "a_b@x.io")
        // Số trong email không tách riêng
        check("user12345@gmail.com", "user12345@gmail.com")
        check("không có gì @ đây, a@b", *emptyArray())
    }

    @Test
    fun readsPhoneNumbersAsWritten() {
        for (phone in listOf("0912345678", "0912 345 678", "0912.345.678", "09-1234-5678", "0912 - 345 - 678", "+84912345678",
            "+84 912 345 678", "+84 912345678", "(028) 3823 4567", "028 38234567", "+1 (415) 555-2671", "1900 1234", "1800 599 920",
            "84 912 345 678", "84 28 3823 4567",
            "0912\u00A0345\u00A0678")) {
            check("Gọi $phone nhé", phone)
            check(phone, phone)
        }
        check("(0912345678)", "0912345678")
        check("(+84912345678)", "+84912345678")
    }

    @Test
    fun separatesNeighbouringNumbers() {
        check("0912345678 0987654321", "0912345678", "0987654321")
        check("0912 345 678 0987 654 321", "0912 345 678", "0987 654 321")
        check("0912345678/0987654321", "0912345678", "0987654321")
        check("0912345678,0987654321", "0912345678", "0987654321")
        check("0912345678 - 0987654321", "0912345678", "0987654321")
        check("0912345678 5 cái", "0912345678")
        check("Số 12 0912 345 678", "0912 345 678")
        check("0912345678 (123456)", "0912345678", "123456")
    }

    @Test
    fun readsCodesAccountsAndAmounts() {
        check("Mã OTP của bạn là 4821, hết hạn sau 5 phút", "4821")
        check("G-123456 is your code", "123456")
        check("code: 123 456", "123 456")
        check("STK 19031234567890 Techcombank", "19031234567890")
        check("Thẻ 9704 1234 5678 9012", "9704 1234 5678 9012")
        check("CCCD 001 095 001 234", "001 095 001 234")
        check("Chuyển 1.500.000đ", "1.500.000")
        check("Chuyển 1500000VND", "1500000")
        check("$1,500,000", "1,500,000")
        check("Chuyển 500000d", "500000")
        check("STK 1234 5678", "1234 5678")
        check("giá 1000-3000", "1000", "3000")
        check("2025 2026", *emptyArray())
        check("500000đồng", "500000")
    }

    @Test
    fun keepsAccountsAndBranchTaxIdsWhole() {
        check("VCB 0011 001 234567", "0011 001 234567")
        check("0451.000.123456", "0451.000.123456")
        check("0011 0012 34567", "0011 0012 34567")
        check("MST 0101234567-001", "0101234567-001")
        check("0912345678-123456", "0912345678", "123456")
        check("0912 345 678 500k", "0912 345 678", "500k")
    }

    @Test
    fun dropsTheTrunkZeroAfterACountryCode() {
        for (phone in listOf("+84(0)912345678", "+84 (0) 912 345 678", "+84 (0)912 345 678")) {
            check(phone, phone)
            assertEquals(listOf("+84912345678"), found(phone, ClipField.PHONE))
        }
        assertEquals(listOf("0912345678"), found("(0) 912 345 678", ClipField.PHONE))
    }

    @Test
    fun endsEmailsBeforeTheNextSentence() {
        check("a@b.com.Xin chào", "a@b.com")
        check("a@b.com.vn.Cam on", "a@b.com.vn")
        // Viết hoa từ đầu thì là cách viết của chính địa chỉ đó
        for (email in listOf("Lan@Gmail.Com", "a@b.Com", "A@B.COM.VN", "a@mail.b.com")) check(email, email)
    }

    @Test
    fun keepsSpacedAmountsWhole() {
        check("Chuyển 1 500 000đ", "1 500 000")
        check("12 500 000 VND", "12 500 000")
        assertEquals(listOf("1500000"), found("Chuyển 1 500 000đ", ClipField.NUMBER))
    }

    @Test
    fun readsThousandsWrittenWithK() {
        check("Áo 500k, quần 1.200K", "500k", "1.200K")
        assertEquals(listOf("500000", "1200000"), found("Áo 500k, quần 1.200K", ClipField.NUMBER))
        check("0912345678 500k", "0912345678", "500k")
        check("0912 345 678 - 500k", "0912 345 678", "500k")
        for (text in listOf("100-500k", "4k", "10kg", "1.5k", "12.50k", "050k")) check(text, *emptyArray())
    }

    @Test
    fun doesNotCutEmailsAtAccentedLetters() {
        check("nguyễn@gmail.com", *emptyArray())
        check("nguye\u0302\u0303@gmail.com nguye\u0302\u0303n@gmail.com", *emptyArray())
        check("Gửi:n@gmail.com", "n@gmail.com")
    }

    @Test
    fun ignoresDatesDecimalsLinksAndCodes() {
        for (text in listOf("15/01/2026 12:30", "2026-01-15", "01.02.2026", "tháng 5/2026", "năm 2026", "1234.56", "1,234.56", "3.14159265",
            "192.168.1.1", "https://x.com/orders/123456?e=99999", "www.x.com/123456", "ABC123456", "123456ABC", "id_123456", "12 cái", "")) {
            check(text, *emptyArray())
        }
        check("9:05 912345678", "912345678")
    }

    @Test
    fun adaptsToTheField() {
        val text = "a@b.com, +84 912-345-678, 1.500.000đ"
        assertEquals(listOf("a@b.com", "+84 912-345-678", "1.500.000"), found(text))
        assertEquals(listOf("a@b.com"), found(text, ClipField.EMAIL))
        assertEquals(listOf("+84912345678", "1500000"), found(text, ClipField.PHONE))
        assertEquals(listOf("84912345678", "1500000"), found(text, ClipField.NUMBER))
    }

    @Test
    fun dropsDuplicatesAndLimitsTheList() {
        check("A@b.com a@b.com 0912345678 0912 345 678", "A@b.com", "0912345678")
        assertEquals(ClipEntities.MAX_ENTITIES, found((10000..10020).joinToString("\n")).size)
        // Giới hạn tính theo ô: sáu số đứng trước không che mất email
        assertEquals(listOf("a@b.com"), found((10000..10020).joinToString("\n") + "\na@b.com", ClipField.EMAIL))
    }

    @Test
    fun staysFastOnLongText() {
        for (text in listOf("a".repeat(10_000), "a.".repeat(5_000), "1 ".repeat(5_000), "1".repeat(10_000), "a@" + "b.".repeat(4_999), "a@".repeat(5_000))) {
            val start = System.nanoTime()
            found(text)
            assertTrue("${text.take(4)}…", System.nanoTime() - start < 1_000_000_000)
        }
        check("0912345678 " + "a".repeat(ClipEntities.MAX_TEXT), *emptyArray())
    }
}
