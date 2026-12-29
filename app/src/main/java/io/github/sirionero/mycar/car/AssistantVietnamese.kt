package io.github.sirionero.mycar.car

/** The assistant in Vietnamese (see [AssistantLanguage]). */
internal object VietnamesePhrases : Phrasebook() {

    override val leadFillers = listOf(
        "ok mycar", "này mycar", "nay mycar", "mycar", "my car", "ok", "này", "nè", "làm ơn", "xin hãy", "hãy", "bạn ơi",
        "giúp tôi", "giúp mình", "cho tôi", "cho mình", "tôi muốn", "mình muốn", "tôi cần", "mình cần", "bây giờ",
    )
    override val tailFillers = listOf("cảm ơn bạn", "cảm ơn", "làm ơn", "nhé", "nha", "đi", "giúp tôi", "giúp mình", "ngay bây giờ")
    override val appWords = listOf(" bằng ", " với ", " trên ", " qua ")

    private val NEAR = Regex(
        "^(.+?) (?:gần nhất|gần đây|gần tôi|gần chỗ tôi|gần mình|ở gần|quanh đây|gần)((?: (?:bằng|với|trên|qua) .+)?)$",
    )

    /** "đến cây xăng gần nhất" → "the nearest cây xăng", "đến Hà Nội" → "hà nội": the place, for the map. */
    private fun place(said: String): String {
        var t = said.trim()
        t = t.replace(Regex("^(?:đến|tới|về|đi|ra|vào|ở|tại)\\s+"), "")
        t = t.replace(Regex("^(?:cái|một|chỗ|nơi|địa điểm)\\s+"), "")
        NEAR.matchEntire(t)?.let { return "the nearest " + it.groupValues[1] + it.groupValues[2] }
        return t
    }

    private fun navigate(said: String) = "navigate to " + remember(place(said), said)

    private fun who(raw: String): String = raw.trim().replace(Regex("^(?:cho|tới|đến)\\s+"), "").trim()

    private val numberType = mapOf(
        "di động" to "mobile", "điện thoại di động" to "mobile", "máy di động" to "mobile", "đi động" to "mobile",
        "nhà" to "home", "nhà riêng" to "home", "bàn" to "home", "cố định" to "home",
        "công ty" to "work", "cơ quan" to "work", "văn phòng" to "work", "chỗ làm" to "work",
    )

    private fun app(name: String) = when (name) {
        "điện thoại", "cuộc gọi" -> "phone"
        "chia sẻ màn hình", "chiếu màn hình", "phản chiếu màn hình" -> "screen sharing"
        "dữ liệu xe", "thông tin xe", "dữ liệu ô tô" -> "vehicle data"
        "cài đặt", "thiết lập" -> "settings"
        "trình duyệt", "trình duyệt web" -> "browser"
        "trò chơi", "game", "các trò chơi" -> "games"
        else -> name
    }

    private const val TYPES = "di động|điện thoại di động|máy di động|đi động|nhà riêng|nhà|bàn|cố định|công ty|cơ quan|văn phòng|chỗ làm"

