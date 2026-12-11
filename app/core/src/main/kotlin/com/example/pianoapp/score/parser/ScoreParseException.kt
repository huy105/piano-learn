package com.example.pianoapp.score.parser

/** Lỗi khi đọc file sheet nhạc. `message` là câu tiếng Việt để hiện thẳng cho người dùng. */
class ScoreParseException(message: String, cause: Throwable? = null) : Exception(message, cause)
