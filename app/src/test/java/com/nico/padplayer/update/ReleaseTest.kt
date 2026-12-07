package com.nico.padplayer.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseTest {

    @Test
    fun `le o numero do build da versao instalada`() {
        assertEquals(12, buildNumber("1.12"))
        assertEquals(0, buildNumber("1.0"))
        assertEquals(0, buildNumber(null))
    }

    @Test
    fun `le a versao publicada`() {
        val json = """{"tag_name":"build-12","assets":[
            {"name":"outro.txt","size":1,"browser_download_url":"https://x/outro.txt"},
            {"name":"PlayerAll.apk","size":20281368,"browser_download_url":"https://x/PlayerAll.apk"}]}"""
        assertEquals(Release(12, "https://x/PlayerAll.apk", 20281368), parseRelease(json))
    }

    @Test
    fun `ignora versao sem apk ou com outra tag`() {
        assertNull(parseRelease("""{"tag_name":"build-12","assets":[]}"""))
        assertNull(parseRelease("""{"tag_name":"build-12"}"""))
        assertNull(parseRelease("""{"tag_name":"v2","assets":[]}"""))
    }
}