    override val commands = listOf(
        Rule("(?:trợ giúp|giúp đỡ|giúp|tôi có thể nói gì|mình có thể nói gì|bạn làm được gì|bạn biết làm gì|các lệnh|lệnh thoại)", "help"),
        Rule("(?:(?:về|quay về|trở về|đi tới|đi đến|mở) )?(?:màn hình chính|trang chủ|trang chính)|về nhà|home", "go home"),
        Rule("(?:(?:mở|vào|cho tôi xem|cho xem) )?(?:phần |mục )?(?:cài đặt|thiết lập)", "open settings"),
        Rule("(?:(?:mở|cho tôi xem|cho xem) )?(?:các |tất cả |danh sách )?(?:ứng dụng|app)(?: của tôi)?", "open apps"),
        Rule("thoát|thoát mycar|đóng mycar|thoát ra", "exit"),
        Rule("(?:quay lại|trở lại|lùi lại|trở về|back)", "go back"),
        Rule(
            "(?:dừng|ngừng|kết thúc|hủy|huỷ|tắt|thôi)(?: việc)? (?:dẫn đường|chỉ đường|điều hướng|tuyến đường|lộ trình)|thôi dẫn đường",
            "stop navigation",
        ),
        Rule(
            "(?:khi nào|bao giờ|mấy giờ|lúc nào|chừng nào) (?:tôi |mình |chúng ta |chúng tôi )?(?:sẽ )?(?:đến|tới)(?: nơi| đích| nhà)?|" +
                "(?:còn )?(?:bao lâu|bao xa|mấy phút)(?: nữa)?(?: (?:thì|sẽ) (?:đến|tới)(?: nơi)?)?|giờ đến nơi",
            "when do i arrive",
        ),
        Rule("(?:đọc|nghe|xem)(?: .*)? (?:tin nhắn|tin(?! tức)|sms|zalo|messenger)(?: .*)?") { m ->
            val said = m.value
            when {
                "tóm tắt" in said || "tổng hợp" in said -> null
                "mới" in said || "chưa đọc" in said -> "read my new messages"
                "cuối" in said || "gần nhất" in said || "vừa" in said -> "read my last message"
                else -> "read my messages"
            }
        },
        // A call, before the messages take it for a reply to "cuộc gọi nhỡ".
        Rule("(?:trả lời|nhắn lại|gọi lại|phản hồi) (?:cho )?(?:cuộc gọi nhỡ|cuộc gọi vừa rồi|cuộc gọi cuối)", "call back"),
        Rule(
            "(?:trả lời|nhắn tin cho|nhắn cho|nhắn tin|gửi tin nhắn cho|gửi tin cho|gửi tin nhắn tới|nhắn lại cho|phản hồi) (.+)",
        ) { m -> "reply to " + who(m.groupValues[1]) },
        Rule("(?:gọi lại|gọi trả lại|gọi lại cho|gọi lại cuộc gọi|gọi lại số vừa gọi nhỡ|gọi lại cuộc gọi nhỡ)", "call back"),
        Rule(
            "(?:gọi lại số vừa gọi|quay số lại|gọi lại số cuối|gọi lại lần nữa|gọi lần nữa|gọi số cuối|bấm số lại|gọi lại số vừa rồi)",
            "redial",
        ),
        Rule("(?:gọi|gọi điện|gọi điện thoại|gọi cho|gọi điện cho|gọi điện thoại cho|bấm số) (.+?) (?:số |máy |trên |ở |vào )?($TYPES)") { m ->
            "call ${who(m.groupValues[1])} on ${numberType.getValue(m.groupValues[2])}"
        },
        Rule("(?:gọi|gọi điện|gọi điện thoại|thực hiện cuộc gọi|gọi cho ai đó|gọi cho ai)", "call"),
        Rule("(?:gọi|gọi điện|gọi điện thoại|gọi cho|gọi điện cho|gọi điện thoại cho|bấm số|liên lạc với|liên hệ với) (.+)") { m ->
            "call " + who(m.groupValues[1])
        },
        Rule(
            "(?:tạm dừng|dừng|dừng nhạc|tạm ngừng|ngừng|ngừng nhạc|tắt nhạc|dừng phát|im lặng|pause|stop|tạm dừng nhạc|dừng bài hát)",
            "pause",
        ),
        Rule("(?:tiếp tục|phát tiếp|chơi tiếp|nghe tiếp|bật nhạc|mở nhạc|phát nhạc|tiếp tục phát|tiếp tục nhạc|play|nhạc)", "continue"),
        Rule(
            "(?:bài tiếp theo|bài kế tiếp|bài kế|bài sau|bài khác|tiếp theo|kế tiếp|chuyển bài|qua bài|sang bài|bỏ qua|next|" +
                "(?:chuyển|qua|sang|nhảy|bật|phát|mở|nghe) (?:bài |sang bài |qua bài )?(?:tiếp theo|kế tiếp|kế tiếp theo|sau|khác))",
            "next",
        ),
        Rule(
            "(?:bài trước|bài vừa rồi|bài lúc nãy|trước đó|quay lại bài trước|lùi bài|previous|" +
                "(?:chuyển|qua|sang|quay lại|lùi|bật|phát|mở|nghe) (?:về |lại |bài |về bài |lại bài |sang bài |qua bài )?(?:trước|bài trước|vừa rồi))",
            "previous",
        ),
        Rule("(?:phát lại|nghe lại|bật lại|phát lại bài này|bật lại bài này|nghe lại bài này|phát lại từ đầu)", "play it again"),
        Rule(
            "(?:bài gì|bài hát gì|bài nào|đây là bài gì|đang phát bài gì|đang phát gì|đang hát bài gì|ai hát|ai đang hát|" +
                "bài này là bài gì|bài này tên gì|bài này của ai|đây là bài hát gì)(?: vậy| thế| đấy| đang phát| này)?",
            "what's playing",
        ),
        Rule("(?:phát|bật|mở bài|mở nhạc|nghe|cho tôi nghe|cho nghe|chơi|hát) (.+)") { m ->
            val q = m.groupValues[1]
            if ("youtube" in q || "trên web" in q || "google" in q) null else "play $q"
        },
        Rule("(?:tìm|tìm kiếm|tìm giúp|kiếm) (.+)") { m ->
            m.groupValues[1].takeIf { place(it).startsWith("the nearest ") }?.let(::navigate)
        },
        Rule("(?:mở|khởi động|chạy|bật ứng dụng|mở ứng dụng|vào) (.+)") { m ->
            "open " + app(m.groupValues[1].replace(Regex("^(?:ứng dụng|app)\\s+"), "").trim())
        },
        Rule("(?:đi|đến|tới|vào|chuyển đến|chuyển tới|đi tới|đi đến) (.+)") { m ->
            val p = place(m.groupValues[1])
            if (app(p) != p) "go to " + app(p) else "go to " + remember(p, m.groupValues[1])
        },
        Rule(
            "(?:chỉ đường(?: cho tôi| cho mình)?(?: đến| tới| đi| về)?|dẫn đường(?: cho tôi| cho mình)?(?: đến| tới| đi| về)?|" +
                "dẫn tôi(?: đến| tới| đi| về)?|dẫn mình(?: đến| tới| đi| về)?|đưa tôi(?: đến| tới| đi| về)?|đưa mình(?: đến| tới| đi| về)?|" +
                "điều hướng(?: đến| tới)?|chỉ tôi đường(?: đến| tới)?|làm sao để đến|làm sao đi|đường đến|đường tới|đường đi) (.+)",
        ) { m -> navigate(m.groupValues[1]) },
        Rule("(?:mấy giờ rồi|mấy giờ|bây giờ là mấy giờ|giờ là mấy giờ|bao nhiêu giờ|cho tôi biết giờ|cho biết giờ|xem giờ|giờ|bây giờ)", "what time is it"),
        Rule(
            "(?:thời tiết|thời tiết thế nào|thời tiết hôm nay|thời tiết bây giờ|trời thế nào|trời hôm nay thế nào|trời có mưa không|" +
                "trời mưa không|có mưa không|dự báo thời tiết|nhiệt độ|ngoài trời thế nào|trời sao)(?: vậy| thế| nhỉ)?",
            "what's the weather",
        ),
    )

