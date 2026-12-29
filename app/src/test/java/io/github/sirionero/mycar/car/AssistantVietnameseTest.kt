package io.github.sirionero.mycar.car

import io.github.sirionero.mycar.speech.VoiceLanguage.VI
import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantVietnameseTest {

    private fun heard(vararg pairs: Pair<String, String>) {
        for ((said, command) in pairs) assertEquals(said, command, AssistantLanguage.toEnglish(said, VI))
    }

    @Test
    fun `common commands are understood`() = heard(
        "Chỉ đường đến Hà Nội" to "navigate to hà nội",
        "Gọi cho mẹ" to "call mẹ",
        "Gọi lại" to "call back",
        "Bài tiếp theo" to "next",
        "Tạm dừng" to "pause",
        "Phát Sơn Tùng" to "play sơn tùng",
        "Mở cài đặt" to "open settings",
        "Mấy giờ rồi?" to "what time is it",
        "Thời tiết thế nào?" to "what's the weather",
        "Khi nào tôi đến nơi?" to "when do i arrive",
        "Đọc tin nhắn của tôi" to "read my messages",
    )

    @Test
    fun `fuel price and news queries pass through to AI brain`() = heard(
        "Giá xăng hôm nay" to "giá xăng hôm nay",
        "Xem tin tức giá xăng hôm nay" to "xem tin tức giá xăng hôm nay",
    )
}
