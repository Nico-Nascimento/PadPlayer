package com.nico.padplayer.download

/** O que um link do YouTube aponta. Com os dois IDs, o usuário escolhe o que baixar. */
data class YoutubeLink(val videoId: String?, val playlistId: String?) {

    companion object {
        private val URL = Regex(
            """(?<![\w.-])(?:https?://)?(?:(?:www|m|music)\.)?(?:youtube\.com|youtu\.be|youtube-nocookie\.com)/[^\s<>"]+""",
            RegexOption.IGNORE_CASE,
        )
        private val SHORT_HOST = Regex("""youtu\.be/([\w-]{11})(?![\w-])""", RegexOption.IGNORE_CASE)
        private val VIDEO_PATH = Regex("""/(?:shorts|live|embed|v)/([\w-]{11})(?![\w-])""")
        private val VIDEO_PARAM = Regex("""[?&]v=([\w-]{11})(?![\w-])""")
        private val LIST_PARAM = Regex("""[?&]list=([\w-]+)""")

        /** Procura um link do YouTube em [text], que pode ter outras palavras em volta. */
        fun parse(text: String): YoutubeLink? {
            val url = URL.find(text)?.value ?: return null
            val video = listOf(SHORT_HOST, VIDEO_PATH, VIDEO_PARAM)
                .firstNotNullOfOrNull { it.find(url)?.groupValues?.get(1) }
            val list = LIST_PARAM.find(url)?.groupValues?.get(1)?.takeIf(::isDownloadable)
            return if (video == null && list == null) null else YoutubeLink(video, list)
        }

        /**
         * "Mix" (RD…) é uma fila sem fim montada pelo YouTube; "Assistir mais tarde" (WL) e
         * "Gostei" (LL, LM) exigem login. RDCLAK são playlists normais do YouTube Music.
         */
        private fun isDownloadable(id: String): Boolean =
            id.startsWith("RDCLAK") || !(id.startsWith("RD") || id in setOf("WL", "LL", "LM"))
    }
}