    /** "14:30" or "1:30": the time said back. */
    private fun at(time: String) = time.removePrefix("0")

    private fun left(english: String) = span(english, "giờ" to "giờ", "phút" to "phút", "và")

    override val answers: Map<Said, (List<String>) -> String> = mapOf(
        Said.HELP to t("Đây là những gì bạn có thể nói."),
        Said.UNKNOWN to t("Tôi chưa biết làm việc đó."),
        Said.WHERE_TO to t("Bạn muốn đi đâu?"),
        Said.NO_NAV_APPS to t("Bạn chưa cài ứng dụng dẫn đường nào."),
        Said.NO_NAV_APP_CALLED to t("Tôi không tìm thấy ứng dụng dẫn đường tên $1."),
        Said.NOT_NAV_APP to t("Đó không phải ứng dụng dẫn đường."),
        Said.FINDING_NEAREST to { g -> "Đang tìm ${asSaid(g[1]) ?: "${g[1]} gần nhất"} bằng ${g[2]}." },
        Said.NAVIGATING to { g -> "Dẫn đường đến ${asSaid(g[1]) ?: g[1]} bằng ${g[2]}." },
        Said.OPENING_SETTINGS to t("Đang mở cài đặt."),
        Said.OPENING_VEHICLE_DATA to t("Đang mở dữ liệu xe."),
        Said.OPENING to t("Đang mở $1."),
        Said.OPEN_MUSIC_FIRST to t("Hãy mở một ứng dụng nghe nhạc trước, rồi nói lại."),
        Said.MUSIC_APP_LATE to t("Ứng dụng nghe nhạc không mở kịp. Hãy thử lại."),
        Said.IGNORES_SEARCH to t("$1 không nhận tìm kiếm bằng giọng nói. Hãy chọn trên màn hình của nó."),
        Said.LOOKING_FOR to t("Đang tìm $1 trên $2."),
        Said.NEEDS_NOTIFICATIONS to t("Để đọc tin nhắn, myCar cần quyền truy cập thông báo. Hãy cho phép trên điện thoại."),
        Said.NO_MESSAGE_FROM to t("Tôi không tìm thấy tin nhắn nào của $1 để trả lời."),
        Said.NO_MESSAGES_YET to t("Chưa có tin nhắn nào."),
        Said.NO_NEW_MESSAGES to t("Không có tin nhắn mới."),
        Said.ENDING_ROUTE to t("Đang kết thúc tuyến đường."),
        Said.PAUSED to t("Đã tạm dừng."),
        Said.NOTHING_PLAYING to t("Không có gì đang phát."),
        Said.SKIPPING to t("Bài tiếp theo."),
        Said.PREVIOUS_TRACK to t("Phát bài trước."),
        Said.PLAYING to t("Đang phát."),
        Said.PLAYING_APP to { g -> if (g[1] == "the music") "Đang phát nhạc." else "Đang phát ${g[1]}." },
        Said.GOING_BACK to t("Quay lại."),
        Said.BACK_TO_CAR to t("Về màn hình xe."),
        Said.HEADING_HOME to t("Về trang chủ."),
        Said.YOUR_APPS to t("Đây là các ứng dụng của bạn."),
        Said.VEHICLE_DATA_OFF to t("Dữ liệu xe đang tắt. Hãy bật trong cài đặt, mục tính năng thử nghiệm."),
        Said.TIME to { g -> "Bây giờ là ${at(g[1])}." },
        Said.WEATHER to { g -> listOfNotNull(g[1], sky(g[2])).joinToString(", ") + ", tại ${g[3]}." },
        Said.NO_WEATHER to t("Tôi chưa có thông tin thời tiết."),
        Said.NO_ROUTE to t("Không có tuyến đường nào trên bản đồ."),
        Said.ARRIVE_AT_IN to { g -> "Khoảng ${at(g[1])}, sau ${left(g[2])}." },
        Said.ARRIVE_AT to { g -> "Khoảng ${at(g[1])}." },
        Said.ARRIVE_IN to { g -> "Khoảng ${left(g[1])} nữa." },
        Said.MAP_HASNT_SAID to t("Bản đồ chưa cho biết."),
        Said.NEEDS_PHONE to t("Trước hết myCar cần quyền Điện thoại: hãy cho phép trên màn hình điện thoại."),
        Said.NEEDS_CALL_LOG to t("Trước hết myCar cần quyền xem nhật ký cuộc gọi: hãy cho phép trên điện thoại."),
        Said.NO_REDIAL to t("Không có cuộc gọi nào để gọi lại."),
        Said.NO_CALL_BACK to t("Không có cuộc gọi nào để gọi lại."),
        Said.PRIVATE_NUMBER to t("Cuộc gọi đó từ số ẩn danh nên không thể gọi lại."),
        Said.CALLING_AGAIN to t("Đang gọi lại cho $1."),
        Said.CALLING_BACK to t("Đang gọi lại cho $1."),
        Said.WHO_TO_CALL to t("Bạn muốn gọi cho ai?"),
        Said.NEEDS_CONTACTS to t("Trước hết myCar cần quyền Điện thoại và Danh bạ: hãy cho phép trên màn hình điện thoại."),
        Said.NOT_IN_CONTACTS to t("Tôi không tìm thấy $1 trong danh bạ của bạn."),
        Said.NO_SUCH_NUMBER to { g ->
            val kind = mapOf("mobile" to "di động", "cell" to "di động", "phone" to "điện thoại", "home" to "nhà", "work" to "công ty")
            "${g[1]} không có số ${kind[g[2]] ?: g[2]}. " + if (g[3] == "the other one") "Gọi số còn lại nhé?" else "Gọi số ${g[3]} nhé?"
        },
        Said.CALL_QUESTION to t("Gọi cho $1 nhé?"),
        Said.CALLING_TYPE to t("Đang gọi $1, $2."),
        Said.CALLING to t("Đang gọi $1."),
        Said.NO_APP_CALLED to t("Tôi không tìm thấy ứng dụng nào tên $1."),
        Said.SOMETHING_WRONG to t("Đã xảy ra lỗi. Hãy thử lại."),
        Said.DONE to t("Xong."),
        Said.HOME_ASSISTANT_SILENT to t("Home Assistant không trả lời."),
        Said.HOME_ASSISTANT_NO_AGENT to t("Trợ lý giọng nói của Home Assistant không tìm thấy tác nhân hội thoại. Hãy chọn lại trong Home Assistant, mục Cài đặt, Trợ lý giọng nói."),
        Said.NEEDS_MIC to t("Cần quyền micrô."),
        Said.AFTER_CALL to t("Lệnh giọng nói dùng được sau khi cuộc gọi kết thúc."),
        Said.DIDNT_CATCH to t("Tôi chưa nghe rõ."),
        Said.RECOGNIZER_BUSY to t("Bộ nhận dạng giọng nói đang bận."),
        Said.RECOGNIZER_NETWORK to t("Bộ nhận dạng giọng nói cần mạng mà hiện không có."),
        Said.RECOGNITION_FAILED to t("Nhận dạng giọng nói thất bại."),
        Said.SPEECH_NOT_READY to t("Giọng nói chưa sẵn sàng."),
        Said.MODEL_NOT_LOADED to t("Mô hình giọng nói chưa được tải lên."),
        Said.MODEL_NOT_DOWNLOADED to t("Hãy tải một mô hình giọng nói trong cài đặt myCar trên điện thoại trước."),
        Said.MIC_SILENCED to t("Micrô điện thoại đang bị tắt tiếng. Hãy mở khóa điện thoại rồi thử lại."),
        Said.MIC_UNAVAILABLE to t("Micrô hiện không khả dụng."),
        Said.SHORT_OF_MEMORY to t("Điện thoại hiện không đủ bộ nhớ cho mô hình giọng nói."),
        Said.MISSED_CALL_FROM to t("Cuộc gọi nhỡ từ $1."),
        Said.WANT_TO_REPLY to t("Bạn có muốn trả lời không?"),
        Said.GO_AHEAD to t("Mời bạn nói."),
        Said.NO_CAR_REPLIES to t("$1 không cho phép trả lời từ xe."),
        Said.REPLY_AFTER_CALL to t("Trả lời bằng giọng nói dùng được sau khi cuộc gọi kết thúc."),
        Said.YOUR_REPLY_TO to t("Bạn trả lời $1 thế nào?"),
        Said.YOUR_REPLY to t("Bạn trả lời thế nào?"),
        Said.SENDING_TO to t("Đang gửi cho $1: $2"),
        Said.SENDING to t("Đang gửi: $1"),
        Said.NOT_SENT to t("Chưa gửi."),
        Said.MESSAGE_SENT to t("Đã gửi tin nhắn."),
        Said.REPLY_WITHDRAWN to t("$1 đã thu hồi tin nhắn. Hãy mở ứng dụng trên điện thoại để trả lời."),
        Said.NOW_PLAYING to t("$1, của $2."),
    )

