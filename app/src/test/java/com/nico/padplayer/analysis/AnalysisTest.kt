package com.nico.padplayer.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

class AnalysisTest {
    private val rate = 11025.0

    private fun features(seconds: Double, signal: (Double) -> Double): Features {
        val fx = FeatureExtractor(rate)
        val n = (seconds * rate).toInt()
        for (i in 0 until n) fx.feed(signal(i / rate).toFloat())
        return fx.result()
    }

    private fun hz(midi: Int) = 440.0 * 2.0.pow((midi - 69) / 12.0)

    /** Nota com alguns harmônicos, como um instrumento. */
    private fun note(midi: Int, t: Double): Double {
        val f = hz(midi)
        return sin(2 * PI * f * t) + 0.5 * sin(4 * PI * f * t) + 0.25 * sin(6 * PI * f * t)
    }

    /** Bateria simples: ruído que some em 40 ms, a cada batida. */
    private fun drums(bpm: Double, noise: Random): (Double) -> Double {
        val period = 60.0 / bpm
        return { t ->
            val since = t % period
            (noise.nextDouble() * 2 - 1) * exp(-since / 0.04)
        }
    }

    private fun bpmOf(bpm: Double): Double? {
        val beat = drums(bpm, Random(1))
        val f = features(40.0) { t -> 0.5 * beat(t) + 0.1 * note(57, t) }
        return BpmDetector.detect(f.onset, f.frameRate)
    }

    @Test
    fun `detecta o BPM de uma batida regular`() {
        for (bpm in listOf(75.0, 90.0, 120.0, 128.0, 140.0)) {
            val found = bpmOf(bpm)
            assertNotNull("BPM $bpm", found)
            assertEquals("BPM $bpm", bpm, found!!, 0.5)
        }
    }

    @Test
    fun `pad sem batida nao tem BPM`() {
        val f = features(30.0) { t -> 0.2 * (note(52, t) + note(56, t) + note(59, t)) }
        assertNull(BpmDetector.detect(f.onset, f.frameRate))
    }

    @Test
    fun `trecho curto demais nao tem BPM`() {
        val beat = drums(120.0, Random(2))
        val f = features(5.0) { t -> beat(t) }
        assertNull(BpmDetector.detect(f.onset, f.frameRate))
    }

    /** Cada acorde (notas MIDI, a primeira é o baixo) por 2 s, repetidos até [seconds]. */
    private fun progression(chords: List<List<Int>>, seconds: Double): Features =
        features(seconds) { t ->
            val chord = chords[((t / 2).toInt()) % chords.size]
            0.2 * chord.sumOf { note(it, t) }
        }

    @Test
    fun `detecta tom maior`() {
        // G – C – D – G, com o baixo uma oitava abaixo
        val f = progression(
            listOf(listOf(43, 55, 59, 62), listOf(48, 60, 64, 67), listOf(50, 62, 66, 69), listOf(43, 55, 59, 62)),
            24.0,
        )
        assertEquals(Key(7, minor = false), KeyDetector.detect(f.chroma)!!.key)
    }

    @Test
    fun `detecta tom menor`() {
        // Am – Dm – E – Am
        val f = progression(
            listOf(listOf(45, 57, 60, 64), listOf(50, 62, 65, 69), listOf(40, 56, 59, 64), listOf(45, 57, 60, 64)),
            24.0,
        )
        assertEquals(Key(9, minor = true), KeyDetector.detect(f.chroma)!!.key)
    }

    @Test
    fun `tom pelas notas da escala`() {
        // Escala de Ré maior, tônica e quinta mais fortes
        val chroma = DoubleArray(12)
        listOf(2, 4, 6, 7, 9, 11, 1).forEach { chroma[it] = 1.0 }
        chroma[2] = 3.0
        chroma[9] = 2.0
        assertEquals(Key(2, minor = false), KeyDetector.detect(chroma)!!.key)
    }

    @Test
    fun `silencio nao tem tom`() {
        assertNull(KeyDetector.detect(DoubleArray(12)))
        val f = features(10.0) { 0.0 }
        assertNull(KeyDetector.detect(f.chroma))
    }

    @Test
    fun `nomes dos tons`() {
        assertEquals("G", Key(7, false).chord)
        assertEquals("Sol maior", Key(7, false).longName)
        assertEquals("F#m", Key(6, true).chord)
        assertEquals("Fá sustenido menor", Key(6, true).longName)
        assertEquals("Bb", Key(10, false).chord)
        assertEquals("Si bemol maior", Key(10, false).longName)
        assertEquals("C#m", Key(1, true).chord)
        assertEquals("Dó", Key(0, false).longName.substringBefore(" "))
    }

    @Test
    fun `transpor o tom`() {
        assertEquals(Key(9, false), Key(7, false).transpose(2))
        assertEquals(Key(11, true), Key(1, true).transpose(-2))
        assertEquals(Key(0, false), Key(6, false).transpose(6))
    }