    private fun sky(english: String): String? = when (english) {
        "Clear" -> "trời quang"
        "Mostly clear" -> "trời gần như quang"
        "Partly cloudy" -> "có mây rải rác"
        "Overcast" -> "trời âm u"
        "Fog" -> "có sương mù"
        "Drizzle" -> "mưa phùn"
        "Rain" -> "có mưa"
        "Snow" -> "có tuyết"
        "Rain showers" -> "mưa rào"
        "Snow showers" -> "tuyết rơi"
        "Thunderstorm" -> "có dông"
        "-" -> null
        else -> english
    }

    override val yes = setOf("có", "vâng", "dạ", "ừ", "ừm", "được", "ok", "okay", "trả lời", "đồng ý", "được rồi", "chuẩn")
    override val no = setOf("không", "hủy", "huỷ", "thôi", "đừng", "khỏi", "bỏ", "không cần", "thôi khỏi")
    override val cancel = setOf("hủy", "huỷ", "hủy bỏ", "thôi", "không", "bỏ", "đừng", "dừng")
    override val change = setOf("sửa", "đổi", "sửa lại", "đổi lại", "nói lại", "làm lại", "lại", "sai", "sai rồi", "lặp lại")
    override val send = setOf("gửi", "gửi đi", "gởi", "gởi đi", "có", "ok", "okay", "được", "vâng", "dạ", "đồng ý")

    override val samples = listOf("Phát Sơn Tùng", "Bài gì đang phát?", "Bài tiếp theo", "Gọi cho mẹ", "Mở Organic Maps", "Tạm dừng", "Trợ giúp")

    override fun says(who: String, text: String) = "$who nói: $text"
    override fun inGroup(sender: String, group: String) = "$sender trong $group"

    override val help = listOf(
        "Chỉ đường đến…" to "Dẫn đường. Thêm \"bằng Organic Maps\" để chọn ứng dụng",
        "Phát…" to "Một bài hát, nghệ sĩ hoặc album trong ứng dụng nhạc đang mở",
        "Tạm dừng · Tiếp tục · Bài tiếp theo · Bài trước" to "Điều khiển nhạc",
        "Bài gì đang phát?" to "Tên bài hát và ca sĩ",
        "Gọi cho…" to "Một người trong danh bạ theo tên. Thêm \"số di động\" để chọn số",
        "Gọi lại · Quay số lại" to "Cuộc gọi đến gần nhất, hoặc cuộc gọi bạn vừa gọi",
        "Đọc tin nhắn · Trả lời…" to "Đọc to tin nhắn mới, hoặc trả lời người vừa nhắn cho bạn",
        "Dừng dẫn đường" to "Kết thúc tuyến đường",
        "Khi nào tôi đến nơi?" to "Giờ đến nơi và thời gian còn lại",
        "Mở…" to "Một ứng dụng, như Trình duyệt, Điện thoại hoặc Chia sẻ màn hình",
        "Thoát" to "Về màn hình xe",
        "Trang chủ · Cài đặt" to "Di chuyển trong myCar",
        "Mấy giờ rồi? · Thời tiết thế nào?" to "Giờ hiện tại, hoặc thời tiết",
        "Trợ giúp" to "Danh sách này",
    )

    override val labels = mapOf(
        "Listening…" to "Đang nghe…",
        "One moment…" to "Chờ một chút…",
        "You can say" to "Bạn có thể nói",
        "Say “cancel” or “change it”" to "Nói “hủy” hoặc “sửa lại”",
        "Do you want to reply? Say yes or no." to "Bạn có muốn trả lời không? Nói có hoặc không.",
        "Get ready to say your reply." to "Hãy chuẩn bị nói câu trả lời.",
        "Say your reply" to "Nói câu trả lời của bạn",
        "Anything else" to "Mọi thứ khác",
        "Home Assistant answers it: your home, and any question its voice assistant knows." to "Home Assistant sẽ trả lời: ngôi nhà của bạn và mọi câu hỏi mà trợ lý giọng nói của nó biết.",
    )
}