    @Test
    fun `codigo do tom vai e volta`() {
        for (code in 0..23) assertEquals(code, Key.fromCode(code)!!.code)
        assertNull(Key.fromCode(24))
        assertNull(Key.fromCode(-1))
    }

    @Test
    fun `analise gravada vai e volta`() {
        val a = SongAnalysis(123.456, Key(7, false), Key(4, true))
        val b = SongAnalysis.decode(a.encode())!!
        assertEquals(123.456, b.bpm!!, 1e-9)
        assertEquals(a.key, b.key)
        assertEquals(a.altKey, b.altKey)

        val empty = SongAnalysis(null, null, null)
        assertEquals(empty, SongAnalysis.decode(empty.encode()))
    }

    @Test
    fun `analise ilegivel vira null`() {
        assertNull(SongAnalysis.decode(""))
        assertNull(SongAnalysis.decode("lixo"))
        assertNull(SongAnalysis.decode("2;120;7;"))
        assertNull(SongAnalysis.decode("1;abc;7;"))
        assertNull(SongAnalysis.decode("1;120;99;"))
        assertNull(SongAnalysis.decode("1;9999;7;"))
    }

    @Test
    fun `BPM com a velocidade e corrigido`() {
        val a = SongAnalysis(120.0, Key(0, false), Key(9, true))
        assertEquals(108, a.bpmAt(90))
        assertEquals(120, a.bpmAt(100))
        assertEquals(60.0, BpmDetector.times(120.0, 0.5), 0.0)
        assertEquals(BpmDetector.MAX_ALLOWED, BpmDetector.times(400.0, 2.0), 0.0)
        assertTrue(a.swapKey().key == Key(9, true) && a.swapKey().altKey == Key(0, false))
        assertEquals(a, SongAnalysis(120.0, Key(0, false), null).swapKey().copy(altKey = Key(9, true)))
    }

    @Test
    fun `batida do click gravada vai e volta`() {
        val a = SongAnalysis(120.0, Key(7, false), null, beatMs = 312.25)
        val b = SongAnalysis.decode(a.encode())!!
        assertEquals(312.3, b.beatMs!!, 1e-9)
        assertTrue(b.hasBeat)
    }

    @Test
    fun `analise antiga sem batida continua valendo`() {
        // Gravada antes do click: só quatro campos
        val a = SongAnalysis.decode("1;120.00;7;")!!
        assertEquals(120.0, a.bpm!!, 0.0)
        assertNull(a.beatMs)
        assertTrue(!a.hasBeat)
        // Batida ilegível tira só o click
        assertEquals(Key(7, false), SongAnalysis.decode("1;120.00;7;;lixo")!!.key)
        assertNull(SongAnalysis.decode("1;120.00;7;;lixo")!!.beatMs)
        // Sem BPM não há batida
        assertNull(SongAnalysis.decode("1;;7;;100.0")!!.beatMs)
    }

    @Test
    fun `ajuste da batida fica dentro do intervalo`() {
        val a = SongAnalysis(120.0, null, null, beatMs = 10.0)
        assertEquals(490.0, a.shiftBeat(-20.0).beatMs!!, 1e-9)
        assertEquals(260.0, a.shiftBeat(250.0).beatMs!!, 1e-9)
        assertEquals(10.0, a.shiftBeat(500.0).beatMs!!, 1e-9)
        assertEquals(a, SongAnalysis(120.0, null, null).shiftBeat(5.0).copy(beatMs = 10.0))
    }

    @Test
    fun `BPM digitado`() {
        assertEquals(72.5, SongAnalysis.parseBpm(" 72,5 ")!!, 0.0)
        assertEquals(120.0, SongAnalysis.parseBpm("120")!!, 0.0)
        for (bad in listOf("", "abc", "0", "24", "441", "-120", "NaN", "1,2,3")) assertNull(SongAnalysis.parseBpm(bad))
        assertEquals("72,5", SongAnalysis.formatBpm(72.5))
        assertEquals("120", SongAnalysis.formatBpm(119.97))
    }

    @Test
    fun `BPM digitado mantem o tom e o ponto da batida`() {
        val a = SongAnalysis(119.97, Key(7, false), Key(4, true), beatMs = 300.0)
        assertEquals(a.copy(bpm = 80.0), a.withBpm(80.0))
        // Sem pulso claro: o click começa no início da música
        assertEquals(0.0, SongAnalysis(null, null, null).withBpm(80.0).beatMs!!, 0.0)
        // Análise antiga, sem batida: continua pedindo uma nova detecção
        assertNull(SongAnalysis(120.0, null, null).withBpm(80.0).beatMs)
        assertEquals(72.5, SongAnalysis.decode(a.withBpm(72.5).encode())!!.bpm!!, 0.0)
    }
}
